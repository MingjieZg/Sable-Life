package dev.sablelife.module;

import com.mojang.logging.LogUtils;
import dev.sablelife.api.core.ChatSensorTriggeredEvent;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.*;
import dev.sablelife.ownership.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import java.util.*;

/** Server thread only. No chat history, transient clocks never enter a blueprint. */
public final class ChatControl {
    static final String SENSOR="chat_sensor", OWNER="change_owner";
    private static final Map<ServerLevel,Set<HeartBlockEntity>> listeners=new WeakHashMap<>();
    private static final ThreadLocal<Boolean> processing=new ThreadLocal<>();
    private static final String[] REASONS={"nearest","interaction","damage","chat","specified"};
    private HeartBlockEntity core;
    private List<VirtualModule> sensors=List.of(), owners=List.of();
    private int revision=-1;
    private final Map<UUID,Long> ready=new HashMap<>();
    private final Set<UUID> powered=new HashSet<>();
    private final Map<Rule,Long> cooldowns=new HashMap<>();
    private final ChatOutputs signals=new ChatOutputs();
    private final ArrayDeque<Damage> damage=new ArrayDeque<>();
    private final List<RightClickBlock> interactions=new ArrayList<>();
    private boolean trackDamage, watchClicks;
    private Attempt active;
    private record Damage(UUID player,double amount,long tick){}
    private record Rule(UUID module,UUID row){}
    private record Match(ChatControl control, VirtualModule module, ChatRules.Row row, int revision,
                         int rulesRevision, List<VirtualModule> bindings){}
    private record Attempt(VirtualModule module,ServerPlayer player,boolean clear,boolean overwrite,
                           int mode,String reason,int revision,long tick,Match match){}

    public static boolean supports(String type){return SENSOR.equals(type)||OWNER.equals(type);}

    public static boolean visible(VirtualModule m,String key) {
        int source=(int)m.value("ownerSource");
        boolean setting=m.value("ownerAction")==0;
        return switch (key) {
            case "chatLabel" -> m.value("chatCall")>=2;
            case "chatPlayers" -> m.value("chatAudience")==1 || m.value("chatAudience")==2;
            case "ownerPlayer" -> setting && source==4;
            case "chatBinding" -> setting && source==3;
            case "ownerWindow" -> setting && source==2;
            case "ownerSource","ownerRange" -> setting;
            case "ownerPulse" -> m.value("ownerSuccess")>0 || m.value("ownerFailure")>0;
            default -> true;
        };
    }

    public static void sanitizePortable(CompoundTag module) {
        if (!supports(module.getString("Type"))) return;
        module.remove("OwnershipUsed");
        module.getCompound("ChatRules").remove("Players");
        module.getCompound("Settings").remove("ownerPlayer");
    }

    void clearSignals() {
        if (core != null) signals.clear(core);
    }

    private void detach() {
        if (core!=null && core.getLevel() instanceof ServerLevel level) {
            var set=listeners.get(level);
            if (set!=null) set.remove(core);
        }
        clearSignals();
        sensors=owners=List.of();
        core=null;
    }

    void clear() {
        detach();
        revision=-1;
        powered.clear();
        ready.clear();
        cooldowns.clear();
        damage.clear();
        interactions.clear();
        watchClicks=trackDamage=false;
        active=null;
    }

    private void refresh(HeartBlockEntity heart,List<VirtualModule> modules,int current) {
        detach();
        revision=current;
        sensors=modules.stream().filter(m->SENSOR.equals(m.type())).toList();
        owners=modules.stream().filter(m->OWNER.equals(m.type())).toList();
        if (!sensors.isEmpty() || !owners.isEmpty()) core=heart;
        if (!sensors.isEmpty() && heart.getLevel() instanceof ServerLevel level)
            listeners.computeIfAbsent(level,l->Collections.newSetFromMap(new WeakHashMap<>())).add(heart);
        cooldowns.keySet().removeIf(k->{
            var m=heart.modules().find(k.module);
            return m==null || m.chatRules().find(k.row)==null;
        });
        powered.removeIf(id->heart.modules().find(id)==null);
        ready.keySet().removeIf(id->heart.modules().find(id)==null);
        interactions.clear();
    }

    private static boolean live(HeartBlockEntity heart,ServerPlayer player) {
        return player!=null && player.level()==heart.getLevel() && !(player instanceof FakePlayer)
                && player.isAlive() && !player.isSpectator() && !player.isRemoved()
                && player.server.getPlayerList().getPlayer(player.getUUID())==player;
    }
    private static double distance(HeartBlockEntity heart,ServerPlayer player) {
        return SableBodyProbe.toWorld(player.level(),player.position())
                .distanceToSqr(SableBodyProbe.toWorld(player.level(),heart.getBlockPos().getCenter()));
    }
    private boolean inRange(ServerPlayer player,double radius) {
        return core!=null && live(core,player) && distance(core,player)<=radius*radius;
    }
    private boolean allowed(VirtualModule m,ServerPlayer player) {
        var rules=m.chatRules();
        boolean allowed=switch((int)m.value("chatAudience")) {
            case 0 -> core.relations().isOwner(player);
            case 1 -> rules.permits(player);
            case 2 -> core.relations().isOwner(player) || rules.permits(player);
            case 3,4 -> OwnershipService.allied(core,player,m.value("chatAudience")==4);
            case 5 -> true;
            case 6 -> core.relations().isNonOwner(player);
            default -> false;
        };
        if (rules.identityChanged()) core.setChanged();
        return allowed;
    }

    public static void chat(ServerPlayer player,String text) {
        if (!player.server.isSameThread() || processing.get()!=null || text==null || text.length()>256
                || text.isBlank() || player instanceof FakePlayer || player.isSpectator()) return;
        var level=player.serverLevel();
        var set=listeners.get(level);
        if (set==null || set.isEmpty()) return;
        processing.set(true);
        try {
            long now=level.getGameTime();
            String message=text.strip();
            var matches=new ArrayList<Match>();
            for (var heart:List.copyOf(set)) {
                if (!LoadedCoreIndex.isLoadedCore(level,heart) || !live(heart,player)) continue;
                var runtime=heart.modules().chatControl;
                if (runtime.core==heart && runtime.revision==heart.modules().revision())
                    runtime.collect(player,message,now,matches);
            }
            // Freeze authorizations before publishing anything or changing any owner.
            var toggles=new HashMap<ChatControl,Set<Integer>>();
            for (var match:matches) match.control.execute(match,player,now,toggles);
        } finally {processing.remove();}
    }

    private void collect(ServerPlayer player,String text,long now,List<Match> matches) {
        double distance=distance(core,player);
        if (distance>256*256) return;
        for (var m:sensors) {
            double radius=m.value("chatRadius");
            if (distance>radius*radius || !HeartModules.triggered(m,core) || !allowed(m,player)) continue;
            String call=switch((int)m.value("chatCall")) {
                case 0 -> null;
                case 1 -> core.creatureName().strip();
                default -> m.text("chatLabel").strip();
            };
            var rules=m.chatRules();
            for (var row:rules.rows()) {
                if (!ChatMatch.test(text,call,m.value("chatAll")==1,row)) continue;
                var key=new Rule(m.id(),row.id());
                if (now<cooldowns.getOrDefault(key,0L)) break;
                cooldowns.put(key,now+row.cooldown());
                List<VirtualModule> bindings=owners.stream().filter(o->bound(o,m,row)
                        && HeartModules.triggered(o,core)).toList();
                matches.add(new Match(this,m,row,revision,rules.revision(),bindings));
                break;
            }
        }
    }

    private static boolean bound(VirtualModule o,VirtualModule sensor,ChatRules.Row row) {
        return o.value("ownerAction")==0 && o.value("ownerSource")==3
                && sensor.id().equals(o.chatRules().sensorId()) && row.id().equals(o.chatRules().ruleId());
    }

    private boolean current(Match hit,ServerPlayer player) {
        var m=hit.module;
        return core!=null && core.modules().revision()==hit.revision && m.chatRules().revision()==hit.rulesRevision
                && core.modules().find(m.id())==m && m.chatRules().find(hit.row.id())==hit.row
                && inRange(player,m.value("chatRadius")) && HeartModules.triggered(m,core) && allowed(m,player);
    }

    private void execute(Match hit,ServerPlayer player,long now,Map<ChatControl,Set<Integer>> toggles) {
        if (!current(hit,player)) return;
        var row=hit.row;
        int channel=row.channel();
        if (channel>0 && (row.output()!=1 || toggles.computeIfAbsent(this,k->new HashSet<>()).add(channel)))
            signals.accept(core,hit.module,channel,row.power(),row.output(),row.pulse());
        var event=new ChatSensorTriggeredEvent(player.level().dimension(),core.creatureId(),hit.module.id(),
                row.id(),player.getUUID(),now,channel,channel==0 || row.output()==3 ? 0 : row.power());
        try { NeoForge.EVENT_BUS.post(event); }
        catch(RuntimeException | LinkageError e) {
            LogUtils.getLogger().warn("Chat Sensor listener failed for module {}",hit.module.id(),e);
        }
        for (var m:hit.bindings) {
            if (!current(hit,player)) break;
            if (bound(m,hit.module,row) && attempt(m,player,now,hit)) break;
        }
    }

    private static boolean watchesDamage(HeartBlockEntity core, VirtualModule module) {
        return OWNER.equals(module.type()) && module.value("ownerAction")==0 && module.value("ownerSource")==2
                && (!module.ownershipUsed() || module.value("ownerOnce")==0)
                && HeartModules.status(module,core).equals("valid");
    }

    public static void damage(HeartBlockEntity core, @Nullable DamageSource source, @Nullable Entity attacker, double amount) {
        var control=core.modules().chatControl;
        if (!(amount>0) || !Double.isFinite(amount)) return;
        // A hit can arrive before the first tick after load or editing. Do not refresh signal state during combat.
        if (control.revision==core.modules().revision() ? !control.trackDamage
                : core.modules().all().stream().noneMatch(m->watchesDamage(core,m))) return;
        var direct=source==null ? attacker : source.getDirectEntity();
        if (direct instanceof Projectile projectile && projectile.getPersistentData().hasUUID("SableLifeAttackOwner")) return;
        var entity=source==null ? attacker : source.getEntity();
        if (entity==null) entity=attacker!=null ? attacker : direct;
        if (entity instanceof Projectile projectile) entity=projectile.getOwner();
        if (entity instanceof TamableAnimal pet) entity=pet.getOwner();
        if (!(entity instanceof ServerPlayer player) || !live(core,player)) return;
        if (control.damage.size()>=512) control.damage.removeFirst();
        control.damage.addLast(new Damage(player.getUUID(),amount,player.level().getGameTime()));
    }

    public static void interact(RightClickBlock event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)
                || p instanceof FakePlayer || p.isSpectator() || event.getHand()!=InteractionHand.MAIN_HAND
                || !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) return;
        var level=p.serverLevel();
        var body=BodyOwnership.get(level);
        var id=body.owner(event.getPos());
        if (id==null) return;
        var heart=body.loadedHeart(level,id);
        if (heart==null || event.getPos().equals(heart.getBlockPos())) return;
        var state=heart.modules().chatControl;
        if (state.watchClicks && state.interactions.size()<32) state.interactions.add(event);
    }

    private ServerPlayer candidate(VirtualModule m,int mode,long now) {
        var level=(ServerLevel)core.getLevel();
        if (mode==4) return level.getServer().getPlayerList().getPlayerByName(m.text("ownerPlayer"));
        var scores=new HashMap<UUID,Double>();
        if (mode==2) for (var point:damage)
            if (point.tick>now-m.value("ownerWindow")) scores.merge(point.player,point.amount,Double::sum);
        ServerPlayer best=null;
        double high=Double.NEGATIVE_INFINITY;
        for (var p:level.players()) {
            if (!inRange(p,m.value("ownerRange"))) continue;
            double score=mode==2 ? scores.getOrDefault(p.getUUID(),0d) : -distance(core,p);
            if (mode==2 && score<=0) continue;
            if (best==null || score>high || score==high && p.getUUID().compareTo(best.getUUID())<0) {
                best=p;
                high=score;
            }
        }
        return best;
    }

    public static boolean authorized(HeartBlockEntity heart,VirtualModule m,ServerPlayer player,boolean clear,
                                     boolean overwrite,int mode,String reason) {
        var self=heart.modules().chatControl;
        var a=self.active;
        return a!=null && self.core==heart && a.module==m && a.player==player && a.clear==clear
                && a.overwrite==overwrite && a.mode==mode && a.reason.equals(reason)
                && a.tick==heart.getLevel().getGameTime() && a.revision==heart.modules().revision()
                && (clear || self.inRange(player,m.value("ownerRange")))
                && (!m.ownershipUsed() || m.value("ownerOnce")==0)
                && (a.match==null || self.current(a.match,player) && bound(m,a.match.module,a.match.row))
                && HeartModules.triggered(m,heart);
    }

    private boolean attempt(VirtualModule m,ServerPlayer player,long now,Match hit) {
        if (core==null || active!=null || now<ready.getOrDefault(m.id(),0L)
                || m.ownershipUsed() && m.value("ownerOnce")==1 || !HeartModules.triggered(m,core)) return false;
        boolean clear=m.value("ownerAction")==1;
        String reason=clear ? "clear" : REASONS[(int)m.value("ownerSource")];
        var heart=core;
        var a=new Attempt(m,player,clear,m.value("ownerReplace")==1,(int)m.value("ownerFaction"),reason,revision,now,hit);
        active=a;
        boolean success;
        try {
            success=OwnershipService.tryModule(heart,m,player,clear,a.overwrite,a.mode,reason).success();
        } finally {active=null;}
        ready.put(m.id(),now+Math.max(1,(int)m.value("ownerCooldown")));
        if (core==heart) signals.accept(heart,m,(int)m.value(success?"ownerSuccess":"ownerFailure"),
                15,0,(int)m.value("ownerPulse"));
        return success;
    }

    void tick(HeartBlockEntity heart,List<VirtualModule> modules,int current) {
        if (revision!=current) refresh(heart,modules,current);
        if (core==null) return;
        long now=heart.getLevel().getGameTime();
        watchClicks=trackDamage=false;
        for (var m:owners) {
            boolean clear=m.value("ownerAction")==1;
            int mode=(int)m.value("ownerSource");
            if (watchesDamage(heart,m)) trackDamage=true;
            boolean on=HeartModules.triggered(m,heart) && (!m.ownershipUsed() || m.value("ownerOnce")==0);
            if (!on) {powered.remove(m.id());continue;}

            if (!clear && mode==1) {
                watchClicks=true;
                for (var event:List.copyOf(interactions)) {
                    if (event.isCanceled() || event.getUseBlock()==TriState.FALSE
                            || !(event.getEntity() instanceof ServerPlayer p) || !inRange(p,m.value("ownerRange"))
                            || !BodyInteraction.allowed(p,event.getPos())
                            || !heart.creatureId().equals(BodyOwnership.get(p.serverLevel()).owner(event.getPos()))) continue;
                    if (attempt(m,p,now,null)) break;
                }
            } else if ((clear || mode!=3) && (!clear || m.value("trigger")!=0) && powered.add(m.id())) {
                attempt(m,clear ? null : candidate(m,mode,now),now,null);
            }
        }
        interactions.clear();
        if (!trackDamage) damage.clear();
        while (!damage.isEmpty() && damage.getFirst().tick<=now-1200) damage.removeFirst();
        signals.tick(heart);
    }
}
