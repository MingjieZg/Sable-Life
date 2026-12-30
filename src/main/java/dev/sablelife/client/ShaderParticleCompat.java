package dev.sablelife.client;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Modifier;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Optional Iris public API bridge; no Iris dependency on ordinary clients or dedicated servers. */
final class ShaderParticleCompat {
    private static final boolean IRIS_INSTALLED = ModList.get().isLoaded("iris");
    private static volatile Query query, shadowQuery;
    private static volatile boolean initialized;
    private ShaderParticleCompat() {}

    private static MethodHandle findApi(String method) {
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var getInstance = api.getMethod("getInstance");
            var packState = api.getMethod(method);
            if (!Modifier.isStatic(getInstance.getModifiers()) || !api.isAssignableFrom(getInstance.getReturnType())
                    || Modifier.isStatic(packState.getModifiers()) || packState.getReturnType() != boolean.class)
                throw new NoSuchMethodException("Incompatible Iris shader-state API");
            var instance = getInstance.invoke(null);
            if (instance == null) throw new IllegalStateException("Iris shader-state API returned no instance");
            return MethodHandles.publicLookup().unreflect(packState).bindTo(instance);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            LogUtils.getLogger().warn("Sable Life could not access Iris {}", method, unavailable);
            return null;
        }
    }

    static boolean active() {
        return Boolean.TRUE.equals(shaderPackInUse());
    }

    static boolean packStateAvailable() {
        return shaderPackInUse() != null;
    }

    static synchronized boolean reload() {
        query = IRIS_INSTALLED ? new Query(findApi("isShaderPackInUse")) : null;
        shadowQuery = IRIS_INSTALLED ? new Query(findApi("isRenderingShadowPass")) : null;
        initialized = true;
        return query != null && query.handle != null;
    }

    static boolean shadowPass() {
        if (!IRIS_INSTALLED) return false;
        if (!initialized) reload();
        return Boolean.TRUE.equals(shadowQuery.read());
    }

    static boolean irisInstalled() {
        return IRIS_INSTALLED;
    }

    private static Boolean shaderPackInUse() {
        if (!IRIS_INSTALLED) return null;
        if (!initialized) reload();
        return query.read();
    }

    /** Bound to one resource load. Avoid retrying a broken API for every particle. */
    static final class Query {
        private static final long RETRY_DELAY = TimeUnit.SECONDS.toNanos(5);
        private final MethodHandle handle;
        private final LongSupplier clock;
        private volatile boolean failed;
        private long retryAt;

        Query(MethodHandle handle) { this(handle, System::nanoTime); }

        Query(MethodHandle handle, LongSupplier clock) {
            this.handle = handle;
            this.clock = clock;
        }

        Boolean read() {
            if (handle == null || failed && clock.getAsLong() - retryAt < 0) return null;
            try {
                boolean enabled = (boolean) handle.invokeExact();
                failed = false;
                return enabled;
            } catch (Throwable failure) {
                if (failure instanceof VirtualMachineError fatal) throw fatal;
                if (failure instanceof ThreadDeath fatal) throw fatal;
                if (!failed) LogUtils.getLogger().warn(
                        "Sable Life could not query Iris shader state. Retrying in 5 seconds", failure);
                retryAt = clock.getAsLong() + RETRY_DELAY;
                failed = true;
                return null;
            }
        }
    }
}
