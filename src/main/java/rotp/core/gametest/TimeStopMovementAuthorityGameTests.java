package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopMovementAuthorityGameTests {
    private static final PowerSkillUnlocks.Owner UNLOCKS =
            PowerSkillUnlocks.register(JojoMod.resLoc("time_stop_movement_authority_gametest"));

    private TimeStopMovementAuthorityGameTests() {}

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void carriedEffectCannotGrantTravelInTheDestinationStop(GameTestHelper helper) {
        ServerLevel origin = helper.getLevel();
        ServerLevel destination = origin.getServer().getLevel(Level.NETHER);
        helper.assertTrue(destination != null, "Fixture needs the Nether");
        ServerPlayer caster = timeStopPlayer(helper);
        var from = origin.getData(ModDataAttachmentTypes.TIME_STOP.get());
        var to = destination.getData(ModDataAttachmentTypes.TIME_STOP.get());
        BlockPos cell = GameTestChunkTickets.offGridCell(helper, 58).atY(112);
        double x = cell.getX() + 0.5;
        double z = cell.getZ() + 0.5;
        ChunkPos there = new ChunkPos(cell);
        int foreignId = -8_300_001;
        try {
            caster.addEffect(effect(120));
            helper.assertTrue(from.tryPutInstance(new TimeStopState.Instance(caster.getId(),
                    120, 120, caster.chunkPosition(), 1, caster.getId(), "transfer_test")), "Origin stop was refused");
            helper.assertTrue(TimeStopTravel.gravityOff(caster), "The origin stop did not grant travel");
            helper.assertTrue(to.tryPutInstanceHeldWithoutUser(new TimeStopState.Instance(foreignId,
                    120, 120, there, 1, -1, "transfer_test")), "Destination stop was refused");
            helper.assertTrue(caster.changeDimension(new DimensionTransition(destination,
                    new Vec3(x, cell.getY(), z), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)) == caster
                    && caster.level() == destination, "Native dimension transfer did not complete");
            helper.assertTrue(caster.hasEffect(ModStatusEffects.TIME_STOP) && from.getInstance(caster.getId()).isPresent(),
                    "Fixture must keep the origin effect and the independent origin stop");
            helper.assertTrue(TimeStopTravel.beginMove(caster) == null,
                    "The origin effect granted gravity-free travel in the destination stop");
            helper.assertTrue(caster.addEffect(effect(180)), "A fresh destination effect was refused");
            helper.assertTrue(TimeStopTravel.gravityOff(caster), "An actual destination grant must allow travel");
        }
        finally {
            from.removeInstance(caster.getId());
            to.removeInstance(foreignId);
            caster.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void nonOwnerGrantUsesTheRemainingOriginalOverlap(GameTestHelper helper) {
        ServerPlayer mover = timeStopPlayer(helper);
        try {
            GameTestTimeStops.Held first = GameTestTimeStops.hold(helper, mover.chunkPosition(), 1, 100);
            GameTestTimeStops.Held second = GameTestTimeStops.hold(helper, mover.chunkPosition(), 1, 80);
            mover.addEffect(effect(100));
            helper.assertTrue(TimeStopState.getMovementStop(mover).id() == first.id, "Foreign-only grant did not select longest original stop");
            first.release();
            helper.assertTrue(TimeStopState.getMovementStop(mover).id() == second.id, "Remaining authorized overlap lost the grant");
            GameTestTimeStops.hold(helper, mover.chunkPosition(), 1, 90);
            second.release();
            helper.assertTrue(mover.hasEffect(ModStatusEffects.TIME_STOP) && !TimeStopTravel.gravityOff(mover),
                    "A later segment inherited an unrelated effect grant");
        }
        finally {
            mover.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void localCountdownCannotEndPhysicsBeforeServerRemoval(GameTestHelper helper) {
        var observer = EntityType.PIG.create(helper.getLevel());
        helper.assertTrue(observer != null, "Could not create the physics fixture");
        observer.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        int id = 8_300_003;
        ChunkPos center = observer.chunkPosition();
        var opening = new TimeStopState.Instance(id, 2, 2, center, 1, -1, "lag_test").withStartupDelay(1);
        var initialSegment = new TimeStopState.ClientSegment(TimeStopState.SegmentPresentation.FULL_OPENING, 31);
        TimeStopState.putClientInstance(helper.getLevel(), opening, initialSegment);
        try {
            helper.assertTrue(TimeStopState.shouldFreezeClientEntity(observer), "Setup did not freeze client physics");
            for (int i = 0; i < 5; i++) {
                TimeStopState.tickClientInstances();
            }
            helper.assertTrue(TimeStopState.getClientDisplayInstance(center).isEmpty(), "Local presentation did not expire");
            helper.assertTrue(TimeStopState.shouldFreezeClientEntity(observer),
                    "Client countdown ended physics before the server removed the segment");
            helper.assertTrue(TimeStopState.getClientPhysicsInstance(helper.getLevel(), id).orElseThrow().isStartupSettling(),
                    "Local countdown advanced the authoritative opening state");
            TimeStopState.putClientInstance(helper.getLevel(), opening.tickDown(), initialSegment);
            helper.assertTrue(!TimeStopState.getClientPhysicsInstance(helper.getLevel(), id).orElseThrow().isStartupSettling(),
                    "The authoritative opening update did not release the legacy float gate");
        }
        finally {
            TimeStopState.removeClientInstance(id);
        }
        helper.assertTrue(!TimeStopState.shouldFreezeClientEntity(observer), "Authoritative removal did not release client physics");
        TimeStopState.putClientInstance(helper.getLevel(), new TimeStopState.Instance(id, 2, 2, center, 1, -1, "swift_test"),
                new TimeStopState.ClientSegment(TimeStopState.SegmentPresentation.SWIFT_STEADY, 32));
        helper.assertTrue(TimeStopState.shouldFreezeClientEntity(observer), "Swift did not restart physics");
        TimeStopState.bindClientPhysicsLevel(null);
        helper.assertTrue(!TimeStopState.shouldFreezeClientEntity(observer), "Old client level retained physics after detaching");
        helper.succeed();
    }

    private static MobEffectInstance effect(int duration) {
        return new MobEffectInstance(ModStatusEffects.TIME_STOP, duration, 0, false, false);
    }

    private static ServerPlayer timeStopPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "ts-auth-mock");
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 5, 1))));
        helper.assertTrue(level.addFreshEntity(player), "Could not track the motion mock");
        try {
            var power = PowerClass.STAND.attachGet(player);
            var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
            helper.assertTrue(stand != null && StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                    == StandPowerTransitions.Status.APPLIED, "Fixture could not give Star Platinum");
            power.setResolveLevel(4);
            UNLOCKS.forceUnlock(power, "time_stop");
            return player;
        }
        catch (RuntimeException | Error failure) {
            GameTestPlayers.discardAfterFailedSetup(player);
            throw failure;
        }
    }
}
