package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteKind;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteRun;

/**
 * To everyone who sees a user overwrite himself: his act as it begins or as far as it is, or the same act broken off. One
 * that comes to its write is not sent again: its picture ends by itself.
 */
public record SelfOverwritePayload(int userEntityId, SelfOverwriteRun run) implements CustomPacketPayload {
    public static final Type<SelfOverwritePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("self_overwrite"));

    private static final StreamCodec<FriendlyByteBuf, SelfOverwriteRun> RUN = StreamCodec.composite(
            enumCodec(SelfOverwriteAct.class), SelfOverwriteRun::act,
            enumCodec(SelfOverwriteKind.class), SelfOverwriteRun::kind,
            BOOL, SelfOverwriteRun::rightHand,
            LONG, SelfOverwriteRun::startGameTime,
            LONG, SelfOverwriteRun::breakGameTime,
            SelfOverwriteRun::new);

    public static final StreamCodec<FriendlyByteBuf, SelfOverwritePayload> STREAM_CODEC = StreamCodec.composite(
            INT, SelfOverwritePayload::userEntityId,
            RUN, SelfOverwritePayload::run,
            SelfOverwritePayload::new);

    @Override
    public Type<SelfOverwritePayload> type() {
        return TYPE;
    }
}
