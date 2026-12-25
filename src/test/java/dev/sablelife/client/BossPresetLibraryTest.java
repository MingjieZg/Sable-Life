package dev.sablelife.client;

import dev.sablelife.boss.BossDesign;
import java.io.IOException;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static dev.sablelife.boss.BossDesign.Option.*;

class BossPresetLibraryTest {
    @Test void personalLibrary(@TempDir Path dir) throws IOException {
        var a=new BossPresetLibrary(dir);
        var b=new BossPresetLibrary(dir);
        a.load();
        b.load();
        var d=BossDesign.vanilla(3);
        var phase=d.skin(25,d.normal().with(style,2));
        a.add("血条",phase);
        assertThrows(IOException.class,()->b.add("Outdated",d));
        a.add("Копия",a.get("血条"));
        a.rename("血条","Boss");
        assertThrows(IllegalArgumentException.class,()->a.add("Boss",d));
        b.load();
        var applied=BossDesign.decode(b.get("Boss").encode());
        b.remove("Boss");
        a.load();
        assertEquals(phase,a.get("Копия"));
        a.remove("Копия");
        assertEquals(phase,applied);
        Path file=dir.resolve("config/sablelife/boss-presets.json");
        Files.writeString(file,"{");
        assertThrows(IOException.class,a::load);
        assertThrows(IOException.class,()->a.add("new",d));
        assertEquals("{",Files.readString(file));
    }
    @Test void smoothHitAndRecovery() {
        var skin=BossDesign.vanilla(2).normal().with(smooth,1).with(trail,1).with(trailTicks,20);
        var motion=new BossMotion();
        motion.update(skin,1,5);
        motion.update(skin,.2F,105);
        assertTrue(motion.fill>.2F && motion.after>motion.fill);
        motion.update(skin,.2F,1105);
        assertEquals(.2F,motion.after,.001F);
        motion.update(skin,1,1180);
        assertTrue(motion.fill>.2F && motion.fill<1);
        assertEquals(motion.fill,motion.after,"Healing must not paint a damage trail");
        motion.update(skin,.4F,4300);
        assertEquals(.4F,motion.fill);
        assertEquals(.4F,motion.after);
    }
}
