package dev.sablelife.module;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Stable bit order. The first four choices retain their original individual settings. */
public final class DodgeDirections {
    private DodgeDirections() {}
    public static final List<String> LEGACY = List.of("dodgeLeft","dodgeRight","dodgeForward","dodgeBack");
    public static final int VERTICAL = 3 << 8, TARGET = 15 << 10, ALL = (1 << 14)-1;

    public static int mask(VirtualModule m) {
        int bits = (int)m.value("dodgeExtra") << 4;
        for (int i=0; i<LEGACY.size(); i++) if (m.value(LEGACY.get(i))==1) bits |= 1 << i;
        return bits;
    }
    public static int active(VirtualModule m) {
        return mask(m) & (m.value("dodgeGround")==1 ? ~VERTICAL : ALL);
    }
    public static boolean hasTarget(VirtualModule m) { return ((int)m.value("dodgeExtra") & (TARGET >> 4)) != 0; }
    public static boolean hasSelf(VirtualModule m) { return (active(m) & ~TARGET) != 0; }

    static Vec3 vector(int index, Vec3 front) {
        var left = new Vec3(front.z,0,-front.x);
        return switch(index) {
            case 0,12 -> left;
            case 1,13 -> left.reverse();
            case 2,10 -> front;
            case 3,11 -> front.reverse();
            case 4 -> front.add(left).normalize();
            case 5 -> front.subtract(left).normalize();
            case 6 -> left.subtract(front).normalize();
            case 7 -> front.add(left).normalize().reverse();
            case 8 -> new Vec3(0,1,0);
            case 9 -> new Vec3(0,-1,0);
            default -> throw new IllegalArgumentException("Invalid dodge direction");
        };
    }
}
