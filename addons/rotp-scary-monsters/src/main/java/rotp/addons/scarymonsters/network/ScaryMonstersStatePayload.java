package rotp.addons.scarymonsters.network;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.state.ScaryMonstersState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ScaryMonstersStatePayload(
        int entityId,
        boolean dynamicVision,
        boolean dragonForm,
        boolean dinosaurForm,
        UUID controlledDinosaur,
        @Nullable ArmedVirusWindow armedVirus) implements CustomPacketPayload {
    public record ArmedVirusWindow(long expiresAt, long durationTicks) {}

    private record SentWindow(ResourceKey<Level> dimension, ArmedVirusWindow window) {}

    private record ClientWindow(WeakReference<Player> owner, ArmedVirusWindow window) {}

    private static final Map<ServerPlayer, SentWindow> SENT_WINDOWS = new WeakHashMap<>();
    @Nullable private static ClientWindow clientWindow;

    public static final Type<ScaryMonstersStatePayload> TYPE =
            new Type<>(ScaryMonstersAddon.id("state"));
    public static final StreamCodec<
            RegistryFriendlyByteBuf, ScaryMonstersStatePayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public ScaryMonstersStatePayload decode(
                        RegistryFriendlyByteBuf buffer) {
                    return new ScaryMonstersStatePayload(
                            buffer.readVarInt(),
                            buffer.readBoolean(),
                            buffer.readBoolean(),
                            buffer.readBoolean(),
                            buffer.readBoolean() ? buffer.readUUID() : null,
                            buffer.readBoolean() ? new ArmedVirusWindow(buffer.readVarLong(), buffer.readVarLong()) : null);
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        ScaryMonstersStatePayload payload) {
                    buffer.writeVarInt(payload.entityId());
                    buffer.writeBoolean(payload.dynamicVision());
                    buffer.writeBoolean(payload.dragonForm());
                    buffer.writeBoolean(payload.dinosaurForm());
                    buffer.writeBoolean(payload.controlledDinosaur() != null);
                    if (payload.controlledDinosaur() != null) {
                        buffer.writeUUID(payload.controlledDinosaur());
                    }
                    ArmedVirusWindow window = payload.armedVirus();
                    buffer.writeBoolean(window != null);
                    if (window != null) {
                        buffer.writeVarLong(window.expiresAt());
                        buffer.writeVarLong(window.durationTicks());
                    }
                }
            };

    public static ScaryMonstersStatePayload from(Player player) {
        return from(player, null);
    }

    private static ScaryMonstersStatePayload from(Player player, @Nullable ArmedVirusWindow armedVirus) {
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        return new ScaryMonstersStatePayload(
                player.getId(),
                state.dynamicVision(),
                state.dragonForm(),
                state.dinosaurForm(),
                state.controlledDinosaur(),
                armedVirus);
    }

    /** The infection clock is the overworld's game time. Send changes to the owner only. */
    public static void syncArmedVirus(ServerPlayer owner, long closesAt, long durationTicks) {
        var level = owner.serverLevel();
        long remaining = closesAt - level.getServer().overworld().getGameTime();
        if (remaining <= 0 || durationTicks <= 0) {
            if (SENT_WINDOWS.remove(owner) != null) {
                PacketDistributor.sendToPlayer(owner, from(owner, new ArmedVirusWindow(0, 0)));
            }
            return;
        }
        long expiresAt = level.getGameTime() + remaining;
        var previous = SENT_WINDOWS.get(owner);
        if (previous != null && previous.dimension().equals(level.dimension())
                && previous.window().expiresAt() == expiresAt && previous.window().durationTicks() == durationTicks) {
            return;
        }
        ArmedVirusWindow window = new ArmedVirusWindow(expiresAt, durationTicks);
        SENT_WINDOWS.put(owner, new SentWindow(level.dimension(), window));
        PacketDistributor.sendToPlayer(owner, from(owner, window));
    }

    public static float armedVirusFraction(Player player, float partialTick) {
        ClientWindow current = clientWindow;
        if (current == null || current.owner().get() != player || !ScaryMonstersAddon.isUser(player)) return 0.0F;
        ArmedVirusWindow window = current.window();
        float remaining = window.expiresAt() - player.level().getGameTime() - partialTick;
        return Mth.clamp(remaining / window.durationTicks(), 0.0F, 1.0F);
    }

    public static void handle(
            ScaryMonstersStatePayload payload,
            IPayloadContext context) {
        Entity entity = context.player().level()
                .getEntity(payload.entityId());
        if (entity instanceof Player player) {
            ScaryMonstersAddon.state(player).applyClientSnapshot(
                    payload.dynamicVision(),
                    payload.dragonForm(),
                    payload.dinosaurForm(),
                    payload.controlledDinosaur());
            ArmedVirusWindow window = payload.armedVirus();
            if (player == context.player() && player.level().isClientSide() && window != null) {
                clientWindow = window.durationTicks() > 0 ? new ClientWindow(new WeakReference<>(player), window) : null;
            }
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
