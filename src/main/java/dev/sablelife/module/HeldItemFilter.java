package dev.sablelife.module;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** One condition, one set of IDs. Keep missing mod IDs on disk and never match them as air. */
public final class HeldItemFilter {
    public static final int LIMIT = 32, ID_LENGTH = 128, TEXT_LIMIT = LIMIT * (ID_LENGTH + 1) - 1;
    public static final String KEY = "watchItems";
    private final Set<ResourceLocation> ids;
    private final boolean available;

    private HeldItemFilter(Set<ResourceLocation> ids, boolean available) {
        this.ids = Collections.unmodifiableSet(ids);
        this.available = available;
    }

    static HeldItemFilter parse(String text, Set<ResourceLocation> previous, boolean loading) {
        if (text.isEmpty() || text.length() > TEXT_LIMIT) return null;
        var ids = new LinkedHashSet<ResourceLocation>();
        boolean available = false;
        for (String value : text.split(",", LIMIT + 1)) {
            if (ids.size() >= LIMIT || value.length() > ID_LENGTH) return null;
            var id = ResourceLocation.tryParse(value);
            if (id == null || !value.equals(id.toString()) || !ids.add(id) || id.equals(BuiltInRegistries.ITEM.getKey(Items.AIR))) return null;
            if (BuiltInRegistries.ITEM.containsKey(id)) available = true;
            else if (!loading && !previous.contains(id)) return null;
        }
        return new HeldItemFilter(ids, available);
    }

    Set<ResourceLocation> ids() { return ids; }
    String encode() { return String.join(",", ids.stream().map(ResourceLocation::toString).toList()); }

    private static boolean hand(ItemStack stack, HeldItemFilter filter) {
        return filter == null ? stack.isEmpty() : !stack.isEmpty() && filter.ids.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    static boolean matches(SignalRules.Row row, LivingEntity entity, int mode) {
        var filter = mode == StateConditions.HELD ? row.filter() : null;
        if (mode == StateConditions.HELD && (filter == null || !filter.available)) return false;
        boolean result = switch ((int) row.value("watchHand")) {
            case 0 -> hand(entity.getMainHandItem(), filter);
            case 1 -> hand(entity.getOffhandItem(), filter);
            case 2 -> hand(entity.getMainHandItem(), filter) || hand(entity.getOffhandItem(), filter);
            case 3 -> hand(entity.getMainHandItem(), filter) && hand(entity.getOffhandItem(), filter);
            default -> false;
        };
        return result != (row.value("watchInvert") == 1);
    }
}
