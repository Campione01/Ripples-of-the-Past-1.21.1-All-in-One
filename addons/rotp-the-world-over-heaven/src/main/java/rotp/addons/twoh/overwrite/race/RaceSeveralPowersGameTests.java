package rotp.addons.twoh.overwrite.race;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.race.RaceChange.Order;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.RaceStageOneGameTests.Fixture;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

/** A change of race is one of the body: what somebody has learned is not touched, and an undo gives back exactly what went. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceSeveralPowersGameTests {
    private static final ResourceLocation HAMON = RaceChange.HAMON;
    private static final ResourceLocation VAMPIRE = RaceChange.VAMPIRE;
    private static final ResourceLocation PILLAR = RaceChange.PILLAR;
    private static final ResourceLocation ULTIMATE = RaceChange.ULTIMATE;
    private static final Set<ResourceLocation> SEVEN = Set.of(HAMON, VAMPIRE, PILLAR, ULTIMATE, RaceChange.ZOMBIE,
            ResourceLocation.parse("rotp_spin:spin"), ResourceLocation.parse("rotp_sp:speedwagon"));

    private RaceSeveralPowersGameTests() {}

    @GameTest(template = "empty")
    public static void humanTakesEveryBodyAndTheUndoGivesThemAllBack(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceEveryBody")) {
            actor.author();
            learnHamon(actor);
            turnPillar(actor);
            turnVampire(actor);
            actor.setHealth(7);
            var before = powers(actor);
            helper.assertTrue(RaceJobs.view(actor, actor).destinations().contains(RaceChange.HUMAN), "The page must offer to make him human");

            write(helper, actor, new Order(VAMPIRE, RaceChange.HUMAN));
            assertHolds(helper, actor, HAMON, HAMON);
            helper.assertValueEqual(powers(actor).get(HAMON), before.get(HAMON), "His Hamon as a human");
            helper.assertValueEqual(kept(actor), Set.of(VAMPIRE, PILLAR), "What is kept for him");
            helper.assertValueEqual(actor.getHealth(), 7F, "His health as a human");
            helper.assertTrue(!RaceJobs.view(actor, actor).destinations().contains(RaceChange.HUMAN), "The page offers to make a human human");
            var again = new Order(HAMON, RaceChange.HUMAN);
            helper.assertValueEqual(RaceChange.preview(actor, actor, again).code(), Code.NO_CHANGE, "To make a human human");

            undo(helper, actor);
            assertHolds(helper, actor, VAMPIRE, HAMON, VAMPIRE, PILLAR);
            helper.assertValueEqual(powers(actor), before, "His powers once it is undone");
            helper.assertValueEqual(kept(actor), Set.of(), "What is kept for him once it is undone");
            helper.assertValueEqual(actor.getHealth(), 7F, "His health once it is undone");
        }
        helper.succeed();
    }

    /** Between his look at the page and the write he may open the bar of another power. */
    @GameTest(template = "empty")
    public static void anotherBodyTakesTheOldOneAndLeavesHisHamon(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceNewBody")) {
            actor.author();
            learnHamon(actor);
            turnVampire(actor);
            var before = powers(actor);
            var order = new Order(VAMPIRE, PILLAR, false, 3, PillarmanMode.WIND);
            var quote = RaceChange.preview(actor, actor, order);
            actor.body().choosePower(ModPlayerPowers.HAMON.get());
            helper.assertValueEqual(RaceChange.release(actor, actor, order, quote), Code.OK, "What came of the Pillar Man");
            assertHolds(helper, actor, PILLAR, HAMON, PILLAR);
            var pillar = actor.body().getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
            helper.assertTrue(pillar.getEvolutionStage() == 3 && pillar.getMode() == PillarmanMode.WIND, "He is no Pillar Man of stage 3");
            helper.assertValueEqual(powers(actor).get(HAMON), before.get(HAMON), "His Hamon as a Pillar Man");

            undo(helper, actor);
            assertHolds(helper, actor, HAMON, HAMON, VAMPIRE);
            helper.assertValueEqual(powers(actor), before, "His powers once it is undone");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void whatIsLearnedComesBesideAndGoesWithTheUndo(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceLearned")) {
            actor.author();
            turnVampire(actor);
            var before = powers(actor);
            write(helper, actor, new Order(VAMPIRE, HAMON));
            assertHolds(helper, actor, HAMON, HAMON, VAMPIRE);
            write(helper, actor, new Order(HAMON, PILLAR));
            assertHolds(helper, actor, PILLAR, HAMON, PILLAR);
            undo(helper, actor);
            assertHolds(helper, actor, VAMPIRE, VAMPIRE);
            helper.assertValueEqual(powers(actor), before, "His powers once both are undone");
            helper.assertValueEqual(kept(actor), Set.of(HAMON, PILLAR), "What is kept for him of what was written");

            write(helper, actor, new Order(VAMPIRE, HAMON));
            actor.body().takePower(ModPlayerPowers.HAMON.get());
            helper.assertTrue(RaceArchives.get(actor.server).view(actor.getUUID()).rewrite().isEmpty()
                            && RaceChange.restore(actor, actor) == Code.OWNED_RECORD,
                    "The Hamon that was written is lost, and there is still something to undo");
            assertHolds(helper, actor, VAMPIRE, VAMPIRE);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void eachPowerCanBeTakenByItself(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceEachAlone")) {
            actor.author();
            learnHamon(actor);
            turnPillar(actor);
            turnVampire(actor);
            for (var race : RaceChange.destinations(actor)) {
                if (!RaceChange.HUMAN.equals(race)) actor.body().setPowerType(PlayerPowerType.fromId(race));
            }
            helper.assertValueEqual(Set.copyOf(RaceJobs.view(actor, actor).held()), SEVEN, "The powers on the page");
            for (var power : SEVEN) {
                var before = powers(actor);
                var main = RaceHeld.of(actor).main();
                var order = Order.taking(power, false);
                helper.assertValueEqual(RaceChange.preview(actor, actor, order).souls(), RacePricing.quote(actor, actor, 120, true), "The price of " + order);
                write(helper, actor, order);
                helper.assertValueEqual(powers(actor).keySet(), others(power), "What is left without " + power);
                helper.assertValueEqual(kept(actor), Set.of(power), "What is kept for him without " + power);
                undo(helper, actor);
                helper.assertValueEqual(powers(actor), before, "His powers once " + power + " is his again");
                helper.assertValueEqual(RaceHeld.of(actor).main(), main, "His main power once " + power + " is his again");
            }
            write(helper, actor, Order.taking(HAMON, false));
            learnHamon(actor);
            helper.assertValueEqual(RaceChange.restore(actor, actor), Code.OWNED_RECORD, "To give back the Hamon he has learned anew");
        }
        helper.succeed();
    }

    /** Each change stands on the one before, and the undo gives back what there was before the first. */
    @GameTest(template = "empty")
    public static void whatIsTakenBetweenTwoRacesComesBackWithThem(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceTakenBetween")) {
            actor.author();
            learnHamon(actor);
            turnVampire(actor);
            turnPillar(actor);
            var before = powers(actor);
            write(helper, actor, Order.taking(VAMPIRE, false));
            write(helper, actor, new Order(PILLAR, RaceChange.ZOMBIE));
            write(helper, actor, Order.taking(HAMON, false));
            assertHolds(helper, actor, RaceChange.ZOMBIE, RaceChange.ZOMBIE);
            write(helper, actor, Order.taking(RaceChange.ZOMBIE, false));
            assertHolds(helper, actor, null);
            undo(helper, actor);
            assertHolds(helper, actor, PILLAR, HAMON, VAMPIRE, PILLAR);
            helper.assertValueEqual(powers(actor), before, "His powers once all is undone");
        }
        helper.succeed();
    }

    /** The Ultimate Lifeform has Hamon of its own accord. The one a user had before is his again, and nobody else keeps any. */
    @GameTest(template = "empty")
    public static void theUltimateLifeformLeavesHamonAsItFoundIt(GameTestHelper helper) {
        if (!ModList.get().isLoaded("rotp_ul")) {
            helper.succeed();
            return;
        }
        try (Fixture user = new Fixture(helper, "RaceUltimateHamon"); Fixture other = new Fixture(helper, "RaceUltimateNone")) {
            learnHamon(user);
            for (var player : List.of(user, other)) {
                player.author();
                turnPillar(player);
                var before = powers(player);
                // Undone as it is, and after another change has taken the Ultimate Lifeform, or its Hamon.
                for (var then : List.of(new Order(PILLAR, ULTIMATE), new Order(ULTIMATE, RaceChange.HUMAN), Order.taking(HAMON, false),
                        Order.taking(ULTIMATE, false))) {
                    write(helper, player, new Order(PILLAR, ULTIMATE));
                    helper.assertValueEqual(powers(player).keySet(), Set.of(ULTIMATE, HAMON), "What the Ultimate Lifeform holds");
                    if (then.alone() || then.destination() == null) {
                        write(helper, player, then);
                        helper.assertValueEqual(powers(player).keySet(), HAMON.equals(then.expected()) ? Set.of(ULTIMATE)
                                : player == user ? Set.of(HAMON) : Set.of(), "What is left after " + then);
                    }
                    undo(helper, player);
                    helper.assertValueEqual(powers(player), before, "The powers of " + player.getScoreboardName() + " after " + then);
                }
            }
        }
        helper.succeed();
    }

    /** The Hamon that comes along with the Ultimate Lifeform is not his own, neither when his own was taken before nor after. */
    @GameTest(template = "empty")
    public static void theLentHamonIsNeverTakenForHisOwn(GameTestHelper helper) {
        if (!ModList.get().isLoaded("rotp_ul")) {
            helper.succeed();
            return;
        }
        try (Fixture user = new Fixture(helper, "RaceLentHamon"); Fixture other = new Fixture(helper, "RaceLentNone")) {
            user.author();
            learnHamon(user);
            var before = powers(user);
            write(helper, user, Order.taking(HAMON, false));
            write(helper, user, new Order(null, ULTIMATE));
            helper.assertValueEqual(powers(user).keySet(), Set.of(ULTIMATE, HAMON), "What the Ultimate Lifeform holds");
            undo(helper, user);
            helper.assertValueEqual(powers(user), before, "His powers with his Hamon taken before the Ultimate Lifeform came");

            write(helper, user, new Order(HAMON, ULTIMATE));
            write(helper, user, Order.taking(HAMON, false));
            write(helper, user, new Order(ULTIMATE, RaceChange.HUMAN));
            assertHolds(helper, user, null);
            undo(helper, user);
            helper.assertValueEqual(powers(user), before, "His powers with his Hamon taken from the Ultimate Lifeform");

            other.author();
            write(helper, other, new Order(null, ULTIMATE));
            write(helper, other, Order.taking(HAMON, false));
            write(helper, other, new Order(ULTIMATE, RaceChange.HUMAN));
            var undone = RaceChange.restore(other, other);
            assertHolds(helper, other, null);
            helper.assertValueEqual(undone, Code.OWNED_RECORD, "To undo what has left him as he was");
        }
        helper.succeed();
    }

    /** Every row of the page, written: what it says he will hold is what he holds. */
    @GameTest(template = "empty")
    public static void thePageSaysWhatWillBeLeft(GameTestHelper helper) {
        try (Fixture user = new Fixture(helper, "RaceLeftHamon"); Fixture other = new Fixture(helper, "RaceLeftNone");
                Fixture grown = new Fixture(helper, "RaceLeftGrown")) {
            learnHamon(user);
            for (var player : List.of(user, other)) {
                player.author();
                turnPillar(player);
                for (boolean ultimate : new boolean[] {false, true}) {
                    if (ultimate) write(helper, player, new Order(PILLAR, ULTIMATE));
                    var page = RaceJobs.view(player, player);
                    var rows = Stream.concat(page.held().stream().map(power -> Order.taking(power, false)),
                            page.destinations().stream().map(race -> new Order(page.current(), race))).toList();
                    for (var row : rows) {
                        if (ultimate && !RaceHeld.of(player).has(ULTIMATE)) write(helper, player, new Order(PILLAR, ULTIMATE));
                        writeAsThePageSays(helper, player, row);
                        undo(helper, player);
                    }
                }
            }
            // The Hamon of one who became it by himself is his own, and does not come back with that body.
            grown.author();
            grown.body().setPowerType(PlayerPowerType.fromId(ULTIMATE));
            writeAsThePageSays(helper, grown, Order.taking(ULTIMATE, false));
            assertHolds(helper, grown, HAMON, HAMON);
            writeAsThePageSays(helper, grown, Order.taking(HAMON, false));
            writeAsThePageSays(helper, grown, new Order(null, ULTIMATE));
            assertHolds(helper, grown, ULTIMATE, ULTIMATE);
        }
        helper.succeed();
    }

    private static void writeAsThePageSays(GameTestHelper helper, Fixture player, Order order) {
        var page = RaceTrainingDetailsGameTests.roundTrip(helper, RaceJobs.view(player, player));
        var going = order.alone() ? List.of(order.expected()) : RaceRule.outgoing(RaceHeld.of(player), order.destination());
        var said = RaceRule.after(page.held(), going, order.destination(), page.along());
        TwohSoulEnergy.set(player, 20_000);
        write(helper, player, order);
        helper.assertValueEqual(Set.copyOf(RaceHeld.of(player).types()), Set.copyOf(said), "What one with " + page.held() + " holds after " + order);
    }

    /** At the mark he was a vampire who knew Hamon, and he has been made human since. */
    @GameTest(template = "empty", batch = "race_several_powers_rewind", timeoutTicks = 180)
    public static void aRewindLeavesHimHumanWithHisHamon(GameTestHelper helper) {
        var level = helper.getLevel();
        var actor = new Fixture(helper, "RaceSeveralRewind");
        actor.author();
        var mob = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 2, 2, 1);
        TwohTestIsolation.of(helper).guard(mob);
        var id = mob.getUUID();
        var power = PowerClass.PLAYER_POWER.attachGet(mob);
        power.setPowerType(ModPlayerPowers.HAMON.get());
        power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
        var mark = WorldHistory.openWholeWorld(level.getServer(),
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("test_race_several_powers"), null)).session();
        helper.assertTrue(mark != null, "The fixture could not mark the world");
        boolean[] finished = {false};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(mark.state() == HistorySession.State.OPEN, "Waiting for the world's mark"))
                .thenExecute(() -> {
                    helper.assertTrue(OverwriteMarks.contact(actor, mob), "The fixture could not mark the villager");
                    var order = new Order(VAMPIRE, RaceChange.HUMAN);
                    helper.assertValueEqual(RaceChange.release(actor, mob, order, RaceChange.preview(actor, mob, order)), Code.OK,
                            "What came of the human");
                    WorldHistory.runAtSafePoint(level.getServer(), () -> finished[0] =
                            mark.prepareRewind(RewindRequest.EVERYTHING.leaving(actor.getUUID())).run());
                })
                .thenWaitUntil(() -> helper.assertTrue(finished[0], "Waiting for the rewind"))
                .thenExecute(() -> {
                    try {
                        var returned = (LivingEntity) level.getEntity(id);
                        helper.assertValueEqual(RaceHeld.of(returned).types(), List.of(HAMON), "What the villager holds after the rewind");
                        helper.assertTrue(OverwriteMarks.contact(actor, returned), "The fixture could not mark the villager again");
                        helper.assertValueEqual(RaceChange.restore(actor, returned), Code.OK, "What came of the undo");
                        helper.assertValueEqual(Set.copyOf(RaceHeld.of(returned).types()), Set.of(HAMON, VAMPIRE), "What the villager holds after the undo");
                    } finally {
                        mark.close();
                        var returned = level.getEntity(id);
                        if (returned != null) returned.discard();
                        actor.close();
                    }
                })
                .thenSucceed();
    }

    private static void learnHamon(Fixture player) {
        player.body().setPowerType(ModPlayerPowers.HAMON.get());
        var hamon = player.body().getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
        hamon.setHamonStatPoints(HamonStat.STRENGTH, HamonData.pointsAtLevel(20), true, true);
        hamon.setBreathingLevel(30);
    }

    private static void turnVampire(Fixture player) {
        player.body().setPowerType(ModPlayerPowers.VAMPIRISM.get());
        player.body().getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow().setVampireFullPower(true, player);
    }

    private static void turnPillar(Fixture player) {
        player.body().setPowerType(ModPlayerPowers.PILLAR_MAN.get());
        player.body().getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow().setEvolutionStage(3, player);
    }

    private static void write(GameTestHelper helper, Fixture author, Order order) {
        helper.assertValueEqual(RaceChange.release(author, author, order, RaceChange.preview(author, author, order)), Code.OK,
                "What came of " + order);
    }

    private static void undo(GameTestHelper helper, Fixture author) {
        helper.assertValueEqual(RaceChange.restore(author, author), Code.OK, "What came of the undo");
        helper.assertTrue(!RaceJobs.view(author, author).restores().contains(new RaceJobs.RestoreRace()), "There is more to undo");
    }

    /** @param main null when he is to hold nothing */
    private static void assertHolds(GameTestHelper helper, Fixture player, ResourceLocation main, ResourceLocation... powers) {
        var held = RaceHeld.of(player);
        helper.assertValueEqual(Set.copyOf(held.types()), Arrays.stream(powers).collect(Collectors.toSet()), "What he holds");
        helper.assertTrue(Objects.equals(held.main(), main), "His main power is " + held.main() + " and not " + main);
    }

    /** Each power he holds with all it keeps. */
    private static Map<ResourceLocation, CompoundTag> powers(Fixture player) {
        PlayerPower power = player.body();
        return power.heldTypes().stream().map(PlayerPowerType::getId).collect(Collectors.toMap(id -> id,
                id -> power.getDataForPowerType(id).serializeNBT(player.registryAccess())));
    }

    private static Set<ResourceLocation> others(ResourceLocation power) {
        return SEVEN.stream().filter(each -> !each.equals(power)).collect(Collectors.toSet());
    }

    private static Set<ResourceLocation> kept(Fixture player) {
        return RaceArchives.get(player.server).view(player.getUUID()).archived().keySet();
    }
}
