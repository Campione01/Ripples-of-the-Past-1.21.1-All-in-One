package rotp.addons.tusk.gametest;

import java.util.List;
import java.util.Map;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.client.act1.NailHud;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.network.TuskStatePayload;
import rotp.addons.tusk.state.TuskState;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskNailGameTests {
    private static final short INPUT_KEY = 92;
    private static final String NAIL_SHOT = "tusk_nail_shot";
    private static final String NAIL_SCRATCH = "tusk_nail_scratch";

    private TuskNailGameTests() {}

    @GameTest(template = "empty", batch = "tusk_recovery_2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act2WaitsForServerNailRecovery(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkRecovery(helper, TuskAddon.ACT_2));
    }

    @GameTest(template = "empty", batch = "tusk_recovery_4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4WaitsForServerNailRecovery(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkRecovery(helper, TuskAddon.ACT_4));
    }

    private static void checkRecovery(GameTestHelper helper, int act) {
        var fixture = summon(helper, "TuskSync" + act, act, act);
        if (act == TuskAddon.ACT_4) nailMode(helper, fixture);
        var state = TuskAddon.state(fixture.owner);
        var mirror = new TuskState(fixture.owner);
        for (int slot = 0; slot < 10; slot++) state.setNailCooldown(slot, slot == 5 ? 1 : 50);
        mirror.fromSyncNBT(fixture.drainPayload(TuskStatePayload.class).state());
        helper.assertTrue(mirror.getAct() == act && mirror.getNailCooldown(5) == 1 && !mirror.canFireAct2(),
                "Setup: the last nail should still be cooling");
        // The display advances once while the server is still on the previous tick.
        mirror.tick();
        var cell = NailHud.cell(5, mirror.availableHoleSlot(5), mirror.getNailCooldown(5), mirror.getNailCooldownLength(5));
        helper.assertTrue(!state.canFireAct2() && !mirror.canFireAct2() && mirror.getNailCount() == 0
                        && !mirror.isNailReady(5) && mirror.getVisualNailSlot() == -1 && cell.kind() == NailHud.Kind.COOLING,
                "ACT" + (act + 1) + " displayed a ready nail before the server could fire it");
        state.tick();
        mirror.fromSyncNBT(fixture.drainPayload(TuskStatePayload.class).state());
        helper.assertTrue(mirror.canFireAct2() && mirror.isNailReady(5) && mirror.getNailCount() == 1
                        && mirror.getVisualNailSlot() == 5 && state.nextAct2Slot() == 5,
                "The completion packet must unlock the same finger the server selects");
        state.fireQuickNail();
        helper.assertTrue(nails(fixture).size() == 1 && state.getNailCooldown(5) == TuskConfig.cooldown(act),
                "The recovered nail did not fire and restart its configured timer");
        nails(fixture).forEach(NailEntity::discard);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "tusk_hand_2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act2ChargeSwitchesHandsDuringRecoil(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkChargeHand(helper, TuskAddon.ACT_2, HumanoidArm.RIGHT));
    }

    @GameTest(template = "empty", batch = "tusk_hand_4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4ChargeSwitchesHandsDuringRecoil(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkChargeHand(helper, TuskAddon.ACT_4, HumanoidArm.LEFT));
    }

    private static void checkChargeHand(GameTestHelper helper, int act, HumanoidArm main) {
        var fixture = summon(helper, "TuskHand" + act, act, act);
        fixture.owner.setMainArm(main);
        if (act == TuskAddon.ACT_4) nailMode(helper, fixture);
        var state = TuskAddon.state(fixture.owner);
        for (int slot = 0; slot < 4; slot++) state.setNailCooldown(slot, 50);
        state.fireQuickNail();
        for (int tick = 0; tick < Act2Nails.FIRE_DELAY; tick++) state.tick();
        helper.assertTrue(state.getShotTicks() > 0 && state.getFiringArm() == main && state.nextAct2Slot() == 5,
                "Setup: the main hand must still recoil after firing its last nail");
        state.beginCharge();
        var mirror = new TuskState(fixture.owner);
        mirror.fromSyncNBT(fixture.drainPayload(TuskStatePayload.class).state());
        helper.assertTrue(mirror.isCharging() && mirror.getVisualNailSlot() == 5
                        && mirror.getFiringArm() == main.getOpposite() && state.getFiringArm() == main.getOpposite(),
                "ACT" + (act + 1) + " charged on the spent hand during recoil");
        state.endCharge(true, 1);
        helper.assertTrue(nails(fixture).size() == 2 && state.getNailCooldown(5) == TuskConfig.cooldown(act),
                "The second shot did not spend the opposite hand's first nail");
        nails(fixture).forEach(NailEntity::discard);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "tusk_projectile_tags", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailTagsFollowActAndGoldenSnapshot(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            for (int act = TuskAddon.ACT_1; act <= TuskAddon.ACT_4; act++) {
                var fixture = summon(helper, "TuskTag" + act, act, act);
                if (act == TuskAddon.ACT_4) {
                    nailMode(helper, fixture);
                }
                fire(helper, fixture, act == TuskAddon.ACT_1 ? 1 : Act2Nails.FULL_CHARGE);
                var nail = nails(fixture).getFirst();
                helper.assertTrue(nail.getTags().contains("rotp_spin_nail") == (act >= TuskAddon.ACT_2)
                                && !nail.getTags().contains("rotp_golden_spin"),
                        "Wrong tags for the ordinary ACT" + (act + 1) + " nail: " + nail.getTags());
                nail.removeTag(TuskSpinApi.SPIN_NAIL_TAG);
                helper.assertTrue(Interplay.strength(nail, Element.SPIN) == (act == TuskAddon.ACT_1 ? 0 : 2),
                        "Only fully charged ACT2 and later shots carry Golden Spin in this volley");
                nail.discard();
            }
            var rider = TuskAct4NailGameTests.act4(helper, "TuskTagGolden");
            nailMode(helper, rider);
            TuskSpinApi.reportGoldenSpin(rider.owner, true, 1.0F);
            fire(helper, rider, Act2Nails.FULL_CHARGE);
            var golden = nails(rider).getFirst();
            helper.assertTrue(golden.carrierGolden() && golden.getTags().contains("rotp_spin_nail")
                            && golden.getTags().contains("rotp_golden_spin"),
                    "The ACT4 shot must carry both tags after spending its Golden Spin");
            golden.removeTag(TuskSpinApi.SPIN_NAIL_TAG);
            golden.removeTag(TuskSpinApi.GOLDEN_SPIN_TAG);
            helper.assertTrue(Interplay.strength(golden, Element.SPIN) == 3,
                    "The ACT4 Infinite Spin charge must survive spending the rider's gallop");
            golden.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act1ChargeFiresTheBurstOfItsCount(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskBurst", 0, 0);
            fire(helper, fixture, 35);
            var nails = nails(fixture);
            helper.assertTrue(nails.size() == 10, "35 held ticks spawned " + nails.size() + " nails instead of ten");
            int shotCount = TuskAddon.state(fixture.owner).getShotCount();
            helper.assertTrue(shotCount == 10, "35 held ticks recorded a shot count of " + shotCount);
            nails.forEach(NailEntity::discard);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act1TapFiresOnePointShot(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskPoint", 0, 0);
            fire(helper, fixture, 1);
            var nails = nails(fixture);
            helper.assertTrue(nails.size() == 1 && nails.getFirst().isPointShot(),
                    "One held tick must spawn one ACT1 point shot, got " + nails.size() + " nails");
            nails.getFirst().discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_act1_eye", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act1ShotStaysForwardWhenMobOverlapsEye(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskEye", TuskAddon.ACT_1, 0);
            var zombie = fixture.spawnStillZombie(fixture.owner.position());
            Vec3 eye = fixture.owner.getEyePosition();
            Vec3 forward = fixture.owner.getLookAngle();
            helper.assertTrue(zombie.isPickable() && zombie.getBoundingBox().contains(eye),
                    "Setup: the shooter's eye must be inside a pickable mob");
            try {
                fire(helper, fixture, 1);
                var shots = nails(fixture);
                helper.assertTrue(shots.size() == 1 && shots.getFirst().isPointShot(),
                        "The ACT1 tap must fire one point shot");
                var shot = shots.getFirst();
                helper.assertTrue(shot.position().subtract(eye).dot(forward) > 0.0,
                        "Setup: the fingertip must be ahead of the shooter's eye");
                helper.assertTrue(shot.getDeltaMovement().dot(forward) > 0.0,
                        "The mob overlapping the shooter's eye turned the ACT1 nail backwards: " + shot.getDeltaMovement());
            } finally {
                nails(fixture).forEach(NailEntity::discard);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act2NailUsesItsOwnTimer(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskRegrow", 1, 1);
            var state = TuskAddon.state(fixture.owner);
            fire(helper, fixture, 25);
            int cooldown = TuskConfig.cooldown(1);
            helper.assertTrue(nails(fixture).size() == 1, "The charged ACT2 shot did not spawn one nail");
            var partial = nails(fixture).getFirst();
            partial.removeTag(TuskSpinApi.SPIN_NAIL_TAG);
            helper.assertTrue(Interplay.strength(partial, Element.SPIN) == 1,
                    "A partially charged ACT2 shot needs ordinary Spin without its old scoreboard marker");
            helper.assertTrue(state.getNailCooldown(0) == cooldown && state.getNailCooldownLength(0) == cooldown
                            && state.getNailCount() == 9,
                    "Only the fired nail should be missing for its full ACT2 cooldown");
            for (int slot = 1; slot < 10; slot++) {
                helper.assertTrue(state.isNailReady(slot), "The shot unexpectedly consumed nail slot " + slot);
            }
            for (int tick = 1; tick < cooldown; tick++) {
                state.tick();
            }
            helper.assertTrue(state.getNailCooldown(0) == 1 && state.getNailCount() == 9,
                    "The missing nail recovered before its cooldown expired");
            state.tick();
            helper.assertTrue(state.getNailCooldown(0) == 0 && state.getNailCount() == 10,
                    "The nail did not recover on its last cooldown tick");
            nails(fixture).forEach(NailEntity::discard);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act2NailOnAWallLeavesAHoleThatHurtsAMob(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskWall", 1, 1);
            BlockPos origin = BlockPos.containing(fixture.feet);
            BlockPos wall = origin.south(6);
            for (int x = -2; x <= 2; x++) {
                for (int y = 0; y <= 3; y++) {
                    fixture.level.setBlockAndUpdate(wall.offset(x, y, 0), Blocks.STONE.defaultBlockState());
                }
            }
            // Leave a gap from the flight line so that only the hole can hurt this target.
            var target = fixture.spawnStillZombie(fixture.feet.add(1.25, 0, 5.15));
            float health = target.getHealth();
            fixture.owner.setLastHurtMob(target);
            fire(helper, fixture, 25);

            boolean[] sawWallHole = {false};
            helper.succeedWhen(() -> {
                sawWallHole[0] |= !fixture.level.getEntities(TuskAddon.NAIL_HOLE_ENTITY.get(),
                        hole -> hole.ownedBy(fixture.owner) && hole.getAct() == 1
                                && hole.getSurfaceNormal() == Direction.NORTH
                                && Math.abs(hole.getZ() - wall.getZ()) < 0.08).isEmpty();
                helper.assertTrue(sawWallHole[0], "No owned ACT2 hole appeared on the wall's near face");
                helper.assertTrue(target.getHealth() < health, "The wall hole has not hurt the adjacent zombie");
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailScratchShockwaveNeedsTheGround(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var grounded = summon(helper, "TuskScratch", 0, 0);
            stoneFloor(grounded, -2, 2, -1, 6);
            grounded.owner.setOnGround(true);
            var target = grounded.spawnStillZombie(grounded.feet.add(0, 0, 3));
            float health = target.getHealth();

            var airborne = summon(helper, "TuskAirScratch", 0, 0);
            var air = airborne.feet.add(0, 3, 0);
            airborne.owner.setPos(air);
            airborne.owner.setOnGround(false);
            var refused = resolved(airborne, NAIL_SCRATCH);
            helper.assertTrue(refused == null || !AbilityInput.withConditionCheck(refused, airborne.owner, InputMethod.CLICK),
                    "An airborne ACT1 user can start the scratch");

            click(grounded, NAIL_SCRATCH);
            var state = TuskAddon.state(grounded.owner);
            helper.assertTrue(state.getShockTicks() == 0, "Nail scratch did not start its shockwave");
            for (int tick = 1; tick <= 10; tick++) {
                state.tick();
                helper.assertTrue(target.getHealth() == health, "Shockwave hit early on tick " + tick);
            }
            state.tick();
            helper.assertTrue(state.getShockTicks() == 11 && target.getHealth() < health,
                    "The grounded shockwave did not hit the zombie on tick 11");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n6", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailLeapLaunchesForwardAndUp(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskLeap", 0, 0);
            stoneFloor(fixture, -1, 1, -1, 1);
            fixture.owner.setOnGround(true);
            fixture.owner.fallDistance = 2.0F;
            helper.assertTrue(NAIL_SCRATCH.equals(hotbarClick(fixture, NAIL_SCRATCH)),
                    "The unmodified wheel slot did not select nail scratch");
            StandManualInput.setServerVariationKey(fixture.owner, true);
            try {
                String variation = hotbarClick(fixture, NAIL_SCRATCH);
                helper.assertTrue("tusk_nail_leap".equals(variation),
                        "The Variation key did not select the nail leap");
                click(fixture, variation);
            } finally {
                StandManualInput.setServerVariationKey(fixture.owner, false);
            }
            Vec3 velocity = fixture.owner.getDeltaMovement();
            Vec3 forward = fixture.owner.getLookAngle().multiply(1, 0, 1).normalize();
            helper.assertTrue(velocity.y > 0.5 && velocity.dot(forward) > 0,
                    "Nail leap did not launch forward and up: " + velocity);
            helper.assertTrue(fixture.owner.fallDistance == 0, "Nail leap did not clear launch fall distance");
            var state = TuskAddon.state(fixture.owner);
            for (int tick = 1; tick <= 60; tick++) {
                fixture.owner.fallDistance = 3.0F;
                state.tick();
                helper.assertTrue(fixture.owner.fallDistance == 0, "Nail leap fall protection failed on tick " + tick);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n7", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void lmbSlotsResolveToTheNailActionsBelowAct4(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var tap = summon(helper, "TuskLmbTap", 0, 3);
            var hold = summon(helper, "TuskLmbHold", 0, 3);
            assertResolved(helper, tap, "tusk_punch", "tusk_quick_nail");
            assertResolved(helper, hold, "tusk_barrage", NAIL_SHOT);
            click(tap, "tusk_punch");
            helper.assertTrue(nails(tap).size() == 1 && nails(tap).getFirst().isPointShot(),
                    "A tap must fire a single point shot without waiting for a held tick");
            nails(tap).forEach(NailEntity::discard);
            var action = pressHold(helper, hold, "tusk_barrage");
            tickUserAction(hold);
            helper.assertTrue(action.ability == hold.power().getAbility(NAIL_SHOT)
                            && TuskAddon.state(hold.owner).isCharging(),
                    "The LMB hold through the barrage slot did not start the nail shot");
            AbilityInput.keyRelease(INPUT_KEY, hold.owner);
            nails(hold).forEach(NailEntity::discard);

            var state = TuskAddon.state(tap.owner);
            helper.assertTrue(state.selectAct(3), "Could not switch the LMB test to ACT4");
            assertResolved(helper, tap, "tusk_punch", "tusk_punch");
            assertResolved(helper, tap, "tusk_barrage", "tusk_barrage");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b2_n8", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void teaClearsEveryNailCooldown(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskTea");
            fixture.giveTusk(1);
            var state = TuskAddon.state(fixture.owner);
            helper.assertTrue(state.selectAct(1), "Could not select ACT2");
            for (int slot = 0; slot < 10; slot++) {
                state.setNailCooldown(slot, 100 + slot);
            }
            helper.assertTrue(state.getNailCount() == 0, "Tea fixture must begin with all ten nails on cooldown");

            ItemStack result = new ItemStack(TuskAddon.TEA_BOTTLE.get()).finishUsingItem(fixture.level, fixture.owner);
            helper.assertTrue(result.is(Items.GLASS_BOTTLE), "Drinking the tea should leave a glass bottle");
            for (int slot = 0; slot < 10; slot++) {
                helper.assertTrue(state.getNailCooldown(slot) == 0, "Tea left nail slot " + slot + " on cooldown");
            }
            helper.assertTrue(state.getNailCount() == 10, "Tea did not make all ten nails available");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_mode_slot", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailShotOnlyAppearsAsAnAct4ModeVariation(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskModeSlot", TuskAddon.ACT_1, 3);
            var power = fixture.power();
            var scheme = power.getPowerType().makeDefaultControlSchemeTemplate();
            var tap = scheme.defaultGroup.separateBinds.get("tusk_punch");
            var hold = scheme.defaultGroup.separateBinds.get("tusk_barrage");
            helper.assertTrue(tap != null && tap.getFirst() == InputMethod.CLICK && tap.getSecond() == InputKey.LMB
                            && hold != null && hold.getFirst() == InputMethod.HOLD && hold.getSecond() == InputKey.LMB,
                    "Tusk must keep both LMB bindings");
            // A variation can take over a missing base, so include every binding even if its base is hidden.
            var bindings = scheme.groups.values().stream().flatMap(group -> group.hotbars.stream())
                    .flatMap(bar -> bar.slots.stream()).flatMap(slot -> slot.values().stream())
                    .flatMap(inputs -> inputs.values().stream()).toList();
            var shot = power.getAbility(NAIL_SHOT);
            helper.assertTrue(shot != null, "Missing Nail Shot");
            for (int act = TuskAddon.ACT_1; act <= TuskAddon.ACT_4; act++) {
                helper.assertTrue(TuskAddon.state(fixture.owner).selectAct(act), "Could not select ACT index " + act);
                var moves = power.recomputeAvailableMoves();
                boolean melee = act == TuskAddon.ACT_4;
                var routes = bindings.stream().filter(name -> moves.getContextVariation(name) == shot).toList();
                helper.assertTrue(routes.size() == (melee ? 1 : 0),
                        "Unexpected Nail Shot hotbar bindings at ACT index " + act + ": " + routes);
                assertResolved(helper, fixture, "tusk_punch", melee ? "tusk_punch" : "tusk_quick_nail");
                assertResolved(helper, fixture, "tusk_barrage", melee ? "tusk_barrage" : NAIL_SHOT);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_mode", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailModeSwitchesMouseActionsAndResetsOnRecall(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskMode", TuskAddon.ACT_4, 3);
            var state = TuskAddon.state(fixture.owner);
            var bar = fixture.power().getPowerType().makeDefaultControlSchemeTemplate().groups.values().stream()
                    .flatMap(group -> group.hotbars.stream()).findFirst().orElseThrow();
            var first = bar.slots.stream().filter(slot -> {
                String name = slot.getOrDefault(null, Map.of()).get(InputMethod.CLICK);
                return name != null && resolved(fixture, name) != null;
            }).findFirst().orElseThrow();
            helper.assertTrue("tusk_nail_mode".equals(first.get(null).get(InputMethod.CLICK))
                            && NAIL_SHOT.equals(first.get(InputKey.Modifier.SHIFT).get(InputMethod.HOLD)),
                    "The first ACT4 slot must toggle on click and charge on Variation + hold");
            assertResolved(helper, fixture, "tusk_punch", "tusk_punch");
            var shortcut = summon(helper, "TuskModeVar", TuskAddon.ACT_4, 3);
            StandManualInput.setServerVariationKey(shortcut.owner, true);
            try {
                var shot = first.get(InputKey.Modifier.SHIFT).get(InputMethod.HOLD);
                pressHold(helper, shortcut, shot);
                for (int tick = 0; tick < 35; tick++) {
                    tickUserAction(shortcut);
                }
                AbilityInput.keyRelease(INPUT_KEY, shortcut.owner);
                helper.assertTrue(!TuskAddon.state(shortcut.owner).isNailMode()
                                && nails(shortcut).size() == 1 && nails(shortcut).getFirst().isGolden(),
                        "Variation + use must fire the charged nail without leaving melee mode");
                nails(shortcut).forEach(NailEntity::discard);
            } finally {
                StandManualInput.setServerVariationKey(shortcut.owner, false);
            }
            click(fixture, "tusk_nail_mode");
            helper.assertTrue(state.isNailMode() && state.toSyncNBT().getBoolean("NailMode"),
                    "ACT4 did not sync Nail Mode");
            assertResolved(helper, fixture, "tusk_punch", "tusk_quick_nail");
            assertResolved(helper, fixture, "tusk_barrage", NAIL_SHOT);
            assertResolved(helper, fixture, "tusk_heavy_punch", "tusk_hole_mark");
            assertResolved(helper, fixture, "guard", "guard");
            TuskAddon.TUSK.get().forceUnsummon(fixture.owner, fixture.power());
            state.tick();
            helper.assertTrue(!state.isNailMode(), "Nail Mode leaked across summons");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_blades", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void rightHoldReleasesTheAirBladeStream(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskStream", TuskAddon.ACT_1, 0);
            assertResolved(helper, fixture, "tusk_heavy_punch", "tusk_nail_air_slash_charge");
            var action = pressHold(helper, fixture, "guard");
            tickUserAction(fixture);
            helper.assertTrue(action.ability == fixture.power().getAbility("tusk_nail_air_slash")
                            && !action.isOver(), "Right hold did not start the stream");
            AbilityInput.keyRelease(INPUT_KEY, fixture.owner);
            tickUserAction(fixture);
            helper.assertTrue(action.isOver(), "Releasing right click did not stop the stream");
            helper.succeed();
        });
    }

    static TuskFixture summon(GameTestHelper helper, String name, int act, int resolve) {
        var fixture = new TuskFixture(helper, name);
        fixture.giveTusk(resolve);
        if (act == TuskAddon.ACT_3) {
            fixture.restoreAct3Unlock();
        }
        helper.assertTrue(TuskAddon.state(fixture.owner).selectAct(act), "Could not select ACT index " + act);
        var stand = fixture.summon();
        stand.summonLockTicks = 0;
        stand.gradualSummonWeaknessTicks = 0;
        return fixture;
    }

    static void stoneFloor(TuskFixture fixture, int minX, int maxX, int minZ, int maxZ) {
        BlockPos floor = BlockPos.containing(fixture.feet).below();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                fixture.level.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
    }

    static void click(TuskFixture fixture, String baseName) {
        fixture.click(baseName);
        tickUserAction(fixture);
    }

    // At ACT4 the LMB hold is the melee barrage; Nail Mode puts the nail shot on it.
    static void nailMode(GameTestHelper helper, TuskFixture fixture) {
        click(fixture, "tusk_nail_mode");
        helper.assertTrue(TuskAddon.state(fixture.owner).isNailMode(), "Could not enter ACT4 Nail Mode");
    }

    static void tickUserAction(TuskFixture fixture) {
        LivingComponentAction.getComponent(fixture.owner, PowerClass.STAND).tick();
    }

    static void fire(GameTestHelper helper, TuskFixture fixture, int ticks) {
        charge(helper, fixture, ticks);
        release(fixture);
    }

    static void charge(GameTestHelper helper, TuskFixture fixture, int ticks) {
        var action = pressHold(helper, fixture, "tusk_barrage");
        for (int tick = 0; tick < ticks; tick++) {
            helper.assertTrue(AbilityInput.getHeldAction(fixture.owner, PowerClass.STAND) == action,
                    "The nail shot stopped before held tick " + (tick + 1));
            tickUserAction(fixture);
        }
        helper.assertTrue(action.getPhaseTick() == ticks,
                "The nail shot did not record " + ticks + " held ticks: " + action.getPhaseTick());
    }

    static void release(TuskFixture fixture) {
        AbilityInput.keyRelease(INPUT_KEY, fixture.owner);
    }

    private static EntityActionInstance pressHold(GameTestHelper helper, TuskFixture fixture, String baseName) {
        var base = fixture.power().getAbility(baseName);
        var checked = resolved(fixture, baseName);
        helper.assertTrue(base != null && checked != null
                        && AbilityInput.withConditionCheck(checked, fixture.owner, InputMethod.HOLD),
                "The HOLD preflight refused " + baseName);
        var input = new FriendlyByteBuf(Unpooled.buffer());
        try {
            AbilityInput.keyPress(INPUT_KEY, checked.ability, fixture.owner, input, InputMethod.HOLD,
                    0.0F, BufferingState.clickCanBuffer(), base.abilityId);
        } finally {
            input.release();
        }
        var action = AbilityInput.getHeldAction(fixture.owner, PowerClass.STAND);
        helper.assertTrue(action != null && action.ability == checked.ability, "HOLD did not start " + baseName);
        return action;
    }

    static String hotbarClick(TuskFixture fixture, String baseName) {
        var scheme = fixture.power().getPowerType().makeDefaultControlSchemeTemplate();
        var slot = scheme.groups.values().stream()
                .flatMap(group -> group.hotbars.stream())
                .flatMap(hotbar -> hotbar.slots.stream())
                .filter(binds -> baseName.equals(binds.getOrDefault(null, Map.of()).get(InputMethod.CLICK)))
                .findFirst().orElseThrow();
        var modifier = StandManualInput.isShiftHeld(fixture.owner) ? InputKey.Modifier.SHIFT : null;
        return slot.getOrDefault(modifier, Map.of()).get(InputMethod.CLICK);
    }

    static AbilityConditionCheck resolved(TuskFixture fixture, String baseName) {
        var power = fixture.power();
        var available = power.updateAvailableMoves();
        available.update(power, power.getMoveset());
        return available.getContextVariationContainer(baseName);
    }

    private static void assertResolved(GameTestHelper helper, TuskFixture fixture, String baseName, String name) {
        var checked = resolved(fixture, baseName);
        helper.assertTrue(checked != null && checked.ability == fixture.power().getAbility(name),
                baseName + " must resolve to " + name + " for ACT index " + TuskAddon.act(fixture.owner)
                        + ", got " + (checked == null ? "unavailable" : checked.ability.name()));
    }

    /** Its user does it, and it asks for the Stand: the key calls that in the same press (the core's StandCalledByPress). */
    @GameTest(template = "empty", batch = "tusk_called_by_key", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailModeCallsTheStandInOnePress(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = summon(helper, "TuskCalled", TuskAddon.ACT_4, TuskAddon.ACT_4);
            var state = TuskAddon.state(fixture.owner);
            TuskAddon.TUSK.get().forceUnsummon(fixture.owner, fixture.power());
            helper.assertTrue(!fixture.power().isSummoned() && !state.isNailMode(), "Setup: Tusk is not away");
            var move = fixture.power().getAbility("tusk_nail_mode");
            fixture.power().recomputeAvailableMoves();
            var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), fixture.level.registryAccess());
            try {
                ServerboundCustomPayloadPacket.STREAM_CODEC.encode(wire, new ServerboundCustomPayloadPacket(
                        ClAbilityInputPacket.keyPress(INPUT_KEY, 1, fixture.owner, move, InputEventType.PRESS_CLICK, 0)));
                NetworkRegistry.handleModdedPayload(fixture.owner.connection, ServerboundCustomPayloadPacket.STREAM_CODEC.decode(wire));
            } finally {
                wire.release();
            }
            helper.assertTrue(fixture.power().isSummoned() && fixture.stand().isAddedToLevel(), "The key did not call Tusk");
            for (int tick = 0; tick < 5 && !state.isNailMode(); tick++) {
                tickUserAction(fixture);
            }
            helper.assertTrue(state.isNailMode(), "The key called Tusk and did nothing else");
            helper.succeed();
        });
    }

    static List<? extends NailEntity> nails(TuskFixture fixture) {
        return fixture.level.getEntities(TuskAddon.NAIL_ENTITY.get(), nail -> nail.getOwner() == fixture.owner);
    }
}
