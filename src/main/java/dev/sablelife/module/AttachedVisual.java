package dev.sablelife.module;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** A visual leased to nearby viewers while its marked block is active. */
interface AttachedVisual extends CustomPacketPayload {
    ModuleAnchor anchor();
    float range();
    boolean valid();
    Vec3 localPoint(SubLevel body);
    AttachedVisual close();
}
