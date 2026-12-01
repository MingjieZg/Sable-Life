package dev.sablelife.compat.weapons;

import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.objectweb.asm.Opcodes.*;

class ScorchedGunsMixinContractTest {
    private static final String PACKAGE = "top/ribs/scguns/";
    private static final String TARGET = PACKAGE + "entity/projectile/ProjectileEntity";
    private static final String EVENT = PACKAGE + "event/GunProjectileHitEvent";
    private static final String SHIELD = PACKAGE + "compat/ShieldGeneratorCompat";
    private static final String SOURCES = PACKAGE + "init/ModDamageTypes$Sources";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String LIVING = "Lnet/minecraft/world/entity/LivingEntity;";
    private static final String HIT = "Lnet/minecraft/world/phys/HitResult;";
    private static final String BLOCK_HIT = "net/minecraft/world/phys/BlockHitResult";
    private static final String HIT_TYPE = "net/minecraft/world/phys/HitResult$Type";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";
    private static final String DAMAGE = "Lnet/minecraft/world/damagesource/DamageSource;";
    private static final String HURT = "(" + DAMAGE + "F)Z";

    private enum Port {
        ELMO("pushPhysicsStructure", "(" + VEC + VEC + ")V"),
        SADEAST("beginBlockHit", "(L" + BLOCK_HIT + ";)V");

        final String anchor;
        final String descriptor;

        Port(String anchor, String descriptor) {
            this.anchor = anchor;
            this.descriptor = descriptor;
        }
    }

    @Test
    void versionGateSeparatesTheTwoPortVersionSchemes() {
        for (String version : new String[]{"1.5", "1.5.1", "1.5.0+1.1.6.1", "1.5.0+1.1.7"}) {
            assertTrue(WeaponMixinContract.supportsScorchedGuns(version), version);
        }
        for (String version : new String[]{"", " ", "1.4.9", "1.5.0+", "1.5.0+1.1.5", "1.4.9+1.1.6.1"}) {
            assertFalse(WeaponMixinContract.supportsScorchedGuns(version), version);
        }
        assertFalse(WeaponMixinContract.inspect("ScorchedGunsProjectileMixin", TARGET, ignored -> null).compatible());
    }

    @Test
    void bothExactNativeControlFlowShapesAreAcceptedWithoutLoadingTheOptionalMod() {
        for (var port : Port.values()) {
            var result = inspect(fixture(port));
            assertTrue(result.compatible(), port + ": " + result.reason());
        }
    }

    @Test
    void failsClosedWhenCancellationNoLongerSkipsTheDamageHook() {
        for (var port : Port.values()) {
            rejected(port, node -> call(method(node, "onHit"), "isCanceled").name = "isPossiblyCanceled");
            rejected(port, node -> {
                var hit = method(node, "onHit");
                var guard = (JumpInsnNode) call(hit, "isCanceled").getNext();
                guard.setOpcode(port == Port.ELMO ? IFEQ : IFNE);
            });
            rejected(port, node -> {
                var hit = method(node, "onHit");
                var guard = (JumpInsnNode) call(hit, "isCanceled").getNext();
                var reachesDamage = new LabelNode();
                hit.instructions.insertBefore(call(hit, port.anchor), reachesDamage);
                guard.label = reachesDamage;
                guard.setOpcode(IFNE);
            });
        }
    }

    @Test
    void sadeastRequiresARealEarlyExitForShieldHits() {
        rejected(Port.SADEAST, node -> call(method(node, "onHit"), "isShieldHit").name = "changedShieldTest");
        rejected(Port.SADEAST, node -> {
            var hit = method(node, "onHit");
            var guard = (JumpInsnNode) call(hit, "isShieldHit").getNext();
            hit.instructions.set(guard.getNext(), new InsnNode(NOP));
        });
        rejected(Port.SADEAST, node -> {
            var hit = method(node, "onHit");
            var shield = call(hit, "isShieldHit");
            var guard = (JumpInsnNode) shield.getNext();
            hit.instructions.remove(shield);
            hit.instructions.remove(guard);
            var anchor = call(hit, Port.SADEAST.anchor);
            hit.instructions.insert(anchor, shield);
            hit.instructions.insert(shield, guard);
        });
    }

    @Test
    void onlyOneSupportedNativeAnchorMayExist() {
        for (var port : Port.values()) {
            rejected(port, node -> call(method(node, "onHit"), port.anchor).name = "changedHook");
            rejected(port, node -> {
                var hit = method(node, "onHit");
                insertAnchor(hit, port);
            });
            rejected(port, node -> {
                var hit = method(node, "onHit");
                var other = port == Port.ELMO ? Port.SADEAST : Port.ELMO;
                insertAnchor(hit, other);
            });
            rejected(port, node -> {
                var hit = method(node, "onHit");
                var other = port == Port.ELMO ? Port.SADEAST : Port.ELMO;
                insertAnchor(hit, other);
                insertAnchor(hit, other);
            });
        }
    }

    @Test
    void requiresTheNativeHurtResistanceResetAndReceiverDamageCall() {
        for (var port : Port.values()) {
            rejected(port, node -> {
                var hit = method(node, "onHit");
                for (var instruction : hit.instructions.toArray()) {
                    if (instruction instanceof FieldInsnNode field && field.name.equals("invulnerableTime")) {
                        hit.instructions.set(field.getPrevious(), new InsnNode(ICONST_1));
                    }
                }
            });
            rejected(port, node -> call(method(node, "onHitEntity"), "projectile").name = "differentSource");
            rejected(port, node -> call(method(node, "onHitEntity"), "projectile").desc =
                    "(Lnet/minecraft/core/RegistryAccess;L" + ENTITY + ";" + LIVING + ")" + DAMAGE);
            rejected(port, node -> call(method(node, "onHitEntity"), "hurt").name = "differentDamageCall");
            rejected(port, node -> call(method(node, "onHitEntity"), "hurt").desc = "(" + DAMAGE + "D)Z");
            rejected(port, node -> {
                var receiver = method(node, "onHitEntity");
                receiver.instructions.insert(call(receiver, "hurt"), new MethodInsnNode(INVOKEVIRTUAL, ENTITY, "hurt", HURT));
            });
        }
    }

    @Test
    void changedLightningDamageSignatureSkipsOnlyTheSpecialHook() {
        String lightningName = PACKAGE + "entity/projectile/LightningProjectileEntity";
        var lightning = new ClassNode();
        lightning.visit(V21, ACC_PUBLIC, lightningName, null, TARGET, null);
        lightning.visitField(ACC_PRIVATE, "currentDamage", "F", null, null).visitEnd();
        lightning.visitField(ACC_PRIVATE | ACC_FINAL, "hitEntities", "Ljava/util/Set;", null, null).visitEnd();
        MethodVisitor impact = lightning.visitMethod(ACC_PROTECTED, "onHitEntity",
                "(L" + ENTITY + ";" + VEC.repeat(3) + "Z)V", null, null);
        impact.visitMethodInsn(INVOKEINTERFACE, "java/util/Set", "add", "(Ljava/lang/Object;)Z", true);
        impact.visitFieldInsn(GETFIELD, lightningName, "currentDamage", "F");
        impact.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/world/entity/LivingEntity", "hurt", HURT, false);
        impact.visitInsn(RETURN);
        impact.visitMaxs(3, 6);
        impact.visitEnd();

        byte[] base = bytecode(fixture(Port.ELMO));
        var classes = new java.util.HashMap<>(Map.of(TARGET, base, lightningName, bytecode(lightning)));
        assertTrue(WeaponMixinContract.inspect("ScorchedGunsLightningMixin", lightningName, classes::get).compatible());
        call(method(lightning, "onHitEntity"), "hurt").desc = "(" + DAMAGE + "D)Z";
        classes.put(lightningName, bytecode(lightning));
        assertFalse(WeaponMixinContract.inspect("ScorchedGunsLightningMixin", lightningName, classes::get).compatible());
        assertTrue(WeaponMixinContract.inspect("ScorchedGunsProjectileMixin", TARGET, classes::get).compatible());
    }

    private static void rejected(Port port, Consumer<ClassNode> mutation) {
        var node = fixture(port);
        mutation.accept(node);
        assertFalse(inspect(node).compatible(), port.toString());
    }

    private static WeaponMixinContract.Result inspect(ClassNode node) {
        Map<String, byte[]> classes = Map.of(TARGET, bytecode(node));
        return WeaponMixinContract.inspect("ScorchedGunsProjectileMixin", TARGET, classes::get);
    }

    private static byte[] bytecode(ClassNode node) {
        var writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static MethodNode method(ClassNode node, String name) {
        return node.methods.stream().filter(method -> name.equals(method.name)).findFirst().orElseThrow();
    }

    private static MethodInsnNode call(MethodNode method, String name) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && name.equals(call.name)) return call;
        }
        throw new AssertionError("Fixture is missing " + name);
    }

    private static void insertAnchor(MethodNode hit, Port port) {
        hit.instructions.insertBefore(hit.instructions.getLast(),
                new MethodInsnNode(INVOKEVIRTUAL, TARGET, port.anchor, port.descriptor));
    }

    // Only class bytes are inspected. These fixtures model the injection sites, not the upstream implementation.
    private static ClassNode fixture(Port port) {
        var node = new ClassNode();
        node.visit(V21, ACC_PUBLIC, TARGET, null, ENTITY, null);
        simpleGetter(node, "getDamage", "()F", FCONST_1, FRETURN);
        simpleGetter(node, "getShooter", "()" + LIVING, ACONST_NULL, ARETURN);
        nativeHit(node, port);
        nativeDamage(node);
        return node;
    }

    private static void simpleGetter(ClassNode node, String name, String descriptor, int value, int result) {
        var getter = node.visitMethod(ACC_PUBLIC, name, descriptor, null, null);
        getter.visitInsn(value);
        getter.visitInsn(result);
        getter.visitMaxs(1, 1);
        getter.visitEnd();
    }

    private static void nativeHit(ClassNode node, Port port) {
        var method = node.visitMethod(ACC_PUBLIC, "onHit", "(" + HIT + VEC + VEC + ")V", null, null);
        var end = new Label();
        String bus = "net/neoforged/bus/api/IEventBus";
        String event = "Lnet/neoforged/bus/api/Event;";
        method.visitFieldInsn(GETSTATIC, "net/neoforged/neoforge/common/NeoForge", "EVENT_BUS", "L" + bus + ";");
        method.visitTypeInsn(NEW, EVENT);
        method.visitInsn(DUP);
        method.visitVarInsn(ALOAD, 1);
        method.visitVarInsn(ALOAD, 0);
        method.visitMethodInsn(INVOKESPECIAL, EVENT, "<init>", "(" + HIT + "L" + TARGET + ";)V", false);
        method.visitMethodInsn(INVOKEINTERFACE, bus, "post", "(" + event + ")" + event, true);
        method.visitTypeInsn(CHECKCAST, EVENT);
        method.visitMethodInsn(INVOKEVIRTUAL, EVENT, "isCanceled", "()Z", false);
        if (port == Port.ELMO) {
            method.visitJumpInsn(IFNE, end);
        } else {
            returnWhenTrue(method);
            method.visitVarInsn(ALOAD, 1);
            method.visitMethodInsn(INVOKESTATIC, SHIELD, "isShieldHit", "(" + HIT + ")Z", false);
            returnWhenTrue(method);
        }
        method.visitVarInsn(ALOAD, 1);
        method.visitTypeInsn(INSTANCEOF, BLOCK_HIT);
        method.visitJumpInsn(IFEQ, end);
        method.visitVarInsn(ALOAD, 1);
        method.visitTypeInsn(CHECKCAST, BLOCK_HIT);
        method.visitVarInsn(ASTORE, 4);
        method.visitVarInsn(ALOAD, 4);
        method.visitMethodInsn(INVOKEVIRTUAL, BLOCK_HIT, "getType", "()L" + HIT_TYPE + ";", false);
        method.visitFieldInsn(GETSTATIC, HIT_TYPE, "MISS", "L" + HIT_TYPE + ";");
        method.visitJumpInsn(IF_ACMPEQ, end);
        method.visitVarInsn(ALOAD, 0);
        if (port == Port.ELMO) {
            method.visitVarInsn(ALOAD, 2);
            method.visitVarInsn(ALOAD, 3);
        } else {
            method.visitVarInsn(ALOAD, 4);
        }
        method.visitMethodInsn(INVOKEVIRTUAL, TARGET, port.anchor, port.descriptor, false);
        method.visitVarInsn(ALOAD, 0);
        method.visitInsn(ICONST_0);
        method.visitFieldInsn(PUTFIELD, ENTITY, "invulnerableTime", "I");
        method.visitLabel(end);
        method.visitInsn(RETURN);
        method.visitMaxs(5, 5);
        method.visitEnd();
    }

    private static void returnWhenTrue(MethodVisitor method) {
        var next = new Label();
        method.visitJumpInsn(IFEQ, next);
        method.visitInsn(RETURN);
        method.visitLabel(next);
    }

    private static void nativeDamage(ClassNode node) {
        var method = node.visitMethod(ACC_PROTECTED, "onHitEntity", "(L" + ENTITY + ";" + VEC + VEC + VEC + "Z)V", null, null);
        method.visitVarInsn(ALOAD, 1);
        method.visitInsn(ACONST_NULL);
        method.visitVarInsn(ALOAD, 0);
        method.visitInsn(ACONST_NULL);
        method.visitMethodInsn(INVOKESTATIC, SOURCES, "projectile", "(Lnet/minecraft/core/RegistryAccess;L" + TARGET + ";" + LIVING + ")" + DAMAGE, false);
        method.visitInsn(FCONST_1);
        method.visitMethodInsn(INVOKEVIRTUAL, ENTITY, "hurt", HURT, false);
        method.visitInsn(POP);
        method.visitInsn(RETURN);
        method.visitMaxs(4, 6);
        method.visitEnd();
    }
}
