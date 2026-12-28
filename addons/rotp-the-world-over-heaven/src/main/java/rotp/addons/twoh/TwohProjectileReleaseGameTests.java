package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.ProjectileReleasePayloads.Fx;
import rotp.addons.twoh.net.ProjectileReleasePayloads.Phase;
import rotp.addons.twoh.net.ProjectileReleasePayloads.Request;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohProjectileReleaseGameTests {
    private TwohProjectileReleaseGameTests() {}

    @GameTest(template = "empty", batch = "twohReleaseSequence", timeoutTicks = 24)
    public static void releaseFiresInOrderEveryThreeTicks(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var first = s.arrow(1);
        var replaced = s.arrow(2);
        var second = s.arrow(3);
        var third = s.arrow(4);
        for (Arrow arrow : List.of(third, second, replaced, first)) s.hold(arrow);
        long start = s.level.getGameTime();
        helper.assertTrue(TwohProjectileRelease.request(s.player, false) == 1
                        && first.ownedBy(s.player) && first.getDeltaMovement().z > 0.9
                        && TwohProjectileStasis.authoredCount(s.player) == 3,
                "Only the oldest projectile should leave immediately, toward the player's aim");
        helper.assertTrue(TwohProjectileRelease.request(s.player, false) == 0,
                "A repeated sequence press bypassed the three-tick interval");
        var old = TwohProjectileStasis.state(replaced);
        helper.assertTrue(TwohProjectileStasis.restore(replaced, old.id()), "The old hold could not be restored");
        s.hold(replaced);
        var replacement = TwohProjectileStasis.state(replaced);
        s.player.setYRot(90);

        List<Long> ticks = new ArrayList<>();
        List<Arrow> order = new ArrayList<>();
        Consumer<LevelTickEvent.Post> observe = event -> {
            if (event.getLevel() != s.level) return;
            for (Arrow arrow : List.of(second, third)) {
                if (arrow.ownedBy(s.player) && !order.contains(arrow)) {
                    order.add(arrow);
                    ticks.add(s.level.getGameTime() - start);
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LevelTickEvent.Post.class, observe);
        s.cleanup.add(() -> NeoForge.EVENT_BUS.unregister(observe));
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(order.equals(List.of(second, third)) && ticks.equals(List.of(3L, 6L)),
                    "Expected the next two real arrows at +3 and +6, observed " + ticks + " in order " + order);
            helper.assertTrue(second.getDeltaMovement().x < -0.8 && third.getDeltaMovement().x < -0.8,
                    "A later shot kept the aim from the first press");
            helper.assertTrue(replacement.equals(TwohProjectileStasis.state(replaced))
                            && TwohProjectileStasis.authoredCount(s.player) == 1,
                    "A queued entry consumed a replacement hold on the same entity");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohReleaseVolley")
    public static void volleyUsesHeldEntitiesAndManualStandAimOnce(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var other = new TwohMockPlayer(helper);
        Arrow arrow = s.arrow(1);
        arrow.setOwner(other);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        var snowball = s.add(new Snowball(EntityType.SNOWBALL, s.level), s.player.getEyePosition().add(2, 0, 2));
        snowball.setNoGravity(true);
        snowball.setDeltaMovement(0, 0, -0.65);
        var embedded = s.arrow(3);
        embedded.inGround = true;
        var foreign = s.arrow(4);
        for (Projectile shot : List.of(arrow, snowball, embedded)) s.hold(shot);
        helper.assertTrue(TwohProjectileStasis.freeze(other, foreign, TheWorldOverHeavenAddon.id("proj_stasis"),
                3, Optional.empty()), "Could not create a foreign hold");
        helper.assertTrue(told(s.player, arrow) && told(s.player, snowball) && told(other, foreign)
                        && !told(other, arrow) && !told(s.player, foreign) && !told(s.player, embedded),
                "A client is told wrongly which held shots wait for its player");

        s.stand.setManuallyControlled(true);
        s.stand.setYRot(-90);
        s.stand.setXRot(0);
        Vec3 eye = s.stand.getEyePosition();
        var target = s.add(EntityType.COW.create(s.level), eye.add(7, -0.6, 0));
        Vec3 point = target.getBoundingBox().clip(eye, eye.add(s.stand.getLookAngle().scale(24))).orElseThrow();
        helper.assertTrue(TwohProjectileRelease.request(s.player, true) == 2,
                "A volley must release both eligible holds immediately");
        for (Projectile shot : List.of(arrow, snowball)) {
            helper.assertTrue(s.level.getEntity(shot.getUUID()) == shot && shot.ownedBy(s.player)
                            && TwohProjectileStasis.state(shot) == null
                            && shot.getDeltaMovement().normalize().dot(point.subtract(shot.position()).normalize()) > 0.99999,
                    "The volley did not launch the original entity at the manual Stand's crosshair");
        }
        helper.assertTrue(!arrow.isNoGravity() && arrow.pickup == AbstractArrow.Pickup.DISALLOWED
                        && snowball.isNoGravity() && Math.abs(arrow.getDeltaMovement().length() - 1) < 1.0E-5
                        && Math.abs(snowball.getDeltaMovement().length() - 0.65) < 1.0E-5,
                "The volley changed gravity, pickup permissions or pre-stasis speed");
        helper.assertTrue(TwohProjectileRelease.request(s.player, true) == 0
                        && TwohProjectileStasis.authoredCount(s.player) == 1
                        && TwohProjectileStasis.restorable(other, foreign) != null
                        && TwohProjectileStasis.restorable(s.player, embedded) != null,
                "A replay fired a shot twice, stole another author's hold or uprooted an arrow");
        helper.assertTrue(EventHooks.onProjectileImpact(arrow, new EntityHitResult(s.player)),
                "The released arrow could hit the caster");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohReleaseOwner")
    public static void takenShotIsPairedAgainWithItsNewOwner(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var other = new TwohMockPlayer(helper);
        Arrow arrow = s.arrow(1);
        arrow.setOwner(other);
        s.hold(arrow);
        try (var viewer = new TwohD4CCorpseGameTests.OnlinePlayer(helper)) {
            var chunks = s.level.getChunkSource();
            viewer.player.setChunkTrackingView(ChunkTrackingView.of(arrow.chunkPosition(), 2));
            viewer.player.connection.chunkSender.dropChunk(viewer.player, arrow.chunkPosition());
            chunks.move(viewer.player);
            helper.assertTrue(chunks.chunkMap.getPlayersWatching(arrow).contains(viewer.player),
                    "Setup: the viewer was not paired with the held arrow");
            viewer.sent().clear();
            helper.assertTrue(TwohProjectileRelease.request(s.player, true) == 1 && arrow.ownedBy(s.player),
                    "The held arrow was not released as the caster's");
            // a client learns a projectile's owner only from its spawn packet
            boolean paired = viewer.sent().stream()
                    .flatMap(packet -> packet instanceof ClientboundBundlePacket bundle
                            ? java.util.stream.StreamSupport.stream(bundle.subPackets().spliterator(), false)
                            : java.util.stream.Stream.of(packet))
                    .anyMatch(packet -> packet instanceof ClientboundAddEntityPacket add && add.getId() == arrow.getId()
                            && add.getData() == s.player.getId());
            helper.assertTrue(paired, "A viewer that already saw the taken arrow still has its old owner");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohReleaseSwitch")
    public static void volleyTakesOverAnActiveSequence(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var first = s.arrow(1);
        var second = s.arrow(2);
        var third = s.arrow(3);
        for (Arrow arrow : List.of(first, second, third)) s.hold(arrow);
        helper.assertTrue(TwohProjectileRelease.request(s.player, false) == 1, "The sequence did not start");
        Vec3 original = first.getDeltaMovement();
        s.player.setYRot(90);
        helper.assertTrue(TwohProjectileRelease.request(s.player, true) == 2
                        && first.getDeltaMovement().equals(original) && second.getDeltaMovement().x < -0.9
                        && third.getDeltaMovement().x < -0.9 && TwohProjectileStasis.authoredCount(s.player) == 0,
                "A volley must take over the remaining holds without steering the first shot again");
        s.hold(first);
        helper.assertTrue(TwohProjectileRelease.request(s.player, false) == 1,
                "The old sequence was still pending after the volley");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohReleaseKnife")
    public static void stoppedKnifeUsesPausedFlightOnlyOnce(GameTestHelper helper) {
        Scene s = new Scene(helper, true);
        s.player.setYRot(-90);
        s.player.setYHeadRot(-90);
        s.stand.setYRot(-90);
        s.stand.setYHeadRot(-90);
        var press = BufferingState.clickOnly();
        s.power.getAbility("knife_attack").onKeyPress(s.level, s.player, null, InputMethod.CLICK, 0, press);
        var attack = s.stand.getCurStandAction();
        helper.assertTrue(press.isActionSuccess && attack != null, "The Stand did not throw a knife");
        attack.setPhaseStart(ActionPhase.PERFORM);
        attack._tickAction();
        var knives = s.level.getEntitiesOfClass(KnifeEntity.class, AABB.ofSize(s.stand.position(), 8, 8, 8),
                knife -> knife.ownedBy(s.player));
        s.cleanup.add(() -> knives.forEach(Entity::discard));
        helper.assertTrue(knives.size() == 1, "Expected exactly one summoned knife");
        KnifeEntity knife = knives.getFirst();
        var time = s.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        s.cleanup.add(() -> time.endAbsoluteStopForDepartingOwner(s.player));
        var stop = TimeStopState.Instance.of(s.player.getId(), 40, 40, s.player.chunkPosition(), 1,
                s.player, "the_world_time_stop").withAbsolute(true);
        helper.assertTrue(time.tryPutInstance(stop), "The fixture did not enter absolute stop");
        for (int i = 0; i < 5; ++i) knife.tick();
        double speed = knife.getDeltaMovement().length();
        knife.tick();
        helper.assertTrue(knife.isAlive() && time.isTimeStopped(knife) && speed > 1
                        && knife.getDeltaMovement().equals(Vec3.ZERO), "The clear throw never paused in midair");
        helper.assertTrue(told(s.player, knife), "The client is not told that the stopped knife waits for its thrower");
        var blocked = s.arrow(1);
        s.hold(blocked);
        s.player.setYRot(0);
        Vec3 start = knife.position();
        helper.assertTrue(TwohProjectileRelease.request(s.player, true) == 1 && knife.canMoveInStoppedTime()
                        && Math.abs(knife.getDeltaMovement().length() - speed) < 1.0E-5
                        && TwohProjectileStasis.state(blocked) != null && time.shouldFreeze(blocked),
                "The knife lost its stored motion or the volley bypassed an arrow's time stop");
        knife.tick();
        helper.assertTrue(knife.getZ() - start.z > 1 && knife.getX() < start.x,
                "The next tick replaced the new direction with the original paused flight");
        for (int i = 0; i < 5; ++i) knife.tick();
        helper.assertTrue(knife.isAlive() && time.isTimeStopped(knife) && !knife.canMoveInStoppedTime()
                        && !told(s.player, knife) && TwohProjectileRelease.request(s.player, true) == 0,
                "A second press renewed the same knife's flight in the same stop");
        helper.succeed();
    }

    /** Whether this player's client learns that a press of theirs lets this held shot fly. */
    private static boolean told(ServerPlayer viewer, Projectile shot) {
        return TwohProjectileRelease.cue(viewer, shot, Phase.HELD).yours();
    }

    @GameTest(template = "empty")
    public static void projectileReleaseWirePreservesModeAndTrackerIdentity(GameTestHelper helper) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (boolean volley : new boolean[] { false, true }) {
                Request.STREAM_CODEC.encode(buf, new Request(volley));
                helper.assertTrue(Request.STREAM_CODEC.decode(buf).volley() == volley && !buf.isReadable(),
                        "Lost release mode");
            }
            for (Phase phase : Phase.values()) {
                var cue = new Fx(helper.getLevel().dimension().location(), 97, java.util.UUID.randomUUID(),
                        new Vec3(0.5, 2, -1), new Vec3(0.125, -0.25, 1), phase, phase == Phase.HELD);
                Fx.STREAM_CODEC.encode(buf, cue);
                helper.assertTrue(cue.equals(Fx.STREAM_CODEC.decode(buf)) && !buf.isReadable(),
                        "Lost tracker identity, motion or release phase");
            }
        }
        finally {
            buf.release();
        }
        helper.succeed();
    }

    private static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final TwohMockPlayer player;
        final StandPower power;
        final StandEntity stand;
        final List<Runnable> cleanup = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this(helper, false);
        }

        Scene(GameTestHelper helper, boolean trackPlayer) {
            this.helper = helper;
            level = helper.getLevel();
            helper.testInfo.addListener(this);
            player = new TwohMockPlayer(helper);
            BlockPos origin = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(origin);
            player.setPos(chunk.getMinBlockX() + 3.5, origin.getY() + 10, chunk.getMinBlockZ() + 6.5);
            player.setNoGravity(true);
            player.setYRot(0);
            player.setXRot(0);
            if (trackPlayer) helper.assertTrue(level.addFreshEntity(player), "Could not track the time stopper");
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(player, power), "Could not summon TWOH");
            stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.setPos(player.position());
            power.setStamina(power.getMaxStamina());
        }

        <T extends Entity> T add(T entity, Vec3 point) {
            entity.setPos(point);
            helper.assertTrue(level.addFreshEntity(entity), "Could not add a release fixture");
            cleanup.add(entity::discard);
            return entity;
        }

        Arrow arrow(int offset) {
            Arrow arrow = add(new Arrow(EntityType.ARROW, level), player.getEyePosition().add(offset, 0, 2));
            arrow.setDeltaMovement(0, 0, -1);
            return arrow;
        }

        void hold(Projectile shot) {
            helper.assertTrue(TwohProjectileStasis.freeze(player, shot, TheWorldOverHeavenAddon.id("proj_stasis"),
                    3, Optional.empty()), "The real stasis write failed");
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup.forEach(Runnable::run); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup.forEach(Runnable::run); }
        @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
