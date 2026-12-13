package dev.sablelife.module;

import dev.sablelife.attack.AttackVolume;
import dev.sablelife.attack.ContactBox;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** One marked point; offset and full dimensions are local to the moving part. */
public final class ContactSensorGeometry {
    public record Frame(Vec3 center, Vec3 half, Quaterniond rotation) {
        public AttackVolume volume() { return AttackVolume.box(center, half, rotation); }
    }

    public static Frame frame(HeartBlockEntity heart, VirtualModule module) {
        var mark = module.anchors().getFirst();
        var forward = Vec3.atLowerCornerOf(mark.face().getNormal());
        var angles = MeleeGeometry.angles(forward, module.value("contactHorizontal"), module.value("contactVertical"));
        var body = new Quaterniond(mark.body(heart).logicalPose().orientation());
        var center = mark.world(heart, false).add(ContactBox.rotate(body, forward).scale(.5 + module.value("startDistance")));
        return new Frame(center, new Vec3(module.value("contactSizeX"), module.value("contactSizeY"),
                module.value("contactSizeZ")).scale(.5), body.mul(angles));
    }

    public static void preview(ServerPlayer player, HeartBlockEntity heart, VirtualModule module) {
        if (!java.util.List.of("valid", "disabled").contains(HeartModules.status(module, heart))) return;
        var f = frame(heart, module);
        if (module.value("contactMethod") == 1) {
            var dir = ContactRay.direction(module, f);
            double length = module.value("rayRange");
            MarkOutline.send(player, MarkOutline.Kind.DETAIL, 0xAD75DF, PhysicsModuleSupport.arrow(f.center,dir,length));
            dot(player,f.center,0xAD75DF);
            dot(player,f.center.add(dir.scale(length)),0xAD75DF);
            var hit = ContactRay.preview(player.serverLevel(),heart,module);
            if (hit.detected()) dot(player,f.center.add(dir.scale(hit.distance())),0xFFCA45);
            return;
        }
        MarkOutline.send(player, MarkOutline.Kind.DETAIL, 0xAD75DF, MarkOutline.box(f.half.scale(-1), f.half,
                point -> f.center.add(ContactBox.rotate(f.rotation, point))));
    }

    static void dot(ServerPlayer player, Vec3 center, int color) {
        var half = new Vec3(.12,.12,.12);
        MarkOutline.send(player,MarkOutline.Kind.DETAIL,color,MarkOutline.box(half.scale(-1),half,center::add));
    }

    private ContactSensorGeometry() {}
}
