package rotp.addons.twoh.overwrite.area;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * What everybody near sees of a place that goes back.
 *
 * @param id           one number for everything that is told of the same press
 * @param radiusBlocks to the sides; the circle lies around {@code centre}
 * @param ticks        until the place goes back, for {@link Stage#BEGINS} and {@link Stage#COMES}; else 0
 * @param pieces       for {@link Stage#COMES} some of the blocks that change, those near the one who is told; else empty
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record AreaPicturePayload(int id, Stage stage, BlockPos centre, int radiusBlocks, int ticks, List<Piece> pieces)
        implements CustomPacketPayload {
    public static final Type<AreaPicturePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("area_picture"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AreaPicturePayload> STREAM_CODEC =
            StreamCodec.ofMember(AreaPicturePayload::write, AreaPicturePayload::read);
    public static final int MOST_PIECES = 512;
    private static volatile Consumer<AreaPicturePayload> receiver = picture -> {};

    public enum Stage { BEGINS, COMES, WRITTEN, STOPPED }

    /** @param comes whether this block comes back to the position; otherwise it stands there now and goes */
    public record Piece(BlockPos pos, BlockState state, boolean comes) {}

    public AreaPicturePayload {
        Objects.requireNonNull(stage);
        centre = centre.immutable();
        pieces = List.copyOf(pieces);
    }

    /** Set once by the client's side as it starts; called on the client thread. */
    public static void receiveWith(Consumer<AreaPicturePayload> client) {
        receiver = client;
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2").optional().playToClient(TYPE, STREAM_CODEC, (picture, context) -> receiver.accept(picture));
    }

    void send(ServerPlayer viewer) {
        if (viewer.connection != null && viewer.connection.getConnection().isConnected() && viewer.connection.hasChannel(TYPE)) {
            PacketDistributor.sendToPlayer(viewer, this);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(id);
        buffer.writeEnum(stage);
        buffer.writeBlockPos(centre);
        buffer.writeVarInt(radiusBlocks);
        buffer.writeVarInt(ticks);
        buffer.writeVarInt(pieces.size());
        for (var piece : pieces) {
            // a place reaches 64 blocks at most from its centre
            buffer.writeByte(piece.pos().getX() - centre.getX());
            buffer.writeByte(piece.pos().getY() - centre.getY());
            buffer.writeByte(piece.pos().getZ() - centre.getZ());
            buffer.writeVarInt(Block.getId(piece.state()) << 1 | (piece.comes() ? 1 : 0));
        }
    }

    private static AreaPicturePayload read(RegistryFriendlyByteBuf buffer) {
        int id = buffer.readVarInt();
        var stage = buffer.readEnum(Stage.class);
        var centre = buffer.readBlockPos();
        int radius = buffer.readVarInt();
        int ticks = buffer.readVarInt();
        int count = buffer.readVarInt();
        if (count < 0 || count > MOST_PIECES) throw new DecoderException("Too many pieces: " + count);
        var pieces = new ArrayList<Piece>(count);
        for (int index = 0; index < count; index++) {
            var pos = centre.offset(buffer.readByte(), buffer.readByte(), buffer.readByte());
            int packed = buffer.readVarInt();
            pieces.add(new Piece(pos, Block.stateById(packed >>> 1), (packed & 1) != 0));
        }
        return new AreaPicturePayload(id, stage, centre, radius, ticks, pieces);
    }

    @Override
    public Type<AreaPicturePayload> type() {
        return TYPE;
    }
}
