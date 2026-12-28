package rotp.addons.twoh.realm;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.net.RealmRadiusPayload;

public final class RealmRadius {
    public static final int MAXIMUM = 0;
    public static final int MAX_RADIUS = 256;

    // The persisted range includes choices made before the server increased its minimum.
    private static final int MIN_STORED_RADIUS = 16;
    private static final Codec<Integer> CODEC = Codec.INT.validate(value ->
            (value == MAXIMUM || value >= MIN_STORED_RADIUS) ? DataResult.success(value)
                    : DataResult.error(() -> "Invalid Dark Dimension radius: " + value));
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<Integer>> PREFERENCE = ATTACHMENTS.register("realm_radius",
            () -> AttachmentType.builder(() -> MAXIMUM).serialize(CODEC).copyOnDeath().build());
    private static final Map<ServerPlayer, RealmRadiusPayload> SENT = new WeakHashMap<>();

    private RealmRadius() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) sync(player, true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) sync(player, true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) sync(player, false);
        });
    }

    public static int preferred(ServerPlayer player) {
        return player.getExistingData(PREFERENCE).orElse(MAXIMUM);
    }

    public static boolean setPreference(ServerPlayer player, int value) {
        boolean accepted = value == MAXIMUM || value >= configuredMinimum();
        if (accepted && value != preferred(player)) {
            if (value == MAXIMUM) {
                player.removeData(PREFERENCE);
            } else {
                player.setData(PREFERENCE, value);
            }
        }
        sync(player, true);
        return accepted;
    }

    private static int configuredMinimum() {
        return TwohConfig.value(TwohConfig.REALM_RADIUS_MIN);
    }

    public static int limit(int absorbedParts) {
        return Math.min(MAX_RADIUS, TwohConfig.value(TwohConfig.REALM_RADIUS_BASE)
                + absorbedParts * TwohConfig.value(TwohConfig.REALM_RADIUS_PER_CORPSE_PART));
    }

    public static RealmRadiusPayload snapshot(ServerPlayer player) {
        int parts = RealmEvolution.absorbedParts(player);
        return new RealmRadiusPayload(preferred(player), limit(parts), parts, configuredMinimum());
    }

    public static int resolve(ServerPlayer player) {
        return resolve(preferred(player), limit(RealmEvolution.absorbedParts(player)));
    }

    static int resolve(int preferred, int limit) {
        return preferred == MAXIMUM ? limit : Math.min(Math.max(preferred, configuredMinimum()), limit);
    }

    private static void sync(ServerPlayer player, boolean force) {
        if (player.connection == null || !player.connection.getConnection().isConnected()
                || !player.connection.hasChannel(RealmRadiusPayload.TYPE)) return;
        var snapshot = snapshot(player);
        if (force || !snapshot.equals(SENT.get(player))) {
            PacketDistributor.sendToPlayer(player, snapshot);
            SENT.put(player, snapshot);
        }
    }
}