package rotp.addons.twoh.overwrite.taken;

import java.util.Optional;

import net.minecraft.network.RegistryFriendlyByteBuf;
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

/** Tells a holder's client which blow is on offer, or that none is. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record TakenHitPayload(Optional<TakenHitView> hit) implements CustomPacketPayload {
    public static final Type<TakenHitPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("hit_taken"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TakenHitPayload> STREAM_CODEC =
            ByteBufCodecs.optional(TakenHitView.STREAM_CODEC).map(TakenHitPayload::new, TakenHitPayload::hit);
    @Nullable private static volatile Shown shown;

    /** What the client was told, with the game time at which the offer ends unless it is paused. */
    public record Shown(TakenHitView hit, long endTick) {
        public int ticksLeft(long gameTime) {
            return hit.paused() ? hit.ticksLeft() : (int) Math.clamp(endTick - gameTime, 0, hit.ticksLeft());
        }
    }

    /** The client's side: the blow on offer, or null. */
    @Nullable
    public static Shown shown() {
        return shown;
    }

    public static void forget() {
        shown = null;
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("3").optional().playToClient(TYPE, STREAM_CODEC, (payload, context) -> payload.receive(
                context.player().level().getGameTime()));
    }

    void receive(long gameTime) {
        shown = hit.map(view -> new Shown(view, gameTime + view.ticksLeft())).orElse(null);
    }

    void send(ServerPlayer player) {
        if (player.connection != null && player.connection.getConnection().isConnected() && player.connection.hasChannel(TYPE)) {
            PacketDistributor.sendToPlayer(player, this);
        }
    }

    @Override
    public Type<TakenHitPayload> type() {
        return TYPE;
    }
}
