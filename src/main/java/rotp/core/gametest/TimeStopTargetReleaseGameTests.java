package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.SpaceRipperStingyEyesEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.network.s2c.TrTimeStopMovementGrantPacket;
import rotp.core.network.s2c.TrTimeStopPlayerStatePacket;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopTargetReleaseGameTests {
    private TimeStopTargetReleaseGameTests() {}

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void standTargetReleaseReachesSelfAndTrackersUntilTheSegmentEnds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        Vec3 center = center(helper);
        Pig owner = pig(helper, center.add(3, 0, 0));
        Pig bystander = pig(helper, center.add(5, 0, 0));
        try (RecordingPlayer observer = new RecordingPlayer(level, "TS-release-view");
                RecordingPlayer target = new RecordingPlayer(level, "TS-release-body")) {
            observer.join(center.add(-3, 0, 0));
            target.join(center);
            GameTestChunkSending.assertTracks(helper, observer, target, "the selected body");
            SpaceRipperStingyEyesEntity beam = new SpaceRipperStingyEyesEntity(level, target, true);
            try {
                helper.assertTrue(level.addFreshEntity(beam), "Could not add the owner's bound beam");
                start(helper, state, owner, target.chunkPosition(), 1, false);
                long original = mirrorStop(helper, observer, owner.getId()).segmentToken();
                helper.assertTrue(state.shouldFreeze(target) && state.shouldFreeze(bystander)
                        && state.shouldFreeze(beam) && TimeStopState.shouldFreezeClientEntity(target),
                        "Fixture must start with the selected body, bystander and bound beam frozen");

                state.releaseTargetFromOtherStandStops(target, observer.getUUID()::equals);
                helper.assertTrue(state.getInstance(owner.getId()).orElseThrow().isActive()
                        && state.isTimeStopped(target.chunkPosition()) && !state.interruptTickEarly(target)
                        && state.shouldFreeze(bystander) && state.shouldFreeze(beam),
                        "Release must admit only the selected body to its server tick and keep the field active");
                helper.assertTrue(!target.hasEffect(ModStatusEffects.TIME_STOP) && !TimeStopTravel.gravityOff(target),
                        "A targeted release must leave the ability's movement permissions independent");

                var ownGrant = releasePacket(helper, target, target.getId());
                var trackedGrant = releasePacket(helper, observer, target.getId());
                helper.assertTrue(ownGrant.equals(trackedGrant) && ownGrant.segments() == null
                        && ownGrant.releasedSegments().equals(Set.of(original)),
                        "The segment-specific release must reach the body and each tracking viewer");
                var sentAwareness = target.latest(TrTimeStopPlayerStatePacket.class, packet -> true);
                var awareness = onWire(helper, TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC, sentAwareness);
                helper.assertTrue(awareness.canSee() && awareness.canMove() && !awareness.frozenView()
                        && !awareness.canMoveWithoutTargetRelease(),
                        "The target's player state must restore control and vision with the original owner rule intact");
                trackedGrant.applyToLevel(level);
                helper.assertTrue(!TimeStopState.shouldFreezeClientEntity(target)
                        && TimeStopState.shouldFreezeClientEntity(bystander)
                        && TimeStopState.shouldFreezeClientEntity(beam)
                        && !TimeStopState.shouldFreezeClientPresentation(target, observer, false)
                        && !TimeStopState.shouldFreezeClientPresentation(target, target, awareness.canMoveWithoutTargetRelease())
                        && TimeStopState.shouldFreezeClientPresentation(bystander, target, awareness.canMoveWithoutTargetRelease())
                        && TimeStopState.shouldFreezeClientPresentation(beam, target, awareness.canMoveWithoutTargetRelease()),
                        "Client entity ticking and render interpolation must free only the selected body");

                observer.payloads.remove(trackedGrant);
                state.syncMovementGrant(observer, target);
                helper.assertTrue(releasePacket(helper, observer, target.getId()).equals(trackedGrant),
                        "The start-tracking sync must also send the current release");

                start(helper, state, bystander, target.chunkPosition(), 1, false);
                mirrorStop(helper, observer, bystander.getId());
                helper.assertTrue(state.shouldFreeze(target) && TimeStopState.shouldFreezeClientEntity(target),
                        "A new ordinary overlap must freeze the released body while the original field stays active");
                state.removeInstance(bystander.getId());
                helper.assertTrue(mirrorStop(helper, observer, bystander.getId()).remove()
                        && !state.shouldFreeze(target) && !TimeStopState.shouldFreezeClientEntity(target),
                        "Ending the ungranted overlap must restore the original segment's release");
                state.removeInstance(owner.getId());
                helper.assertTrue(mirrorStop(helper, observer, owner.getId()).remove(),
                        "The client must receive the original field's authoritative removal");
                start(helper, state, owner, target.chunkPosition(), 1, false);
                long replacement = mirrorStop(helper, observer, owner.getId()).segmentToken();
                helper.assertTrue(replacement != original && state.shouldFreeze(target)
                        && TimeStopState.shouldFreezeClientEntity(target)
                        && TimeStopState.shouldFreezeClientPresentation(target, observer, false),
                        "A fresh stop by the same owner must freeze the body again on both sides");
            }
            finally {
                state.removeInstance(owner.getId());
                state.removeInstance(bystander.getId());
                TimeStopState.bindClientPhysicsLevel(null);
                beam.discard();
            }
        }
        finally {
            owner.discard();
            bystander.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
    public static void standTargetReleaseRespectsOwnCasterOwnedAndAbsoluteStops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        Vec3 center = center(helper);
        Pig target = pig(helper, center);
        Pig foreignOwner = pig(helper, center.add(3, 0, 0));
        Pig protectedOwner = pig(helper, center.add(-3, 0, 0));
        Pig absoluteOwner = pig(helper, center.add(16, 0, 0));
        try {
            ChunkPos chunk = target.chunkPosition();
            target.fallDistance = 3.0F;
            start(helper, state, target, chunk, 1, false);
            start(helper, state, protectedOwner, chunk, 1, false);
            start(helper, state, foreignOwner, chunk, 1, false);
            AtomicInteger resumes = new AtomicInteger();
            state.queueOnTimeResume(target, resumes::incrementAndGet);
            state.releaseTargetFromOtherStandStops(target, protectedOwner.getUUID()::equals);
            state.removeInstance(protectedOwner.getId());
            helper.assertTrue(state.shouldFreeze(target) && target.isNoAi() && resumes.get() == 0,
                    "The target's own stop must retain its existing freeze rule");
            start(helper, state, protectedOwner, chunk, 1, false);
            state.releaseTargetFromOtherStandStops(target, protectedOwner.getUUID()::equals);
            state.removeInstance(target.getId());
            helper.assertTrue(state.shouldFreeze(target) && state.isTimeStopped(chunk),
                    "The invoking caster's stop must retain its existing freeze rule");
            state.removeInstance(protectedOwner.getId());
            helper.assertTrue(!state.shouldFreeze(target) && !target.isNoAi() && target.fallDistance == 3.0F
                    && resumes.get() == 1 && state.getInstance(foreignOwner.getId()).orElseThrow().isActive(),
                    "Removing the last protected overlap must restore AI and run the target's resume queue once");

            // Put the absolute owner outside the ordinary stop so the two fields can coexist.
            start(helper, state, absoluteOwner, chunk, 2, true);
            state.releaseTargetFromOtherStandStops(target, protectedOwner.getUUID()::equals);
            helper.assertTrue(state.shouldFreeze(target) && state.getInstance(absoluteOwner.getId()).isPresent()
                    && state.getInstance(foreignOwner.getId()).isPresent(),
                    "An absolute overlap must still freeze the target and keep both fields active");
            state.endAbsoluteStopForDepartingOwner(absoluteOwner);
            int before = target.tickCount;
            level.tickNonPassenger(target);
            helper.assertTrue(target.tickCount == before + 1 && resumes.get() == 1,
                    "The original release must still admit a real entity tick after the absolute overlap ends");
        }
        finally {
            state.endAbsoluteStopForDepartingOwner(absoluteOwner);
            state.removeInstance(target.getId());
            state.removeInstance(protectedOwner.getId());
            state.removeInstance(foreignOwner.getId());
            target.discard();
            foreignOwner.discard();
            protectedOwner.discard();
            absoluteOwner.discard();
        }
        helper.succeed();
    }

    private static void start(GameTestHelper helper, TimeStopState state, LivingEntity owner,
            ChunkPos center, int range, boolean absolute) {
        helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(owner.getId(), 80, 80, center,
                range, owner.getId(), "target_release_test").withAbsolute(absolute)), "Could not start the fixture stop");
    }

    private static Vec3 center(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(new BlockPos(0, 5, 0));
        ChunkPos chunk = new ChunkPos(origin);
        return new Vec3(chunk.getMiddleBlockX() + 0.5, origin.getY(), chunk.getMiddleBlockZ() + 0.5);
    }

    private static Pig pig(GameTestHelper helper, Vec3 pos) {
        ServerLevel level = helper.getLevel();
        Pig pig = EntityType.PIG.create(level);
        helper.assertTrue(pig != null, "Could not create a fixture pig");
        pig.setPos(pos);
        helper.assertTrue(level.addFreshEntity(pig), "Could not add a fixture pig");
        return pig;
    }

    private static TrTimeStopInstancePacket mirrorStop(GameTestHelper helper, RecordingPlayer receiver, int id) {
        var packet = receiver.latest(TrTimeStopInstancePacket.class, instance -> instance.id() == id);
        var decoded = onWire(helper, TrTimeStopInstancePacket.Handler.STREAM_CODEC, packet);
        if (decoded.remove()) {
            TimeStopState.removeClientInstance(id);
        }
        else {
            TimeStopState.putClientInstance(helper.getLevel(), decoded.toInstance(),
                    new TimeStopState.ClientSegment(decoded.presentation(), decoded.segmentToken()));
        }
        return decoded;
    }

    private static TrTimeStopMovementGrantPacket releasePacket(GameTestHelper helper, RecordingPlayer receiver, int id) {
        var packet = receiver.latest(TrTimeStopMovementGrantPacket.class, grant -> grant.entityId() == id);
        return onWire(helper, TrTimeStopMovementGrantPacket.Handler.STREAM_CODEC, packet);
    }

    private static <T> T onWire(GameTestHelper helper, StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
        helper.assertTrue(packet != null, "A fixture did not receive its native time-stop packet");
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            codec.encode(wire, packet);
            T decoded = codec.decode(wire);
            helper.assertTrue(packet.equals(decoded) && !wire.isReadable(), "A time-stop packet changed on the wire");
            return decoded;
        }
        finally {
            wire.release();
        }
    }

    private static final class RecordingPlayer extends ServerPlayer implements AutoCloseable {
        final List<CustomPacketPayload> payloads = new ArrayList<>();
        final EmbeddedChannel channel;

        RecordingPlayer(ServerLevel level, String name) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            this.channel = new EmbeddedChannel(connection);
            this.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {
                    record(packet);
                }
            };
        }

        void join(Vec3 pos) {
            setPos(pos);
            serverLevel().addNewPlayer(this);
            GameTestChunkSending.markSentAround(this);
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(this::record);
            }
            else if (packet instanceof ClientboundCustomPayloadPacket custom) {
                payloads.add(custom.payload());
            }
        }

        <T extends CustomPacketPayload> T latest(Class<T> type, Predicate<T> matches) {
            return payloads.reversed().stream().filter(type::isInstance).map(type::cast).filter(matches).findFirst().orElse(null);
        }

        @Override public void close() {
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
