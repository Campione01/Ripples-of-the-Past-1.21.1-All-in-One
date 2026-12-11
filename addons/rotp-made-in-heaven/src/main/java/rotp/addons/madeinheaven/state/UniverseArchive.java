package rotp.addons.madeinheaven.state;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The archive a reset makes (DECISIONS round 2, round 5): the old universe's record and the dead's player data as it
 * was at the cut (the player file with every mod attachment, advancements and statistics), under
 * {@code <world>/rotp_mih/universe_archive/epoch-<n>/}. Deleted when the catch-up completes, kept for administrators
 * after a second reset.
 */
public final class UniverseArchive {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LevelResource ROOT = new LevelResource(MadeInHeavenAddon.MOD_ID);

    private UniverseArchive() {}

    public static Path directory(MinecraftServer server, int epoch) {
        return server.getWorldPath(ROOT).resolve("universe_archive").resolve("epoch-" + epoch);
    }

    static void writeRecord(MinecraftServer server, int epoch, CompoundTag record) {
        try {
            Path directory = directory(server, epoch);
            Files.createDirectories(directory);
            NbtIo.writeCompressed(record, directory.resolve("record.dat"));
        }
        catch (IOException error) {
            LOGGER.error("Could not write the universe archive of epoch {}", epoch, error);
        }
    }

    /** An online player: his data as it is now, his advancements and statistics saved first. */
    static void archivePlayer(MinecraftServer server, int epoch, ServerPlayer player) {
        try {
            Path directory = directory(server, epoch).resolve("players");
            Files.createDirectories(directory);
            NbtIo.writeCompressed(player.saveWithoutId(new CompoundTag()),
                    directory.resolve(player.getStringUUID() + ".dat"));
            player.getAdvancements().save();
            player.getStats().save();
            copyFiles(server, directory, player.getUUID());
        }
        catch (IOException | RuntimeException error) {
            LOGGER.error("Could not archive player {} for epoch {}", player.getGameProfile().getName(), epoch, error);
        }
    }

    /** An offline player: his files as they are on disk. */
    static void archiveOfflinePlayer(MinecraftServer server, int epoch, UUID player) {
        try {
            Path directory = directory(server, epoch).resolve("players");
            Files.createDirectories(directory);
            Path data = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player + ".dat");
            if (Files.isRegularFile(data)) {
                Files.copy(data, directory.resolve(player + ".dat"), StandardCopyOption.REPLACE_EXISTING);
            }
            copyFiles(server, directory, player);
        }
        catch (IOException error) {
            LOGGER.error("Could not archive offline player {} for epoch {}", player, epoch, error);
        }
    }

    private static void copyFiles(MinecraftServer server, Path directory, UUID player) throws IOException {
        Path advancements = server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(player + ".json");
        if (Files.isRegularFile(advancements)) {
            Files.copy(advancements, directory.resolve(player + ".advancements.json"),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        Path stats = server.getWorldPath(LevelResource.PLAYER_STATS_DIR).resolve(player + ".json");
        if (Files.isRegularFile(stats)) {
            Files.copy(stats, directory.resolve(player + ".stats.json"), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void delete(MinecraftServer server, int epoch) {
        Path directory = directory(server, epoch);
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (Stream<Path> files = Files.walk(directory)) {
            List<Path> all = new ArrayList<>(files.sorted(Comparator.reverseOrder()).toList());
            for (Path path : all) {
                Files.deleteIfExists(path);
            }
        }
        catch (IOException error) {
            LOGGER.error("Could not delete the universe archive of epoch {}", epoch, error);
        }
    }

    /** Every player this world has a file for: the offline ones are the survivors who arrive at their next login. */
    static Set<UUID> knownPlayers(MinecraftServer server) {
        Set<UUID> players = new LinkedHashSet<>();
        Path directory = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(directory)) {
            return players;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.dat")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                try {
                    players.add(UUID.fromString(name.substring(0, name.length() - ".dat".length())));
                }
                catch (IllegalArgumentException notAPlayer) {
                    // another mod's file
                }
            }
        }
        catch (IOException error) {
            LOGGER.error("Could not list the world's players", error);
        }
        return players;
    }
}
