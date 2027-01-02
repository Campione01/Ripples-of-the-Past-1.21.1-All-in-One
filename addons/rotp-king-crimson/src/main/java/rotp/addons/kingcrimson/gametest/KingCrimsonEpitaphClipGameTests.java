package rotp.addons.kingcrimson.gametest;

import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonClientConfig;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonConfig.EpitaphForm;
import rotp.addons.kingcrimson.KingCrimsonConfig.TestOverrides;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClip;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFate;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipScope;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipSlowdown;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.addons.kingcrimson.epitaph.view.PhantomStream;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.network.EpitaphForcedWalkPayload;
import rotp.addons.kingcrimson.network.EpitaphNoticePayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;
import rotp.addons.kingcrimson.network.EpitaphSessionPayload;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.SettledNode;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.powersystem.entityaction.ActionReplayState;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphClipGameTests {
    private static final int SESSION = 731;
    private static boolean rateProviderRegistered;
    private static boolean accelerated;

    private KingCrimsonEpitaphClipGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_ep_clip_default")
    public static void theDefaultFormIsTheMangaClip(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-default");
        var user = scene.user;
        var wire = KingCrimsonEraseFixture.listener(user);
        scene.sturdy(scene.hunter(EntityType.ZOMBIE, 10.5D, 2.5D));
        Vec3 moved = scene.spot(3.5D, 2.0D, 3.5D);
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            helper.assertTrue(KingCrimsonConfig.epitaphForm() == EpitaphForm.MANGA && KingCrimsonConfig.epitaphClipSlowTime()
                    && KingCrimsonConfig.epitaphClipSlowFactor() == 0.5D && KingCrimsonConfig.epitaphClipSlowTicks(40) == 40
                    && KingCrimsonClientConfig.epitaphClipOpacity() == 35, "Manga config defaults drifted");
            scene.press(null).foreseeAll();
            user.setPos(moved);
        }));
        helper.onEachTick(() -> scene.guarded(() ->
                helper.assertTrue(!EpitaphPredictions.isForcedWalking(user), "Manga bound the caster to a track")));
        helper.runAfterDelay(45, () -> scene.guarded(() -> {
            var begins = wire.payloads(EpitaphClipPayload.class).stream().filter(p -> p.kind() == EpitaphClipPayload.Kind.BEGIN).toList();
            helper.assertTrue(begins.size() == 1, "Expected one Manga BEGIN, got " + begins.size());
            var begin = begins.getFirst();
            var frames = wire.payloads(EpitaphPhantomFramePayload.class);
            var playback = frames.stream().filter(frame -> frame.tick() >= 0).map(EpitaphPhantomFramePayload::tick).toList();
            helper.assertTrue(begin.lengthTicks() >= 20 && begin.lengthTicks() <= 60
                    && begin.dueInTicks() >= begin.lengthTicks() + 10
                    && frames.stream().anyMatch(frame -> frame.tick() == EpitaphPhantomFramePayload.OPENING)
                    && playback.equals(java.util.stream.IntStream.range(0, begin.lengthTicks()).boxed().toList()),
                    "Clip timing, opening or playback frames differed");
            helper.assertTrue(wire.payloads(EpitaphSessionPayload.class).isEmpty()
                    && wire.payloads(EpitaphForcedWalkPayload.class).isEmpty()
                    && user.position().distanceTo(moved) < 0.1D, "Manga used full-prediction packets or moved the caster");
            scene.finish("The default form is Manga");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_ep_clip_full")
    public static void theFullPredictionFormIsUnchanged(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-full");
        scene.base.onClose(TestOverrides.form(EpitaphForm.FULL_PREDICTION));
        var wire = KingCrimsonEraseFixture.listener(scene.user);
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            scene.press(null);
            helper.assertTrue(wire.payloads(EpitaphSessionPayload.class).stream().anyMatch(e -> e.kind() == EpitaphSessionPayload.Kind.BEGIN)
                    && wire.payloads(EpitaphForcedWalkPayload.class).stream().noneMatch(e -> e.kind() == EpitaphForcedWalkPayload.Kind.BEGIN)
                    && wire.payloads(EpitaphClipPayload.class).isEmpty()
                    && scene.level.getServer().tickRateManager().tickrate() == 20, "Full prediction delivery changed, or the caster is walked (NH-04)");
            scene.finish("Full prediction remains available");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_ep_clip_scope")
    public static void onlyTheCasterHostilesAndPlayersAreInScope(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-scope");
        var b = scene.other("kc-clip-b", 5.5D, 4.5D);
        var zombie = scene.mob(EntityType.ZOMBIE, 7.5D, 3.5D);
        var pig = scene.mob(EntityType.PIG, 8.5D, 3.5D);
        var villager = scene.mob(EntityType.VILLAGER, 10.5D, 3.5D);
        var angry = scene.mob(EntityType.WOLF, 12.5D, 3.5D);
        angry.setPersistentAngerTarget(scene.user.getUUID());
        angry.setRemainingPersistentAngerTime(100);
        var calm = scene.mob(EntityType.WOLF, 14.5D, 3.5D);
        calm.tame(scene.user);
        var golem = scene.mob(EntityType.IRON_GOLEM, 16.5D, 3.5D);
        var record = new EpitaphRecord(200);
        var bodies = tracks(record, scene.user, b, zombie, pig, villager, angry, calm, golem);
        ActorKey arrow = new ActorKey(-101);
        record.open(arrow, ActorKey.of(zombie), 40, true);
        record.add(50, hit(golem, b, 8));
        record.add(60, hit(zombie, villager, 5));
        var room = room(scene, record);
        var scope = EpitaphClipScope.of(scene.user, record, room, bodies);
        helper.assertTrue(List.of(scene.user, b, zombie, angry, golem).stream().allMatch(e -> scope.inScope(e.getId()))
                        && scope.inScope(arrow.id()) && List.of(pig, villager, calm).stream().noneMatch(e -> scope.inScope(e.getId())),
                "Manga scope did not distinguish hostiles, players, passive roots and children");
        // What is shown and what is chosen differ (revision 3): the golem's blow on B is shown, and done to nobody who foresees.
        var events = EpitaphClipEvents.of(record, 200, scope, room, id -> (LivingEntity) bodies.apply(id));
        helper.assertTrue(events.isEmpty(), "A result on somebody other than the caster became an event: " + events);
        scene.finish("Only relevant entities are in scope");
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_ep_clip_frames")
    public static void outOfScopePhantomsAreNeverSent(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-frames");
        var zombie = scene.mob(EntityType.ZOMBIE, 7.5D, 3.5D);
        var pig = scene.mob(EntityType.PIG, 9.5D, 3.5D);
        var record = new EpitaphRecord(20);
        var scope = EpitaphClipScope.of(scene.user, record, room(scene, record), tracks(record, scene.user, zombie, pig));
        PhantomStream stream = new PhantomStream(scene.user, SESSION, 20);
        for (int id : new int[] {scene.user.getId(), zombie.getId(), pig.getId(), -1}) {
            stream.show(2, id, new ClientboundRemoveEntitiesPacket(id));
        }
        var frame = stream.frame(2, scope::shows);
        var opening = stream.opening(3, scope::shows);
        helper.assertTrue(frame.size() == 3 && opening.size() == 3
                    && java.util.stream.IntStream.range(0, 3).allMatch(i -> java.util.Arrays.equals(frame.get(i), opening.get(i))),
                "An out-of-scope frame entered playback or OPENING");
        scene.finish("Both frame paths filter phantom packets");
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_ep_clip_causes")
    public static void theCauseWindowHoldsTheMoveAndItsEffect(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-causes");
        var attacker = scene.mob(EntityType.SKELETON, 9.5D, 3.5D);
        var other = scene.mob(EntityType.ZOMBIE, 12.5D, 3.5D);
        var arrow = scene.base.track(EntityType.ARROW.create(scene.level));
        var record = new EpitaphRecord(200);
        var bodies = tracks(record, scene.user, attacker, other);
        record.open(ActorKey.of(arrow), ActorKey.of(attacker), 100, true);
        var state = new ActionReplayState(new byte[] {1}, List.of());
        record.add(20, new RecordedOp.Action(ActorKey.of(other), 0, state, false));
        record.add(90, new RecordedOp.Action(ActorKey.of(attacker), 0, state, false));
        record.add(100, new RecordedOp.Spawn(ActorKey.of(attacker), ActorKey.of(arrow), EntityType.ARROW, new CompoundTag(), false));
        record.add(110, hit(other, scene.user, 2));
        record.add(110, hit(attacker, scene.user, 5));
        record.add(111, hit(other, scene.user, 3));
        record.add(115, new RecordedOp.Damage(ActorKey.of(arrow), ActorKey.of(scene.user),
                    scene.level.damageSources().arrow(arrow, attacker), 4, 11));
        record.add(130, new RecordedOp.Damage(ActorKey.of(scene.user), ActorKey.of(scene.user), scene.level.damageSources().fall(), 3, 8));
        for (int tick : new int[] {60, 68, 76}) {
            record.add(tick, new RecordedOp.Particles(ActorKey.of(attacker), ActorKey.NONE,
                    net.minecraft.core.particles.ParticleTypes.SMOKE, false, 0, 0, 0, 1, 0, 0, 0, 0));
        }
        record.add(84, hit(attacker, scene.user, 4));
        var room = room(scene, record);
        var events = EpitaphClipEvents.of(record, 200, EpitaphClipScope.of(scene.user, record, room, bodies), room,
                id -> (LivingEntity) bodies.apply(id));
        // The fall at 130 is done to him by nobody: no event (revision 3, R1). The zombie's second blow at 111 reaches back
        // only to its blow at 110 (R4).
        helper.assertTrue(events.stream().map(ClipEvent::causeStart).toList().equals(List.of(60, 90, 101, 90))
                    && events.get(1).effectEnd() == 115, "Wrong cause windows or duplicate damage: " + events);
        scene.finish("Cause windows include the direct move");
    }

    @GameTest(template = "empty", batch = "kc_ep_clip_choose")
    public static void theClipHoldsTheCauseOfItsMoment(GameTestHelper helper) {
        for (int seed = 0; seed < 64; seed++) {
            var clip = EpitaphClipChooser.choose(List.of(event(120, 100, 125, 50)), 200, 5, RandomSource.create(seed));
            helper.assertTrue(clip.start() <= 100 && clip.start() + clip.length() > 125 && clip.length() >= 26
                    && clip.length() <= 60 && clip.start() >= 5 + clip.length() + 10 && clip.start() + clip.length() <= 200
                    && clip.peak() == 120, "A chosen window omitted part of its cause: " + clip);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kc_ep_clip_cut")
    public static void theClipAvoidsCuttingAnotherCause(GameTestHelper helper) {
        for (int seed = 0; seed < 64; seed++) {
            var clip = EpitaphClipChooser.choose(List.of(event(120, 100, 125, 50), event(98, 80, 103, 30)), 200, 5,
                    RandomSource.create(seed));
            helper.assertTrue(clip.start() <= 80 || clip.start() > 98, "Cut a second cause despite a clean alternative: " + clip);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_clip_none")
    public static void noEventMeansNoClip(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-none");
        RandomSource random = RandomSource.create(1);
        helper.assertTrue(EpitaphClipChooser.choose(List.of(), 200, 5, random).equals(EpitaphClip.NONE)
                && EpitaphClipChooser.choose(List.of(event(30, 20, 35, 20)), 200, 5, random).equals(EpitaphClip.NONE)
                && EpitaphClipChooser.choose(List.of(event(50, 45, 55, 20)), 60, 30, random).equals(EpitaphClip.NONE),
                "An empty or unusably early future produced a clip");
        // near him and not pointed at: one he points at is an event by itself (KingCrimsonEpitaphAimedGameTests)
        scene.mob(EntityType.PIG, 7.5D, 3.5D);
        helper.runAfterDelay(5, () -> scene.guarded(() -> scene.press(null).foreseeAll()));
        helper.runAfterDelay(47, () -> scene.guarded(() -> {
            var wire = KingCrimsonEraseFixture.listener(scene.user);
            helper.assertTrue(wire.payloads(EpitaphClipPayload.class).stream().anyMatch(p -> p.reason() == EpitaphClipPayload.Reason.NOTHING)
                    && wire.sentSince(0).stream().anyMatch(p -> p instanceof ClientboundSystemChatPacket bar && bar.overlay()
                        && bar.content().getContents() instanceof TranslatableContents text
                        && text.getKey().equals("rotp_kingcrimson.message.epitaph_saw_nothing"))
                    && !EpitaphClipSlowdown.active() && FateLedger.sessions(scene.level.getServer()).stream().noneMatch(LedgerSession::running),
                    "No-result press omitted its message or started an effect");
            scene.finish("No relevant event means no clip");
        }));
    }

    // Revision 3 (R8): only the caster's results, each carried by its attacker; whole causes only (revision 2's ruling).
    @GameTest(template = "empty", timeoutTicks = 45, batch = "kc_ep_clip_whole")
    public static void onlyResultsWhoseWholeCauseIsInTheClipAreFated(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-whole");
        var user = scene.user;
        var b = scene.other("kc-clip-whole-b", 5.5D, 3.5D);
        var zombie = scene.mob(EntityType.ZOMBIE, 7.5D, 3.5D);
        var skeleton = scene.mob(EntityType.SKELETON, 9.5D, 3.5D);
        var record = new EpitaphRecord(200);
        var bodies = tracks(record, user, b, zombie, skeleton);
        ActorKey child = new ActorKey(-102);
        record.open(child, ActorKey.of(zombie), 110, true);
        record.add(99, hit(zombie, user, 2));
        record.add(110, new RecordedOp.Action(ActorKey.of(skeleton), 0, new ActionReplayState(new byte[] {1}, List.of()), false));
        record.add(124, hit(skeleton, user, 2));
        record.add(128, hit(zombie, b, 2));
        record.add(130, new RecordedOp.Death(ActorKey.of(user), ActorKey.of(zombie), user.damageSources().playerAttack(user), List.of(), 0));
        record.add(131, hit(zombie, user, 3));
        record.add(131, new RecordedOp.Effect(ActorKey.of(zombie), ActorKey.of(user), new MobEffectInstance(MobEffects.POISON, 100, 2)));
        record.add(132, new RecordedOp.EffectRemoved(ActorKey.of(user), ActorKey.of(user), MobEffects.POISON));
        record.add(135, new RecordedOp.Damage(ActorKey.of(zombie), child, scene.level.damageSources().mobAttack(zombie), 4, 4));
        record.add(146, hit(zombie, user, 2));
        record.add(155, hit(zombie, user, 2));
        var nodes = nodes(scene, record, bodies, new EpitaphClip(120, 30, 130), 10);
        // the hit is a cap of what it took in the vision; the effect beside it fixes nothing (the owner's rule, 2026-11-22)
        helper.assertTrue(nodes.size() == 1 && nodes.getFirst().kind().equals(FateKinds.INJURY)
                    && nodes.getFirst().subject().equals(user.getUUID()) && nodes.getFirst().offset() == 131 - 10 - EpitaphClipFate.LEAD_TICKS
                    && nodes.getFirst().payload().getFloat(FateKinds.CARRIED_DAMAGE) == 3.0F
                    && zombie.getUUID().equals(nodes.getFirst().payload().getUUID(FateKinds.CARRIED_BY))
                    && nodes.getFirst().payload().getInt(FateKinds.WINDOW) == EpitaphClipFate.HIT_WINDOW,
                "Fate included a clipped cause, a result on somebody else, the caster's own deed or the wrong state: " + nodes);
        scene.finish("Only whole causes of what is done to the caster produce fate nodes");
    }

    // Revision 3 (ruling 1, option B): the foreseen hit comes with its attacker, which is still there to deal it.
    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_ep_clip_is_due")
    public static void aCappedHitWithNoAttackLeavesHimWhole(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-due");
        var user = scene.user;
        var zombie = scene.mob(EntityType.ZOMBIE, 5.5D, 3.5D);
        zombie.setNoAi(true);
        var record = new EpitaphRecord(100);
        var bodies = tracks(record, user, zombie);
        record.add(40, hit(zombie, user, 12));
        var nodes = nodes(scene, record, bodies, new EpitaphClip(30, 20, 40), 10);
        int armed = 40 - 10 - EpitaphClipFate.LEAD_TICKS;
        helper.assertTrue(nodes.size() == 1 && nodes.getFirst().offset() == armed, "Injury offset is not relative to decision: " + nodes);
        var fade = apply(scene, nodes);
        scene.base.hold(32, 0, 52, 8);
        Vec3 moved = scene.spot(14.5D, 2.0D, 3.5D);
        helper.runAfterDelay(10, () -> user.absMoveTo(moved.x, moved.y, moved.z, 0, 0));
        int due = armed + EpitaphClipFate.HIT_WINDOW;
        // the owner's rule (2026-11-22): a hit is a cap on the attacker's attack, never a debt: with no attack, nothing
        helper.runAfterDelay(due + 4, () -> scene.guarded(() -> {
            helper.assertTrue(user.getHealth() == 20 && !fade.running() && fade.summary().voided() == 1,
                    "With no attack of its attacker, the foreseen hit was dealt: " + user.getHealth() + " " + fade.summary());
            scene.finish("A capped hit with no attack leaves him whole");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 85, batch = "kc_ep_clip_escape")
    public static void anEraseFreesTheCasterFromHisFate(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-escape");
        var b = scene.other("kc-clip-escape-b", 5.5D, 3.5D);
        var ledger = apply(scene, List.of(injury(scene.user, 40), injury(b, 40)));
        EpitaphClipFates.add(scene.user, SESSION, ledger, new EpitaphClip(40, 20, 40), true);
        EpitaphClipSlowdown.begin(scene.level.getServer(), scene.level, scene.user.getUUID(), SESSION, 30);
        helper.runAfterDelay(10, () -> scene.guarded(() ->
                helper.assertTrue(scene.base.holdErase(scene.user).isActionSuccess, "Time Erase refused during the clip")));
        helper.runAfterDelay(42, () -> scene.guarded(() -> {
            helper.assertTrue(scene.user.getHealth() == 20 && b.getHealth() <= 8 && !EpitaphClipSlowdown.active()
                    && KingCrimsonEraseFixture.listener(scene.user).payloads(EpitaphClipPayload.class).stream()
                            .anyMatch(p -> p.session() == SESSION && p.reason() == EpitaphClipPayload.Reason.ERASED),
                    "Erase did not free only its caster and stop the caster's presentation");
            scene.finish("The eraser alone escapes the fated injury");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 90, batch = "kc_ep_clip_private")
    public static void onlyTheCasterIsSentTheClip(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-private");
        // Both further from the zombie than the caster is: a zombie goes after the nearest player, and neither of them is
        // his foe (revision 3).
        var b = scene.base.wiredPlayer("kc-clip-viewer-b", 0.5D, 2.0D, 7.5D);
        var c = scene.base.wiredPlayer("kc-clip-viewer-c", 20.5D, 2.0D, 7.5D);
        var zombie = scene.sturdy(scene.hunter(EntityType.ZOMBIE, 10.5D, 2.5D));
        String[] foreseen = {""};
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            var session = rotp.addons.kingcrimson.epitaph.EpitaphSessions.predict(scene.user, List.of(zombie, b, c));
            session.foreseeAll();
            foreseen[0] = "; blows on the caster at " + KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                    .filter(hit -> hit.victim().equals(ActorKey.of(scene.user)))
                    .map(hit -> KingCrimsonEpitaphFixture.tickOf(session, hit) + ":" + hit.source().getMsgId()).toList()
                    + ", attacks at him " + KingCrimsonEpitaphFixture.ops(session, RecordedOp.Attack.class).stream()
                    .filter(a -> a.aimedAt().equals(ActorKey.of(scene.user)))
                    .map(a -> KingCrimsonEpitaphFixture.tickOf(session, a) + ":" + a.kind()).toList()
                    + ", all blows " + KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                    .map(hit -> KingCrimsonEpitaphFixture.tickOf(session, hit) + ":" + hit.actor().id() + ">" + hit.victim().id()).toList()
                    + ", room lived " + session.room().tick() + ", zombie " + zombie.getId() + " track "
                    + describe(session.record().track(zombie.getId())) + ", caster track " + describe(session.record().track(scene.user.getId()));
        }));
        helper.runAfterDelay(47, () -> scene.guarded(() -> {
            for (var viewer : List.of(b, c)) {
                var wire = KingCrimsonEraseFixture.listener(viewer);
                helper.assertTrue(wire.payloads(EpitaphClipPayload.class).isEmpty() && wire.payloads(EpitaphPhantomFramePayload.class).isEmpty()
                        && wire.payloads(EpitaphSessionPayload.class).isEmpty() && wire.payloads(EpitaphNoticePayload.class).isEmpty()
                        && wire.payloads(EpitaphForcedWalkPayload.class).isEmpty(), "Manga prediction packets reached another player");
            }
            var caster = KingCrimsonEraseFixture.listener(scene.user);
            helper.assertTrue(caster.payloads(EpitaphClipPayload.class).stream().anyMatch(p -> p.kind() == EpitaphClipPayload.Kind.BEGIN)
                    && !caster.payloads(EpitaphPhantomFramePayload.class).isEmpty(), "The caster received no clip: "
                    + caster.payloads(EpitaphClipPayload.class).stream().map(p -> p.kind() + "/" + p.reason()).toList() + foreseen[0]);
            scene.finish("Manga payloads go only to the caster");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_ep_clip_disabler")
    public static void aDisablerEndsTheCastersClipFate(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-disabler");
        var fate = apply(scene, List.of(injury(scene.user, 40)));
        EpitaphClipFates.add(scene.user, SESSION, fate, new EpitaphClip(40, 20, 40), true);
        ServerPlayer disabler = scene.other("kc-clip-nullifies", 4.5D, 3.5D);
        StandNullificationEvent.post(disabler, scene.user.position(), 16, KingCrimsonAddon.id("mock_disabler"));
        helper.assertTrue(!fate.running() && KingCrimsonAddon.id("disabler").equals(fate.endCause())
                && KingCrimsonEraseFixture.listener(scene.user).payloads(EpitaphClipPayload.class).stream()
                        .anyMatch(p -> p.reason() == EpitaphClipPayload.Reason.CANCELLED), "Disabler left a clip fate active");
        scene.finish("Disabler interrupts the caster's clip");
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_epitaph_slow_length")
    public static void theClipSlowsTimeForItsLength(GameTestHelper helper) {
        var scene = slowScene(helper);
        beginSlow(scene, SESSION, 6);
        assertRate(scene, 10);
        helper.runAfterDelay(5, () -> assertRate(scene, 10));
        helper.runAfterDelay(7, () -> {
            assertRate(scene, 20);
            scene.finish("The clip's slowdown expired");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_epitaph_slow_switch")
    public static void theSwitchAndTheFactorAreHonoured(GameTestHelper helper) {
        var scene = slowScene(helper);
        TestOverrides.slow(false, 0.5D, 6);
        beginSlow(scene, SESSION, 6);
        assertRate(scene, 20);
        TestOverrides.slow(true, 1.0D, 6);
        beginSlow(scene, SESSION, 6);
        assertRate(scene, 20);
        TestOverrides.slow(true, 0.25D, 6);
        beginSlow(scene, SESSION, KingCrimsonConfig.epitaphClipSlowTicks(40));
        assertRate(scene, 5);
        helper.runAfterDelay(7, () -> {
            assertRate(scene, 20);
            scene.finish("The switch, factor and duration apply");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_epitaph_slow_external")
    public static void aRateNotOursIsLeftAlone(GameTestHelper helper) {
        var scene = slowScene(helper);
        var rate = scene.level.getServer().tickRateManager();
        rate.setTickRate(15);
        beginSlow(scene, SESSION, 6);
        assertRate(scene, 15);
        rate.setTickRate(20);
        rate.setFrozen(true);
        try {
            beginSlow(scene, SESSION, 6);
            assertRate(scene, 20);
        } finally {
            rate.setFrozen(false);
        }
        beginSlow(scene, SESSION, 6);
        assertRate(scene, 10);
        rate.setTickRate(12);
        helper.runAfterDelay(7, () -> {
            assertRate(scene, 12);
            rate.setTickRate(20);
            scene.finish("Operator rates stay in effect");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 45, batch = "kc_epitaph_slow_accelerated")
    public static void noSlowdownWhileTheLevelIsAccelerated(GameTestHelper helper) {
        var scene = slowScene(helper);
        if (!rateProviderRegistered) {
            LevelTimeRates.register(KingCrimsonAddon.id("clip_gametest_acceleration"),
                    (level, channel) -> accelerated && channel == LevelTimeRates.Channel.TIME ? 4 : LevelTimeRates.NO_RATE);
            rateProviderRegistered = true;
        }
        accelerated = true;
        scene.base.onClose(() -> accelerated = false);
        beginSlow(scene, SESSION, 6);
        assertRate(scene, 20);
        accelerated = false;
        beginSlow(scene, SESSION, 6);
        assertRate(scene, 10);
        helper.runAfterDelay(2, () -> accelerated = true);
        helper.runAfterDelay(4, () -> {
            assertRate(scene, 20);
            scene.finish("Acceleration vetoes and ends slowdown");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 45, batch = "kc_epitaph_slow_overlap")
    public static void twoClipsDoNotStack(GameTestHelper helper) {
        var scene = slowScene(helper);
        beginSlow(scene, SESSION, 6);
        beginSlow(scene, SESSION + 1, 10);
        assertRate(scene, 10);
        helper.runAfterDelay(8, () -> assertRate(scene, 10));
        helper.runAfterDelay(11, () -> {
            assertRate(scene, 20);
            scene.finish("Overlapping clips share one rate");
        });
    }

    static String describe(@javax.annotation.Nullable rotp.addons.kingcrimson.epitaph.record.EntityTrack track) {
        return track == null ? "none" : track.firstTick() + ".." + track.lastTick() + " " + track.end() + " from "
                + track.frame(track.firstTick()).position() + " to " + track.frame(track.lastTick()).position();
    }

    static KingCrimsonEpitaphFixture scene(GameTestHelper helper, String name) {
        return scene(helper, name, 22, 8);
    }

    static KingCrimsonEpitaphFixture scene(GameTestHelper helper, String name, int length, int width) {
        var scene = new KingCrimsonEpitaphFixture(helper, name, 4, length, width, true, false);
        scene.budget(0);
        scene.base.onClose(() -> {
            EpitaphClipFates.endFor(scene.user, KingCrimsonAddon.id("gametest_cleanup"));
            EpitaphClipSlowdown.clear(scene.level.getServer());
        });
        return scene;
    }

    private static KingCrimsonEpitaphFixture slowScene(GameTestHelper helper) {
        var scene = scene(helper, "kc-clip-slow");
        scene.base.onClose(TestOverrides.slow(true, 0.5D, 6));
        var server = scene.level.getServer();
        scene.base.onClose(() -> server.tickRateManager().setTickRate(20));
        return scene;
    }

    private static void assertRate(KingCrimsonEpitaphFixture scene, float expected) {
        float rate = scene.level.getServer().tickRateManager().tickrate();
        scene.guarded(() -> scene.helper.assertTrue(rate == expected, "Tick rate " + rate + ", expected " + expected));
    }

    private static void beginSlow(KingCrimsonEpitaphFixture scene, int session, int ticks) {
        EpitaphClipSlowdown.begin(scene.level.getServer(), scene.level, scene.user.getUUID(), session, ticks);
    }

    static IntFunction<Entity> tracks(EpitaphRecord record, Entity... actors) {
        Map<Integer, Entity> bodies = new java.util.HashMap<>();
        for (Entity entity : actors) {
            ActorKey key = ActorKey.of(entity);
            record.open(key, key, 0, false);
            bodies.put(key.id(), entity);
        }
        return bodies::get;
    }

    static SandboxRoom room(KingCrimsonEpitaphFixture scene, EpitaphRecord record) {
        return new SandboxRoom(scene.level, record, 16);
    }

    static RecordedOp.Damage hit(LivingEntity attacker, LivingEntity victim, float amount) {
        return new RecordedOp.Damage(ActorKey.of(attacker), ActorKey.of(victim), attacker.damageSources().mobAttack(attacker),
                amount, victim.getMaxHealth() - amount);
    }

    private static ClipEvent event(int hit, int cause, int effect, int score) {
        return new ClipEvent(null, 1, hit, cause, effect, score, true);
    }

    static List<SettledNode> nodes(KingCrimsonEpitaphFixture scene, EpitaphRecord record, IntFunction<Entity> bodies,
            EpitaphClip clip, int decidedAt) {
        var room = room(scene, record);
        IntFunction<LivingEntity> living = id -> (LivingEntity) bodies.apply(id);
        var events = EpitaphClipEvents.of(record, record.foresight(), EpitaphClipScope.of(scene.user, record, room, bodies), room, living);
        return EpitaphClipFate.nodes(events, clip, decidedAt, living, id -> bodies.apply(id) != null ? bodies.apply(id).getUUID() : null,
                room);
    }

    private static SettledNode injury(ServerPlayer player, int offset) {
        return SettledNode.injury(player.getUUID(), offset, 8, 20, FateCause.ofAbility(KingCrimsonAddon.id("epitaph")), false);
    }

    static LedgerSession apply(KingCrimsonEpitaphFixture scene, List<SettledNode> nodes) {
        var server = scene.level.getServer();
        var fate = FateLedger.apply(server, FateLedger.settled(server, KingCrimsonAddon.id("epitaph_clip"), nodes), ApplyRequest.plain())
                .orElseThrow();
        scene.base.onClose(() -> fate.end(KingCrimsonAddon.id("gametest_cleanup")));
        return fate;
    }
}
