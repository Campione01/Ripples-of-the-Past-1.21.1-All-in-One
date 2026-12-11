package rotp.addons.kingcrimson.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.EpitaphTargeting;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.record.TrackFrame;
import rotp.addons.kingcrimson.epitaph.replay.OpExecutor;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeImmunities;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphExemptTargetsGameTests {
    private static final String EXEMPT = "kc_gametest_epitaph_exempt_target";
    private static boolean registered;

    private KingCrimsonEpitaphExemptTargetsGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_c5_epitaph_solo_target_selection")
    public static void soloPressSkipsExemptTargetsBeforeTheCap(GameTestHelper helper) {
        var scene = solo(helper, "kc-c5-solo-aim");
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            Zombie exempt = hunter(scene, 6.5D);
            exempt.addTag(EXEMPT);
            Zombie ordinary = hunter(scene, 9.5D);
            List<Entity> selected = EpitaphTargeting.select(scene.user, exempt, 12.0D, 1);
            scene.rule(selected.equals(List.of(ordinary)), "the exempt crosshair target used the only target slot");

            EpitaphSession session = scene.pressAtFriend(exempt);
            helper.assertTrue(session.mode() == EpitaphMode.SOLO_SLOW && session.binder().of(ordinary) != null,
                    "Setup: the ordinary hunter was not bound by the solo press");
            scene.rule(session.record().track(exempt.getId()) == null && session.binder().of(exempt) == null,
                    "the solo press included the exempt crosshair target");
            scene.finish("The solo press leaves exempt targets free");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_c5_epitaph_solo_target_binding")
    public static void soloExplicitPredictionLeavesExemptTargetsFree(GameTestHelper helper) {
        var scene = solo(helper, "kc-c5-solo-bind");
        EpitaphSession[] prediction = new EpitaphSession[1];
        Zombie[] becomingExempt = new Zombie[1];
        Zombie[] continuing = new Zombie[1];
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            Zombie exempt = hunter(scene, 6.5D);
            exempt.addTag(EXEMPT);
            Zombie ordinary = hunter(scene, 9.5D);
            Zombie late = hunter(scene, 12.5D);
            EpitaphSession session = scene.predict(exempt, ordinary, late);
            helper.assertTrue(session.mode() == EpitaphMode.SOLO_SLOW && session.binder().of(late) != null
                    && session.binder().of(ordinary) != null, "Setup: the ordinary targets were not bound");
            scene.rule(session.record().track(exempt.getId()) == null && session.binder().of(exempt) == null
                    && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, exempt) == 1.0F,
                    "the explicit prediction controlled a target already exempt at the press");
            late.addTag(EXEMPT);
            session.record().add(2, KingCrimsonEpitaphClipGameTests.hit(ordinary, late, 4.0F));
            prediction[0] = session;
            becomingExempt[0] = late;
            continuing[0] = ordinary;
        }));
        helper.runAfterDelay(19, () -> scene.guarded(() -> {
            EpitaphSession session = prediction[0];
            Zombie late = becomingExempt[0];
            helper.assertTrue(session.passed() >= 2 && session.binder().of(continuing[0]) != null
                    && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, continuing[0]) == 0.25F,
                    "Setup: ordinary solo replay did not continue through the recorded hit");
            scene.rule(session.binder().of(late) == null && late.getHealth() == late.getMaxHealth()
                    && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, late) == 1.0F,
                    "a newly exempt body stayed bound or took the recorded hit");
            scene.finish("An explicit solo prediction leaves exempt targets free");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_c5_epitaph_solo_replay_spawn")
    public static void soloReplayLeavesExemptSpawnsFree(GameTestHelper helper) {
        var scene = solo(helper, "kc-c5-solo-child");
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            Zombie owner = hunter(scene, 6.5D);
            EpitaphSession session = scene.predict(owner);
            helper.assertTrue(session.mode() == EpitaphMode.SOLO_SLOW && session.binder().of(owner) != null,
                    "Setup: the spawning actor was not bound");
            var ordinary = recordArrow(scene, session, owner, false, 8.5D);
            var exempt = recordArrow(scene, session, owner, true, 10.5D);
            try {
                OpExecutor.run(session, 1);
                Entity ordinaryBody = session.bodyOf(ordinary);
                Entity exemptBody = session.bodyOf(exempt);
                helper.assertTrue(ordinaryBody != null && session.binder().of(ordinaryBody) != null
                        && exemptBody != null && TimeImmunities.exemptFromSlow(exemptBody),
                        "Setup: the recorded arrows failed to materialize with an ordinary track and an exempt arrow");
                scene.rule(session.binder().of(exemptBody) == null && !EpitaphSessions.holdsTick(exemptBody),
                        "the replay put an exempt projectile on a track");
                OpExecutor.run(session, 2);
                scene.rule(!exemptBody.isRemoved(), "the replay removed the exempt projectile");
                scene.finish("A projectile born during replay is left free when exempt");
            }
            finally {
                for (ActorKey actor : List.of(ordinary, exempt)) {
                    Entity body = scene.level.getEntity(actor.id());
                    if (body != null) {
                        body.discard();
                    }
                }
            }
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_c5_epitaph_clip_target_selection")
    public static void clipPressLeavesExemptTargetsOutAndStillPlays(GameTestHelper helper) {
        var scene = clip(helper, "kc-c5-clip-aim");
        ServerPlayer exempt = scene.other("kc-c5-clip-immune", 4.5D, 5.5D);
        exempt.addTag(EXEMPT);
        EpitaphSession[] prediction = new EpitaphSession[1];
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            Zombie ordinary = hunter(scene, 6.5D);
            scene.foe(exempt);
            List<Entity> selected = EpitaphTargeting.selectClip(scene.user, exempt, 12.0D, 1);
            scene.rule(selected.equals(List.of(ordinary)), "the exempt player used the clip's only target slot");
            EpitaphSession session = scene.pressAtFriend(exempt);
            helper.assertTrue(session.mode() == EpitaphMode.MANGA_CLIP && session.record().track(ordinary.getId()) != null,
                    "Setup: the ordinary hunter was not foreseen by the clip");
            scene.rule(session.record().track(exempt.getId()) == null && !session.aimsAt(exempt),
                    "the clip included the exempt player's crosshair or hostility target");
            session.foreseeAll();
            session.record().add(90, KingCrimsonEpitaphClipGameTests.hit(ordinary, scene.user, 8.0F));
            prediction[0] = session;
        }));
        helper.runAfterDelay(23, () -> scene.guarded(() -> {
            assertPlayback(scene, prediction[0]);
            scene.rule(!EpitaphClipFates.markHiddenFrom(scene.user, exempt),
                    "the exempt player remained in the clip's targeted audience");
            scene.finish("The clip leaves the exempt player free and still plays");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_c5_epitaph_clip_late_target")
    public static void clipKeepsPlaybackWhenATargetBecomesExempt(GameTestHelper helper) {
        var scene = clip(helper, "kc-c5-clip-late");
        ServerPlayer late = scene.other("kc-c5-late", 7.5D, 5.5D);
        EpitaphSession[] prediction = new EpitaphSession[1];
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            EpitaphSession session = scene.predict(late);
            helper.assertTrue(session.mode() == EpitaphMode.MANGA_CLIP && session.record().track(late.getId()) != null,
                    "Setup: the player was not foreseen before becoming exempt");
            session.foreseeAll();
            session.record().add(90, KingCrimsonEpitaphClipGameTests.hit(late, scene.user, 8.0F));
            late.addTag(EXEMPT);
            prediction[0] = session;
        }));
        helper.runAfterDelay(23, () -> scene.guarded(() -> {
            EpitaphSession session = prediction[0];
            assertPlayback(scene, session);
            helper.assertTrue(session.decision().events().stream().anyMatch(event -> event.attacker().equals(ActorKey.of(late))),
                    "Setup: the ordinary prediction never recorded the attack");
            boolean carriedByExempt = FateLedger.sessions(scene.level.getServer()).stream()
                    .filter(fate -> fate.source().equals(KingCrimsonAddon.id("epitaph_clip")))
                    .flatMap(fate -> fate.ledger().nodes().stream())
                    .anyMatch(node -> scene.user.getUUID().equals(node.subject()) && late.getUUID().equals(node.cause().attacker()));
            scene.rule(!carriedByExempt && !EpitaphClipFates.markHiddenFrom(scene.user, late),
                    "the newly exempt player was assigned a fate result or remained in the targeted audience");
            scene.finish("The clip still plays without controlling a newly exempt player");
        }));
    }

    private static KingCrimsonEpitaphFixture solo(GameTestHelper helper, String name) {
        registerRule();
        var scene = new KingCrimsonEpitaphFixture(helper, name, 3, 18, 8);
        scene.budget(0);
        scene.noReflexErase();
        return scene;
    }

    private static KingCrimsonEpitaphFixture clip(GameTestHelper helper, String name) {
        registerRule();
        var scene = new KingCrimsonEpitaphFixture(helper, name, 3, 18, 8, true, false);
        scene.base.onClose(KingCrimsonConfig.TestOverrides.form(KingCrimsonConfig.EpitaphForm.MANGA));
        scene.base.onClose(() -> EpitaphClipFates.endFor(scene.user, KingCrimsonAddon.id("gametest_cleanup")));
        scene.noReflexErase();
        scene.budget(0);
        return scene;
    }

    private static Zombie hunter(KingCrimsonEpitaphFixture scene, double x) {
        Zombie zombie = scene.hunter(EntityType.ZOMBIE, x, 2.5D);
        zombie.setNoAi(true);
        return zombie;
    }

    private static ActorKey recordArrow(KingCrimsonEpitaphFixture scene, EpitaphSession session, LivingEntity owner,
            boolean exempt, double x) {
        var arrow = EntityType.ARROW.create(scene.level);
        arrow.setPos(scene.spot(x, 3.0D, 2.5D));
        arrow.setOwner(owner);
        if (exempt) {
            arrow.addTag(EXEMPT);
        }
        ActorKey actor = ActorKey.of(arrow);
        ActorKey maker = ActorKey.of(owner);
        var data = arrow.saveWithoutId(new CompoundTag());
        session.record().open(actor, maker, 1, true).add(TrackFrame.of(arrow, List.of()));
        session.record().add(1, new RecordedOp.Spawn(maker, actor, EntityType.ARROW, data, false));
        session.record().add(2, new RecordedOp.Remove(actor, ActorKey.NONE, Entity.RemovalReason.DISCARDED));
        return actor;
    }

    private static void assertPlayback(KingCrimsonEpitaphFixture scene, EpitaphSession session) {
        var wire = KingCrimsonEraseFixture.listener(scene.user);
        scene.helper.assertTrue(session.decision() != null && session.decision().clip().length() > 0
                && wire.payloads(EpitaphClipPayload.class).stream()
                        .anyMatch(payload -> payload.session() == session.id() && payload.kind() == EpitaphClipPayload.Kind.BEGIN)
                && wire.payloads(EpitaphPhantomFramePayload.class).stream()
                        .anyMatch(frame -> frame.session() == session.id() && frame.tick() == EpitaphPhantomFramePayload.OPENING
                                && !frame.packets().isEmpty())
                && wire.payloads(EpitaphPhantomFramePayload.class).stream()
                        .anyMatch(frame -> frame.session() == session.id() && frame.tick() >= 0),
                "Setup: the caster did not receive a nonempty clip");
    }

    private static void registerRule() {
        if (!registered) {
            TimeImmunities.register(KingCrimsonAddon.id("gametest_epitaph_exempt_targets"),
                    (entity, question, point) -> question == TimeImmunities.Question.EXEMPT_FROM_SLOW && entity.getTags().contains(EXEMPT));
            registered = true;
        }
    }
}
