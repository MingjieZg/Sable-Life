package dev.sablelife.compat.weapons;

import dev.sablelife.compat.ModVersion;
import java.util.*;
import java.util.function.Function;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Check optional injection points without initializing weapon classes. */
public final class WeaponMixinContract {
    private static final String TACZ_BULLET = "com/tacz/guns/entity/EntityKineticBullet";
    private static final String TACZ_BLOCK_HIT = "com/tacz/guns/api/event/server/AmmoHitBlockEvent";
    private static final String NTGL_MELEE_PRE = "com/nukateam/ntgl/common/event/MeleeAttackEvent$Pre";
    private static final String NTGL_ARRAY_LIST = "java/util/ArrayList";
    private static final String SCGUNS = "top/ribs/scguns/";
    private static final String HIT_RESULT = "Lnet/minecraft/world/phys/HitResult;";
    private static final String BLOCK_HIT = "Lnet/minecraft/world/phys/BlockHitResult;";
    private static final String VEC3 = "Lnet/minecraft/world/phys/Vec3;";
    public static final String NTGL_MELEE_ATTACK = "tryMeleeAttack(Lcom/nukateam/ntgl/common/data/WeaponData;)V";
    public static final String NTGL_MELEE_TARGET_CHECK = "Ljava/util/ArrayList;isEmpty()Z";

    private static final String ARS = "com/hollingsworth/arsnouveau/";
    private static final String ARS_ARGS = "Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;"
            + "L" + ARS + "api/spell/SpellStats;L" + ARS + "api/spell/SpellContext;L" + ARS + "api/spell/SpellResolver;)V";
    public static final String ARS_RESOLVE = "onResolve(" + HIT_RESULT + ARS_ARGS;
    public static final String ARS_BLOCK = "onResolveBlock(" + BLOCK_HIT + ARS_ARGS;
    static final String ARS_ENTITY = "onResolveEntity(Lnet/minecraft/world/phys/EntityHitResult;" + ARS_ARGS;

    private static boolean arsHarm(ClassNode base, Function<String,byte[]> provider) {
        var harm = read(ARS + "common/spell/effect/EffectHarm", provider);
        // Only fill an empty block handler. A future native implementation must win.
        return harm != null && base.name.equals(harm.superName)
                && base.methods.stream().anyMatch(m -> (m.name + m.desc).equals(ARS_RESOLVE) && concrete(m,false))
                && base.methods.stream().anyMatch(m -> (m.name + m.desc).equals(ARS_BLOCK) && concrete(m,false)
                        && Arrays.stream(m.instructions.toArray()).noneMatch(i -> i.getOpcode() >= 0 && i.getOpcode() != Opcodes.RETURN))
                && harm.methods.stream().noneMatch(m -> (m.name + m.desc).equals(ARS_BLOCK))
                && harm.methods.stream().anyMatch(m -> (m.name + m.desc).equals(ARS_ENTITY)
                        && concrete(m,false) && (m.access & Opcodes.ACC_PUBLIC) != 0);
    }

    public record Result(boolean compatible,String reason){}
    public static Result inspect(String mixin,String target,Function<String,byte[]> provider){
        try {
            var node=read(target.replace('.','/'),provider);
            if(node==null)return new Result(false,"Target class is absent");
            String hook = mixin.substring(mixin.lastIndexOf('.') + 1);
            boolean valid=switch(hook){
                case "ArsIceShardMixin","ArsLightningMixin","ArsFangsMixin","ArsRocketMixin","ArsFireworkMixin",
                     "ArsBoltAimMixin","ArsFangAimMixin" -> ArsContracts.matches(hook,node,provider);
                case "ArsHarmMixin" -> arsHarm(node,provider);
                case "TaczReceiverBoundsMixin" -> node.methods.stream().anyMatch(m -> method(m, "getFixedBoundingBox",
                        "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/AABB;", true));
                case "TaczBodyDamageMixin" -> node.methods.stream().anyMatch(m->method(m,"onHitBlock","(Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)V",false)
                        &&hasCall(m,"net/minecraft/world/entity/projectile/Projectile","onHitBlock","(Lnet/minecraft/world/phys/BlockHitResult;)V"));
                case "TaczBreachingDamageMixin" -> taczBreaching(node, provider);
                case "TaczBlockRayTraceMixin" -> node.methods.stream().anyMatch(m->method(m,"rayTraceBlocks","(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;",true));
                case "TaczBlastProfileMixin" -> field(node,"radius","F",provider,new HashSet<>())&&field(node,"power","F",provider,new HashSet<>());
                case "NtglProjectileMixin" -> ntglProjectile(node);
                case "ScorchedGunsProjectileMixin" -> scorchedGunsProjectile(node);
                case "CgsBlazeProjectileMixin" -> node.methods.stream().anyMatch(m->method(m,"onHitEntity",
                        "(Lcom/nukateam/ntgl/common/util/util/math/ExtendedEntityRayTraceResult;)V",false)
                        &&hasCall(m,"com/nukateam/ntgl/common/foundation/entity/ProjectileEntity","onHitEntity",m.desc)
                        &&hasBlazeBonus(m)
                        &&hasCall(m,"net/minecraft/world/entity/Entity","igniteForSeconds","(F)V"));
                case "NtglExplosionMixin" -> ntglExplosion(node,provider);
                case "NtglMeleeMixin" -> node.methods.stream().anyMatch(m->(m.name+m.desc).equals(NTGL_MELEE_ATTACK)
                        &&concrete(m,false)&&ntglMeleeTargets(m))
                        &&field(node,"attackDistance","D",provider,new HashSet<>())
                        &&field(node,"meleeDamage","F",provider,new HashSet<>())
                        &&field(node,"maxTargets","I",provider,new HashSet<>());
                case "CannonMountCleanupMixin" -> node.methods.stream().anyMatch(m->method(m,"disassemble","()V",false))&&field(node,"running","Z",provider,new HashSet<>());
                case "CannonReceiverMixin" -> node.methods.stream().anyMatch(m -> method(m, "getEntityDamage",
                        "(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/damagesource/DamageSource;", false));
                case "CannonBodyDamageMixin" -> node.methods.stream().anyMatch(m->{
                    if(!m.name.equals("calculateBlockPenetration")||!concrete(m,false))return false;
                    var args=Type.getArgumentTypes(m.desc);var result=Type.getReturnType(m.desc);
                    return args.length==3&&args[0].getSort()==Type.OBJECT
                            &&args[1].getDescriptor().equals("Lnet/minecraft/world/level/block/state/BlockState;")
                            &&args[2].getDescriptor().equals("Lnet/minecraft/world/phys/BlockHitResult;")
                            &&result.getSort()==Type.OBJECT;
                });
                default -> hook.startsWith("ScorchedGuns") && (
                        ScorchedGunsProjectileContracts.matches(hook, node, provider)
                        || ScorchedGunsBeamMeleeContracts.matches(hook, node, provider)
                        || ScorchedGunsExplosionContracts.matches(hook, node, provider)
                        || ScorchedGunsAdditionalContracts.matches(hook, node, provider)
                        || ScorchedGunsSpecialContracts.matches(hook, node));
            };
            return new Result(valid,valid?"Injection contract matched":"Required method, field or invocation changed");
        }catch(RuntimeException failure){return new Result(false,"Cannot inspect target: "+failure.getClass().getSimpleName());}
    }

    static boolean supportsScorchedGuns(String version) {
        int buildSeparator = version.indexOf('+');
        if (buildSeparator < 0) return ModVersion.atLeast(version, "1.5");
        return ModVersion.atLeast(version.substring(0, buildSeparator), "1.5")
                && ModVersion.atLeast(version.substring(buildSeparator + 1), "1.1.6.1");
    }

    private static boolean scorchedGunsProjectile(ClassNode node) {
        if (!"net/minecraft/world/entity/Entity".equals(node.superName)
                || node.methods.stream().noneMatch(m -> method(m, "getDamage", "()F", false))
                || node.methods.stream().noneMatch(m -> method(m, "getShooter", "()Lnet/minecraft/world/entity/LivingEntity;", false))) return false;

        String damageSource = "Lnet/minecraft/world/damagesource/DamageSource;";
        boolean receiver = node.methods.stream().anyMatch(m -> method(m, "onHitEntity",
                        "(Lnet/minecraft/world/entity/Entity;" + VEC3 + VEC3 + VEC3 + "Z)V", false)
                && hasCall(m, SCGUNS + "init/ModDamageTypes$Sources", "projectile",
                    "(Lnet/minecraft/core/RegistryAccess;L" + node.name + ";Lnet/minecraft/world/entity/LivingEntity;)" + damageSource)
                && uniqueCall(m, "net/minecraft/world/entity/Entity", "hurt", "(" + damageSource + "F)Z") != null);
        return receiver && node.methods.stream().anyMatch(m -> method(m, "onHit", "(" + HIT_RESULT + VEC3 + VEC3 + ")V", false)
                && scorchedGunsAcceptedBlockHit(node.name, m));
    }

    private static boolean scorchedGunsAcceptedBlockHit(String owner, MethodNode method) {
        String impulseDesc = "(" + VEC3 + VEC3 + ")V";
        String beginDesc = "(" + BLOCK_HIT + ")V";
        boolean hasBegin = hasCall(method, owner, "beginBlockHit", beginDesc);
        boolean hasImpulse = hasCall(method, owner, "pushPhysicsStructure", impulseDesc);
        if (hasBegin == hasImpulse) return false;
        var anchor = hasBegin ? uniqueCall(method, owner, "beginBlockHit", beginDesc)
                : uniqueCall(method, owner, "pushPhysicsStructure", impulseDesc);
        if (anchor == null) return false;

        var canceled = uniqueCall(method, SCGUNS + "event/GunProjectileHitEvent", "isCanceled", "()Z");
        if (!exitsBeforeHit(method, canceled, anchor)) return false;
        if (hasBegin && !exitsBeforeHit(method, uniqueCall(method, SCGUNS + "compat/ShieldGeneratorCompat",
                "isShieldHit", "(" + HIT_RESULT + ")Z"), anchor)) return false;

        // These ports clear native hurt resistance between independent bullets and pellets.
        for (var instruction : method.instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                    && field.owner.equals("net/minecraft/world/entity/Entity") && field.name.equals("invulnerableTime")
                    && field.desc.equals("I") && previousInstruction(field).getOpcode() == Opcodes.ICONST_0) return true;
        }
        return false;
    }

    static boolean exitsBeforeHit(MethodNode method, MethodInsnNode guard, MethodInsnNode anchor) {
        if (guard == null || !(nextInstruction(guard) instanceof JumpInsnNode branch)) return false;
        int from = method.instructions.indexOf(branch);
        int to = method.instructions.indexOf(branch.label);
        int hit = method.instructions.indexOf(anchor);
        if (from >= hit) return false;
        if (branch.getOpcode() == Opcodes.IFNE) {
            var exit = nextInstruction(branch.label);
            return to > hit && exit != null && exit.getOpcode() == Opcodes.RETURN;
        }
        if (branch.getOpcode() != Opcodes.IFEQ || to <= from || to >= hit) return false;
        for (var instruction = branch.getNext(); instruction != branch.label; instruction = instruction.getNext()) {
            if (instruction.getOpcode() == Opcodes.RETURN) return true;
            if (instruction instanceof JumpInsnNode) return false;
        }
        return false;
    }

    static MethodInsnNode uniqueCall(MethodNode method, String owner, String name, String descriptor) {
        MethodInsnNode found = null;
        for (var instruction : method.instructions) {
            if (!(instruction instanceof MethodInsnNode call) || !call.owner.equals(owner)
                    || !call.name.equals(name) || !call.desc.equals(descriptor)) continue;
            if (found != null) return null;
            found = call;
        }
        return found;
    }
    private static boolean hasBlazeBonus(MethodNode method) {
        for (var instruction : method.instructions) {
            if (!(instruction instanceof MethodInsnNode call) || !call.owner.equals("net/minecraft/world/entity/Entity")
                    || !call.name.equals("hurt") || !call.desc.equals("(Lnet/minecraft/world/damagesource/DamageSource;F)Z")) continue;
            var amount = previousInstruction(call);
            return amount instanceof LdcInsnNode constant && Float.valueOf(5).equals(constant.cst);
        }
        return false;
    }

    private static boolean taczBreaching(ClassNode handler, Function<String, byte[]> provider) {
        var event = read(TACZ_BLOCK_HIT, provider);
        var bullet = read(TACZ_BULLET, provider);
        return handler.methods.stream().anyMatch(m -> method(m, "onAmmoHitBlock", "(L" + TACZ_BLOCK_HIT + ";)V", true)
                    && hasCall(m, TACZ_BLOCK_HIT, "setCanceled", "(Z)V"))
                && event != null && event.interfaces.contains("net/neoforged/bus/api/ICancellableEvent")
                && event.methods.stream().anyMatch(m -> method(m, "getAmmo", "()L" + TACZ_BULLET + ";", false))
                && event.methods.stream().anyMatch(m -> method(m, "getHitResult", "()Lnet/minecraft/world/phys/BlockHitResult;", false))
                && bullet != null && bullet.methods.stream().anyMatch(m -> method(m, "getDamage", "(Lnet/minecraft/world/phys/Vec3;)F", false));
    }

    private static boolean ntglProjectile(ClassNode node){
        String hit="Lnet/minecraft/world/phys/";
        String entity="Lnet/minecraft/world/entity/Entity;";
        return node.methods.stream().anyMatch(m->method(m,"getDamage","()F",false))
                &&node.methods.stream().anyMatch(m->method(m,"getDamageSource","()Lnet/minecraft/world/damagesource/DamageSource;",false))
                &&node.methods.stream().anyMatch(m->method(m,"burnEntity","("+entity+")V",false))
                &&node.methods.stream().anyMatch(m->method(m,"onHit","("+hit+"HitResult;"+hit+"Vec3;"+hit+"Vec3;)V",false)
                    &&hasCall(m,node.name,"onHitBlock","("+hit+"BlockHitResult;Lnet/minecraft/world/level/block/state/BlockState;)V"))
                &&node.methods.stream().anyMatch(m->method(m,"damageEntity","(Lcom/nukateam/ntgl/common/util/util/math/ExtendedEntityRayTraceResult;)V",false)
                    &&hasCall(m,"net/minecraft/world/entity/Entity","hurt","(Lnet/minecraft/world/damagesource/DamageSource;F)Z"));
    }
    private static boolean ntglMeleeTargets(MethodNode method) {
        if (method.localVariables == null) return false;
        MethodInsnNode anchor = null;
        for (var instruction : method.instructions) {
            if (!isVirtualCall(instruction, NTGL_ARRAY_LIST, "isEmpty", "()Z")) continue;
            if (anchor != null) return false;
            anchor = (MethodInsnNode) instruction;
        }
        if (anchor == null) return false;

        // Cancellation and an empty target list skip the same attack loop.
        var receiver = previousInstruction(anchor);
        var cancelBranch = previousInstruction(receiver);
        var emptyBranch = nextInstruction(anchor);
        if (!(receiver instanceof VarInsnNode targets) || targets.getOpcode() != Opcodes.ALOAD
                || !(cancelBranch instanceof JumpInsnNode canceled) || canceled.getOpcode() != Opcodes.IFNE
                || !isVirtualCall(previousInstruction(canceled), NTGL_MELEE_PRE, "isCanceled", "()Z")
                || !(emptyBranch instanceof JumpInsnNode empty) || empty.getOpcode() != Opcodes.IFNE
                || nextInstruction(canceled.label) != nextInstruction(empty.label)) return false;
        var loopReceiver = nextInstruction(empty);
        if (!(loopReceiver instanceof VarInsnNode loopTargets) || loopTargets.getOpcode() != Opcodes.ALOAD
                || loopTargets.var != targets.var
                || !isVirtualCall(nextInstruction(loopTargets), NTGL_ARRAY_LIST, "iterator", "()Ljava/util/Iterator;")) return false;

        int index = method.instructions.indexOf(anchor);
        int wielders = 0;
        for (var local : method.localVariables) {
            if (index < method.instructions.indexOf(local.start) || index >= method.instructions.indexOf(local.end)) continue;
            if (local.desc.equals("Lnet/minecraft/world/entity/LivingEntity;")) wielders++;
        }
        return wielders == 1;
    }

    private static boolean isVirtualCall(AbstractInsnNode instruction, String owner, String name, String descriptor) {
        return instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor);
    }

    static AbstractInsnNode previousInstruction(AbstractInsnNode instruction) {
        if (instruction == null) return null;
        var previous = instruction.getPrevious();
        while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
        return previous;
    }

    static AbstractInsnNode nextInstruction(AbstractInsnNode instruction) {
        var next = instruction.getNext();
        while (next != null && next.getOpcode() < 0) next = next.getNext();
        return next;
    }

    private static boolean ntglExplosion(ClassNode node,Function<String,byte[]> provider){
        return "net/minecraft/world/level/Explosion".equals(node.superName)
                &&node.methods.stream().anyMatch(m->method(m,"explode","()V",false))
                &&node.methods.stream().anyMatch(m->method(m,"finalizeExplosion","(Z)V",false))
                &&field(node,"level","Lnet/minecraft/world/level/Level;",provider,new HashSet<>())
                &&field(node,"damageSource","Lnet/minecraft/world/damagesource/DamageSource;",provider,new HashSet<>())
                &&field(node,"radius","F",provider,new HashSet<>())
                &&field(node,"damage","F",provider,new HashSet<>())
                &&field(node,"damageDecreaseWithDistance","Z",provider,new HashSet<>());
    }
    static ClassNode read(String name,Function<String,byte[]> provider){
        byte[] bytes=provider.apply(name);if(bytes==null)return null;
        var node=new ClassNode();new ClassReader(bytes).accept(node,ClassReader.SKIP_FRAMES);return node;
    }
    private static boolean concrete(MethodNode m,boolean isStatic){
        return (m.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))==0&&((m.access&Opcodes.ACC_STATIC)!=0)==isStatic;
    }
    static boolean method(MethodNode m,String name,String descriptor,boolean isStatic){
        return m.name.equals(name)&&m.desc.equals(descriptor)&&concrete(m,isStatic);
    }
    static boolean hasCall(MethodNode method,String owner,String name,String descriptor){
        for(var instruction:method.instructions)if(instruction instanceof MethodInsnNode call&&call.owner.equals(owner)&&call.name.equals(name)&&call.desc.equals(descriptor))return true;
        return false;
    }
    private static boolean field(ClassNode node,String name,String descriptor,Function<String,byte[]> provider,Set<String> visited){
        if(node==null||!visited.add(node.name))return false;
        for(var f:node.fields)if(f.name.equals(name)&&f.desc.equals(descriptor)&&(f.access&Opcodes.ACC_STATIC)==0)return true;
        return node.superName!=null&&field(read(node.superName,provider),name,descriptor,provider,visited);
    }
    private WeaponMixinContract(){}
}
