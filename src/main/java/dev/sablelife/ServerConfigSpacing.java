package dev.sablelife;

import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableCommentedConfig;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.regex.Pattern;
import dev.sablelife.module.ModuleCatalog;
import dev.sablelife.module.VirtualModule;

/** Keep each generated server setting and its comments visually separated. */
@EventBusSubscriber(modid=SableLife.MOD_ID,bus=EventBusSubscriber.Bus.MOD)
public final class ServerConfigSpacing {
    private static final Pattern HEADING = Pattern.compile(" --- (General|Performance|Permissions|Wild Encounters|Arena|Signal|Attack|Function|Add-ons) ---");
    private static final String LIMIT_NOTE = " Cores with more modules may take longer to load, including from blueprints.";

    // NightConfig attaches headings and inline notes to the following/current setting.
    // Validate the original spec comments on a separate copy to avoid a file-watcher write loop.
    static CommentedConfig withoutLayoutNotes(UnmodifiableCommentedConfig config) {
        CommentedConfig copy = CommentedConfig.inMemory();
        normalizeComments(config, copy);
        return copy;
    }

    static void normalizeComments(UnmodifiableCommentedConfig config, CommentedConfig target) {
        for (String name : config.entrySet().stream().map(e -> e.getKey()).toList()) {
            var key = List.of(name);
            Object value = config.getRaw(key);
            if (value instanceof UnmodifiableCommentedConfig child) {
                CommentedConfig nested = config == target ? target.get(key) : CommentedConfig.inMemory();
                normalizeComments(child, nested);
                if (config != target) target.set(key, nested);
            } else if (config != target) target.set(key, value);
            String comment = config.getComment(key);
            if (comment == null) continue;
            int end = comment.indexOf('\n');
            if (HEADING.matcher(end < 0 ? comment : comment.substring(0, end)).matches())
                comment = end < 0 ? "" : comment.substring(end + 1);
            if (name.equals("maximumModulesPerCreature") && comment.endsWith("\n" + LIMIT_NOTE))
                comment = comment.substring(0, comment.length() - LIMIT_NOTE.length() - 1);
            if (comment.isEmpty()) target.removeComment(key);
            else target.setComment(key, comment);
        }
    }

    private static final Pattern TABLE = Pattern.compile("\\[([\\w.-]+)]\\s*(?:#.*)?");
    private static final Pattern SETTING = Pattern.compile("([\\w-]+)\\s*=.*");
    private static final List<String> TABLES = List.of("", "modules", "modules.heartCore",
            "modules.survivalHeartCore", "modules.survivalHeartCore.messageDisplay",
            "modules.redstoneCore", "modules.redstoneCore.messageDisplay",
            "survivalTokens", "survivalTokens.moduleMultipliers");
    private static final Map<String, String> SECTIONS = new LinkedHashMap<>();
    static {
        section("General", "maximumWirelessChannels maximumRedstoneOutputFaces maximumModulesPerCreature maximumFactionsPerPlayer");
        section("Performance", "particlePointsPerPlayerTick deathCleanupBlocksPerTick maximumProjectilesPerWorld "
                + "maximumProjectilesPerCreature maximumEntityHitboxesPerCreature maximumBlueprintProjectionBlocks collisionChecksPerTick");
        section("Permissions", "allowEditHeartCoreUnderSurvivalMode allowSurvivalHeartCoreTerrainBreaking "
                + "survivalHeartCoreExplosionProtection allowCoreRemoteWithUnsupportedClaims");
        section("Wild Encounters", "enableWildEncounters maximumWildEncounters maximumNearbyWildEncounters "
                + "wildWorkbenchProtectionRadius maximumWildBlueprintBlocks maximumWildBlueprintParts maximumWildBlueprintBytes "
                + "maximumWildBlueprintHorizontalSize wildPlacementScanVoxels maximumWildClearedBlocks");
        section("Arena", "arenaCaptureScanVoxels arenaCaptureBlocks arenaCaptureBlockEntities arenaTemplateBytes arenaWorldTemplateBytes");
    }

    private static void section(String name, String keys) {
        for (String key : keys.split(" ")) SECTIONS.put(key, name);
    }

    private static final Pattern MODULE_LIMIT_LINE = Pattern.compile(
            "(?m)^([\\t ]*maximumModulesPerCreature[\\t ]*=[\\t ]*[+-]?[0-9][0-9_]*)([\\t ]*)$");

    @SubscribeEvent public static void loaded(ModConfigEvent.Loading event){formatFile(event.getConfig());}
    @SubscribeEvent public static void reloaded(ModConfigEvent.Reloading event){formatFile(event.getConfig());}

    public static String format(String original){
        if (original.contains("\"\"\"") || original.contains("'''")) return original;
        String formatted = organize(original);
        if (formatted == null) return original;
        formatted = MODULE_LIMIT_LINE.matcher(formatted).replaceFirst(
                "$1 #" + LIMIT_NOTE + "$2");
        if(formatted.equals(original))return original;
        var parser=new TomlParser();
        // A multiline literal may contain assignments. Never change its value.
        return parser.parse(original).valueMap().equals(parser.parse(formatted).valueMap())?formatted:original;
    }

    private record Entry(String key, String text, String indent) {}
    private record Table(String name, String header, List<Entry> entries) {}

    // Move whole entries, including their comments. Leave unfamiliar TOML syntax untouched.
    private static String organize(String source) {
        String nl = source.contains("\r\n") ? "\r\n" : "\n";
        List<Table> tables = new ArrayList<>();
        Table table = new Table("", "", new ArrayList<>());
        tables.add(table);
        StringBuilder pending = new StringBuilder();
        String[] lines = source.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i], stripped = line.strip();
            if (stripped.isEmpty()) continue;
            if (stripped.startsWith("#")) {
                if (!HEADING.matcher(stripped.substring(1)).matches())
                    pending.append(line).append(nl);
                continue;
            }
            var header = TABLE.matcher(stripped);
            var setting = SETTING.matcher(stripped);
            if (header.matches()) {
                table = new Table(header.group(1), pending + line, new ArrayList<>());
                tables.add(table);
            } else if (setting.matches()) {
                pending.append(line);
                if (stripped.substring(stripped.indexOf('=') + 1).strip().matches("\\[\\s*(?:#.*)?")) {
                    do {
                        if (++i == lines.length) return null;
                        pending.append(nl).append(lines[i]);
                    } while (!lines[i].strip().matches("]\\s*(?:#.*)?"));
                }
                table.entries.add(new Entry(setting.group(1), pending.toString(), line.substring(0, line.indexOf(stripped))));
            } else return null;
            pending.setLength(0);
        }
        List<String> modules = VirtualModule.AVAILABLE_TYPES.stream()
                .sorted(Comparator.comparing(ModuleCatalog::group).thenComparingInt(ModuleCatalog::catalogOrder)).toList();
        List<String> globals = List.copyOf(SECTIONS.keySet());
        tables.sort(Comparator.comparingInt(t -> rank(TABLES, t.name)));
        StringBuilder out = new StringBuilder();
        for (Table t : tables) {
            boolean core = t.name.matches("modules\\.(heartCore|lifeCore|redstoneCore|survivalHeartCore|survivalLifeCore)");
            boolean catalog = core || t.name.equals("survivalTokens.moduleMultipliers");
            if (!t.header.isEmpty()) {
                if (!out.isEmpty()) out.append(nl);
                out.append(t.header).append(nl);
            }
            if (catalog || t.name.isEmpty())
                t.entries.sort(Comparator.comparingInt(e -> rank(catalog ? modules : globals, e.key)));
            String previous = null;
            for (Entry e : t.entries) {
                String group = "";
                if (t.name.isEmpty() && t.entries.size() > 1) group = SECTIONS.getOrDefault(e.key, "");
                if (catalog && modules.contains(e.key)) group = switch (ModuleCatalog.group(e.key)) {
                    case SIGNAL -> "Signal";
                    case WEAPON -> "Attack";
                    case FUNCTION -> "Function";
                };
                if (core && e.key.equals("disabledAddonModules")) group = "Add-ons";
                if (previous != null && (!core || !group.equals(previous))) out.append(nl);
                if (!group.isEmpty() && !group.equals(previous))
                    out.append(e.indent).append("# --- ").append(group).append(" ---").append(nl);
                out.append(e.text).append(nl);
                previous = group;
            }
        }
        return out.append(pending).toString();
    }

    private static int rank(List<String> keys, String key) {
        int index = keys.indexOf(key);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    private static synchronized void formatFile(ModConfig config){
        if(config.getSpec()!=SableLifeServerConfig.LOADER_SPEC)return;
        java.nio.file.Path path;
        try {
            path=config.getFullPath();
        } catch (IllegalStateException nonFileConfig) {
            // Remote SERVER configs are synchronized in memory and have no local file.
            // FML throws here rather than returning null; formatting must not break login.
            return;
        }
        if(!Files.isRegularFile(path))return;
        java.nio.file.Path temporary=null;
        try{
            String original=Files.readString(path);
            String formatted=format(original);
            if(formatted.equals(original))return;
            temporary=Files.createTempFile(path.getParent(),"sablelife-spacing-",".tmp");
            Files.writeString(temporary,formatted);
            if(!Files.readString(path).equals(original))return;
            Files.move(temporary,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException|RuntimeException failure){
            com.mojang.logging.LogUtils.getLogger().warn("Could not apply Sable Life server config spacing",failure);
        }finally{
            if(temporary!=null)try{Files.deleteIfExists(temporary);}catch(IOException ignored){}
        }
    }

    private ServerConfigSpacing(){}
}
