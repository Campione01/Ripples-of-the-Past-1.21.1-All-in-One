package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonConfig.EpitaphForm;
import rotp.addons.kingcrimson.KingCrimsonConfig.TestOverrides;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClip;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipSlowdown;
import rotp.addons.kingcrimson.epitaph.sandbox.FatedBeat;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.state.KingCrimsonFateEpitaph;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.powersystem.standpower.StandPower;

import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.ANOTHER_ADDON;
import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.BITES_THE_DUST;
import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.CAUSE;
import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.MADE_IN_HEAVEN;
import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.REQUIEM;
import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.effectPayload;
import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.health;

/**
 * When the Epitaph that comes ahead of a fate begins, and for whom (the owner, 2026-12-06; the lane's DECISIONS.md keeps his
 * words and the rules whole): a harmful node that names a King Crimson user, in the fate of Bites the Dust or of Made in
 * Heaven that runs in the core's ledger, brings his prediction 121 ticks before it comes due, for nothing, and erases nothing
 * for him. What 121 is is written out in the timing tests; here it is the number the owner's rule comes to, as the tests of
 * every other number of this feature write theirs. A prediction that could not begin then (he is busy, his passive is
 * not ready) begins as soon as it can, down to 81 ticks ahead of the node, which still leaves the shortest clip its second;
 * a node seen nearer than that brings none. None of the ledgers lets its node come due that would harm the test: each is
 * ended with it.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonFateEpitaphGameTests {
    private static final int LEAD = 121;
    private static final int LEAST = 81;

    private KingCrimsonFateEpitaphGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 110, batch = "kc_fate_epitaph_death")
    public static void aDeathNodeOfBitesTheDustBringsHisEpitaphAheadOfItByTheLeadOnce(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-death");
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() ->
                landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger.death(scene.user.getUUID(), 150, scene.cause()))));
        helper.runAfterDelay(2 + 90, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 1 && scene.shown.getFirst().at() == landing[0] + 150 - LEAD,
                    "his prediction did not begin once, " + LEAD + " ticks ahead of the death that comes due at game time "
                            + (landing[0] + 150) + " (the node is in its window for 40 ticks and is foretold once): " + scene.shown);
            scene.fixture.rule(scene.shown.stream().allMatch(seen -> seen.mode() == EpitaphMode.MANGA_CLIP),
                    "the prediction was not the manga clip that is the default form: " + scene.shown);
            scene.fixture.rule(scene.user.isAlive() && !scene.everErasing,
                    "the prediction alone erased time for him or he is dead: " + scene.erase());
            scene.fixture.finish("A death node of Bites the Dust brings the Epitaph a lead ahead, once");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 150, batch = "kc_fate_epitaph_harm")
    public static void anInjuryNodeAndAHarmfulEffectNodeBringItToo(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-harm");
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 140, 15.0F, 20.0F, scene.cause())
                .node(FateKinds.EFFECT_GAINED, scene.user.getUUID(), 240, effectPayload("minecraft:poison"), scene.cause()))));
        helper.runAfterDelay(2 + 130, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 140 - LEAD),
                    "an injury that comes due at tick 140 brought no prediction at tick " + (140 - LEAD) + ": " + scene.shown);
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 240 - LEAD),
                    "a poison put on him at tick 240 brought no prediction at tick " + (240 - LEAD) + ": " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 2, "the two nodes did not bring exactly two predictions: " + scene.shown);
            scene.fixture.finish("An injury and a harmful effect bring the Epitaph");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 130, batch = "kc_fate_epitaph_nothing")
    public static void aNodeThatDoesHimNoHarmOrNamesSomebodyElseBringsNothingForHim(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-nothing");
        ServerPlayer other = scene.joined("kc-fate-nothing-other", 7.5D, 4.5D);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .node(FateKinds.HELP, scene.user.getUUID(), 140, health(20.0F), scene.cause())
                .injury(other.getUUID(), 150, 15.0F, 20.0F, scene.cause())
                .node(FateKinds.EFFECT_GAINED, scene.user.getUUID(), 160, effectPayload("minecraft:speed"), scene.cause())
                .node(FateKinds.EFFECT_LOST, scene.user.getUUID(), 170, effectPayload("minecraft:poison"), scene.cause())
                .death(scene.user.getUUID(), 220, scene.cause()))));
        helper.runAfterDelay(2 + 110, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shownAt(landing[0], other, 150 - LEAD),
                    "the injury that names the other user brought him no prediction: " + scene.shown);
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 220 - LEAD),
                    "the death that names him brought him no prediction, the control of this test: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 2,
                    "a node that is no harm to him, or names the other user, brought him a prediction: " + scene.shown);
            scene.fixture.finish("Nodes that are no harm to him or name somebody else bring him nothing");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 150, batch = "kc_fate_epitaph_sources")
    public static void onlyTheFatesOfBitesTheDustAndMadeInHeavenBringIt(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-sources");
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            landing[0] = scene.now();
            scene.fate(REQUIEM, ledger -> ledger.injury(scene.user.getUUID(), 130, 15.0F, 20.0F, scene.cause()));
            scene.fate(KingCrimsonAddon.id("epitaph_clip"),
                    ledger -> ledger.injury(scene.user.getUUID(), 140, 15.0F, 20.0F, scene.cause()));
            scene.fate(MADE_IN_HEAVEN, ledger -> ledger.injury(scene.user.getUUID(), 170, 15.0F, 20.0F, scene.cause()));
            // the node of Bites the Dust is more than the reach of a prediction (181 ticks) behind the one of Made in Heaven,
            // which would otherwise take it into its own
            scene.fate(BITES_THE_DUST, ledger -> ledger.injury(scene.user.getUUID(), 240, 15.0F, 20.0F, scene.cause()));
            scene.fate(ANOTHER_ADDON, ledger -> ledger.injury(scene.user.getUUID(), 230, 15.0F, 20.0F, scene.cause()));
        }));
        helper.runAfterDelay(2 + 130, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 170 - LEAD),
                    "the fate of Made in Heaven brought no prediction: " + scene.shown);
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 240 - LEAD),
                    "the fate of Bites the Dust brought no prediction: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 2,
                    "a ledger of Requiem's, of Epitaph's own clip or of another add-on brought a prediction: " + scene.shown);
            scene.fixture.finish("Only the fates of Bites the Dust and Made in Heaven bring the Epitaph");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 170, batch = "kc_fate_epitaph_switch")
    public static void noEpitaphComesWhileThePassiveIsSwitchedOff(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-switch");
        long[] landing = new long[1];
        // the nodes are more than the reach of a prediction (181 ticks) apart from the first on, so that none is taken into it
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 130, 15.0F, 20.0F, scene.cause())
                .injury(scene.user.getUUID(), 200, 15.0F, 20.0F, scene.cause())
                .injury(scene.user.getUUID(), 260, 15.0F, 20.0F, scene.cause()))));
        // off from tick 70 to tick 125: the whole window of the node at 200 (ticks 79 to 119) is inside it
        helper.runAfterDelay(2 + 70, () -> KingCrimsonConfig.REFLEX_ERASE.set(false));
        helper.runAfterDelay(2 + 125, () -> KingCrimsonConfig.REFLEX_ERASE.set(true));
        helper.runAfterDelay(2 + 150, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 130 - LEAD),
                    "with the passive on, the injury at tick 130 brought no prediction: " + scene.shown);
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 260 - LEAD),
                    "with the passive on again, the injury at tick 260 brought no prediction: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 2,
                    "with the passive off for the whole window, the injury at tick 200 brought a prediction: " + scene.shown);
            scene.fixture.finish("No Epitaph comes while the passive is off");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fate_epitaph_locked")
    public static void noEpitaphComesToAUserWhoseSkillIsStillLocked(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-locked");
        ServerPlayer novice = scene.fixture.other("kc-fate-novice", 6.5D, 4.5D);
        StandPower novicePower = scene.fixture.base.kingCrimsonUnskilled(novice, 2);
        scene.watched.add(novice);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 140, 15.0F, 20.0F, scene.cause())
                .injury(novice.getUUID(), 140, 15.0F, 20.0F, scene.cause()))));
        helper.runAfterDelay(2 + 65, () -> scene.fixture.guarded(() -> {
            var reflex = novicePower.getAbility(rotp.addons.kingcrimson.state.KingCrimsonReflexErase.REFLEX);
            scene.fixture.rule(reflex != null && !reflex.isAbilityUnlocked(novicePower),
                    "Setup: the passive of the one at Resolve 2 is not locked");
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 140 - LEAD),
                    "the user who is ready was brought no prediction, the control of this test: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 1,
                    "a user whose passive is still locked was brought a prediction: " + scene.shown);
            scene.fixture.finish("No Epitaph comes where the passive is not his yet");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "kc_fate_epitaph_erasing")
    public static void noEpitaphComesWhileHeIsErasing(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-erasing");
        long[] landing = new long[1];
        // the second node is more than the reach of a prediction (181 ticks) behind the first, so that it is not taken into it
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 130, 15.0F, 20.0F, scene.cause())
                .injury(scene.user.getUUID(), 200, 15.0F, 20.0F, scene.cause()))));
        // his erase covers the whole window of the node at 200 (ticks 79 to 119)
        helper.runAfterDelay(2 + 60, () -> scene.fixture.guarded(() -> helper.assertTrue(
                KingCrimsonTemporalStateService.beginChargedTimeErase(scene.user, 100, false), "Setup: his erase did not begin")));
        helper.runAfterDelay(2 + 125, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(KingCrimsonEraseFixture.erasing(scene.user), "Setup: he is not erasing any longer");
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 130 - LEAD),
                    "before his erase the injury at tick 130 brought no prediction, the control of this test: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 1,
                    "while he erases the injury at tick 200 brought a prediction: " + scene.shown);
            scene.fixture.finish("No Epitaph comes while he is erasing");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 110, batch = "kc_fate_epitaph_cost")
    public static void theEpitaphThatComesCostsNoStaminaNoCooldownAndErasesNothingForHim(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-cost");
        scene.keepRunning();
        scene.quickRoom();
        float stamina = scene.power.getStamina();
        scene.fixture.rule(stamina == scene.power.getMaxStamina(), "Setup: his bar is not full");
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() ->
                landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger.injury(scene.user.getUUID(), 130, 15.0F, 20.0F, scene.cause()))));
        helper.runAfterDelay(2 + 90, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 130 - LEAD), "no prediction began: " + scene.shown);
            var decision = scene.shown.isEmpty() ? null : scene.shown.getFirst().session().decision();
            scene.fixture.rule(decision != null && !decision.clip().equals(EpitaphClip.NONE),
                    "the prediction decided no clip, so what it costs was not tried: " + (decision == null ? "no decision" : decision));
            scene.fixture.rule(EpitaphSessions.of(scene.user) == null,
                    "the prediction still runs, so its end and what it costs are not seen yet");
            scene.fixture.rule(scene.lowestStamina >= stamina, "the prediction cost stamina: his bar of " + stamina
                    + " fell to " + scene.lowestStamina);
            scene.fixture.rule(scene.longestCooldown == 0,
                    "the prediction set a cooldown of Epitaph, the reflex or the last chance: " + scene.longestCooldown + " ticks");
            scene.fixture.rule(!scene.everErasing, "the prediction erased time for him: " + scene.erase());
            scene.fixture.finish("The Epitaph that comes costs nothing and erases nothing");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 115, batch = "kc_fate_epitaph_form")
    public static void theFormOfTheEpitaphThatComesIsTheOneHeConfigured(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-form");
        scene.fixture.base.onClose(TestOverrides.form(EpitaphForm.FULL_PREDICTION));
        long[] landing = new long[1];
        // the second node is more than the reach of a prediction (181 ticks) behind the first, so that it is not taken into it
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 140, 15.0F, 20.0F, scene.cause())
                .injury(scene.user.getUUID(), 210, 15.0F, 20.0F, scene.cause()))));
        helper.runAfterDelay(2 + 60, () -> scene.fixture.base.onClose(TestOverrides.form(EpitaphForm.MANGA)));
        helper.runAfterDelay(2 + 95, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 2 && scene.shownAt(landing[0], scene.user, 140 - LEAD)
                            && scene.shownAt(landing[0], scene.user, 210 - LEAD),
                    "the two nodes did not bring a prediction each: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 2 && scene.shown.get(0).mode() != EpitaphMode.MANGA_CLIP,
                    "with the full prediction configured the first was not one: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 2 && scene.shown.get(1).mode() == EpitaphMode.MANGA_CLIP,
                    "with the manga clip configured the second was not one: " + scene.shown);
            scene.fixture.finish("The form of the Epitaph that comes follows the setting");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fate_epitaph_near")
    public static void aNodeNearerThanTheLeastLeadBringsNone(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-near");
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 60, 15.0F, 20.0F, scene.cause())
                .injury(scene.user.getUUID(), 75, 15.0F, 20.0F, scene.cause())
                .death(scene.user.getUUID(), 130, scene.cause()))));
        helper.runAfterDelay(2 + 50, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 130 - LEAD),
                    "the node that is far enough ahead brought no prediction, the control of this test: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 1,
                    "a node seen less than " + LEAST + " ticks ahead brought a prediction, which would leave him no second: "
                            + scene.shown);
            scene.fixture.finish("A node nearer than the least lead brings none");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 130, batch = "kc_fate_epitaph_late")
    public static void aPredictionThatCouldNotBeginAtTheLeadBeginsAsSoonAsItCanButNeverTooLate(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-late");
        scene.keepRunning();
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 170, 15.0F, 20.0F, scene.cause())
                .injury(scene.user.getUUID(), 200, 15.0F, 20.0F, scene.cause()))));
        // his passive is off from tick 40 to tick 100: the node at 170 has had its whole window (49 to 89) in it, the node
        // at 200 has its window (79 to 119) half in it
        helper.runAfterDelay(2 + 40, () -> KingCrimsonConfig.REFLEX_ERASE.set(false));
        helper.runAfterDelay(2 + 100, () -> KingCrimsonConfig.REFLEX_ERASE.set(true));
        helper.runAfterDelay(2 + 110, () -> scene.fixture.guarded(() -> {
            long began = scene.shownBetween(landing[0], scene.user, 99, 102);
            scene.fixture.rule(scene.shown.size() == 1 && began >= 0,
                    "the node at 200 did not bring one prediction as soon as his passive was on again, at tick 100: " + scene.shown);
            List<FatedBeat> script = scene.shown.isEmpty() ? List.of() : scene.shown.getFirst().session().room().script();
            scene.fixture.rule(script.size() == 1 && Math.abs(script.getFirst().at() - 100) <= 1,
                    "the prediction did not hold the node at 200 alone, 100 ticks ahead of it, the node at 170 being too near: "
                            + script.stream().map(FatedBeat::at).toList());
            scene.fixture.finish("A prediction that could not begin at the lead begins as soon as it can, and never too late");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fate_epitaph_shared")
    public static void nodesThatComeDueCloseTogetherShareOnePrediction(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-shared");
        scene.keepRunning();
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 100, 15.0F, 20.0F, scene.cause())
                .death(scene.user.getUUID(), 120, scene.cause()))));
        helper.runAfterDelay(2 + 10, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 1 && scene.shownBetween(landing[0], scene.user, 0, 2) >= 0,
                    "the two nodes within the span of one prediction did not bring exactly one, at once: " + scene.shown);
            List<Integer> ats = scene.shown.isEmpty() ? List.of()
                    : scene.shown.getFirst().session().room().script().stream().map(FatedBeat::at).toList();
            scene.fixture.rule(ats.size() == 2 && Math.abs(ats.get(0) - 100) <= 2 && Math.abs(ats.get(1) - 120) <= 2,
                    "the one prediction did not hold both nodes, at their ticks: " + ats);
            scene.fixture.finish("Nodes close together share one prediction");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 115, batch = "kc_fate_epitaph_busy_clip")
    public static void aClipThatStillPlaysHoldsItBackUntilItIsOver(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-busy-clip");
        scene.keepRunning();
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 180, 15.0F, 20.0F, scene.cause()))));
        // a clip of his plays from tick 55 for 25 ticks, in the window (59 to 99) of the node
        helper.runAfterDelay(2 + 55, () -> scene.fixture.guarded(() -> {
            EpitaphClipFates.holdMark(scene.user, Set.of(), 25);
            scene.fixture.rule(EpitaphClipFates.plays(scene.user), "Setup: his clip does not play");
        }));
        helper.runAfterDelay(2 + 95, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 1 && scene.shownBetween(landing[0], scene.user, 79, 82) >= 0,
                    "the prediction did not wait for his clip to be over, at tick 80, to begin: " + scene.shown);
            scene.fixture.finish("A clip that still plays holds the prediction back");
        }));
    }

    // What a creature does that he points at can wait, and what comes for him cannot: up to 40 ticks to decide and 61 to play
    // cover the whole window of a node, and it would never be foretold.
    @GameTest(template = "empty", timeoutTicks = 90, batch = "kc_fate_epitaph_busy_quiet")
    public static void aClipAboutTheOneHePointsAtGivesWayToIt(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-busy-quiet");
        scene.keepRunning();
        var cow = scene.fixture.mob(EntityType.COW, 8.5D, 2.5D);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 180, 15.0F, 20.0F, scene.cause()))));
        // his press is decided at tick 51 and its clip plays 21 ticks at the least, over the first of the window (59 to 99)
        var pressed = new rotp.addons.kingcrimson.epitaph.EpitaphSession[1];
        helper.runAfterDelay(2 + 50, () -> scene.fixture.guarded(() -> {
            pressed[0] = scene.fixture.pressAtFriend(cow);
            pressed[0].foreseeAll();
        }));
        helper.runAfterDelay(2 + 57, () -> scene.fixture.guarded(() -> {
            var decision = pressed[0].decision();
            var chosen = decision == null ? null : EpitaphClipChooser.chosen(decision.events(), decision.clip());
            helper.assertTrue(chosen != null && chosen.victim() == cow.getId() && EpitaphClipFates.plays(scene.user),
                    "Setup: no clip about the cow plays: " + pressed[0].clipSummary());
        }));
        helper.runAfterDelay(2 + 66, () -> scene.fixture.guarded(() -> {
            // his own press and the one that came by itself
            scene.fixture.rule(scene.shown.size() == 2 && scene.shown.getFirst().session() == pressed[0]
                            && scene.shownAt(landing[0], scene.user, 180 - LEAD),
                    "the prediction did not begin at the lead, at tick 59, while a clip about a cow played: " + scene.shown);
            scene.fixture.rule(KingCrimsonEraseFixture.listener(scene.user).payloads(EpitaphClipPayload.class).stream()
                            .anyMatch(told -> told.session() == pressed[0].id() && told.reason() == EpitaphClipPayload.Reason.CANCELLED)
                            && !EpitaphClipSlowdown.active(),
                    "the clip about the cow was not called off, or time is still slowed for it");
            scene.fixture.finish("A clip about the one he points at gives way to the prediction");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 110, batch = "kc_fate_epitaph_busy_session")
    public static void hisOwnPredictionThatStillRunsHoldsItBackUntilItIsOver(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-busy-session");
        scene.keepRunning();
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 180, 15.0F, 20.0F, scene.cause()))));
        // his own press at tick 20 runs its 40 ticks and is decided at tick 60, in the window (59 to 99) of the node
        helper.runAfterDelay(2 + 20, () -> scene.fixture.guarded(() -> scene.fixture.pressAtFriend(null)));
        helper.runAfterDelay(2 + 90, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 2 && scene.shownBetween(landing[0], scene.user, 60, 64) >= 0,
                    "the prediction did not begin as his own ended, at tick 60: " + scene.shown);
            scene.fixture.finish("His own prediction that still runs holds the prediction back");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_fate_epitaph_creative")
    public static void noDeathOrInjuryIsForetoldToAPlayerInCreativeModeButAnEffectIs(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-creative");
        scene.user.setGameMode(GameType.CREATIVE);
        scene.fixture.base.onClose(() -> scene.user.setGameMode(GameType.SURVIVAL));
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .death(scene.user.getUUID(), 130, scene.cause())
                .injury(scene.user.getUUID(), 170, 15.0F, 20.0F, scene.cause())
                .node(FateKinds.EFFECT_GAINED, scene.user.getUUID(), 210, effectPayload("minecraft:poison"), scene.cause()))));
        helper.runAfterDelay(2 + 100, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.user.isCreative(), "Setup: he is not in creative mode");
            scene.fixture.rule(scene.shownAt(landing[0], scene.user, 210 - LEAD),
                    "the poison put on him in creative mode brought no prediction, the control of this test: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 1,
                    "a death or an injury that the core voids for a player in creative mode brought a prediction: " + scene.shown);
            scene.fixture.finish("A death or an injury is not foretold to a player in creative mode");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_fate_epitaph_moment")
    public static void theNodesOfAWindowAreThoseThatComeDueWithinItAndNoOthers(GameTestHelper helper) {
        UUID subject = UUID.randomUUID();
        FateCause cause = FateCause.ofAbility(CAUSE);
        Ledger ledger = Ledger.builder(BITES_THE_DUST)
                .death(subject, 25, cause)
                .death(subject, 10, cause)
                .death(subject, 40, cause)
                .injury(subject, 20, 15.0F, 20.0F, cause)
                .death(subject, 20, cause)
                .build();
        List<FateNode> nodes = ledger.nodes();
        List<String> broken = new ArrayList<>();
        int[][] asked = {{-5, -1}, {0, 9}, {10, 10}, {11, 19}, {20, 20}, {10, 25}, {26, 39}, {40, 41}, {-5, 100}, {41, 100}, {25, 20}};
        List<List<Integer>> expected = List.of(List.of(), List.of(), List.of(10), List.of(), List.of(20, 20),
                List.of(10, 20, 20, 25), List.of(), List.of(40), List.of(10, 20, 20, 25, 40), List.of(), List.of());
        for (int index = 0; index < asked.length; index++) {
            List<Integer> found = KingCrimsonFateEpitaph.nodesBetween(nodes, asked[index][0], asked[index][1]).stream()
                    .map(FateNode::offset).toList();
            if (!found.equals(expected.get(index))) {
                broken.add("from " + asked[index][0] + " to " + asked[index][1] + " came " + found + ", not " + expected.get(index));
            }
        }
        // the window of a prediction at offset 7: nodes from 7 + 81 through 7 + 121, both included
        Ledger around = Ledger.builder(BITES_THE_DUST)
                .death(subject, 7 + LEAST - 1, cause).death(subject, 7 + LEAST, cause)
                .death(subject, 7 + LEAD, cause).death(subject, 7 + LEAD + 1, cause)
                .build();
        List<Integer> window = KingCrimsonFateEpitaph.nodesBetween(around.nodes(), 7 + KingCrimsonFateEpitaph.LEAST_LEAD_TICKS,
                7 + KingCrimsonFateEpitaph.LEAD_TICKS).stream().map(FateNode::offset).toList();
        if (!window.equals(List.of(7 + LEAST, 7 + LEAD))) {
            broken.add("the window of the lead holds " + window + ", not the nodes " + (7 + LEAST) + " and " + (7 + LEAD));
        }
        helper.assertTrue(broken.isEmpty(), "The nodes that come due within a window: " + String.join("; ", broken));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_fate_epitaph_letgo_early")
    public static void aNodeOfAPlayerTheFateLetGoBeforeItsWindowOpensBringsNoPrediction(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-letgo-early");
        ServerPlayer other = scene.joined("kc-fate-letgo-early-other", 7.5D, 4.5D);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 140, 15.0F, 20.0F, scene.cause())
                .injury(other.getUUID(), 140, 15.0F, 20.0F, scene.cause()))));
        // an erase of his in the loop lets him go from the rest of that fate, as Bites the Dust tells the core, 14 ticks
        // before the window of his node opens (tick 19)
        helper.runAfterDelay(2 + 5, () -> scene.fixture.guarded(() -> scene.lastFate.exempt(scene.user.getUUID(), CAUSE)));
        helper.runAfterDelay(2 + 40, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.lastFate.isExempt(scene.user.getUUID()) && !scene.lastFate.isExempt(other.getUUID()),
                    "Setup: the fate did not let him go alone");
            scene.fixture.rule(scene.shownAt(landing[0], other, 140 - LEAD),
                    "the node of the other user, whom the fate did not let go, brought no prediction, the control of this test: "
                            + scene.shown);
            scene.fixture.rule(scene.shown.size() == 1,
                    "a node of a player the fate had let go, which will not come, brought a prediction: " + scene.shown);
            scene.fixture.finish("A node of a player the fate let go brings no prediction");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fate_epitaph_letgo_inside")
    public static void aNodeOfAPlayerTheFateLetGoInsideItsWindowBeforeItsPredictionBeganBringsNone(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-letgo-inside");
        ServerPlayer other = scene.joined("kc-fate-letgo-inside-other", 7.5D, 4.5D);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 150, 15.0F, 20.0F, scene.cause())
                .injury(other.getUUID(), 150, 15.0F, 20.0F, scene.cause()))));
        // the window of the nodes at 150 is ticks 29 to 69: the passive is off from tick 25 to tick 45, so that no
        // prediction begins in its first part, and he is let go at tick 35, inside it
        helper.runAfterDelay(2 + 25, () -> KingCrimsonConfig.REFLEX_ERASE.set(false));
        helper.runAfterDelay(2 + 35, () -> scene.fixture.guarded(() -> scene.lastFate.exempt(scene.user.getUUID(), CAUSE)));
        helper.runAfterDelay(2 + 45, () -> KingCrimsonConfig.REFLEX_ERASE.set(true));
        helper.runAfterDelay(2 + 60, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.lastFate.isExempt(scene.user.getUUID()), "Setup: the fate did not let him go");
            scene.fixture.rule(scene.shownBetween(landing[0], other, 45, 48) >= 0,
                    "the node of the other user did not bring his prediction as soon as the passive was on again, at tick 45, the control"
                            + " of this test: " + scene.shown);
            scene.fixture.rule(scene.shown.size() == 1,
                    "a node of a player the fate let go inside its window brought a prediction when the passive was on again: "
                            + scene.shown);
            scene.fixture.finish("A node of a player the fate let go inside its window brings none");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fate_epitaph_letgo_after")
    public static void aPredictionThatBeganIsKeptWhenItsPlayerIsLetGoAfterwards(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-letgo-after");
        scene.decideAfter(EpitaphClip.DECIDE_DEADLINE_TICKS);
        ServerPlayer other = scene.joined("kc-fate-letgo-after-other", 7.5D, 4.5D);
        long[] landing = new long[1];
        // the fate keeps a node of somebody else far ahead, so that it still runs for him to be let go of
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 140, 15.0F, 20.0F, scene.cause())
                .injury(other.getUUID(), 300, 15.0F, 20.0F, scene.cause()))));
        // the prediction begins at tick 19 and is decided 40 ticks after; he is let go 10 ticks into it
        helper.runAfterDelay(2 + 29, () -> scene.fixture.guarded(() -> scene.lastFate.exempt(scene.user.getUUID(), CAUSE)));
        helper.runAfterDelay(2 + 19 + EpitaphClip.DECIDE_DEADLINE_TICKS + 6, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.lastFate.isExempt(scene.user.getUUID()), "Setup: the fate did not let him go");
            scene.fixture.rule(scene.shown.size() == 1 && scene.shownAt(landing[0], scene.user, 140 - LEAD),
                    "the node did not bring one prediction at the lead: " + scene.shown);
            var session = scene.shown.isEmpty() ? null : scene.shown.getFirst().session();
            var decision = session == null ? null : session.decision();
            scene.fixture.rule(decision != null && !decision.clip().equals(EpitaphClip.NONE) && session.endedAs() == EpitaphEnd.COMPLETE,
                    "the prediction that began was not carried on to its clip when he was let go after it: "
                            + (session == null ? "none began" : session.endedAs() + ", " + (decision == null ? "no decision" : decision)));
            scene.fixture.finish("A prediction that began stays when its player is let go");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 125, batch = "kc_fate_epitaph_after")
    public static void aNodeJustAfterAnotherIsForetoldWithItWhenItWouldLeaveTheWindowBeforeAnotherPredictionCouldBegin(
            GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-after");
        // Epitaph's worst case: the prediction decides 40 ticks after it began and its clip plays on past the time the
        // window of the second node is open
        scene.decideAfter(EpitaphClip.DECIDE_DEADLINE_TICKS);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 125, 15.0F, 20.0F, scene.cause())
                .death(scene.user.getUUID(), 135, scene.cause()))));
        // the injury is alone in the window from tick 4, 121 ahead; the death is 131 ahead then, and would be less than
        // 81 ahead (the least lead) before the prediction and its clip are over, at tick 65 at the soonest
        helper.runAfterDelay(2 + 110, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 1 && scene.shownBetween(landing[0], scene.user, 3, 6) >= 0,
                    "the injury did not bring one prediction as it entered the window: " + scene.shown);
            var session = scene.shown.isEmpty() ? null : scene.shown.getFirst().session();
            List<FatedBeat> script = session == null ? List.of() : session.room().script();
            List<Integer> ats = script.stream().map(FatedBeat::at).toList();
            scene.fixture.rule(ats.size() == 2 && Math.abs(ats.get(0) - 121) <= 2 && Math.abs(ats.get(1) - 131) <= 2,
                    "the death 10 ticks after the injury was not in the script of the prediction the injury began: " + ats);
            var decision = session == null ? null : session.decision();
            scene.fixture.rule(decision != null && ats.size() == 2 && decision.clip().peak() == ats.get(1),
                    "the clip is not about the death, which outranks the injury: " + (decision == null ? "no decision" : decision.clip())
                            + " for the script " + ats);
            scene.fixture.finish("A node just after another is foretold with it");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_fate_epitaph_after_quick")
    public static void aNodeForetoldWithAnotherIsNotForetoldAgainWhenTheClipIsOver(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-after-quick");
        scene.keepRunning();
        scene.quickRoom();
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 100, 15.0F, 20.0F, scene.cause())
                .death(scene.user.getUUID(), 165, scene.cause()))));
        // the prediction of the injury begins at once and takes the death, 164 ahead then, into its script; its clip is over
        // at tick 66 at the latest, when the death (from tick 44 to tick 84 in the window) could be foretold again
        helper.runAfterDelay(2 + 95, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 1 && scene.shownBetween(landing[0], scene.user, 0, 2) >= 0,
                    "the nodes did not bring exactly one prediction, as the ledger was seen: " + scene.shown);
            var session = scene.shown.isEmpty() ? null : scene.shown.getFirst().session();
            List<Integer> ats = session == null ? List.of() : session.room().script().stream().map(FatedBeat::at).toList();
            scene.fixture.rule(ats.size() == 2 && Math.abs(ats.get(0) - 99) <= 2 && Math.abs(ats.get(1) - 164) <= 2,
                    "the one prediction did not hold the injury and the death behind it, at their ticks: " + ats);
            scene.fixture.finish("A node foretold with another is not foretold again");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 125, batch = "kc_fate_epitaph_after_edge")
    public static void aNodeAsFarBehindAnotherAsAPredictionReachesIsTakenAlongWithIt(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-after-edge");
        scene.decideAfter(EpitaphClip.DECIDE_DEADLINE_TICKS);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 130, 15.0F, 20.0F, scene.cause())
                .death(scene.user.getUUID(), 190, scene.cause()))));
        // the injury enters the window at tick 9, 121 ahead, and begins the prediction; the death is then 181 ahead, the last
        // that is taken along: after the longest wait (40 ticks to decide and 61 to play the clip) it would be 80 ahead, under
        // the least lead, and no prediction could begin for it
        helper.runAfterDelay(2 + 112, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 1 && scene.shownAt(landing[0], scene.user, 130 - LEAD),
                    "the injury did not bring one prediction as it entered the window, 121 ahead: " + scene.shown);
            List<Integer> script = scene.shown.isEmpty() ? List.of()
                    : scene.shown.getFirst().session().room().script().stream().map(FatedBeat::at).toList();
            scene.fixture.rule(script.equals(List.of(121, 181)),
                    "the death 181 ahead was not taken into the script of the prediction the injury began: " + script);
            scene.fixture.finish("A node as far behind another as a prediction reaches is taken along");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 125, batch = "kc_fate_epitaph_after_far")
    public static void aNodeOneTickBeyondTheReachOfAPredictionIsLeftForAPredictionOfItsOwn(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-after-far");
        scene.decideAfter(EpitaphClip.DECIDE_DEADLINE_TICKS);
        long[] landing = new long[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 130, 15.0F, 20.0F, scene.cause())
                .death(scene.user.getUUID(), 191, scene.cause()))));
        // the death is 182 ahead as the injury begins its prediction at tick 9: more than a prediction takes along. It is still
        // 81 ahead, the least lead, when the longest wait is over at tick 110, so a prediction of its own begins for it then
        // at the latest, and sooner when the first one's clip is shorter (from tick 70, when it enters the window)
        helper.runAfterDelay(2 + 112, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(scene.shown.size() == 2 && scene.shownAt(landing[0], scene.user, 130 - LEAD),
                    "the two nodes did not bring two predictions, the first as the injury entered the window: " + scene.shown);
            List<Integer> first = scene.shown.isEmpty() ? List.of()
                    : scene.shown.getFirst().session().room().script().stream().map(FatedBeat::at).toList();
            scene.fixture.rule(first.equals(List.of(121)),
                    "the first prediction did not hold the injury alone, the death being out of its reach: " + first);
            long second = scene.shownBetween(landing[0], scene.user, 70, 110);
            List<Integer> later = scene.shown.size() < 2 ? List.of()
                    : scene.shown.get(1).session().room().script().stream().map(FatedBeat::at).toList();
            scene.fixture.rule(second >= 0 && later.size() == 1 && later.getFirst() >= 81 && later.getFirst() <= 121,
                    "the death did not bring a prediction of its own between tick 70 and tick 110: " + scene.shown + " " + later);
            scene.fixture.finish("A node one tick beyond the reach of a prediction is left for a prediction of its own");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fate_epitaph_no_slow")
    public static void theEpitaphThatComesAheadOfAFateSlowsNoOnesTime(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-no-slow");
        scene.keepRunning();
        scene.quickRoom();
        var server = scene.level.getServer();
        scene.fixture.base.onClose(() -> {
            EpitaphClipSlowdown.clear(server);
            server.tickRateManager().setTickRate(20);
        });
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> scene.fate(BITES_THE_DUST, ledger -> ledger
                .injury(scene.user.getUUID(), 130, 15.0F, 20.0F, scene.cause()))));
        // it begins at tick 9, decides on its first tick and plays its clip for 20 to 60 ticks after that
        helper.runAfterDelay(2 + 9 + 6, () -> scene.fixture.guarded(() -> {
            var decision = scene.shown.isEmpty() ? null : scene.shown.getFirst().session().decision();
            scene.fixture.rule(decision != null && !decision.clip().equals(EpitaphClip.NONE),
                    "Setup: the prediction decided no clip: " + (decision == null ? "no decision" : decision));
            scene.fixture.rule(EpitaphClipFates.plays(scene.user), "Setup: its clip does not play");
            scene.fixture.rule(!EpitaphClipSlowdown.active() && server.tickRateManager().tickrate() == 20.0F,
                    "the prediction that came ahead of a fate slowed the time of the server: its rate is "
                            + server.tickRateManager().tickrate() + ", the slowdown is " + (EpitaphClipSlowdown.active() ? "on" : "off"));
            scene.fixture.finish("The Epitaph that comes ahead of a fate slows no one's time");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fate_epitaph_press_slow")
    public static void aPressOfTheEpitaphStillSlowsTheTimeOfTheServerWhileItsClipPlays(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-press-slow");
        scene.keepRunning();
        scene.quickRoom();
        var server = scene.level.getServer();
        scene.fixture.base.onClose(() -> {
            EpitaphClipSlowdown.clear(server);
            server.tickRateManager().setTickRate(20);
        });
        scene.fixture.sturdy(scene.fixture.hunter(EntityType.ZOMBIE, 10.5D, 2.5D));
        // a press is made between two ticks, so the scene, which looks at the end of each, would not see it begin: it is kept here
        var pressed = new rotp.addons.kingcrimson.epitaph.EpitaphSession[1];
        helper.runAfterDelay(5, () -> scene.fixture.guarded(() -> {
            pressed[0] = scene.fixture.press(null);
            pressed[0].foreseeAll();
        }));
        helper.runAfterDelay(5 + 6, () -> scene.fixture.guarded(() -> {
            var decision = pressed[0] == null ? null : pressed[0].decision();
            scene.fixture.rule(decision != null && !decision.clip().equals(EpitaphClip.NONE),
                    "Setup: the press decided no clip: " + (decision == null ? "no decision" : decision));
            scene.fixture.rule(EpitaphClipSlowdown.active() && server.tickRateManager().tickrate() == 10.0F,
                    "the press, which is his to make, did not slow the time of the server while its clip plays: its rate is "
                            + server.tickRateManager().tickrate() + ", the slowdown is " + (EpitaphClipSlowdown.active() ? "on" : "off"));
            scene.fixture.finish("A press of the Epitaph still slows the time of the server");
        }));
    }
}
