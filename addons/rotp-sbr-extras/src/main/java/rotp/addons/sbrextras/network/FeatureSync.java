package rotp.addons.sbrextras.network;

import java.util.EnumMap;
import java.util.EnumSet;

import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig;
import rotp.addons.sbrextras.ExtrasConfig.Camps;
import rotp.addons.sbrextras.ExtrasConfig.Chance;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

public record FeatureSync(FeatureState state) implements CustomPacketPayload {
    public static final Type<FeatureSync> TYPE = new Type<>(ExtrasAddon.id("features"));
    public static final StreamCodec<FriendlyByteBuf, FeatureSync> CODEC =
            StreamCodec.ofMember(FeatureSync::encode, FeatureSync::decode);
    private static final AttributeKey<FeatureState> VIEW = AttributeKey.valueOf(FeatureSync.class, "view");

    @Override
    public Type<FeatureSync> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC,
                (payload, context) -> payload.apply(context.connection().channel()));
    }

    // Runs before vanilla sends recipes on join and after datapack reload.
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(FeatureSync::send);
    }

    public static void send(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new FeatureSync(FeatureState.get(player.server)));
    }

    /** The play connection survives dimension changes and respawns, but never a new login. */
    public static FeatureState current(Channel channel) {
        return channel.attr(VIEW).get();
    }

    public void apply(Channel channel) {
        FeatureState previous = channel.attr(VIEW).getAndSet(state);
        if (!state.equals(previous)) {
            NeoForge.EVENT_BUS.post(new Received(channel, previous, state));
        }
    }

    public static final class Received extends Event {
        public final Channel channel;
        public final FeatureState previous;
        public final FeatureState state;

        private Received(Channel channel, FeatureState previous, FeatureState state) {
            this.channel = channel;
            this.previous = previous;
            this.state = state;
        }
    }

    private void encode(FriendlyByteBuf buf) {
        ExtrasConfig config = state.configured();
        EnumSet<Feature> enabled = EnumSet.noneOf(Feature.class);
        enabled.addAll(config.enabled());
        buf.writeEnumSet(enabled, Feature.class);
        writeCamps(buf, state.camps());
        writeCamps(buf, config.camps());
        for (Chance chance : Chance.values()) {
            buf.writeDouble(state.chance(chance));
        }
        buf.writeBoolean(state.uniqueNumbers());
    }

    private static FeatureSync decode(FriendlyByteBuf buf) {
        var enabled = buf.readEnumSet(Feature.class);
        Camps active = readCamps(buf);
        Camps configured = readCamps(buf);
        var loot = new EnumMap<Chance, Double>(Chance.class);
        for (Chance chance : Chance.values()) {
            loot.put(chance, buf.readDouble());
        }
        ExtrasConfig config = new ExtrasConfig(enabled, configured, loot, buf.readBoolean());
        return new FeatureSync(new FeatureState(config, active));
    }

    private static void writeCamps(FriendlyByteBuf buf, Camps camps) {
        buf.writeVarInt(camps.spacing());
        buf.writeVarInt(camps.separation());
        buf.writeVarInt(camps.villager());
        buf.writeVarInt(camps.bandit());
        buf.writeVarInt(camps.abandonedVillager());
        buf.writeVarInt(camps.abandonedBandit());
    }

    private static Camps readCamps(FriendlyByteBuf buf) {
        return new Camps(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }
}
