package dev.sablelife.testing;

import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("sablelife_altitude_perf_tests")
@PrefixGameTestTemplate(false)
public final class AltitudePerformanceGameTests {
    @GameTest(template="combat",batch="altitude_perf",timeoutTicks=500)
    public static void altitudeWithEightRaysPerCore(GameTestHelper h) {
        ContactSensorBlueprintPerformanceGameTests.runScenario(h,true);
    }
}
