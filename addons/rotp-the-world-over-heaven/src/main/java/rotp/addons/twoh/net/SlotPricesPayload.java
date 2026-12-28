package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWire.PRESET_SLOTS;
import static rotp.addons.twoh.net.OverwriteWireCodecs.INT;
import static rotp.addons.twoh.net.OverwriteWireCodecs.LONG;
import static rotp.addons.twoh.net.OverwriteWireCodecs.enumCodec;
import static rotp.addons.twoh.net.OverwriteWireCodecs.list;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * What each of his quick writes costs him now, with what he aims at. Server to client.
 *
 * @param number that of the question ({@link OverwriteClientPayloads.SlotPricesAsk}) it answers
 * @param prices one for each slot that is filled
 */
public record SlotPricesPayload(int number, List<Price> prices) implements CustomPacketPayload {
    /** In place of the souls: it cannot be written now. */
    public static final long NOT_NOW = -1;

    /** On whom or what a slot is written. */
    public enum On {
        /** What he aims at. */
        TARGET,
        HIMSELF,
        /** What he holds, the dead, or the world. */
        ELSE
    }

    /** @param slot counted from 0 */
    public record Price(int slot, On on, long souls) {
        private static final StreamCodec<FriendlyByteBuf, Price> STREAM_CODEC = StreamCodec.composite(
                INT, Price::slot, enumCodec(On.class), Price::on, LONG, Price::souls, Price::new);
    }

    public static final Type<SlotPricesPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_slot_prices"));
    public static final StreamCodec<FriendlyByteBuf, SlotPricesPayload> STREAM_CODEC = StreamCodec.composite(
            INT, SlotPricesPayload::number, list(Price.STREAM_CODEC, PRESET_SLOTS), SlotPricesPayload::prices,
            SlotPricesPayload::new);

    public SlotPricesPayload {
        prices = List.copyOf(prices);
    }

    @Override
    public Type<SlotPricesPayload> type() {
        return TYPE;
    }
}
