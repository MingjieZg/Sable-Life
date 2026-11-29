package dev.sablelife.compat.photomancy;

import dev.sablelife.compat.OptionalMod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/** Keep optional API classes outside the normal mod-loading path. */
public final class PhotomancyCompat {
    public static void setup(FMLCommonSetupEvent event) {
        if (!PhotomancyCompatibility.available()) return;
        event.enqueueWork(HeartBlueprintMapper::register);
        if (!OptionalMod.version("letitwalk_remote").isEmpty())
            event.enqueueWork(WalkerRemoteBlueprintCompat::register);
    }
    private PhotomancyCompat() {}
}
