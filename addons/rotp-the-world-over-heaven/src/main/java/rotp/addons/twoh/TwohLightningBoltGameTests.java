package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.bundle.PacketAndPayloadAcceptor;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.addons.twoh.fx.TwohBoltColour;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohLightningBoltGameTests {
    private TwohLightningBoltGameTests() {}

    @GameTest(template = "empty", batch = "twoh_bolt")
    public static void a46BoltPairsColourWithoutVanillaStrikeEffects(GameTestHelper helper) {
        var viewer = new TwohMockPlayer(helper);
        var level = helper.getLevel();
        Vec3 impact = helper.absoluteVec(new Vec3(1.5, 2.5, 1.5));
        var red = TwohLightningBolt.create(level, impact, true, 2.75F, -3.5F);
        assertAppearance(helper, pair(helper, viewer, red), true, 2.75F, -3.5F);
        var vertical = pair(helper, viewer, TwohLightningBolt.create(level, impact, false));
        assertAppearance(helper, vertical, false, 0.0F, 0.0F);
        assertStandaloneMetadata(helper, vertical);

        var copperPos = new BlockPos(1, 1, 1);
        var rodPos = copperPos.above();
        var previousCopper = helper.getBlockState(copperPos);
        var previousRod = helper.getBlockState(rodPos);
        var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(1, 1, 2));
        TwohTestIsolation.of(helper).guard(villager);
        var creeper = helper.spawnWithNoFreeWill(EntityType.CREEPER, new BlockPos(2, 1, 1));
        try {
            helper.setBlock(copperPos, Blocks.OXIDIZED_COPPER);
            helper.setBlock(rodPos, Blocks.LIGHTNING_ROD);
            helper.assertTrue(level.addFreshEntity(red), "TWOH visual bolt could not be spawned");
            for (int tick = 0; tick < TwohTuning.LIGHTNING_VISUAL_TICKS - 1; tick++) {
                red.tick();
            }
            helper.assertTrue(!red.isRemoved(), "TWOH visual bolt expired early");
            helper.assertTrue(red.getBlocksSetOnFire() == 0 && villager.isAlive() && creeper.isAlive()
                    && !creeper.isPowered(), "TWOH visual bolt caused fire or transformed a mob");
            helper.assertTrue(helper.getBlockState(copperPos).is(Blocks.OXIDIZED_COPPER)
                    && !helper.getBlockState(rodPos).getValue(LightningRodBlock.POWERED),
                    "TWOH visual bolt changed copper or powered a lightning rod");
            red.tick();
            helper.assertTrue(red.isRemoved(), "TWOH visual bolt outlived its server lifetime");
        } finally {
            red.discard();
            villager.discard();
            creeper.discard();
            helper.setBlock(copperPos, previousCopper);
            helper.setBlock(rodPos, previousRod);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_bolt")
    public static void a50ClusterBoltPairsCastMetadata(GameTestHelper helper) {
        var viewer = new TwohMockPlayer(helper);
        var level = helper.getLevel();
        Vec3 impact = helper.absoluteVec(new Vec3(1.5, 2.5, 1.5));
        var cast = new TwohLightningBolt.ClusterCast(137, 44, impact.add(-1.25, 3.5, 2.875), 12.0);
        var bolt = TwohLightningBolt.create(level, impact, false, 2.75F, -3.5F, cast, 9);
        var received = pair(helper, viewer, bolt);
        assertAppearance(helper, received, false, 2.75F, -3.5F);
        helper.assertValueEqual(received.twohCastId(), 137, "TWOH bolt cast ID after pairing");
        helper.assertValueEqual(received.twohCastIndex(), 9, "TWOH bolt cast index after pairing");
        helper.assertValueEqual(received.twohCastCount(), 44, "TWOH bolt cast count after pairing");
        helper.assertValueEqual(received.twohCastCentreX(), -1.25F, "TWOH bolt relative cast centre X after pairing");
        helper.assertValueEqual(received.twohCastCentreY(), 3.5F, "TWOH bolt relative cast centre Y after pairing");
        helper.assertValueEqual(received.twohCastCentreZ(), 2.875F, "TWOH bolt relative cast centre Z after pairing");
        helper.assertValueEqual(received.twohCastRadius(), 12.0F, "TWOH bolt cast radius after pairing");
        helper.succeed();
    }

    private static TwohBoltColour pair(GameTestHelper helper, TwohMockPlayer viewer, TwohLightningBolt bolt) {
        var level = helper.getLevel();
        var tracker = new ServerEntity(level, bolt, bolt.getType().updateInterval(), bolt.getType().trackDeltas(),
                ignored -> {});
        List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
        tracker.sendPairingData(viewer, new PacketAndPayloadAcceptor<>(packets::add));

        var spawn = roundTrip(level, ClientboundAddEntityPacket.STREAM_CODEC, (ClientboundAddEntityPacket) packets.getFirst());
        helper.assertValueEqual(BuiltInRegistries.ENTITY_TYPE.getKey(spawn.getType()),
                TheWorldOverHeavenAddon.id("twoh_bolt"), "TWOH bolt type in the spawn packet");
        var replica = spawn.getType().create(level);
        helper.assertTrue(replica instanceof TwohBoltColour, "The received bolt type must create a colour-aware bolt");
        replica.recreateFromPacket(spawn);

        var metadata = packets.stream().filter(ClientboundSetEntityDataPacket.class::isInstance)
                .map(ClientboundSetEntityDataPacket.class::cast).findFirst().orElse(null);
        helper.assertTrue(!bolt.twohRed() || metadata != null, "A red TWOH bolt must send metadata when paired");
        if (metadata != null) {
            var update = roundTrip(level, ClientboundSetEntityDataPacket.STREAM_CODEC, metadata);
            helper.assertValueEqual(update.id(), replica.getId(), "TWOH bolt metadata entity ID");
            replica.getEntityData().assignValues(update.packedItems());
        }
        return (TwohBoltColour) replica;
    }

    private static void assertAppearance(GameTestHelper helper, TwohBoltColour bolt, boolean red,
            float offsetX, float offsetZ) {
        helper.assertValueEqual(bolt.twohRed(), red, "TWOH bolt colour after pairing");
        helper.assertValueEqual(bolt.twohSkyOffsetX(), offsetX, "TWOH bolt sky X offset after pairing");
        helper.assertValueEqual(bolt.twohSkyOffsetZ(), offsetZ, "TWOH bolt sky Z offset after pairing");
    }

    static void assertStandaloneMetadata(GameTestHelper helper, TwohBoltColour bolt) {
        helper.assertValueEqual(bolt.twohCastId(), TwohBoltColour.NO_CAST, "TWOH standalone bolt must use NO_CAST");
        helper.assertValueEqual(bolt.twohCastIndex(), 0, "TWOH standalone bolt cast index");
        helper.assertValueEqual(bolt.twohCastCount(), 1, "TWOH standalone bolt cast count");
        helper.assertValueEqual(new Vec3(bolt.twohCastCentreX(), bolt.twohCastCentreY(), bolt.twohCastCentreZ()),
                Vec3.ZERO, "TWOH standalone bolt cast centre offsets");
        helper.assertValueEqual(bolt.twohCastRadius(), 0.0F, "TWOH standalone bolt cast radius");
    }

    private static <T> T roundTrip(ServerLevel level, StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
        try {
            codec.encode(buffer, packet);
            return codec.decode(buffer);
        } finally {
            buffer.release();
        }
    }
}
