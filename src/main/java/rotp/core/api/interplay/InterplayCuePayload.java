package rotp.core.api.interplay;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.core.JojoMod;

public record InterplayCuePayload(ResourceLocation ruleId, int entityId, BlockPos pos, boolean firstTime)
        implements CustomPacketPayload {
    public static final Type<InterplayCuePayload> TYPE = new Type<>(JojoMod.resLoc("interplay_cue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, InterplayCuePayload> STREAM_CODEC =
            StreamCodec.ofMember(InterplayCuePayload::write, InterplayCuePayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeResourceLocation(ruleId);
        buf.writeVarInt(entityId);
        buf.writeBlockPos(pos);
        buf.writeBoolean(firstTime);
    }

    private static InterplayCuePayload read(RegistryFriendlyByteBuf buf) {
        return new InterplayCuePayload(buf.readResourceLocation(), buf.readVarInt(), buf.readBlockPos(), buf.readBoolean());
    }

    @Override public Type<InterplayCuePayload> type() { return TYPE; }

    public void handle(IPayloadContext context) {
        NeoForge.EVENT_BUS.post(new InterplayCue(this));
    }
}
