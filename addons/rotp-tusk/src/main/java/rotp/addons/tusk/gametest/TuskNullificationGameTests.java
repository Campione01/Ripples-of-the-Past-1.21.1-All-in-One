package rotp.addons.tusk.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.HoleRecallTransit;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.core.api.stand.StandNullificationEvent;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskNullificationGameTests {
    private static final String SPIN_DATA = "rotp_t:infinite_spin";

    private TuskNullificationGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b7_d1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void everyTuskStateEndsUnderTheDisabler(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskNailGameTests.summon(helper, "TuskD1Owner", TuskAddon.ACT_3, 2);
            var caster = new TuskFixture(helper, "TuskD1Caster");
            caster.owner.setPos(fixture.feet.add(-4, 0, 0));
            TuskNailGameTests.stoneFloor(fixture, -4, 4, -2, 6);
            fixture.owner.setOnGround(true);

            Vec3 surface = fixture.feet.add(0, 0, 5);
            var hit = new BlockHitResult(surface, Direction.UP, BlockPos.containing(surface).below(), false);
            var hole = new NailHoleEntity(fixture.owner, hit, false, 5.0F);
            hole.setAct3();
            TuskAct4NailGameTests.onFinish(helper, hole::discard);
            helper.assertTrue(fixture.level.addFreshEntity(hole), "Could not add the ACT3 surface hole");

            Vec3 aim = hole.position().subtract(fixture.owner.getEyePosition());
            fixture.owner.setYRot(0.0F);
            fixture.owner.setYHeadRot(0.0F);
            fixture.owner.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            TuskNailGameTests.resolved(fixture, "tusk_hole_control");
            TuskNailGameTests.click(fixture, "tusk_hole_control");
            var state = TuskAddon.state(fixture.owner);
            var control = state.holes();
            var projection = control.projection();

            // Hole control reads the player's ACT, while Advance reads the summoned stand's ACT.
            var stand = fixture.stand();
            stand.applyAct(TuskAddon.ACT_4);
            helper.assertTrue(stand.beginAdvance(), "Could not start ACT4 Advance");

            var otherVictim = fixture.spawnStillZombie(fixture.feet.add(-2, 0, 2));
            var casterVictim = caster.spawnStillZombie(fixture.feet.add(2, 0, 2));
            TuskAct4NailGameTests.onFinish(helper, () -> {
                InfiniteSpinEffect.clear(otherVictim);
                InfiniteSpinEffect.clear(casterVictim);
            });
            InfiniteSpinEffect.apply(otherVictim, fixture.owner);
            InfiniteSpinEffect.apply(casterVictim, caster.owner);

            helper.assertTrue(state.getAct() == TuskAddon.ACT_3 && control.active() && control.hole() == hole
                            && hole.isControlled() && !hole.isRemoved() && projection != null && !projection.isRemoved(),
                    "ACT3 hole control, its controlled hole, and its projection must be active before the pulse");
            helper.assertTrue(stand.getAct() == TuskAddon.ACT_4 && stand.isNailAssaultBusy(),
                    "ACT4 Advance must be active before the pulse");
            helper.assertTrue(InfiniteSpinEffect.active(otherVictim) && otherVictim.hasEffect(TuskAddon.INFINITE_SPIN)
                            && InfiniteSpinEffect.appliedBy(otherVictim, fixture.owner.getUUID()),
                    "The owner's victim must be spinning before the pulse");
            helper.assertTrue(InfiniteSpinEffect.active(casterVictim) && casterVictim.hasEffect(TuskAddon.INFINITE_SPIN)
                            && InfiniteSpinEffect.appliedBy(casterVictim, caster.owner.getUUID()),
                    "The Disabler caster's victim must be spinning before the pulse");

            StandNullificationEvent.post(caster.owner, caster.owner.position(), 16, TuskAddon.id("gametest_disabler"));

            helper.assertTrue(!control.active(), "The Disabler left hole control active");
            helper.assertTrue(hole.isRemoved() && projection.isRemoved(),
                    "The Disabler left the controlled hole or its projection behind");
            helper.assertTrue(!stand.isNailAssaultBusy(), "The Disabler left Advance active");
            helper.assertTrue(!InfiniteSpinEffect.active(otherVictim) && !otherVictim.hasEffect(TuskAddon.INFINITE_SPIN),
                    "The Disabler left another player's Infinite Spin active");
            helper.assertTrue(InfiniteSpinEffect.active(casterVictim) && casterVictim.hasEffect(TuskAddon.INFINITE_SPIN)
                            && InfiniteSpinEffect.appliedBy(casterVictim, caster.owner.getUUID()),
                    "The Disabler cleared the caster's own Infinite Spin");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_a58_target", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void standTargetClearsOnlyExternalInfiniteSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var body = TuskAct4NailGameTests.act4(helper, "TuskTargetBody");
            var caster = new TuskFixture(helper, "TuskTargetCaster");
            caster.owner.setPos(body.feet.add(-6, 0, 0));
            body.owner.setPos(body.feet.add(6, 0, 0));
            var stand = body.stand();
            var source = body.spawnStillZombie(body.feet.add(0, 0, -4));
            var between = body.spawnStillZombie(body.feet);
            var overlap = body.spawnStillZombie(body.owner.position().add(0.2, 0, 0));
            var victims = List.of(caster.owner, between, overlap, body.owner);
            TuskAct4NailGameTests.onFinish(helper, () -> victims.forEach(InfiniteSpinEffect::clear));
            var ordinarySlow = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 400, 2, true, false, false);
            body.owner.addEffect(ordinarySlow);
            body.owner.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400, 0));
            var ordinarySpeed = body.owner.getEffect(MobEffects.MOVEMENT_SPEED);
            victims.forEach(victim -> InfiniteSpinEffect.apply(victim, source, true));

            var server = body.level.getServer();
            helper.assertTrue(body.owner.getBoundingBox().intersects(overlap.getBoundingBox()),
                    "Setup: the bystander must overlap the selected body");
            helper.assertTrue(InfiniteSpinEffect.hasSavedState(server, body.owner.getUUID())
                            && InfiniteSpinEffect.mirrors(stand) && stand.hasEffect(TuskAddon.INFINITE_SPIN)
                            && body.owner.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 9
                            && ordinarySpeed != null,
                    "Setup: Infinite Spin must have a saved record, a Stand mirror and its own Slowness");

            dispel(caster.owner, body.owner);
            helper.assertTrue(!InfiniteSpinEffect.active(body.owner) && !body.owner.hasEffect(TuskAddon.INFINITE_SPIN)
                            && !body.owner.getPersistentData().contains(SPIN_DATA)
                            && !InfiniteSpinEffect.hasSavedState(server, body.owner.getUUID()),
                    "The selected body kept its Infinite Spin or a persistent record");
            helper.assertTrue(!InfiniteSpinEffect.mirrors(stand) && !stand.hasEffect(TuskAddon.INFINITE_SPIN)
                            && !stand.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "The selected body's Stand kept the Infinite Spin mirror or its Slowness");
            var restored = body.owner.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(restored != null && restored.getAmplifier() == 2 && restored.getDuration() == 400
                            && restored.isAmbient() && !restored.isVisible() && !restored.showIcon()
                            && body.owner.getEffect(MobEffects.MOVEMENT_SPEED) == ordinarySpeed,
                    "Target nullification discarded or changed a normal potion effect");
            for (LivingEntity bystander : List.of(caster.owner, between, overlap)) {
                helper.assertTrue(InfiniteSpinEffect.appliedBy(bystander, source.getUUID())
                                && bystander.hasEffect(TuskAddon.INFINITE_SPIN)
                                && InfiniteSpinEffect.hasSavedState(server, bystander.getUUID()),
                        "Target nullification reached an unselected body: " + bystander);
            }

            InfiniteSpinEffect.apply(body.owner, caster.owner, true);
            dispel(caster.owner, body.owner);
            helper.assertTrue(InfiniteSpinEffect.appliedBy(body.owner, caster.owner.getUUID()),
                    "Target nullification cleared the caster's own rotation");
            InfiniteSpinEffect.clear(body.owner);
            InfiniteSpinEffect.apply(body.owner, body.owner, true);
            dispel(caster.owner, body.owner);
            helper.assertTrue(InfiniteSpinEffect.appliedBy(body.owner, body.owner.getUUID()),
                    "Target nullification cleared the selected user's own rotation");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_a58_legacy", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void standTargetResolvesStandOnlySpinSource(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var body = TuskAct4NailGameTests.act4(helper, "TuskLegacyBody");
            var caster = new TuskFixture(helper, "TuskLegacyCast");
            var stand = body.stand();
            var source = body.spawnStillZombie(body.feet.add(0, 0, -4));
            var record = new CompoundTag();
            record.putBoolean("Golden", true);
            stand.getPersistentData().put(SPIN_DATA, record);
            TuskAct4NailGameTests.onFinish(helper, () -> {
                InfiniteSpinEffect.clear(body.owner);
                InfiniteSpinEffect.clear(stand);
            });

            dispel(caster.owner, body.owner);
            helper.assertTrue(stand.getPersistentData().contains(SPIN_DATA),
                    "Target nullification removed a legacy rotation without a known source");
            record.putUUID("Owner", caster.owner.getUUID());
            dispel(caster.owner, body.owner);
            helper.assertTrue(stand.getPersistentData().contains(SPIN_DATA),
                    "Target nullification removed a legacy rotation owned by the caster");
            record.putUUID("Owner", body.owner.getUUID());
            dispel(caster.owner, body.owner);
            helper.assertTrue(stand.getPersistentData().contains(SPIN_DATA),
                    "Target nullification removed a legacy rotation owned by the selected user");

            record.putUUID("Owner", source.getUUID());
            source.discard();
            var server = body.level.getServer();
            helper.assertTrue(InfiniteSpinEffect.hasSavedState(server, stand.getUUID())
                            && !InfiniteSpinEffect.hasSavedState(server, body.owner.getUUID()),
                    "Setup: the old rotation must exist under the Stand UUID alone");
            dispel(caster.owner, body.owner);
            helper.assertTrue(!stand.getPersistentData().contains(SPIN_DATA)
                            && !InfiniteSpinEffect.hasSavedState(server, stand.getUUID()),
                    "Target nullification missed the Stand-only rotation from an absent source");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_a58_tracking", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void standTargetEndsOnlyBoundNailsAndAttacks(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var attacker = TuskAct4NailGameTests.act4(helper, "TuskTrackOwner");
            var caster = TuskAct4NailGameTests.act4(helper, "TuskTrackCaster");
            var target = attacker.spawnStillZombie(attacker.feet.add(0, 0, 5));
            var neighbor = attacker.spawnStillZombie(target.position().add(0.2, 0, 0));
            var mark = TuskAddon.state(attacker.owner).holeMark();
            var markNbt = new CompoundTag();
            markNbt.putUUID("HoleMark", target.getUUID());
            markNbt.putInt("HoleMarkEntity", target.getId());
            mark.read(markNbt);
            helper.assertTrue(mark.target() == target, "Setup: the attacker's mark must track the selected body");

            var nail = trackingNail(helper, attacker, target);
            var casterNail = trackingNail(helper, caster, target);
            var neighborNail = trackingNail(helper, attacker, neighbor);
            var hole = hole(attacker, attacker.feet.add(4, 0, 0));
            hole.setAct4(false);
            var sharedHole = hole(attacker, target.position());
            sharedHole.setAct3();
            TuskAct4NailGameTests.onFinish(helper, () -> {
                hole.discard();
                sharedHole.discard();
                HoleRecallTransit.cancelPendingExternal(target, owner -> false);
            });
            helper.assertTrue(attacker.level.addFreshEntity(hole) && attacker.level.addFreshEntity(sharedHole),
                    "Could not add the targeted hole and multi-target ACT3 hole");
            helper.assertTrue(hole.tracks(target), "Setup: the ACT4 hole must follow the external mark");
            helper.assertTrue(HoleRecallTransit.begin(attacker.owner, target, sharedHole, sharedHole, target.position()),
                    "Could not prepare the selected body's pending hole recall");

            var stand = attacker.stand();
            var carrier = new NailEntity(attacker.owner, attacker.level);
            stand.attachNailCarrier(carrier);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 400, 2, true, false, false));
            helper.assertTrue(stand.beginNailImpact(carrier, target, false) && stand.isNailAssaultBusy(),
                    "Could not start the attacker's ACT4 barrage on the selected body");

            dispel(caster.owner, target);
            helper.assertTrue(!mark.active() && !HoleRecallTransit.busy(target),
                    "The target's external hole mark or pending recall survived");
            helper.assertTrue(nail.isRemoved() && hole.isRemoved() && !stand.isNailAssaultBusy(),
                    "A nail, hole or active barrage still tracks the selected body");
            helper.assertTrue(!casterNail.isRemoved() && !neighborNail.isRemoved() && !sharedHole.isRemoved(),
                    "Target nullification destroyed a protected, unrelated or shared entity");
            var restored = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(restored != null && restored.getAmplifier() == 2 && restored.getDuration() == 400,
                    "The canceled barrage did not restore the target's existing Slowness");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_a58_contact", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void legacyContactStillClearsBothBodies(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var caster = new TuskFixture(helper, "TuskContactCast");
            var target = caster.spawnStillZombie(caster.feet.add(6, 0, 0));
            var between = caster.spawnStillZombie(caster.feet.add(3, 0, 0));
            var protectedSpin = caster.spawnStillZombie(target.position().add(0.2, 0, 0));
            var source = caster.spawnStillZombie(caster.feet.add(0, 0, -4));
            var victims = List.of(caster.owner, target, between, protectedSpin);
            TuskAct4NailGameTests.onFinish(helper, () -> victims.forEach(InfiniteSpinEffect::clear));
            for (LivingEntity victim : List.of(caster.owner, target, between)) {
                InfiniteSpinEffect.apply(victim, source, true);
            }
            InfiniteSpinEffect.apply(protectedSpin, caster.owner, true);
            StandNullificationEvent.postContact(caster.owner, List.of(target), TuskAddon.id("gametest_contact"));
            helper.assertTrue(!InfiniteSpinEffect.active(caster.owner) && !InfiniteSpinEffect.active(target)
                            && !InfiniteSpinEffect.active(between),
                    "Legacy contact no longer clears external rotation across its region");
            helper.assertTrue(InfiniteSpinEffect.appliedBy(protectedSpin, caster.owner.getUUID()),
                    "Legacy contact removed a rotation owned by its caster");
            helper.succeed();
        });
    }

    private static void dispel(LivingEntity caster, LivingEntity target) {
        StandNullificationEvent.postStandTarget(caster, target, TuskAddon.id("gametest_target"));
    }

    private static NailEntity trackingNail(GameTestHelper helper, TuskFixture owner, LivingEntity target) {
        var nail = new NailEntity(owner.owner, owner.level);
        nail.setInfiniteNail(true);
        var nbt = nail.saveWithoutId(new CompoundTag());
        nbt.putUUID("HomingTarget", target.getUUID());
        nail.load(nbt);
        TuskAct4NailGameTests.onFinish(helper, nail::discard);
        helper.assertTrue(owner.level.addFreshEntity(nail) && nail.tracks(target), "Could not load the tracking nail");
        return nail;
    }

    private static NailHoleEntity hole(TuskFixture owner, Vec3 surface) {
        var hit = new BlockHitResult(surface, Direction.UP, BlockPos.containing(surface).below(), false);
        return new NailHoleEntity(owner.owner, hit, false, 5.0F);
    }
}
