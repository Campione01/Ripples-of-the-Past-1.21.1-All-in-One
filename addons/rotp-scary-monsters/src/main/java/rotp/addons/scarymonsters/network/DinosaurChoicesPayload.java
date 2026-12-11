package rotp.addons.scarymonsters.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;

/** A user's Make Dinosaur choices, for his own Choose Dinosaur screen. */
public record DinosaurChoicesPayload(CompoundTag choices) implements CustomPacketPayload {
    public static final Type<DinosaurChoicesPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_choices"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurChoicesPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DinosaurChoicesPayload decode(RegistryFriendlyByteBuf buffer) {
            return new DinosaurChoicesPayload(buffer.readNbt());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, DinosaurChoicesPayload payload) {
            buffer.writeNbt(payload.choices());
        }
    };

    public static void send(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new DinosaurChoicesPayload(
                player.getData(ScaryMonstersAddon.CHOICES).serializeNBT(player.registryAccess())));
    }

    public static void handle(DinosaurChoicesPayload payload, IPayloadContext context) {
        if (payload.choices() != null) {
            context.player().getData(ScaryMonstersAddon.CHOICES).deserializeNBT(context.player().registryAccess(),
                    payload.choices());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
