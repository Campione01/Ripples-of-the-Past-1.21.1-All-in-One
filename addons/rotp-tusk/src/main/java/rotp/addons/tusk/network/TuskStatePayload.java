package rotp.addons.tusk.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;

public record TuskStatePayload(int entityId, CompoundTag state) implements CustomPacketPayload {
    public static final Type<TuskStatePayload> TYPE = new Type<>(TuskAddon.id("tusk_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskStatePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, TuskStatePayload::entityId,
                    ByteBufCodecs.COMPOUND_TAG, TuskStatePayload::state, TuskStatePayload::new);

    public static void handle(TuskStatePayload payload, IPayloadContext context) {
        Player recipient = context.player();
        Entity entity = recipient.getId() == payload.entityId()
                ? recipient : recipient.level().getEntity(payload.entityId());
        if (entity instanceof Player player) {
            TuskAddon.state(player).fromSyncNBT(payload.state());
        }
    }

    @Override
    public Type<TuskStatePayload> type() {
        return TYPE;
    }
}
