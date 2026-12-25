package dev.sablelife.compat.weapons;

import java.util.function.Function;
import org.objectweb.asm.tree.ClassNode;
import static dev.sablelife.compat.weapons.WeaponMixinContract.*;

final class ArsContracts {
    private static final String EFFECT = "com/hollingsworth/arsnouveau/common/spell/effect/";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String QUERY = "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;";
    private static final String ENTITY = "Lnet/minecraft/world/entity/Entity;";

    static boolean matches(String hook, ClassNode node, Function<String,byte[]> provider) {
        return switch(hook) {
            case "ArsRocketMixin" -> fireworks(read(EFFECT+"EffectFirework",provider))
                    && call(node,"dealExplosionDamage()V",LEVEL,"getEntitiesOfClass",QUERY);
            case "ArsFireworkMixin" -> fireworks(node);
            case "ArsLightningMixin" -> call(node,"tick()V",LEVEL,"getEntities","("+ENTITY
                    +"Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;");
            case "ArsIceShardMixin" -> call(node,
                    "callOnBrokenAfterFall(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/core/BlockPos;)V",
                    "net/minecraft/server/level/ServerLevel","getEntitiesOfClass",QUERY);
            case "ArsFangsMixin" -> call(node,"tick()V",LEVEL,"getEntitiesOfClass",QUERY);
            case "ArsFangAimMixin" -> call(node,ARS_RESOLVE,"net/minecraft/world/phys/HitResult",
                    "getLocation","()Lnet/minecraft/world/phys/Vec3;");
            case "ArsBoltAimMixin" -> call(node,ARS_RESOLVE,node.name,"safelyGetHitPos",
                    "(Lnet/minecraft/world/phys/HitResult;)Lnet/minecraft/world/phys/Vec3;");
            default -> false;
        };
    }

    private static boolean fireworks(ClassNode node) {
        if (node == null) return false;
        for (String name : new String[]{"spawnFireworkOnBlock","spawnFireworkOnEntity"})
            if (node.methods.stream().noneMatch(m -> WeaponMixinContract.method(m,name,m.desc,false)
                    && hasCall(m,LEVEL,"addFreshEntity","("+ENTITY+")Z"))) return false;
        return true;
    }

    private static boolean call(ClassNode node,String method,String owner,String name,String desc) {
        return node.methods.stream().anyMatch(m -> (m.name+m.desc).equals(method)
                && WeaponMixinContract.method(m,m.name,m.desc,false) && hasCall(m,owner,name,desc));
    }
    private ArsContracts() {}
}
