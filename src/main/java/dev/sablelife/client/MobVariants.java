package dev.sablelife.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.item.DyeColor;
import java.util.Locale;

/** Applied once to a new detached render model. No entity NBT deserialization. */
final class MobVariants {
    private static VillagerData villager(VillagerData data,ResourceLocation region,ResourceLocation job) {
        if (region!=null) data=BuiltInRegistries.VILLAGER_TYPE.getOptional(region).map(data::setType).orElse(data);
        if (job!=null) data=BuiltInRegistries.VILLAGER_PROFESSION.getOptional(job).map(data::setProfession).orElse(data);
        return data;
    }

    static void apply(Mob mob,String name,String profession) {
        if (name.isEmpty() && profession.isEmpty()) return;
        try {
            var id=name.isEmpty()?null:ResourceLocation.withDefaultNamespace(name);
            var job=profession.isEmpty()?null:ResourceLocation.withDefaultNamespace(profession);
            if (mob instanceof Villager v) v.setVillagerData(villager(v.getVillagerData(),id,job));
            else if (mob instanceof ZombieVillager v) v.setVillagerData(villager(v.getVillagerData(),id,job));
            else if (id!=null) {
                String key=name.toUpperCase(Locale.ROOT);
                if (mob instanceof Cat cat) BuiltInRegistries.CAT_VARIANT.getHolder(id).ifPresent(cat::setVariant);
                else if (mob instanceof Wolf wolf) mob.registryAccess().registryOrThrow(Registries.WOLF_VARIANT)
                        .getHolder(id).ifPresent(wolf::setVariant);
                else if (mob instanceof Parrot p) p.setVariant(Parrot.Variant.valueOf(key));
                else if (mob instanceof Horse horse) horse.setVariant(net.minecraft.world.entity.animal.horse.Variant.valueOf(key));
                else if (mob instanceof Axolotl a) a.setVariant(Axolotl.Variant.valueOf(key));
                else if (mob instanceof Fox fox) fox.setVariant(Fox.Type.valueOf(key));
                else if (mob instanceof MushroomCow cow) cow.setVariant(MushroomCow.MushroomType.valueOf(key));
                else if (mob instanceof Sheep sheep) sheep.setColor(DyeColor.valueOf(key));
            }
        } catch (RuntimeException | LinkageError e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not apply variant for {}",mob.getType(),e);
        }
    }

    private MobVariants() {}
}
