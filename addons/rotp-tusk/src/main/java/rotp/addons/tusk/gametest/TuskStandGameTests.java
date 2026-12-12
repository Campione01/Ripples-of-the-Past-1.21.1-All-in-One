package rotp.addons.tusk.gametest;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskOpenActScreenPayload;
import rotp.addons.tusk.network.TuskSelectActPayload;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.power.ModStands;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskStandGameTests {
    private static final List<Holder<Attribute>> ACT_ATTRIBUTES = List.of(
            ModEntityAttributes.STAND_STRENGTH, ModEntityAttributes.STAND_SPEED,
            ModEntityAttributes.STAND_EFFECTIVE_RANGE, ModEntityAttributes.STAND_MAX_RANGE,
            ModEntityAttributes.STAND_DURABILITY, ModEntityAttributes.STAND_PRECISION);
    private static final int[][] ACT_STATS = {
        {3, 3, 2, 2, 12, 3},
        {5, 5, 5, 7, 10, 8},
        {7, 7, 5, 7, 7, 10},
        {18, 14, 8, 11, 16, 13}
    };

    private TuskStandGameTests() {}

    @GameTest(template = "empty", batch = "tusk_power_order")
    public static void registeredAct4PowerRanksBetweenDiegoAndTheWorld(GameTestHelper helper) {
        double tusk = TuskAddon.TUSK.get().getStandStats().getBasePower();
        double world = ModStands.THE_WORLD.get().getStandStats().getBasePower();
        double platinum = ModStands.STAR_PLATINUM.get().getStandStats().getBasePower();
        helper.assertTrue(tusk == 18 && world == 19 && platinum == 20 && tusk < world && world < platinum,
                "Expected ACT4 < The World < Star Platinum, got " + tusk + ", " + world + ", " + platinum);
        if (ModList.get().isLoaded("rotp_theworld") || Boolean.getBoolean("tusk.requireDiego")) {
            var diego = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.parse("rotp_theworld:the_world"));
            helper.assertTrue(diego != null, "Diego's The World is missing from the Stand registry");
            double power = diego.getStandStats().getBasePower();
            helper.assertTrue(power == 16 && power < tusk, "Expected Diego's The World at 16 below ACT4, got " + power);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "tusk_projection_name")
    public static void holeBodyUsesTheTranslatedStandName(GameTestHelper helper) {
        var projection = TuskAddon.HOLE_BODY_ENTITY.get().create(helper.getLevel());
        helper.assertTrue(projection != null && projection.getName().equals(TuskAddon.TUSK_ENTITY.get().getDescription()),
                "The ACT3 projection must use the localized Tusk name");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "tusk_b1_s1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void everyActSummonsTheOneTypeAtItsSize(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSize");
            fixture.giveTusk(3);
            fixture.restoreAct3Unlock();
            var state = TuskAddon.state(fixture.owner);
            for (int act = 0; act < 4; act++) {
                helper.assertTrue(state.selectAct(act), "Could not select ACT index " + act);
                var stand = fixture.summon();
                var standId = fixture.power().getStandInstance().map(StandInstance::getStandId).orElseThrow();
                helper.assertTrue(TuskAddon.id("tusk").equals(standId), "Wrong type at ACT index " + act + ": " + standId);
                helper.assertTrue(stand.getAct() == act, "Wrong summoned ACT index: " + stand.getAct());
                var box = stand.getBoundingBox();
                double scale = (act + 1) / 4.0;
                assertNear(helper, 0.7 * scale, box.getXsize(), "Width at ACT index " + act);
                assertNear(helper, 1.95 * scale, box.getYsize(), "Height at ACT index " + act);
                TuskAddon.TUSK.get().forceUnsummon(fixture.owner, fixture.power());
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void actStatsFollowTheAct(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskStats");
            fixture.giveTusk(3);
            fixture.restoreAct3Unlock();
            var state = TuskAddon.state(fixture.owner);
            var modifierId = TuskAddon.id("act_stats");
            // ACT1 begins at its saved default. Give the production player tick time to apply it.
            helper.runAfterDelay(1, () -> {
                fixture.tickPlayer();
                for (int act = 0; act < ACT_STATS.length; act++) {
                    helper.assertTrue(state.selectAct(act), "Could not select ACT index " + act);
                    for (int stat = 0; stat < ACT_ATTRIBUTES.size(); stat++) {
                        Holder<Attribute> attribute = ACT_ATTRIBUTES.get(stat);
                        assertNear(helper, ACT_STATS[act][stat], fixture.owner.getAttributeValue(attribute),
                                attribute.value().getDescriptionId() + " at ACT index " + act);
                    }
                }
                // Clear an ACT with nonzero modifiers so this checks that removal really occurs.
                helper.assertTrue(state.selectAct(1), "Could not select ACT2 before clearing the stand");

                for (var attribute : ACT_ATTRIBUTES) {
                    helper.assertTrue(fixture.owner.getAttribute(attribute).getModifier(modifierId) != null,
                            "Expected the ACT2 modifier on " + attribute.value().getDescriptionId());
                }
                var result = StandPowerTransitions.clear(fixture.power(),
                        new StandPowerTransitions.TransitionContext(TuskAddon.id("gametest_clear"), fixture.owner));
                helper.assertTrue(result.status() == StandPowerTransitions.Status.APPLIED,
                        "Could not clear Tusk: " + result.status());
            });
            helper.runAfterDelay(2, () -> {
                fixture.tickPlayer();
                for (var attribute : ACT_ATTRIBUTES) {
                    helper.assertTrue(fixture.owner.getAttribute(attribute).getModifier(modifierId) == null,
                            "Stale ACT modifier on " + attribute.value().getDescriptionId());
                }
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void actChangeWhileSummonedReturnsAndResummons(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskRecast");
            fixture.giveTusk(3);
            var old = fixture.summon();
            var state = TuskAddon.state(fixture.owner);
            helper.assertTrue(old.getAct() == 0, "The initial stand must be ACT1");
            helper.assertTrue(state.requestAct(3), "ACT4 request was refused");
            helper.assertTrue(state.isChangingAct() && state.getPendingAct() == 3, "ACT4 was not pending during recall");
            var action = old.getCurStandAction();
            helper.assertTrue(old.isBeingRetracted()
                            || action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get(),
                    "The original ACT1 did not start returning");
            for (int tick = 1; tick < 200; tick++) {
                helper.runAfterDelay(tick, fixture::tickPlayer);
            }
            helper.runAfterDelay(200, () -> {
                fixture.tickPlayer();
                var replacement = fixture.stand();
                helper.assertTrue(old.isRemoved() && replacement != old,
                        "ACT4 did not replace the returning ACT1 within 200 ticks");
                helper.assertTrue(replacement.getAct() == 3 && !state.isChangingAct() && state.getPendingAct() == -1,
                        "The replacement must be ACT4 with no remaining ACT change");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void actBeyondResolveIsRefused(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskResolve");
            fixture.giveTusk(1);
            var state = TuskAddon.state(fixture.owner);
            helper.assertTrue(!state.requestAct(2) && state.getAct() == 0, "Resolve 1 must refuse ACT3 and keep ACT1");
            helper.assertTrue(state.requestAct(1), "Resolve 1 must allow ACT2");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void actChangeWhileUnsummonedSummons(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSummon");
            fixture.giveTusk(2);
            fixture.restoreAct3Unlock();
            helper.assertTrue(!fixture.power().isSummoned(), "Tusk must start unsummoned");
            helper.assertTrue(TuskAddon.state(fixture.owner).requestAct(2), "ACT3 request was refused");
            helper.runAfterDelay(5, () -> {
                helper.assertTrue(fixture.stand().getAct() == 2, "Tusk did not summon as ACT3 within five ticks");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s6", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4OnlyAbilitiesHideBelowAct4(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskVisibility");
            fixture.giveTusk(3);
            fixture.restoreAct3Unlock();
            var stand = fixture.summon();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            helper.runAfterDelay(2, () -> {
                var state = TuskAddon.state(fixture.owner);
                for (int act = 0; act < 4; act++) {
                    helper.assertTrue(state.selectAct(act), "Could not select ACT index " + act);
                    var abilities = fixture.power().updateAvailableMoves();
                    abilities.update(fixture.power(), fixture.power().getMoveset());
                    helper.assertTrue((abilities.getContextVariation("tusk_hole_recall") != null) == (act == TuskAddon.ACT_3),
                            "Recall must appear only on ACT3");
                    if (act < 3) {
                        helper.assertTrue(abilities.getContextVariation("tusk_heavy_punch") == fixture.power().getAbility("tusk_nail_air_slash_charge")
                                        && abilities.getContextVariation("guard") == fixture.power().getAbility("tusk_nail_air_slash"),
                                "Right click and hold must map to scatter and stream below ACT4");
                        for (String name : List.of("tusk_uppercut", "grab", "heavy_charged", "tusk_nail_mode")) {
                            helper.assertTrue(!abilities.inMovesetAndCanBeUsed.containsKey(name),
                                    name + " is usable at ACT index " + act);
                            helper.assertTrue(abilities.getContextVariationContainer(name) == null,
                                    name + " is visible at ACT index " + act);
                        }
                    }
                    else {
                        for (String name : List.of("tusk_heavy_punch", "guard")) {
                            helper.assertTrue(abilities.inMovesetAndCanBeUsed.containsKey(name), name + " is unusable at ACT4: " + abilities.getConditionCheck(name));
                        }
                    }
                }
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s7", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4PunchLandsWithTheAct4Strength(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskPunch");
            fixture.giveTusk(3);
            var state = TuskAddon.state(fixture.owner);
            helper.assertTrue(state.selectAct(3), "Could not select ACT4");
            var stand = fixture.summon();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            var target = fixture.spawnStillZombie(fixture.feet.add(0, 0, 2));
            float before = target.getHealth();
            helper.runAfterDelay(2, () -> {
                assertNear(helper, 18, stand.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue(), "ACT4 strength");
                var aim = new ActionTarget(target);
                LivingComponentAction.getComponent(fixture.owner).entityAim.setTarget(aim);
                LivingComponentAction.getComponent(stand).entityAim.setTarget(aim);
                fixture.click("tusk_punch");
            });
            helper.runAfterDelay(27, () -> {
                helper.assertTrue(target.getHealth() < before, "The production Tusk punch missed the zombie");
                helper.assertTrue(state.selectAct(0), "Could not select ACT1");
            });
            helper.runAfterDelay(29, () -> {
                assertNear(helper, 3, stand.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue(), "ACT1 strength");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s8", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void selectActOpensTheScreenAndThePayloadSwitches(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskPayload");
            fixture.giveTusk(1);
            fixture.drainForPayload(TuskOpenActScreenPayload.class);
            fixture.click("tusk_select_act");
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(fixture.drainForPayload(TuskOpenActScreenPayload.class),
                        "ACT selection did not send the screen-open payload");
                var select = new TuskSelectActPayload(1);
                TuskSelectActPayload.handle(select, new ServerPayloadContext(fixture.owner.connection, select.type().id()));
            });
            helper.runAfterDelay(7, () -> {
                helper.assertTrue(TuskAddon.act(fixture.owner) == 1, "The selection payload did not switch to ACT2");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b1_s9", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void actAndCooldownsSurviveRespawn(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskRespawn");
            fixture.giveTusk(2);
            fixture.restoreAct3Unlock();
            var state = TuskAddon.state(fixture.owner);
            helper.assertTrue(state.selectAct(2), "Could not select ACT3");
            var saved = state.toNBT();
            int[] cooldowns = new int[10];
            cooldowns[0] = 100;
            saved.putIntArray("NailCooldowns", cooldowns);
            saved.putIntArray("NailCooldownLengths", cooldowns);
            state.fromNBT(saved);
            var original = fixture.owner;
            fixture.respawn();
            helper.assertTrue(fixture.owner != original && fixture.owner.getUUID().equals(original.getUUID()),
                    "The mock respawn must replace the player and preserve its identity");
            helper.runAfterDelay(1, () -> {
                var respawned = TuskAddon.state(fixture.owner);
                helper.assertTrue(respawned.getAct() == 2, "Respawn lost the saved ACT3");
                int[] retained = respawned.toNBT().getIntArray("NailCooldowns");
                helper.assertTrue(retained.length == 10 && retained[0] > 0 && retained[0] <= 100,
                        "Respawn lost the slot 0 cooldown: " + (retained.length == 0 ? "<missing>" : retained[0]));
                helper.succeed();
            });
        });
    }

    private static void assertNear(GameTestHelper helper, double expected, double value, String message) {
        helper.assertTrue(Math.abs(expected - value) <= 1.0E-4, message + " expected " + expected + ", got " + value);
    }
}
