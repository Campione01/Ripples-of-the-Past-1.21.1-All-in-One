package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonConfig.EpitaphForm;
import rotp.addons.kingcrimson.KingCrimsonConfig.TestOverrides;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClip;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.Kind;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.PacketBytes;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.FatedBeat;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;

/**
 * What the Epitaph that comes ahead of a fate shows (the coordinator's ruling of 2026-12-06: the prediction must show the
 * fate node itself, his being killed or injured, or he cannot tell whether to erase). The nodes of the fate are brought
 * about on his phantom in the room at their ticks, as the core brings them about on him; the clip is about the node and
 * holds it whole; and nothing of it is done to the one who foresees, whose real node is the ledger's, once. The nodes are
 * given to the prediction by hand here, since when they are is the matter of the timing tests.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonFateEpitaphContentGameTests {
    private static final int AT = 100;

    private KingCrimsonFateEpitaphContentGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_fate_epitaph_show_hit")
    public static void theClipOfAnInjuryNodeShowsTheInjuryAndIsAboutIt(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-hit");
        scene.keepRunning();
        EpitaphSession[] session = new EpitaphSession[1];
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            session[0] = scene.begin(new FatedBeat(AT, scene.injury(AT, 15.0F)));
            session[0].foreseeAll();
        }));
        helper.runAfterDelay(3 + 30, () -> scene.fixture.guarded(() -> {
            ClipEvent chosen = aboutTheNode(scene, session[0], Kind.HIT);
            scene.fixture.rule(chosen != null && chosen.op() instanceof RecordedOp.Damage hurt
                            && hurt.victim().equals(ActorKey.of(scene.user)) && hurt.healthAfter() == 15.0F && hurt.healthBefore() == 20.0F,
                    "the clip's event is not his health taken from 20 to 15: " + (chosen == null ? "none" : chosen.op()));
            scene.fixture.rule(has(framePackets(scene, session[0], AT), ClientboundDamageEventPacket.class,
                            hurt -> hurt.entityId() == scene.user.getId()),
                    "the tick of the node holds no hurt of his phantom");
            scene.fixture.rule(shownOnTheWire(scene, session[0], ClientboundDamageEventPacket.class,
                            hurt -> hurt.entityId() == scene.user.getId()),
                    "the clip sent to him holds no hurt of his phantom at the moment of the node");
            scene.fixture.rule(scene.user.getHealth() == scene.user.getMaxHealth(),
                    "the prediction took health from the one who foresees: " + scene.user.getHealth());
            scene.fixture.finish("The clip of an injury node shows the injury");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_fate_epitaph_show_death")
    public static void theClipOfADeathNodeShowsHisPhantomDyingAndLeavesHimAlive(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-death");
        scene.keepRunning();
        EpitaphSession[] session = new EpitaphSession[1];
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            session[0] = scene.begin(new FatedBeat(AT, scene.death(AT)));
            session[0].foreseeAll();
        }));
        helper.runAfterDelay(3 + 30, () -> scene.fixture.guarded(() -> {
            ClipEvent chosen = aboutTheNode(scene, session[0], Kind.DEATH);
            scene.fixture.rule(chosen != null && chosen.op() instanceof RecordedOp.Death death
                            && death.victim().equals(ActorKey.of(scene.user)) && death.source().is(FateLedger.FATE_DAMAGE),
                    "the clip's event is not his death by the damage of fate: " + (chosen == null ? "none" : chosen.op()));
            scene.fixture.rule(has(framePackets(scene, session[0], AT), ClientboundEntityEventPacket.class, died -> died.getEventId() == 3),
                    "the tick of the node shows his phantom no death");
            scene.fixture.rule(shownOnTheWire(scene, session[0], ClientboundEntityEventPacket.class, died -> died.getEventId() == 3),
                    "the clip sent to him shows his phantom no death at the moment of the node");
            EntityTrack track = session[0].record().track(scene.user.getId());
            scene.fixture.rule(track != null && track.end() == EntityTrack.End.DEATH && track.lastTick() == AT,
                    "the track of his phantom does not end in its death at tick " + AT + ": "
                            + (track == null ? "no track" : track.end() + " at " + track.lastTick()));
            scene.fixture.rule(scene.user.isAlive() && scene.user.getHealth() == scene.user.getMaxHealth(),
                    "the prediction of his death hurt or killed him: " + scene.user.getHealth());
            scene.fixture.finish("The clip of a death node shows his phantom dying and leaves him alive");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_fate_epitaph_show_effect")
    public static void theClipOfAHarmfulEffectNodeShowsTheEffectPutOnHim(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-effect");
        scene.keepRunning();
        EpitaphSession[] session = new EpitaphSession[1];
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            session[0] = scene.begin(new FatedBeat(AT, scene.effect(AT, "minecraft:poison")));
            session[0].foreseeAll();
        }));
        helper.runAfterDelay(3 + 30, () -> scene.fixture.guarded(() -> {
            ClipEvent chosen = aboutTheNode(scene, session[0], Kind.AFFLICTION);
            scene.fixture.rule(chosen != null && chosen.op() instanceof RecordedOp.Effect put
                            && put.victim().equals(ActorKey.of(scene.user)) && put.effect().getEffect().equals(MobEffects.POISON),
                    "the clip's event is not the poison put on him: " + (chosen == null ? "none" : chosen.op()));
            // a phantom is told of an effect by its data, the particles of it, the tick after the effect is put on
            scene.fixture.rule(has(framePackets(scene, session[0], AT, AT + 2), ClientboundSetEntityDataPacket.class,
                            data -> data.id() == scene.user.getId() && data.packedItems().stream()
                                    .anyMatch(item -> item.value() instanceof List<?> particles && !particles.isEmpty())),
                    "the ticks of the node show no particles of an effect on his phantom");
            scene.fixture.rule(!scene.user.hasEffect(MobEffects.POISON), "the prediction poisoned the one who foresees");
            scene.fixture.finish("The clip of a harmful effect node shows the effect");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_fate_epitaph_show_rank")
    public static void aNodeOfFateIsWhatTheClipIsAboutThoughTheRoomMadeMoreToShow(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-rank");
        scene.keepRunning();
        // the real zombie is no matter of this test: the prediction ends before it can reach him
        KingCrimsonConfig.REFLEX_ERASE.set(false);
        scene.fixture.sturdy(scene.fixture.hunter(EntityType.ZOMBIE, 9.5D, 2.5D));
        EpitaphSession[] session = new EpitaphSession[1];
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            session[0] = scene.begin(new FatedBeat(AT, scene.death(AT)));
            session[0].foreseeAll();
        }));
        helper.runAfterDelay(3 + 10, () -> scene.fixture.guarded(() -> {
            var decision = session[0].decision();
            long natural = decision == null ? 0 : decision.events().stream().filter(event -> !event.fated()).count();
            scene.fixture.rule(natural > 0,
                    "Setup: the zombie made nothing to show of him in the room, so the node was not ranked against anything");
            ClipEvent chosen = decision == null ? null : EpitaphClipChooser.chosen(decision.events(), decision.clip());
            scene.fixture.rule(chosen != null && chosen.fated() && chosen.kind() == Kind.DEATH,
                    "the clip is not about the death that fate brings, though the room made " + natural + " blows of its own: "
                            + session[0].clipSummary());
            if (chosen != null) {
                // and against the worth of the best that creatures can make of him (about 300), whatever the node is worth by itself
                ClipEvent rival = new ClipEvent(chosen.op(), chosen.victim(), 40, 35, 45, 300, true, Kind.HIT, ActorKey.NONE, false, 40, false);
                for (int seed = 0; seed < 6; seed++) {
                    EpitaphClip clip = EpitaphClipChooser.choose(List.of(rival, chosen), decision.lived(), 1, RandomSource.create(seed));
                    scene.fixture.rule(clip.peak() == chosen.hit(),
                            "the clip is not about the node when a blow worth 300 was to be shown too: " + clip);
                }
            }
            scene.fixture.finish("A node of fate outranks what the room made");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_fate_epitaph_show_after")
    public static void aNodeAfterHisDeathIsVoidAndTheRoomIsLivedToTheEndNoMatterWho(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-after");
        scene.keepRunning();
        // his experience would be dropped as orbs that stay in the room: with none, nobody is left in it after his death
        scene.user.setExperienceLevels(0);
        EpitaphSession[] session = new EpitaphSession[1];
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            session[0] = scene.begin(new FatedBeat(80, scene.death(80)), new FatedBeat(AT, scene.injury(AT, 15.0F)));
            session[0].foreseeAll();
        }));
        helper.runAfterDelay(3 + 3, () -> scene.fixture.guarded(() -> {
            var fated = session[0].room().fated();
            scene.fixture.rule(fated.size() == 1 && fated.getFirst().beat().at() == 80 && fated.getFirst().op() instanceof RecordedOp.Death,
                    "the node after his death was not void, or the death was not lived: " + fated.stream().map(one -> one.beat().at()).toList());
            scene.fixture.rule(session[0].room().all().stream().allMatch(phantom -> {
                        EntityTrack track = session[0].record().track(ActorKey.of(phantom.entity));
                        return track != null && track.lastTick() <= 81;
                    }),
                    "Setup: something was left in the room after his death, so nobody was left to be lived for");
            scene.fixture.rule(session[0].room().tick() == session[0].record().foresight(),
                    "the room was not lived to the end of its foresight, " + session[0].record().foresight()
                            + ", though nobody was left in it: " + session[0].room().tick());
            scene.fixture.rule(session[0].decision() != null && session[0].decision().events().stream().filter(ClipEvent::fated).count() == 1,
                    "the prediction does not hold the one node that came to something: " + session[0].decision());
            scene.fixture.finish("A node after his death is void");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_fate_epitaph_show_nothing")
    public static void anInjuryThatLowersNothingShowsNothing(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-nothing");
        scene.keepRunning();
        EpitaphSession[] session = new EpitaphSession[1];
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            // the health the node records is the health he has: it never raises, so it does nothing to him
            session[0] = scene.begin(new FatedBeat(AT, scene.injury(AT, scene.user.getMaxHealth())));
            session[0].foreseeAll();
        }));
        helper.runAfterDelay(3 + 3, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(session[0].room().fated().isEmpty() && session[0].decision() != null
                            && session[0].decision().events().stream().noneMatch(ClipEvent::fated)
                            && session[0].decision().clip().equals(EpitaphClip.NONE),
                    "a node that lowers nothing of him made something to show: " + session[0].decision());
            scene.fixture.finish("An injury that lowers nothing shows nothing");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_fate_epitaph_show_rules")
    public static void anInjuryIsBroughtAboutOnHisPhantomAsTheCoreBringsItAboutOnHim(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-rules");
        scene.keepRunning();
        var attribute = scene.user.getAttribute(Attributes.MAX_HEALTH);
        double base = attribute.getBaseValue();
        scene.fixture.base.onClose(() -> attribute.setBaseValue(base));
        attribute.setBaseValue(40.0D);
        scene.user.setHealth(40.0F);
        scene.user.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(20.0D);
        scene.user.setAbsorptionAmount(6.0F);
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            // 10 of the 20 that were recorded is half of his maximum: 20 of the 40 he has now
            RecordedOp.Damage scaled = injured(scene, scene.injury(AT, 10.0F, 20.0F));
            scene.fixture.rule(scaled != null && scaled.healthBefore() == 40.0F && scaled.healthAfter() == 20.0F,
                    "health recorded as a share of the maximum then was not taken as that share of the maximum now: " + scaled);
            // never to nothing: the core's injury leaves him one
            RecordedOp.Damage floor = injured(scene, scene.injury(AT, 0.0F, 20.0F));
            scene.fixture.rule(floor != null && floor.healthAfter() == 1.0F, "an injury took his last health: " + floor);
            // never raised: more than he has is no injury
            scene.fixture.rule(injured(scene, scene.injury(AT, 39.0F, 20.0F)) == null,
                    "an injury that records more health than he has changed something");
            // his absorption is lowered to what was recorded, with his health where it is
            RecordedOp.Damage absorbed = injured(scene, scene.injuryTo(AT, 40.0F, 40.0F, 2.0F));
            scene.fixture.rule(absorbed != null && absorbed.healthAfter() == 40.0F && absorbed.absorbed() == 4.0F,
                    "his absorption was not lowered to the recorded 2 of 6: " + absorbed);
            scene.fixture.rule(scene.user.getHealth() == 40.0F && scene.user.getAbsorptionAmount() == 6.0F,
                    "the injuries of the room reached him: " + scene.user.getHealth() + " and " + scene.user.getAbsorptionAmount());
            scene.fixture.finish("An injury is brought about on his phantom as the core brings it about on him");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_fate_epitaph_show_full")
    public static void theFullPredictionShowsTheNodeTooAndNeverDoesItToHim(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-show-full");
        scene.keepRunning();
        scene.fixture.base.onClose(TestOverrides.form(EpitaphForm.FULL_PREDICTION));
        int at = 40;
        EpitaphSession[] session = new EpitaphSession[1];
        float[] lowest = {Float.MAX_VALUE};
        boolean[] died = {false};
        scene.everyTick.add(now -> {
            lowest[0] = Math.min(lowest[0], scene.user.getHealth());
            died[0] |= !scene.user.isAlive();
        });
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            session[0] = scene.begin(new FatedBeat(at, scene.death(at)));
            session[0].foreseeAll();
        }));
        helper.runAfterDelay(3 + 3, () -> scene.fixture.guarded(() -> {
            var fated = session[0].room().fated();
            scene.fixture.rule(session[0].mode() != EpitaphMode.MANGA_CLIP, "Setup: the prediction is the manga clip");
            scene.fixture.rule(fated.size() == 1 && fated.getFirst().op() instanceof RecordedOp.Death
                            && session[0].record().foresight() >= at + EpitaphClip.DEATH_AFTER_TICKS,
                    "the full prediction did not live his death in its room, to the end of what it does: " + fated);
            scene.fixture.rule(session[0].skips(fated.getFirst().op()),
                    "the death of his phantom would be carried out on him when the bodies get there");
            scene.fixture.rule(has(framePackets(scene, session[0], at), ClientboundEntityEventPacket.class, gone -> gone.getEventId() == 3),
                    "the full prediction shows his phantom no death at the tick of the node");
        }));
        // the bodies walk the room to its end at their own pace; his own is among them, and the death is not done to it
        helper.runAfterDelay(3 + 170, () -> scene.fixture.guarded(() -> {
            scene.fixture.rule(session[0].ended() && session[0].endedAs() == EpitaphEnd.COMPLETE,
                    "the full prediction did not run to its end: " + session[0].endedAs());
            scene.fixture.rule(session[0].record().skipped() >= 1,
                    "the replay never met the death of his phantom, which it was to skip: " + session[0].summaryLine(EpitaphEnd.COMPLETE, 0));
            scene.fixture.rule(!died[0] && lowest[0] == scene.user.getMaxHealth(),
                    "the prediction of his death hurt or killed him: lowest health " + lowest[0] + ", died " + died[0]);
            scene.fixture.finish("The full prediction shows the node and never does it to him");
        }));
    }

    // One prediction of one node by hand, lived through, and what came of it to his phantom, if a hit; it is called off after.
    private static RecordedOp.Damage injured(KingCrimsonFateEpitaphScene scene, FateNode node) {
        EpitaphSession session = scene.begin(new FatedBeat(AT, node));
        session.foreseeAll();
        var fated = session.room().fated();
        session.end(EpitaphEnd.CANCELLED);
        return fated.size() == 1 && fated.getFirst().op() instanceof RecordedOp.Damage hit ? hit : null;
    }

    // The checks that hold of a clip about any node: it exists, it is about the node, it holds it whole, nothing of the node
    // is fated again, and what is said of it says so.
    private static ClipEvent aboutTheNode(KingCrimsonFateEpitaphScene scene, EpitaphSession session, Kind kind) {
        var decision = session.decision();
        scene.fixture.rule(decision != null && !decision.clip().equals(EpitaphClip.NONE),
                "the prediction decided no clip of the node: " + decision);
        if (decision == null || decision.clip().equals(EpitaphClip.NONE)) {
            return null;
        }
        EpitaphClip clip = decision.clip();
        ClipEvent chosen = EpitaphClipChooser.chosen(decision.events(), clip);
        scene.fixture.rule(chosen != null && chosen.fated() && chosen.kind() == kind && chosen.hit() == AT,
                "the clip is not about the node of fate at tick " + AT + ": " + chosen);
        if (chosen == null) {
            return null;
        }
        scene.fixture.rule(clip.peak() == AT && clip.start() <= chosen.causeStart() && chosen.effectEnd() < clip.start() + clip.length()
                        && clip.length() >= EpitaphClip.MIN_TICKS && clip.length() <= EpitaphClip.MAX_TICKS,
                "the clip " + clip + " does not hold the node whole, from " + chosen.causeStart() + " to " + chosen.effectEnd());
        scene.fixture.rule(session.clipSummary().contains(" fated") && session.clipSummary().contains("clip=" + kind),
                "the summary of the clip does not say it is about a node of fate: " + session.clipSummary());
        scene.fixture.rule(FateLedger.sessions(scene.level.getServer()).stream()
                        .noneMatch(running -> running.source().equals(KingCrimsonAddon.id("epitaph_clip"))
                                && running.ledger().nodes().stream().anyMatch(node -> scene.user.getUUID().equals(node.subject()))),
                "the node was made fate again by the clip: a ledger of Epitaph's own clip runs for him");
        var begin = KingCrimsonEraseFixture.listener(scene.user).payloads(EpitaphClipPayload.class).stream()
                .filter(payload -> payload.session() == session.id() && payload.kind() == EpitaphClipPayload.Kind.BEGIN).toList();
        scene.fixture.rule(begin.size() == 1 && begin.getFirst().lengthTicks() == clip.length()
                        && begin.getFirst().peakTick() == AT - clip.start(),
                "the clip was not sent to him, with its length and the moment of the node in it: " + begin);
        return chosen;
    }

    private static List<Packet<?>> framePackets(KingCrimsonFateEpitaphScene scene, EpitaphSession session, int tick) {
        return framePackets(scene, session, tick, tick);
    }

    private static List<Packet<?>> framePackets(KingCrimsonFateEpitaphScene scene, EpitaphSession session, int from, int to) {
        List<Packet<?>> found = new ArrayList<>();
        for (int tick = from; tick <= to; tick++) {
            for (byte[] bytes : session.stream().frame(tick, about -> about == scene.user.getId())) {
                found.addAll(PacketBytes.decode(bytes, scene.level.registryAccess()));
            }
        }
        return found;
    }

    // What the clip sent to him holds at the frame of the node: the frames are sent a few a tick, all of them in time.
    private static <T extends Packet<?>> boolean shownOnTheWire(KingCrimsonFateEpitaphScene scene, EpitaphSession session,
            Class<T> kind, Predicate<T> test) {
        var begin = KingCrimsonEraseFixture.listener(scene.user).payloads(EpitaphClipPayload.class).stream()
                .filter(payload -> payload.session() == session.id() && payload.kind() == EpitaphClipPayload.Kind.BEGIN).findFirst();
        if (begin.isEmpty()) {
            return false;
        }
        for (EpitaphPhantomFramePayload frame : KingCrimsonEraseFixture.listener(scene.user).payloads(EpitaphPhantomFramePayload.class)) {
            if (frame.session() == session.id() && frame.tick() == begin.get().peakTick()) {
                List<Packet<?>> packets = new ArrayList<>();
                for (byte[] bytes : frame.packets()) {
                    packets.addAll(PacketBytes.decode(bytes, scene.level.registryAccess()));
                }
                if (has(packets, kind, test)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static <T extends Packet<?>> boolean has(List<Packet<?>> packets, Class<T> kind, Predicate<T> test) {
        return packets.stream().anyMatch(packet -> kind.isInstance(packet) && test.test(kind.cast(packet)));
    }
}
