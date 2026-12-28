package rotp.addons.sugarmountain;

import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;

/** Owner-only snapshot for the paper prompt, pact and Guardian's Ledger. */
public final class SpringPackets {
    /** Set in the snapshot that opens the question's screen again after the player had put it off. */
    public static final String ASK = "Ask";

    private static Consumer<Snapshot> receiver = snapshot -> {};

    private SpringPackets() {}

    public static void installClientHandler(Consumer<Snapshot> handler) {
        receiver = handler;
    }

    public record Snapshot(CompoundTag view) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(SugarMountainAddon.id("ledger"));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Snapshot::view, Snapshot::new);
        @Override public Type<Snapshot> type() { return TYPE; }
    }

    /** A click on the prompt: the choice and the offering or pact it was shown for. */
    public record Decision(int choice, UUID id) implements CustomPacketPayload {
        public static final Type<Decision> TYPE = new Type<>(SugarMountainAddon.id("decision"));
        static final StreamCodec<RegistryFriendlyByteBuf, Decision> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Decision::choice, UUIDUtil.STREAM_CODEC, Decision::id, Decision::new);
        @Override public Type<Decision> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("3").executesOn(HandlerThread.MAIN);
        registrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (payload, ctx) -> receiver.accept(payload));
        registrar.playToServer(Decision.TYPE, Decision.CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                switch (payload.choice()) {
                    case 1, 2 -> SpringTrial.answer(player, payload.choice(), payload.id());
                    case 3 -> FairTrade.accept(player, payload.id());
                    case 4 -> FairTrade.decline(player, payload.id());
                }
            }
        });
    }

    static void sync(ServerPlayer player) {
        sync(player, false);
    }

    static void sync(ServerPlayer player, boolean ask) {
        if (player.connection == null || !player.connection.hasChannel(Snapshot.TYPE)) return;
        CompoundTag view = new CompoundTag();
        view.putBoolean(ASK, ask);
        view.putUUID("Owner", player.getUUID());
        view.putString("Dimension", player.level().dimension().location().toString());
        view.putLong("DayTime", player.server.overworld().getDayTime());
        view.putBoolean("FrozenDay", !player.server.overworld().getGameRules().getBoolean(GameRules.RULE_DAYLIGHT));
        view.putLong("Sunset", SunsetLedger.nextDeadline(player));
        view.putInt("Outstanding", SunsetLedger.outstanding(player));
        CompoundTag offer = SpringTrial.offering(player);
        if (offer != null) {
            view.putUUID("Offering", offer.getUUID("Id"));
            view.put("First", SpringTrial.choice(player, offer, 1).save(player.registryAccess()));
            view.put("Second", SpringTrial.choice(player, offer, 2).save(player.registryAccess()));
        }
        CompoundTag pact = player.getExistingDataOrNull(SpringTrial.PACT);
        if (pact != null) view.put("Pact", pact.copy());
        PacketDistributor.sendToPlayer(player, new Snapshot(view));
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
            SpringRelics.refresh(player);
            boolean active = SunsetLedger.nextDeadline(player) != 0;
            if (active || player.hasData(SpringTrial.WATCHING)) sync(player);
            if (active) player.setData(SpringTrial.WATCHING, true);
            else player.removeData(SpringTrial.WATCHING);
        }
    }
}
