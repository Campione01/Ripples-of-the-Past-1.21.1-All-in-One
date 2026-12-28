package rotp.addons.spin.cholla;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.ChollaHarvestConfig;
import rotp.addons.spin.config.SpinConfig;

/**
 * The harvest switches a client needs to predict a use on a cholla. The config is a common one, which NeoForge does not
 * send, so a dedicated server's own values travel to each player instead.
 */
public record ChollaHarvestRules(boolean shearClipping, boolean spinHarvest) implements CustomPacketPayload {
    public static final Type<ChollaHarvestRules> TYPE = new Type<>(SpinAddon.id("cholla_harvest_rules"));
    private static final StreamCodec<FriendlyByteBuf, ChollaHarvestRules> CODEC = StreamCodec.of(
            (buf, rules) -> {
                buf.writeBoolean(rules.shearClipping);
                buf.writeBoolean(rules.spinHarvest);
            }, buf -> new ChollaHarvestRules(buf.readBoolean(), buf.readBoolean()));

    // What the connected server said; null until it has spoken, when the local file is the best guess.
    @Nullable private static volatile ChollaHarvestRules received;

    @Override
    public Type<ChollaHarvestRules> type() {
        return TYPE;
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("1")
                .playToClient(TYPE, CODEC, (rules, context) -> receive(rules)));
        modBus.addListener(ModConfigEvent.Reloading.class, event -> {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (event.getConfig().getSpec() == SpinConfig.SPEC && server != null) {
                server.execute(() -> server.getPlayerList().getPlayers().forEach(ChollaHarvestRules::send));
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) send(player);
        });
    }

    public static ChollaHarvestRules local() {
        return new ChollaHarvestRules(ChollaHarvestConfig.SHEAR_NEEDLES.get() > 0,
                ChollaHarvestConfig.ALLOW_SPIN_HARVEST.get());
    }

    /** The rules that decide a use: the server's own on the server, the server's word on a client. */
    public static ChollaHarvestRules effective(boolean clientSide) {
        ChollaHarvestRules known = received;
        return clientSide && known != null ? known : local();
    }

    public static void receive(@Nullable ChollaHarvestRules rules) {
        received = rules;
    }

    static void send(ServerPlayer player) {
        if (player.connection != null && player.connection.hasChannel(TYPE)) {
            PacketDistributor.sendToPlayer(player, local());
        }
    }
}
