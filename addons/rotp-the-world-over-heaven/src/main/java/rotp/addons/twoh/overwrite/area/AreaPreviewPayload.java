package rotp.addons.twoh.overwrite.area;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * What the noted place that a writer has chosen would change, for that writer alone: {@link AreaChanges}, cut into parts.
 * Each telling replaces the one before.
 *
 * @param choice the {@link AreaPreviewChoicePayload#choice} it answers
 * @param part   from 0; they come in order
 * @param parts  how many there are; 0 means that nothing is to be shown any more
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record AreaPreviewPayload(int choice, int part, int parts, byte[] bytes) implements CustomPacketPayload {
    public static final Type<AreaPreviewPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("area_preview"));
    private static final int MOST_PART_BYTES = 64 * 1024;
    public static final StreamCodec<ByteBuf, AreaPreviewPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AreaPreviewPayload::choice, ByteBufCodecs.VAR_INT, AreaPreviewPayload::part,
            ByteBufCodecs.VAR_INT, AreaPreviewPayload::parts, ByteBufCodecs.byteArray(MOST_PART_BYTES), AreaPreviewPayload::bytes,
            AreaPreviewPayload::new);
    private static volatile Consumer<AreaPreviewPayload> receiver = preview -> {};

    public AreaPreviewPayload {
        Objects.requireNonNull(bytes);
    }

    /** Puts the parts of one telling together again. */
    public static final class Parts {
        private byte[] sofar = {};
        private int choice;
        private int next;

        /** @return the bytes of {@link AreaChanges} when the last part is here; null until then */
        public byte @Nullable [] accept(AreaPreviewPayload part) {
            if (part.part() == 0) {
                sofar = new byte[0];
                choice = part.choice();
                next = 0;
            }
            // the rest of a telling whose beginning was dropped
            if (part.choice() != choice || part.part() != next) return null;
            int before = sofar.length;
            sofar = Arrays.copyOf(sofar, before + part.bytes().length);
            System.arraycopy(part.bytes(), 0, sofar, before, part.bytes().length);
            if (++next < part.parts()) return null;
            var whole = sofar;
            sofar = new byte[0];
            return whole;
        }
    }

    /** Set once by the client's side as it starts; called on the client thread. */
    public static void receiveWith(Consumer<AreaPreviewPayload> client) {
        receiver = client;
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, STREAM_CODEC, (preview, context) -> receiver.accept(preview));
    }

    /** @param bytes of {@link AreaChanges}; none if nothing is to be shown any more */
    static void tell(ServerPlayer writer, int choice, byte[] bytes) {
        if (writer.connection == null || !writer.connection.getConnection().isConnected() || !writer.connection.hasChannel(TYPE)) return;
        int parts = (bytes.length + MOST_PART_BYTES - 1) / MOST_PART_BYTES;
        if (parts == 0) PacketDistributor.sendToPlayer(writer, new AreaPreviewPayload(choice, 0, 0, bytes));
        for (int part = 0; part < parts; part++) {
            int from = part * MOST_PART_BYTES;
            PacketDistributor.sendToPlayer(writer, new AreaPreviewPayload(choice, part, parts,
                    Arrays.copyOfRange(bytes, from, Math.min(bytes.length, from + MOST_PART_BYTES))));
        }
    }

    @Override
    public Type<AreaPreviewPayload> type() {
        return TYPE;
    }
}
