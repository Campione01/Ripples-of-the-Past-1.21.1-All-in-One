package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;
import static rotp.addons.twoh.net.OverwriteWire.*;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.*;


/**
 * The chosen quick-write for its owner's client. {@code total}: the souls a tap of X takes for it, if it writes into the
 * world; 0 or less when there is no price.
 */
public record OverwriteArmedPayload(@Nullable Operation armed, int presetSlot, long total, List<ArmSkip> skipped,
        int armedHoldSeconds, @Nullable List<Preset> presets) implements CustomPacketPayload {
    public static final Type<OverwriteArmedPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_armed"));

    public static final StreamCodec<FriendlyByteBuf, OverwriteArmedPayload> STREAM_CODEC = StreamCodec.composite(
            nullable(OPERATION), OverwriteArmedPayload::armed,
            INT, OverwriteArmedPayload::presetSlot,
            LONG, OverwriteArmedPayload::total,
            list(ARM_SKIP, MAX_BATCH_MARKS), OverwriteArmedPayload::skipped,
            INT, OverwriteArmedPayload::armedHoldSeconds,
            nullable(list(PRESET, PRESET_SLOTS)), OverwriteArmedPayload::presets,
            OverwriteArmedPayload::new);

    public OverwriteArmedPayload {
        skipped = List.copyOf(skipped);
        // A missing snapshot leaves his slots as they are. An empty snapshot clears every slot.
        if (presets != null) presets = List.copyOf(presets);
    }

    @Override
    public Type<OverwriteArmedPayload> type() {
        return TYPE;
    }
}
