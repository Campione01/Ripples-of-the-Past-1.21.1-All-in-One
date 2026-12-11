package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonConfig.EpitaphForm;
import rotp.addons.kingcrimson.KingCrimsonConfig.TestOverrides;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClip;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.sandbox.FatedBeat;
import rotp.addons.kingcrimson.state.KingCrimsonFateEpitaph;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.fate.FateNode;

import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.BITES_THE_DUST;

/**
 * Whether the Epitaph that comes ahead of a fate is in time (the owner, 2026-12-06, in the coordinator's words: it is there
 * for him to see the prediction and still be in time to erase, so in the worst case the clip must have been played to its
 * end at least a second, 20 ticks, before the node comes due, and the prediction's window must reach the node). The worst
 * case of Epitaph's own clock is 40 ticks to decide and, once decided, 60 ticks of clip and the tick its last frame stays:
 * 40 + 61 + 20 = 121. The number of the second is written out here, the owner's, apart from the constant the product has
 * for it, so that neither moves the other.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonFateEpitaphTimingGameTests {
    /** The second he is left to answer, in ticks. */
    private static final int SECOND = 20;

    private KingCrimsonFateEpitaphTimingGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_fate_epitaph_lead")
    public static void theLeadLeavesASecondAfterTheLongestClipInTheWorstCase(GameTestHelper helper) {
        List<String> broken = new ArrayList<>();
        check(broken, EpitaphClip.REACTION_TICKS == SECOND, "the reaction left him is " + EpitaphClip.REACTION_TICKS
                + " ticks, not the second (" + SECOND + ")");
        check(broken, EpitaphClip.DECIDE_DEADLINE_TICKS == 40 && EpitaphClip.MAX_TICKS == 60 && EpitaphClip.MIN_TICKS == 20,
                "the worst case of Epitaph's clock moved: it decides within " + EpitaphClip.DECIDE_DEADLINE_TICKS
                        + " ticks and plays between " + EpitaphClip.MIN_TICKS + " and " + EpitaphClip.MAX_TICKS);
        int decided = EpitaphClip.DECIDE_DEADLINE_TICKS;
        int longestPlayed = EpitaphClipView.playedAfter(EpitaphClip.MAX_TICKS);
        check(broken, KingCrimsonFateEpitaph.LEAD_TICKS - (decided + longestPlayed) >= SECOND,
                "the lead of " + KingCrimsonFateEpitaph.LEAD_TICKS + " leaves " + (KingCrimsonFateEpitaph.LEAD_TICKS
                        - decided - longestPlayed) + " ticks after the worst case (" + decided + " to decide and "
                        + longestPlayed + " to play the longest clip), not a second");
        check(broken, KingCrimsonFateEpitaph.LEAD_TICKS == 121, "the lead is " + KingCrimsonFateEpitaph.LEAD_TICKS + ", not 40 + 61 + 20");
        int shortestPlayed = EpitaphClipView.playedAfter(EpitaphClip.MIN_TICKS);
        check(broken, KingCrimsonFateEpitaph.LEAST_LEAD_TICKS - (decided + shortestPlayed) >= SECOND,
                "the least lead of " + KingCrimsonFateEpitaph.LEAST_LEAD_TICKS + " leaves no second after the shortest clip");
        check(broken, KingCrimsonFateEpitaph.LEAST_LEAD_TICKS == 81, "the least lead is " + KingCrimsonFateEpitaph.LEAST_LEAD_TICKS
                + ", not 40 + 21 + 20");
        // the tick the client has shown a clip to its end is the one the lead counts, whatever the clip's length
        for (int length : new int[] {EpitaphClip.MIN_TICKS, 33, EpitaphClip.MAX_TICKS}) {
            int after = EpitaphClipView.playedAfter(length);
            check(broken, EpitaphClipView.played(after, length) && !EpitaphClipView.played(after - 1, length),
                    "a clip of " + length + " ticks is not shown to its end exactly " + after + " ticks after its decision");
        }
        for (int ticks = 0; ticks <= 130; ticks++) {
            int length = EpitaphClipView.longestPlayedWithin(ticks);
            check(broken, EpitaphClipView.playedAfter(length) <= ticks && EpitaphClipView.playedAfter(length + 1) > ticks,
                    "the longest clip shown to its end within " + ticks + " ticks is not " + length);
        }
        helper.assertTrue(broken.isEmpty(), "The lead: " + String.join("; ", broken));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_fate_epitaph_reach")
    public static void aPredictionTakesAlongTheNodesNoLaterPredictionCouldForetell(GameTestHelper helper) {
        List<String> broken = new ArrayList<>();
        // while a prediction is decided (40 ticks at the most) and its longest clip plays (60 ticks and the tick its last frame
        // stays) no second begins: so the soonest the next can is this many ticks after it
        int held = EpitaphClip.DECIDE_DEADLINE_TICKS + EpitaphClip.MAX_TICKS + 1;
        check(broken, KingCrimsonFateEpitaph.HELD_TICKS == held,
                "a prediction holds the next back for " + KingCrimsonFateEpitaph.HELD_TICKS + " ticks, not " + held);
        int reach = KingCrimsonFateEpitaph.REACH_TICKS;
        // the last node the prediction must take along is the last that the next could not foretell: nearer to it, by the
        // time it can begin, than the least lead; and the first it leaves to a prediction of its own is not
        check(broken, reach - held < KingCrimsonFateEpitaph.LEAST_LEAD_TICKS,
                "a node " + reach + " ticks ahead, which the next prediction cannot begin for before it is under "
                        + KingCrimsonFateEpitaph.LEAST_LEAD_TICKS + " ahead, is not taken along");
        check(broken, reach + 1 - held >= KingCrimsonFateEpitaph.LEAST_LEAD_TICKS,
                "a node " + (reach + 1) + " ticks ahead, which the next prediction could still foretell, is taken along");
        check(broken, reach == 181, "the reach is " + reach + ", not 81 + 101 - 1");
        check(broken, reach > KingCrimsonFateEpitaph.LEAD_TICKS, "the reach does not go past the window of " + KingCrimsonFateEpitaph.LEAD_TICKS);
        helper.assertTrue(broken.isEmpty(), "The reach: " + String.join("; ", broken));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fate_epitaph_sweep_hit")
    public static void aClipAboutAnInjuryIsPlayedASecondBeforeItWhereverItIsDecided(GameTestHelper helper) {
        sweepOfAFatedNode(helper, "kc-fate-sweep-hit", scene -> scene.injury(100, 15.0F), "an injury");
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fate_epitaph_sweep_death")
    public static void aClipAboutADeathIsPlayedASecondBeforeItWhereverItIsDecided(GameTestHelper helper) {
        sweepOfAFatedNode(helper, "kc-fate-sweep-death", scene -> scene.death(100), "a death");
    }

    // The windows a real room gives an event of this kind are read from one it lived; the same event is then set at every
    // tick, decided at every tick the clock allows, and every clip the chooser cuts is held to the second.
    private static void sweepOfAFatedNode(GameTestHelper helper, String name,
            Function<KingCrimsonFateEpitaphScene, FateNode> node, String what) {
        var scene = new KingCrimsonFateEpitaphScene(helper, name);
        scene.keepRunning();
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            EpitaphSession session = scene.begin(new FatedBeat(100, node.apply(scene)));
            session.foreseeAll();
        }));
        helper.runAfterDelay(3 + 6, () -> scene.fixture.guarded(() -> {
            var decision = scene.shown.getFirst().session().decision();
            ClipEvent real = decision == null ? null : decision.events().stream().filter(ClipEvent::fated).findFirst().orElse(null);
            helper.assertTrue(real != null, "Setup: the room lived no node of fate to read the windows of " + what);
            int before = real.hit() - real.causeStart();
            int after = real.effectEnd() - real.hit();
            // how far past the node the room is lived: what the prediction is given for it
            int past = EpitaphSessions.foresightFor(List.of(new FatedBeat(100, node.apply(scene)))) - 100;
            List<String> broken = new ArrayList<>();
            int clips = 0;
            for (int at = 30; at <= 140; at++) {
                ClipEvent event = new ClipEvent(real.op(), real.victim(), at, at - before, at + after, real.score(), true,
                        real.kind(), ActorKey.NONE, false, at, true);
                for (int decided = 1; decided <= EpitaphClip.DECIDE_DEADLINE_TICKS; decided++) {
                    for (int seed = 0; seed < 6; seed++) {
                        EpitaphClip clip = EpitaphClipChooser.choose(List.of(event), at + past, decided, RandomSource.create(seed));
                        boolean none = clip.equals(EpitaphClip.NONE);
                        if (EpitaphClipChooser.placeable(event, at + past, decided) == none) {
                            broken.add("a node " + at + " ticks ahead decided at " + decided + " is "
                                    + (none ? "said placeable, and no clip was cut" : "said not placeable, and a clip was cut"));
                        }
                        if (none) {
                            // within the second of the node nothing may be cut; at the worst case's lead and beyond, it always is
                            if (at >= KingCrimsonFateEpitaph.LEAST_LEAD_TICKS) {
                                broken.add("no clip for a node " + at + " ticks ahead decided at " + decided);
                            }
                            continue;
                        }
                        clips++;
                        int over = decided + EpitaphClipView.playedAfter(clip.length());
                        if (over > at - SECOND) {
                            broken.add("a clip of " + clip.length() + " ticks decided at " + decided + " for a node " + at
                                    + " ticks ahead is over at " + over + ", " + (at - over) + " ticks before it");
                        }
                        if (clip.peak() != at || clip.start() > event.causeStart() || clip.start() + clip.length() <= event.effectEnd()
                                || clip.start() + clip.length() > at + past || clip.length() < EpitaphClip.MIN_TICKS
                                || clip.length() > EpitaphClip.MAX_TICKS) {
                            broken.add("a clip " + clip + " for a node " + at + " ticks ahead does not hold it whole");
                        }
                    }
                }
            }
            for (int at = 30; at <= 140; at++) {
                for (int decided = 1; decided <= EpitaphClip.DECIDE_DEADLINE_TICKS; decided++) {
                    if (at - decided <= 40 && !EpitaphClipChooser.choose(List.of(new ClipEvent(real.op(), real.victim(), at,
                            at - before, at + after, real.score(), true, real.kind(), ActorKey.NONE, false, at, true)),
                            at + past, decided, RandomSource.create(1)).equals(EpitaphClip.NONE)) {
                        broken.add("a clip was cut for a node " + at + " ticks ahead decided at " + decided
                                + ", which leaves no second to play the shortest");
                    }
                }
            }
            helper.assertTrue(clips > 1000, "Setup: the sweep cut only " + clips + " clips");
            helper.assertTrue(broken.isEmpty(), "A clip about " + what + " (" + broken.size() + " broken): "
                    + String.join("; ", broken.subList(0, Math.min(4, broken.size()))));
            scene.fixture.finish("A clip about " + what + " is played a second before it");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fate_epitaph_sweep_script")
    public static void aClipAboutALaterNodeIsPlayedASecondBeforeTheEarliestNodeOfTheScript(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-sweep-script");
        scene.keepRunning();
        int first = 100;
        int last = 160;
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            EpitaphSession session = scene.begin(new FatedBeat(first, scene.injury(first, 15.0F)),
                    new FatedBeat(last, scene.death(last)));
            session.foreseeAll();
        }));
        helper.runAfterDelay(3 + 6, () -> scene.fixture.guarded(() -> {
            var decision = scene.shown.isEmpty() ? null : scene.shown.getFirst().session().decision();
            List<ClipEvent> nodes = decision == null ? List.of() : decision.events().stream().filter(ClipEvent::fated).toList();
            helper.assertTrue(nodes.size() == 2 && nodes.get(0).hit() == first && nodes.get(1).hit() == last
                            && nodes.get(1).score() > nodes.get(0).score(),
                    "Setup: the room did not live the injury and the death, the death worth more: " + nodes);
            // the death is the better event to show, and is 160 ticks ahead; the injury is the first node of the script. A clip
            // about the death that is cut as long as the death alone allows is still playing when the injury comes due.
            List<String> broken = new ArrayList<>();
            int clips = 0;
            for (int decided = 1; decided <= EpitaphClip.DECIDE_DEADLINE_TICKS; decided++) {
                for (int seed = 0; seed < 12; seed++) {
                    EpitaphClip clip = EpitaphClipChooser.choose(nodes, decision.lived(), decided, RandomSource.create(seed));
                    if (clip.equals(EpitaphClip.NONE)) {
                        broken.add("no clip was cut at " + decided + " for nodes " + first + " and " + last + " ticks ahead");
                        continue;
                    }
                    clips++;
                    int over = decided + EpitaphClipView.playedAfter(clip.length());
                    if (over > first - SECOND) {
                        broken.add("a clip of " + clip.length() + " ticks about the node " + clip.peak() + " ticks ahead, decided at "
                                + decided + ", is over at " + over + ", " + (first - over) + " ticks before the first node, at " + first);
                    }
                    if (clip.peak() != last) {
                        broken.add("the clip decided at " + decided + " is about the node " + clip.peak() + " ticks ahead, not the death");
                    }
                }
            }
            helper.assertTrue(clips == 12 * EpitaphClip.DECIDE_DEADLINE_TICKS, "Setup: the sweep cut only " + clips + " clips");
            // the first node of the script as the prediction gives it, which the room may not have lived (or lived to nothing): the
            // death alone, held to it, is cut as it is with the injury beside it
            ClipEvent injury = nodes.get(0);
            ClipEvent death = nodes.get(1);
            for (int decided = 1; decided <= EpitaphClip.DECIDE_DEADLINE_TICKS; decided++) {
                for (int seed = 0; seed < 12; seed++) {
                    EpitaphClip given = EpitaphClipChooser.choose(List.of(death), decision.lived(), decided, first, RandomSource.create(seed));
                    if (given.equals(EpitaphClip.NONE) || decided + EpitaphClipView.playedAfter(given.length()) > first - SECOND) {
                        broken.add("with the first node given, the clip about the death decided at " + decided + " is " + given);
                    }
                    if (!EpitaphClipChooser.choose(nodes, decision.lived(), decided, first, RandomSource.create(seed))
                            .equals(EpitaphClipChooser.choose(nodes, decision.lived(), decided, RandomSource.create(seed)))) {
                        broken.add("the first node of the events is not the first node given, at " + decided);
                    }
                }
                if (!EpitaphClipChooser.placeable(death, decision.lived(), decided, first)) {
                    broken.add("the death is said not placeable at " + decided + " with the first node at " + first);
                }
            }
            // a death whose cause and effect need more of the clip than the second leaves at the last decision is not cut for the
            // script, as it is for itself alone: the clip falls to the injury, and the test of placing says so
            ClipEvent wide = new ClipEvent(death.op(), death.victim(), last, last - 45, last + 10, death.score(), true, death.kind(),
                    ActorKey.NONE, false, last, true);
            int late = EpitaphClip.DECIDE_DEADLINE_TICKS;
            if (!EpitaphClipChooser.placeable(wide, decision.lived(), late) || EpitaphClipChooser.placeable(wide, decision.lived(), late, first)) {
                broken.add("a death that needs " + (wide.effectEnd() - wide.causeStart() + 1) + " ticks of clip is placeable alone at " + late
                        + " and not within the second before the first node: "
                        + EpitaphClipChooser.placeable(wide, decision.lived(), late) + " and "
                        + EpitaphClipChooser.placeable(wide, decision.lived(), late, first));
            }
            EpitaphClip fallen = EpitaphClipChooser.choose(List.of(injury, wide), decision.lived(), late, first, RandomSource.create(1));
            if (fallen.peak() != first) {
                broken.add("the clip did not fall to the injury, the first node, when the death could not be cut in time: " + fallen);
            }
            helper.assertTrue(broken.isEmpty(), "A clip about the later node (" + broken.size() + " broken): "
                    + String.join("; ", broken.subList(0, Math.min(4, broken.size()))));
            scene.fixture.finish("A clip about a later node is played a second before the first node of the script");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 90, batch = "kc_fate_epitaph_first_node")
    public static void aPredictionWhoseNodesComeApartIsOverASecondBeforeTheFirstOfThemWhateverTheRoomMadeOfIt(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-first-node");
        scene.keepRunning();
        int first = 50;
        int last = 110;
        int cycles = 10;
        List<String> broken = new ArrayList<>();
        int[] done = {0};
        int[] cut = {0};
        Runnable[] cycle = new Runnable[1];
        // Each prediction is the real one, decided by its own session: the clip is cut for the nodes of its script, the first of
        // which in every second prediction does nothing to his phantom in the room (an injury that lowers nothing), so that the
        // room's events hold the death alone.
        cycle[0] = () -> scene.fixture.guarded(() -> {
            boolean hurts = done[0] % 2 == 0;
            FateNode early = hurts ? scene.injury(first, 15.0F) : scene.injury(first, scene.user.getMaxHealth());
            EpitaphSession session = scene.begin(new FatedBeat(first, early), new FatedBeat(last, scene.death(last)));
            session.foreseeAll();
            helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
                var decision = session.decision();
                String which = hurts ? "a first node that hurts his phantom" : "a first node that does nothing to his phantom";
                if (decision == null) {
                    broken.add(which + ": the prediction decided nothing");
                } else {
                    int longest = EpitaphClipView.longestPlayedWithin(first - decision.decidedAt() - SECOND);
                    boolean none = decision.clip().equals(EpitaphClip.NONE);
                    if (none != (longest < EpitaphClip.MIN_TICKS)) {
                        broken.add(which + ": decided at " + decision.decidedAt() + ", where a clip of up to " + longest
                                + " ticks is in time, the clip is " + decision.clip());
                    }
                    if (!none) {
                        cut[0]++;
                        int over = decision.decidedAt() + EpitaphClipView.playedAfter(decision.clip().length());
                        if (over > first - SECOND) {
                            broken.add(which + ": a clip of " + decision.clip().length() + " ticks decided at " + decision.decidedAt()
                                    + " is over at " + over + ", " + (first - over) + " ticks before the first node, at " + first);
                        }
                    }
                }
                if (++done[0] < cycles) {
                    cycle[0].run();
                    return;
                }
                helper.assertTrue(cut[0] > cycles / 2, "Setup: only " + cut[0] + " of " + cycles + " predictions cut a clip");
                helper.assertTrue(broken.isEmpty(), "The predictions of nodes apart (" + broken.size() + " broken): "
                        + String.join("; ", broken.subList(0, Math.min(4, broken.size()))));
                scene.fixture.finish("A prediction whose nodes come apart is over a second before the first of them");
            }));
        });
        helper.runAfterDelay(3, cycle[0]);
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_fate_epitaph_foresight")
    public static void theForesightOfAPredictionReachesItsNodesAndWhatTheyDoInBothForms(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-foresight");
        scene.keepRunning();
        int horizon = KingCrimsonConfig.EPITAPH_CLIP_HORIZON_SECONDS.get();
        scene.fixture.base.onClose(() -> KingCrimsonConfig.EPITAPH_CLIP_HORIZON_SECONDS.set(horizon));
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            int node = KingCrimsonFateEpitaph.LEAD_TICKS;
            int needed = node + EpitaphClip.DEATH_AFTER_TICKS + 1;
            KingCrimsonConfig.EPITAPH_CLIP_HORIZON_SECONDS.set(15);
            EpitaphSession clip = scene.begin(new FatedBeat(node, scene.death(node)));
            scene.fixture.rule(clip.mode() == EpitaphMode.MANGA_CLIP && clip.record().foresight() == needed,
                    "a clip's room does not see exactly as far as the end of what the node does, " + needed + " ticks: "
                            + clip.record().foresight());
            clip.end(EpitaphEnd.CANCELLED);
            KingCrimsonConfig.EPITAPH_CLIP_HORIZON_SECONDS.set(5);
            EpitaphSession shortSighted = scene.begin(new FatedBeat(node, scene.death(node)));
            scene.fixture.rule(shortSighted.record().foresight() == needed,
                    "a horizon shorter than the node's was not lengthened to reach it: " + shortSighted.record().foresight());
            shortSighted.end(EpitaphEnd.CANCELLED);
            scene.fixture.base.onClose(TestOverrides.form(EpitaphForm.FULL_PREDICTION));
            int configured = KingCrimsonConfig.epitaphForesightTicks(4);
            EpitaphSession full = scene.begin(new FatedBeat(node, scene.death(node)));
            scene.fixture.rule(full.mode() != EpitaphMode.MANGA_CLIP && full.record().foresight() == Math.max(configured, needed),
                    "the full prediction's foresight is not the longer of its own (" + configured + ") and what the node needs ("
                            + needed + "): " + full.record().foresight());
            full.end(EpitaphEnd.CANCELLED);
            int near = KingCrimsonFateEpitaph.LEAST_LEAD_TICKS;
            EpitaphSession nearer = scene.begin(new FatedBeat(near, scene.death(near)));
            scene.fixture.rule(nearer.record().foresight() == Math.max(configured, near + EpitaphClip.DEATH_AFTER_TICKS + 1),
                    "the full prediction's own foresight is not kept where it reaches the node already: "
                            + nearer.record().foresight());
            nearer.end(EpitaphEnd.CANCELLED);
            scene.fixture.finish("The foresight reaches the node and what it does, in both forms");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 110, batch = "kc_fate_epitaph_worst")
    public static void inTheWorstCaseTheClipIsPlayedToItsEndASecondBeforeTheNodeComes(GameTestHelper helper) {
        endToEnd(helper, "kc-fate-worst", true);
    }

    @GameTest(template = "empty", timeoutTicks = 110, batch = "kc_fate_epitaph_quick")
    public static void whenTheRoomIsQuickTheClipIsPlayedASecondBeforeTheNodeComesToo(GameTestHelper helper) {
        endToEnd(helper, "kc-fate-quick", false);
    }

    // The node is a real one of a real ledger: it hurts him when it comes due, and that tick is what the clip is held to.
    // The ledger is seen at the first tick, so the prediction begins with the node 84 ticks off, the nearest that still
    // leaves a clip its second after the longest wait: of the shortest clip the node is 21 ticks, or 20, past its end.
    private static void endToEnd(GameTestHelper helper, String name, boolean worst) {
        var scene = new KingCrimsonFateEpitaphScene(helper, name);
        if (worst) {
            scene.decideAfter(EpitaphClip.DECIDE_DEADLINE_TICKS);
        } else {
            scene.keepRunning();
            scene.quickRoom();
        }
        int node = 84;
        long[] landing = new long[1];
        long[] hurt = {-1L};
        scene.everyTick.add(now -> {
            if (hurt[0] < 0 && scene.user.getHealth() < scene.user.getMaxHealth()) {
                hurt[0] = now;
            }
        });
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> landing[0] = scene.fate(BITES_THE_DUST,
                ledger -> ledger.injury(scene.user.getUUID(), node, 15.0F, 20.0F, scene.cause()))));
        helper.runAfterDelay(2 + node + 4, () -> scene.fixture.guarded(() -> {
            long due = landing[0] + node;
            scene.fixture.rule(scene.shown.size() == 1 && scene.shownBetween(landing[0], scene.user, 0, 1) >= 0,
                    "the node did not bring one prediction as the ledger was seen: " + scene.shown);
            var shown = scene.shown.isEmpty() ? null : scene.shown.getFirst();
            var decision = shown == null ? null : shown.session().decision();
            scene.fixture.rule(decision != null && !decision.clip().equals(EpitaphClip.NONE),
                    "the prediction decided no clip: " + (decision == null ? "no decision" : decision));
            if (decision != null && !decision.clip().equals(EpitaphClip.NONE)) {
                long over = shown.at() + decision.decidedAt() + EpitaphClipView.playedAfter(decision.clip().length());
                scene.fixture.rule(!worst || decision.decidedAt() == EpitaphClip.DECIDE_DEADLINE_TICKS,
                        "the worst case was not the one tried: the clip was decided at " + decision.decidedAt());
                scene.fixture.rule(decision.decidedAt() <= EpitaphClip.DECIDE_DEADLINE_TICKS,
                        "the clip was decided at " + decision.decidedAt() + ", after the deadline of " + EpitaphClip.DECIDE_DEADLINE_TICKS);
                scene.fixture.rule(due - over >= SECOND, "the clip of " + decision.clip().length() + " ticks decided at "
                        + decision.decidedAt() + " is shown to its end at game time " + over + ", only " + (due - over)
                        + " ticks before the node at " + due + ", not a second");
                int aheadWhenSeen = node - (int) (shown.at() - landing[0]);
                scene.fixture.rule(decision.events().stream().anyMatch(ClipEvent::fated) && decision.clip().peak() == aheadWhenSeen,
                        "the clip is not about the node " + aheadWhenSeen + " ticks ahead: " + shown.session().clipSummary());
            }
            scene.fixture.rule(hurt[0] == due || hurt[0] == due + 1,
                    "the node did not come due at game time " + due + " as the ledger has it: he was hurt at " + hurt[0]);
            scene.fixture.rule(!EpitaphClipFates.plays(scene.user), "his clip still plays as the node comes due");
            scene.fixture.finish("The clip is played to its end a second before the node, " + (worst ? "in the worst case" : "when the room is quick"));
        }));
    }

    private static void check(List<String> broken, boolean holds, String what) {
        if (!holds) {
            broken.add(what);
        }
    }
}
