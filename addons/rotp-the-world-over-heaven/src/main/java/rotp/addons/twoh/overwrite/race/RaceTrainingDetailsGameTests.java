package rotp.addons.twoh.overwrite.race;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads.Details;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceStageOneGameTests.Fixture;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.TrainableAbility;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceTrainingDetailsGameTests {
    private RaceTrainingDetailsGameTests() {}

    @GameTest(template = "empty")
    public static void a57DetailsReadsTheTrainingOfEveryPowerHeld(GameTestHelper helper) {
        try (var player = new Fixture(helper, "A57CurrentTraining")) {
            var hamonId = ModPlayerPowers.HAMON.get().getId();
            var vampireId = ModPlayerPowers.VAMPIRISM.get().getId();
            var pillarId = ModPlayerPowers.PILLAR_MAN.get().getId();
            player.body().setPowerType(ModPlayerPowers.HAMON.get());
            var hamon = player.body().getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            hamon.setBreathingLevel(66.5F);
            hamon.setHamonStatPoints(HamonStat.STRENGTH, HamonData.pointsAtLevel(24), true, true);
            hamon.setHamonStatPoints(HamonStat.CONTROL, HamonData.pointsAtLevel(19), true, true);
            var stats = Map.of(Field.BREATHING, 66.5D, Field.STRENGTH, 24D, Field.CONTROL, 19D);
            helper.assertTrue(roundTrip(helper, RaceJobs.view(player, player)).trainings().equals(Map.of(hamonId, stats)),
                    "A57_DETAILS_HAMON: current strength, control or fractional breathing was missing");

            player.body().setPowerType(ModPlayerPowers.VAMPIRISM.get());
            var vampire = player.body().getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow();
            helper.assertTrue(RaceJobs.view(player, player).trainings().get(vampireId).equals(Map.of(Field.FULL_POWER, 0D)),
                    "A57_DETAILS_VAMPIRE: the entry vampire tier was missing");
            vampire.setVampireFullPower(true, player);
            helper.assertTrue(RaceJobs.view(player, player).trainings().get(vampireId).equals(Map.of(Field.FULL_POWER, 1D)),
                    "A57_DETAILS_VAMPIRE: the new vampire tier was stale");

            player.body().setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            var pillar = player.body().getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
            pillar.setEvolutionStage(3, player);
            pillar.setMode(PillarmanMode.WIND, player);
            var all = roundTrip(helper, RaceJobs.view(player, player));
            helper.assertTrue(all.trainings().get(pillarId)
                            .equals(Map.of(Field.STAGE, 3D, Field.MODE, (double) PillarmanMode.WIND.ordinal())),
                    "A57_DETAILS_PILLAR: the current stage or mode was wrong");
            helper.assertValueEqual(all.held(), List.of(hamonId, vampireId, pillarId), "The powers on the page");
            helper.assertValueEqual(all.current(), pillarId, "The main one on the page");
            helper.assertValueEqual(all.trainings().get(hamonId), stats, "Hamon beside the two others");

            if (ModList.get().isLoaded("rotp_spin")) {
                var spin = JojoRegistries.PLAYER_POWER_TYPES_REG.get(ResourceLocation.parse("rotp_spin:spin"));
                player.body().setPowerType(spin);
                var data = player.body().getCurTypeData();
                var tag = data.serializeNBT(player.registryAccess());
                tag.putInt("Lesson", 4);
                data.deserializeNBT(player.registryAccess(), tag);
                helper.assertTrue(RaceJobs.view(player, player).trainings().get(spin.getId()).equals(Map.of(Field.LESSON, 4D)),
                        "A57_DETAILS_SPIN: the current native lesson was missing");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57DetailsRoundTripsStandSlotsAndTheirOwnTraining(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        try (var player = new Fixture(helper, "A57StandDetails")) {
            var testType = TheWorldOverHeavenAddon.id("detail_slots_test");
            StandPower primary = PowerClass.STAND.attachGet(mob);
            StandPower extra;
            try (var ignored = StandUniqueness.override()) {
                primary.setStand(ModStands.THE_WORLD.get());
                helper.assertTrue(StandSlots.enable(mob, testType, 2), "Fixture could not enable extra Stand slots");
                extra = StandSlots.power(mob, 2);
                var context = new StandPowerTransitions.TransitionContext(testType, player);
                helper.assertTrue(StandPowerTransitions.insert(extra, new StandInstance(ModStands.STAR_PLATINUM.get()), context).applied(),
                        "Fixture could not insert a Stand in slot 2");
            }
            prepareTraining(primary, 13.5F, 0.25F);
            prepareTraining(extra, 47.5F, 0.75F);
            var snapshot = roundTrip(helper, RaceJobs.view(player, mob));
            var slots = snapshot.standSlots();
            helper.assertTrue(slots.stream().map(RaceJobs.StandTraining::slot).toList().equals(List.of(0, 2)),
                    "A57_DETAILS_SLOTS: the occupied extra slot was lost, the slot numbers changed, or an empty slot was sent");
            helper.assertTrue(slots.getFirst().power().equals(ModStands.THE_WORLD.getId()) && slots.getFirst().xp() == 13
                            && slots.getLast().power().equals(ModStands.STAR_PLATINUM.getId()) && slots.getLast().xp() == 47,
                    "A57_DETAILS_STAND_XP: the slots did not report their own Stand and XP");
            assertAbility(helper, slots.getFirst(), primary, 25);
            assertAbility(helper, slots.getLast(), extra, 75);

            var own = player.stand(ModStands.THE_WORLD.get());
            own.getCurTypeData().setResolveLevel(own, 2);
            float max = own.resolveCounter.getMaxResolveValue(own);
            helper.assertTrue(max > 0, "Fixture Stand did not have a resolve gauge");
            own.resolveCounter.setResolveValue(own, max / 2);
            var resolve = roundTrip(helper, RaceJobs.view(player, player)).standSlots().getFirst().resolve();
            helper.assertTrue(resolve != null && resolve.level() == 2 && Math.abs(resolve.gaugePercent() - 50) < 0.001,
                    "A57_DETAILS_RESOLVE: the native resolve level or gauge percentage did not reach the details payload");
            helper.assertTrue(RaceNativeValues.standTraining(mob).getLast().xp() == 47,
                    "A57_DETAILS_READ_ONLY: requesting the details changed the extra Stand progression");
        } finally {
            mob.discard();
        }
        helper.succeed();
    }

    /** This server has no looks, as a dedicated one: a move that is named by one must not be named here. */
    @GameTest(template = "empty")
    public static void theDetailsOfAStandWithoutATimeStopReachThePage(GameTestHelper helper) {
        try (var player = new Fixture(helper, "MoveDetails")) {
            player.stand(ModStands.MAGICIANS_RED.get());
            var moves = roundTrip(helper, RaceJobs.view(player, player)).standSlots().getFirst().abilities();
            helper.assertTrue(!moves.isEmpty() && moves.stream().allMatch(move -> move.timeStopTicks() == 0),
                    "The moves of Magician's Red: " + moves);
        }
        helper.succeed();
    }

    private static void prepareTraining(StandPower power, float xp, float ratio) {
        var data = power.getCurTypeData();
        data.setExp(xp, power);
        data._setSkillUnlocked("time_stop", true, false);
        float max = ((TrainableAbility) power.getAbility("time_stop")).getMaxTrainingPoints(power);
        data.setAbilityLearningProgressPoints("time_stop", max * ratio, max, power);
    }

    private static void assertAbility(GameTestHelper helper, RaceJobs.StandTraining slot, StandPower power, double percent) {
        var row = slot.abilities().stream().filter(ability -> ability.ability().equals("time_stop")).findFirst();
        helper.assertTrue(row.isPresent() && row.get().trainingKey().equals("time_stop")
                        && row.get().writable() && Math.abs(row.get().percent() - percent) < 0.001,
                "A57_DETAILS_ABILITY: the move's native training or writable key was wrong in slot " + slot.slot());
        helper.assertValueEqual(row.get().timeStopTicks(), TimeStopLearning.getTimeStopTicks(power, "time_stop"),
                "The ticks of the time stop in slot " + slot.slot());
    }

    static RaceJobs.TargetData roundTrip(GameTestHelper helper, RaceJobs.TargetData data) {
        var expected = new Details(SessionNonce.from(UUID.randomUUID()), new TargetRef(TargetKind.SELF, -1), data);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            Details.STREAM_CODEC.encode(buf, expected);
            var actual = Details.STREAM_CODEC.decode(buf);
            helper.assertTrue(actual.nonce().equals(expected.nonce()) && actual.target().equals(expected.target()) && !buf.isReadable(),
                    "A57_DETAILS_WIRE: pagination identifiers did not round-trip or bytes were left over");
            return actual.data();
        } finally {
            buf.release();
        }
    }
}
