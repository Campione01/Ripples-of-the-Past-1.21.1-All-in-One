package rotp.addons.sbrextras;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.mojang.logging.LogUtils;
import com.electronwill.nightconfig.toml.TomlFormat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import rotp.addons.sbrextras.ExtrasConfig.Camps;
import rotp.addons.sbrextras.ExtrasConfig.Chance;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.network.FeatureSync;

/** Immutable snapshot shared by all dimensions of a save. */
public record FeatureState(ExtrasConfig configured, Camps camps) {
    private static final Map<MinecraftServer, World> WORLDS = new ConcurrentHashMap<>();

    public static FeatureState get(MinecraftServer server) {
        return WORLDS.get(server).state;
    }

    public static FeatureState get(Level level) {
        return level.isClientSide() ? ExtrasClient.current() : get(level.getServer());
    }

    public static FeatureState open(ExtrasConfig config) {
        return new FeatureState(config, config.camps());
    }

    public FeatureState reload(ExtrasConfig next) {
        return new FeatureState(next, camps);
    }

    public boolean allowsNew(Feature feature) {
        return configured.enabled().contains(feature);
    }

    /** An occupied slot or a compatible item in hand must remain manageable. */
    public boolean showSlot(Feature feature, boolean occupied, boolean hasCompatibleItem) {
        return occupied || hasCompatibleItem || allowsNew(feature);
    }

    public double chance(Chance chance) {
        return configured.loot().get(chance);
    }

    public boolean uniqueNumbers() {
        return configured.uniqueNumbers();
    }

    /** Trusted server-thread entry for the owner's settings page. No client write packet. */
    public static void save(MinecraftServer server, ExtrasConfig next) {
        World world = WORLDS.get(server);
        next.write(world.file, ExtrasDefaults.current());
        world.file.save();
        world.apply(server, next);
    }

    /** Any thread. The switch and the chances count at once; the camps stay where they are until the world is reopened. */
    static void settingsChanged() {
        WORLDS.forEach((server, world) -> server.execute(() -> world.reloadFile(server)));
    }

    /**
     * A hand-edited file can hold a value of the wrong type or out of range. The world then opens with the fallback (the
     * settings' numbers at start, the running ones on reload) instead of failing, and the file is left for the owner to fix.
     */
    public static ExtrasConfig readOr(UnmodifiableConfig file, ExtrasConfig fallback) {
        ExtrasConfig settings = ExtrasDefaults.current();
        try {
            return ExtrasConfig.read(file, settings);
        } catch (RuntimeException invalid) {
            LogUtils.getLogger().error("Ignoring invalid {}: {}", ExtrasConfig.FILE, invalid.toString());
            return fallback;
        }
    }

    static void openWorld(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        WORLDS.put(server, new World(server));
    }

    static void closeWorld(ServerStoppedEvent event) {
        World world = WORLDS.remove(event.getServer());
        if (world != null) {
            world.file.close();
        }
    }

    /** Posted on the server thread after a change, for feature-specific live menus. */
    public static final class Changed extends Event {
        public final MinecraftServer server;
        public final FeatureState state;

        private Changed(MinecraftServer server, FeatureState state) {
            this.server = server;
            this.state = state;
        }
    }

    private static final class World {
        private final CommentedFileConfig file;
        private volatile FeatureState state;

        World(MinecraftServer server) {
            // NeoForge creates serverconfig before this event. A normal SERVER config
            // would edit the instance-wide file until an override already existed.
            var path = server.getWorldPath(new LevelResource("serverconfig")).resolve(ExtrasConfig.FILE);
            file = CommentedFileConfig.builder(path, TomlFormat.instance()).sync().autoreload()
                    .onAutoReload(() -> server.execute(() -> reloadFile(server))).build();
            file.load();
            ExtrasConfig settings = ExtrasDefaults.current();
            ExtrasConfig config = readOr(file, null);
            if (config == null) {
                config = settings;
            } else if (ExtrasConfig.isFromBefore(file)) {
                ExtrasConfig.removeOldDefaults(file);
                config = ExtrasConfig.read(file, settings);
                config.write(file, settings);
                file.save();
            }
            state = open(config);
        }

        private void reloadFile(MinecraftServer server) {
            if (WORLDS.get(server) == this) {
                apply(server, readOr(file, state.configured()));
            }
        }

        void apply(MinecraftServer server, ExtrasConfig next) {
            if (next.equals(state.configured())) {
                return;
            }
            boolean switchesChanged = !next.enabled().equals(state.configured().enabled());
            state = state.reload(next);
            for (var player : server.getPlayerList().getPlayers()) {
                FeatureSync.send(player);
                var menu = player.containerMenu;
                if (switchesChanged && (menu instanceof CraftingMenu || menu instanceof InventoryMenu)) {
                    menu.slotsChanged(menu.getSlot(1).container);
                }
            }
            NeoForge.EVENT_BUS.post(new Changed(server, state));
        }
    }
}
