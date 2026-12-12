package rotp.addons.scarymonsters.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.client.ChooseDinosaurScreen;

/** A user's Make Dinosaur choices, for his own Choose Dinosaur screen. */
public record DinosaurChoicesPayload(CompoundTag choices) implements CustomPacketPayload {
    private static final String OPEN_PICKER = "OpenPicker";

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
        send(player, false);
    }

    public static void open(ServerPlayer player) {
        send(player, true);
    }

    private static void send(ServerPlayer player, boolean openPicker) {
        CompoundTag snapshot = player.getData(ScaryMonstersAddon.CHOICES).serializeNBT(player.registryAccess());
        if (openPicker) snapshot.putBoolean(OPEN_PICKER, true);
        PacketDistributor.sendToPlayer(player, new DinosaurChoicesPayload(snapshot));
    }

    public boolean opensPicker() {
        return choices != null && choices.getBoolean(OPEN_PICKER);
    }

    public static void handle(DinosaurChoicesPayload payload, IPayloadContext context) {
        var player = context.player();
        if (!player.level().isClientSide() || payload.choices() == null) return;
        player.getData(ScaryMonstersAddon.CHOICES).deserializeNBT(player.registryAccess(), payload.choices());
        if (payload.opensPicker()) ChooseDinosaurScreen.open();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
