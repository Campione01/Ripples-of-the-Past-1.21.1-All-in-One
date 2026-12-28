package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.PositionEchoPayloads.Reply;
import rotp.addons.twoh.net.PositionEchoPayloads.Request;
import rotp.addons.twoh.net.PositionEchoPayloads.Sample;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.PositionHistory;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.EchoPose;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohPositionEchoGameTests {
    private TwohPositionEchoGameTests() {}

    @GameTest(template = "empty", batch = "twoh_position_echo")
    public static void echoStandInLiesFlatForASwimAndTipsForAGlide(GameTestHelper helper) {
        var body = new TwohMockPlayer(helper);
        EchoPose.apply(body, Pose.SWIMMING);
        helper.assertTrue(body.getPose() == Pose.SWIMMING && body.getSwimAmount(0F) == 1F && body.getSwimAmount(1F) == 1F
                        && !body.isFallFlying(), "A swim sample's stand-in stays upright");
        EchoPose.apply(body, Pose.FALL_FLYING);
        helper.assertTrue(body.getPose() == Pose.FALL_FLYING && body.isFallFlying()
                        && body.getFallFlyingTicks() == EchoPose.GLIDE_TICKS && body.getSwimAmount(1F) == 0F,
                "A glide sample's stand-in does not tip forward");
        EchoPose.apply(body, Pose.STANDING);
        helper.assertTrue(body.getPose() == Pose.STANDING && !body.isFallFlying() && body.getFallFlyingTicks() == 0
                        && body.getSwimAmount(1F) == 0F, "A standing sample keeps the swim or glide before it");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_position_echo")
    public static void positionEchoUsesAuthorizedSamplesAndCheckedLanding(GameTestHelper helper) {
        var replies = new ArrayList<Reply>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof Reply reply) {
                replies.add(reply);
            }
        });
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection, Set.of(Request.TYPE.id(), Reply.TYPE.id()));
        var power = PowerClass.STAND.attachGet(player);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(player, power), "Could not summon TWOH");
        TwohSoulEnergy.set(player, 10_000);

        var level = helper.getLevel();
        var clock = level.getServer().getWorldData().overworldData();
        long start = clock.getGameTime();
        int ticks = (int) TwohCorpseLimits.limitsFor(player, id("pos_rewind")).number("ticks", 60);
        var feet = helper.absolutePos(new BlockPos(3, 8, 2));
        var floor = level.getBlockState(feet.below());
        var space = level.getBlockState(feet);
        var landing = Vec3.atBottomCenterOf(feet).add(0.025, 0, 0);
        var route = List.of(landing, landing.add(0, 1, 2), landing.add(1, 0, 3), landing.add(2, 0, 1));
        var current = landing.add(3, 0, 0);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 8, 1));
        try {
            level.setBlockAndUpdate(feet.below(), Blocks.STONE.defaultBlockState());
            helper.assertTrue(OverwriteMarks.contact(player, cow), "Could not mark the moving target");
            for (int i = 0; i < route.size(); i++) {
                clock.setGameTime(start + i * ticks / 4);
                cow.moveTo(route.get(i), 10 + i, -5 - i);
                cow.yBodyRot = 20 + i;
                cow.setYHeadRot(30 + i);
                PositionHistory.onEntityTick(new EntityTickEvent.Post(cow));
            }
            clock.setGameTime(start + ticks);
            cow.moveTo(current, 100, 45);
            var effect = OverwriteDefinitions.current().operation(id("effect_beneficial"));
            helper.assertTrue(LivingOverwriteHandlers.apply(player, cow, effect, "minecraft:speed", 1, null, 20),
                    "Could not create the Restore Truth record");
            var record = OverwriteStates.records(cow).getFirst();
            var runtime = new TwohOverwriteRuntime();
            helper.assertTrue(runtime.openPage(player), "Could not open the Truth Page");
            var data = TwohOverwriteRuntime.state(player);
            var page = data.session.open(player, data);
            var row = page.marks().getFirst();
            var ref = new TargetRef(TargetKind.MARK, row.row());
            var query = Request.rewind(page.nonce(), 1, ref);
            var restore = Request.restore(page.nonce(), 2, ref, row.snapshot().states().getFirst().index());
            var stale = new SessionNonce(page.nonce().high(), page.nonce().low() ^ 1L);
            helper.assertTrue(TwohPositionEcho.preview(player, Request.rewind(stale, 4, ref)) == null
                    && TwohPositionEcho.preview(player, Request.armed(5)) == null,
                    "A foreign page or empty quick slot exposed history");
            var before = TwohSoulEnergy.get(player);
            cow.getPersistentData().put("rotp_twoh:position_anchor", new CompoundTag());
            var priorData = cow.getPersistentData().copy();
            NetworkRegistry.handleModdedPayload(player.connection,
                    new ServerboundCustomPayloadPacket(roundTrip(helper, Request.STREAM_CODEC, query)));
            helper.assertTrue(replies.size() == 1, "Expected a single negotiated position reply");
            var reply = roundTrip(helper, Reply.STREAM_CODEC, replies.getFirst());
            var trace = reply.trace();
            helper.assertTrue(query.equals(reply.request()) && trace != null && landing.equals(trace.landing())
                    && cow.getUUID().equals(trace.entityUuid()) && cow.getId() == trace.entityId()
                    && trace.dimension().equals(level.dimension().location())
                    && trace.samples().stream().map(Sample::position).toList().equals(route),
                    "The reply must carry the exact checked feet and sparse historical path");
            var pose = trace.samples().get(2);
            helper.assertTrue(pose.age() == ticks / 2 && pose.yaw() == 12 && pose.pitch() == -7
                    && pose.bodyYaw() == 22 && pose.headYaw() == 32, "Lost historical facing");
            var undo = TwohPositionEcho.preview(player, restore);
            helper.assertTrue(undo != null && current.equals(undo.landing()) && undo.samples().equals(trace.samples())
                    && TwohPositionEcho.preview(player, Request.restore(page.nonce(), 3, ref, Integer.MAX_VALUE)) == null,
                    "Restoring a live state must use its own issued row and keep the body in place");
            level.setBlockAndUpdate(feet, Blocks.STONE.defaultBlockState());
            helper.assertTrue(TwohPositionEcho.preview(player, query) == null, "A blocked rewind still advertised a landing");
            level.setBlockAndUpdate(feet, space);
            helper.assertTrue(cow.position().equals(current) && cow.getYRot() == 100 && before == TwohSoulEnergy.get(player)
                    && priorData.equals(cow.getPersistentData()) && OverwriteStates.find(cow, record.id()) != null,
                    "Preview moved the body, changed a record, pruned metadata or spent souls");
            var order = new TwohOverwriteOrder(id("pos_rewind"), TargetMode.CROSSHAIR, 0, "", "rewind", false, null);
            var result = TwohOverwriteWrites.write(player, data.session.resolve(ref), ref, order);
            helper.assertTrue(result.code() == ResultCode.SUCCESS && cow.position().distanceToSqr(trace.landing()) < 1.0E-10
                    && !cow.getPersistentData().contains("rotp_twoh:position_anchor"),
                    "The real write must use the advertised feet and perform normal cleanup");
            OverwriteMarks.forget(player, cow.getUUID());
            helper.assertTrue(TwohPositionEcho.preview(player, query) == null
                    && TwohPositionEcho.preview(player, restore) == null, "Lost mark still disclosed history");
        } finally {
            clock.setGameTime(start);
            OverwriteMarks.forget(player, cow.getUUID());
            cow.discard();
            level.setBlockAndUpdate(feet, space);
            level.setBlockAndUpdate(feet.below(), floor);
        }
        helper.succeed();
    }

    private static <T> T roundTrip(GameTestHelper helper, StreamCodec<FriendlyByteBuf, T> codec, T value) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, value);
            T decoded = codec.decode(buf);
            helper.assertFalse(buf.isReadable(), "Echo codec left trailing bytes");
            return decoded;
        } finally {
            buf.release();
        }
    }
}
