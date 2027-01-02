package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.function.Function;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphMotionAbilityGameTests {
    private static final BlockPos START = new BlockPos(1, 4, 1);
    private static final Vec3 TARGET = new Vec3(3.5, 4, 1.5);

    private MorphMotionAbilityGameTests() {}

    @GameTest(template = "empty", batch = "morphDragonContact")
    public static void morphRamHitsOnlyTheExposedDragonHead(GameTestHelper helper) {
        var caster = MorphAbilityFixtures.morph(helper, EntityType.HOGLIN, START.above(8));
        var level = helper.getLevel();
        var dragon = EntityType.ENDER_DRAGON.create(level);
        dragon.setPos(caster.position().add(0, 8, 0));
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            helper.assertTrue(level.addFreshEntity(dragon), "Could not add the dragon");
            for (var part : dragon.getSubEntities()) part.setPos(dragon.position());
            dragon.head.setPos(caster.getEyePosition().add(2, -0.5, 0));
            MorphAbilityFixtures.aim(caster, dragon.head.getBoundingBox().getCenter());
            var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
            codec.encode(wire, new ActionTarget(dragon.head));
            LivingComponentAction.getComponent(caster).entityAim.setTargetFromClient(codec.decode(wire), level);
            float before = dragon.getHealth();
            helper.assertTrue(MorphAbilityService.cast(caster, 0), "Ram ignored the exposed head");
            helper.assertTrue(before - dragon.getHealth() == 6, "Ram did not land once at full head damage");
        } finally {
            wire.release();
            dragon.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morphMotionGoatRam")
    public static void goatRamRequiresTwentyTicksAndLandsOwnedHit(GameTestHelper helper) {
        var goat = MorphAbilityFixtures.morph(helper, EntityType.GOAT, START);
        var target = cowAt(helper, TARGET);
        MorphAbilityFixtures.aim(goat, target.getEyePosition());
        helper.assertTrue(MorphAbilityService.cast(goat, 0), "Goat ram did not start from a clear aim");
        helper.runAfterDelay(19, () -> helper.assertTrue(target.getHealth() == 30 && target.getDeltaMovement().lengthSqr() == 0,
                "Goat ram hit before the 20-tick run-up finished"));
        helper.runAfterDelay(21, () -> {
            assertAttack(helper, target, goat, 28, "Goat ram did not deal its 2 points of player-owned damage");
            helper.assertTrue(target.getDeltaMovement().x > 1,
                    "Goat ram did not add its strong outward knockback");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "morphGoatChangingPart")
    public static void goatRamStrikesTheCurrentPartOfTheSameDragon(GameTestHelper helper) {
        var caster = MorphAbilityFixtures.morph(helper, EntityType.GOAT, START.above(8));
        caster.setNoGravity(true);
        var level = helper.getLevel();
        var dragon = new EnderDragon(EntityType.ENDER_DRAGON, level) {
            @Override public void aiStep() {} // The test moves the two parts at a known tick.
        };
        dragon.setPos(caster.position().add(0, 9, 0));
        helper.assertTrue(level.addFreshEntity(dragon), "Could not spawn the dragon");
        MorphAbilityGameTests.cleanup(helper, dragon::discard);
        var isolation = TwohTestIsolation.of(helper).allow(dragon);
        for (var part : dragon.getSubEntities()) {
            isolation.allow(part);
            part.setPos(dragon.position());
        }
        var tail = dragon.getSubEntities()[3];
        Vec3 point = caster.getEyePosition().add(2, 0, 0);
        tail.setPos(point.add(0, -0.5, 0));
        MorphAbilityFixtures.aim(caster, point);
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
            codec.encode(wire, new ActionTarget(tail));
            LivingComponentAction.getComponent(caster).entityAim.setTargetFromClient(codec.decode(wire), level);
        } finally {
            wire.release();
        }
        float before = dragon.getHealth();
        helper.assertTrue(MorphAbilityService.cast(caster, 0), "Goat did not start the run-up on the tail");
        helper.runAfterDelay(10, () -> {
            tail.setPos(dragon.position());
            dragon.head.setPos(point.add(0, -0.5, 0));
        });
        helper.runAfterDelay(21, () -> {
            helper.assertTrue(before - dragon.getHealth() == 2, "Goat did not strike the head now in its path");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "morphMotionRam")
    public static void hoglinAndZoglinRamRespectNativeThrowResistance(GameTestHelper helper) {
        var hoglin = MorphAbilityFixtures.morph(helper, EntityType.HOGLIN, START);
        var target = cowAt(helper, TARGET);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.5);
        MorphAbilityFixtures.aim(hoglin, target.getEyePosition());
        helper.assertTrue(MorphAbilityService.cast(hoglin, 0), "Hoglin ram did not cast");
        assertAttack(helper, target, hoglin, 24, "Hoglin ram did not deal its native 6 points of player-owned damage");

        Vec3 thrown = target.getDeltaMovement().subtract(0.4F * 0.5, 0, 0);
        double horizontal = thrown.horizontalDistance();
        helper.assertTrue(horizontal >= 0.1 - 1.0e-6 && horizontal <= 0.35 + 1.0e-6
                        && thrown.y >= 0 && thrown.y <= 0.25,
                "Hoglin ram did not add the resistance-scaled native throw");

        var zoglin = MorphAbilityFixtures.morph(helper, EntityType.ZOGLIN, START.offset(0, 0, 2));
        var resistant = cowAt(helper, TARGET.add(0, 0, 2));
        resistant.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        MorphAbilityFixtures.aim(zoglin, resistant.getEyePosition());
        helper.assertTrue(MorphAbilityService.cast(zoglin, 0), "Zoglin ram did not cast");
        assertAttack(helper, resistant, zoglin, 24, "Zoglin ram did not deal its native 6 points of player-owned damage");
        helper.assertTrue(resistant.getDeltaMovement().lengthSqr() == 0,
                "Zoglin ram displaced a target whose resistance matched its throw force");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morphMotionToss")
    public static void ironGolemTossFollowsNativeMeleeAndHonorsCooldown(GameTestHelper helper) {
        var golem = MorphAbilityFixtures.morph(helper, EntityType.IRON_GOLEM, START);
        var target = cowAt(helper, TARGET);
        var other = cowAt(helper, TARGET.add(0, 0, 2));
        var magicTarget = cowAt(helper, TARGET.add(0, 0, -2));
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.5);
        helper.assertTrue(target.hurt(golem.damageSources().playerAttack(golem), 5), "The fixture melee hit did not land");
        helper.assertTrue(magicTarget.hurt(golem.damageSources().indirectMagic(golem, golem), 5),
                "The fixture magic hit did not land");

        helper.runAfterDelay(2, () -> {
            Vec3 movement = target.getDeltaMovement();
            helper.assertTrue(movement.y > 0.18 && movement.y < 0.201 && movement.x > 0.1,
                    "Iron golem toss did not add resistance-scaled upward velocity while preserving native melee knockback");
            helper.assertTrue(magicTarget.getDeltaMovement().y == 0,
                    "Iron golem toss also fired for an indirectly attributed magic hit");
            helper.assertTrue(other.hurt(golem.damageSources().playerAttack(golem), 5), "The second fixture melee hit did not land");
        });
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(other.getDeltaMovement().y == 0, "Iron golem toss fired again during its passive cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "morphMotionLeap")
    public static void rabbitLeapSetsUpwardVelocityAndPreservesHorizontalMotion(GameTestHelper helper) {
        var rabbit = MorphAbilityFixtures.morph(helper, EntityType.RABBIT, START);
        rabbit.setDeltaMovement(new Vec3(0.2, -0.1, 0.3));
        helper.assertTrue(MorphAbilityService.cast(rabbit, 0), "Rabbit leap did not cast");
        helper.assertTrue(rabbit.getDeltaMovement().distanceTo(new Vec3(0.2, 1.0, 0.3)) < 1.0e-6,
                "Rabbit leap did not set 1.0 upward velocity while retaining its horizontal movement");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morphMotionDash")
    public static void vexDashSustainsLookVelocityForTenTicks(GameTestHelper helper) {
        var vex = MorphAbilityFixtures.morph(helper, EntityType.VEX, START);
        MorphAbilityFixtures.aim(vex, vex.getEyePosition().add(4, 3, 0));
        Vec3 velocity = vex.getLookAngle().normalize().scale(1.5);
        helper.assertTrue(MorphAbilityService.cast(vex, 0), "Vex dash did not cast");
        helper.assertTrue(vex.getDeltaMovement().distanceTo(velocity) < 1.0e-6,
                "Vex dash did not set 1.5 velocity along the three-dimensional aim");
        helper.runAfterDelay(6, () -> vex.setDeltaMovement(Vec3.ZERO));
        helper.runAfterDelay(8, () -> helper.assertTrue(vex.getDeltaMovement().distanceTo(velocity) < 1.0e-6,
                "Vex dash stopped sustaining its velocity before ten ticks"));
        helper.runAfterDelay(11, () -> {
            helper.assertTrue(vex.getDeltaMovement().lengthSqr() == 0, "Vex dash still controlled velocity after ten ticks");
            helper.succeed();
        });
    }

    /** A motion that waits for the next tick is cut by the server's own ground and gravity first. */
    @GameTest(template = "empty", batch = "morphMotionDashSent")
    public static void theDashReachesItsPlayerAtOnceAndWhole(GameTestHelper helper) {
        assertSentWhole(helper, EntityType.VEX, vex -> vex.getLookAngle().normalize().scale(1.5));
    }

    @GameTest(template = "empty", batch = "morphMotionLeapSent")
    public static void theLeapReachesItsPlayerAtOnceAndWhole(GameTestHelper helper) {
        assertSentWhole(helper, EntityType.RABBIT, rabbit -> new Vec3(0.2, 1.0, 0.3));
    }

    /** With the server's own ticks of the player between: those change the motion it was given. */
    @GameTest(template = "empty", batch = "morphMotionDashEnd", timeoutTicks = 40)
    public static void theDashStopsItsPlayerAtItsEnd(GameTestHelper helper) {
        var sent = new ArrayList<Vec3>();
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(START.above(4)));
        var vex = GameTestPlayers.addServerPlayer(helper, "MorphStopper", at, packet -> {
            if (packet instanceof ClientboundSetEntityMotionPacket motion) {
                sent.add(new Vec3(motion.getXa(), motion.getYa(), motion.getZa()));
            }
        });
        MorphAbilityGameTests.cleanup(helper, vex::discard);
        helper.assertTrue(ConversionMorphs.apply(vex, EntityType.VEX, false), "Fixture: could not take the vex form");
        MorphAbilityFixtures.aim(vex, vex.getEyePosition().add(4, 3, 0));
        sent.clear();
        helper.assertTrue(MorphAbilityService.cast(vex, 0), "Vex dash did not cast");
        for (int tick = 1; tick <= 14; tick++) {
            helper.runAfterDelay(tick, () -> {
                vex.doTick();
                vex.setPos(at);
            });
        }
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(sent.size() == 11 && sent.subList(0, 10).stream().allMatch(motion -> motion.length() > 1.4),
                    "A dash of ten ticks and its end were sent as " + sent);
            helper.assertTrue(sent.getLast().equals(Vec3.ZERO), "The dash ends with " + sent.getLast());
            helper.succeed();
        });
    }

    private static void assertSentWhole(GameTestHelper helper, EntityType<?> form, Function<ServerPlayer, Vec3> expected) {
        var sent = new ArrayList<Vec3>();
        var player = GameTestPlayers.addServerPlayer(helper, "MorphMover",
                Vec3.atBottomCenterOf(helper.absolutePos(START.above(4))), packet -> {
                    if (packet instanceof ClientboundSetEntityMotionPacket motion) {
                        sent.add(new Vec3(motion.getXa(), motion.getYa(), motion.getZa()));
                    }
                });
        try {
            helper.assertTrue(ConversionMorphs.apply(player, form, false), "Fixture: could not take the form of " + form);
            MorphAbilityFixtures.aim(player, player.getEyePosition().add(4, 3, 0));
            player.setDeltaMovement(new Vec3(0.2, -0.1, 0.3));
            player.hurtMarked = false;
            sent.clear();
            Vec3 velocity = expected.apply(player);
            helper.assertTrue(MorphAbilityService.cast(player, 0), form + ": the move did not cast");
            helper.assertTrue(sent.size() == 1 && sent.getFirst().distanceTo(velocity) < 1.0e-3 && !player.hurtMarked,
                    form + ": " + velocity + " was sent as " + sent + ", again after the tick: " + player.hurtMarked);
        } finally {
            player.discard();
        }
        helper.succeed();
    }

    private static Cow cowAt(GameTestHelper helper, Vec3 position) {
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, position);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
        cow.setHealth(30);
        MorphAbilityGameTests.cleanup(helper, cow::discard);
        return cow;
    }

    private static void assertAttack(GameTestHelper helper, Cow target, ServerPlayer caster, float health, String failure) {
        var source = target.getLastDamageSource();
        helper.assertTrue(target.getHealth() == health && source != null
                && source.is(DamageTypes.PLAYER_ATTACK) && source.getEntity() == caster, failure);
    }
}
