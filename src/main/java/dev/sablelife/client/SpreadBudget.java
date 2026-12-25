package dev.sablelife.client;

import net.minecraft.client.multiplayer.ClientLevel;

/** Bound additional collision queries even when many nozzles overlap. */
public final class SpreadBudget {
    private static long tick;
    private static int used;
    private static int previous, requested, lastRequest;
    private static java.lang.ref.WeakReference<ClientLevel> world=new java.lang.ref.WeakReference<>(null);

    private static long time(ClientLevel level) {
        if(world.get()!=level) {
            world=new java.lang.ref.WeakReference<>(level);
            tick=sampleTick=Long.MIN_VALUE;
            used=previous=requested=lastRequest=0;
        }
        return level.getGameTime();
    }
    private static long sampleTick=Long.MIN_VALUE;

    /** Thin births evenly under sustained load before existing trails hit the hard limit. */
    static int samples(ClientLevel level,int count,int types) {
        long now=time(level);
        if(now!=sampleTick) {
            previous=tick==now || tick==now-1 ? used : 0;
            lastRequest=sampleTick>=now-20 && sampleTick<now ? requested : 0;
            requested=0;
            sampleTick=now;
        }
        requested+=count*types;
        // Leave room for Flame and spread the remaining collision budget over
        // several bursts. Use the previous group size so later engines get equal shares.
        double quota=Math.clamp((1792-previous)/8.,8,256);
        double factor=Math.min(1,quota/Math.max(requested,lastRequest));
        return Math.max(1,(int)(count*factor));
    }

    public static boolean allow(ClientLevel level) {
        if (tick != time(level)) {
            tick = level.getGameTime();
            used = 0;
        }
        return used++ < 2048;
    }

    private SpreadBudget() {}
}
