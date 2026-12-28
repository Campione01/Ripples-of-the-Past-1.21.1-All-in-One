package rotp.addons.twoh.realm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.realm.RealmRecovery.Arena;
import rotp.addons.twoh.realm.RealmRecovery.SavedPlaces;

/**
 * No place of the Dark Dimension is used twice, so the ground of an arena that is over leaves the save when the server starts. Only
 * then does nobody hold the files open, whatever mod stores the chunks, and no rewind goes back to before that.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class RealmGround {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<String> STORAGES = List.of("region", "entities", "poi");
    private static final String COORDINATES = "\\.(0|-?[1-9]\\d{0,7})\\.(0|-?[1-9]\\d{0,7})\\.";
    /** By region. */
    private static final Pattern REGION_FILE = Pattern.compile("r" + COORDINATES + "mca");
    /** By chunk: one that is too large for the file of its region. */
    private static final Pattern CHUNK_FILE = Pattern.compile("c" + COORDINATES + "mcc");
    private static final int REGION_BLOCKS = SectionPos.sectionToBlockCoord(ChunkPos.REGION_SIZE);
    private static final int CELL_REGIONS = RealmService.CELL_SIZE / REGION_BLOCKS;
    /** Whether the last {@link #clear} has found the saved arenas unreadable or older than the ground. Server thread. */
    private static boolean doubtful;

    /** What has left the save. */
    public record Cleared(int files, long bytes) {
        private static final Cleared NOTHING = new Cleared(0, 0);
    }

    private record Region(int x, int z) {
        static Region at(Vec3 place) {
            return new Region(Math.floorDiv((int) Math.floor(place.x), REGION_BLOCKS), Math.floorDiv((int) Math.floor(place.z), REGION_BLOCKS));
        }
    }

    private RealmGround() {}

    @SubscribeEvent
    public static void onAboutToStart(ServerAboutToStartEvent event) {
        Path world = event.getServer().getWorldPath(LevelResource.ROOT);
        clear(world, DimensionType.getStorageFolder(Level.OVERWORLD, world).resolve("data").resolve(RealmRecovery.DATA_NAME + ".dat"),
                DimensionType.getStorageFolder(TwohRealm.DIMENSION, world));
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        keepFor(RealmRecovery.get(event.getServer()));
    }

    /** Has the doubt of the last {@link #clear} saved with the arenas, for which their file had to be open. */
    public static void keepFor(RealmRecovery recovery) {
        if (doubtful) recovery.keepGround();
        doubtful = false;
    }

    /**
     * Deletes the ground of all arenas that are over, while no level is open. In any doubt nothing goes, and {@link #keepFor} is to
     * follow: the game gives out once more a place that its file does not know of, and at the next start that one would count as over.
     *
     * @param world the folder of the world
     * @param saved the file of {@link RealmRecovery}
     * @param realm the folder of the Dark Dimension
     */
    public static Cleared clear(Path world, Path saved, Path realm) {
        doubtful = false;
        try {
            if (Files.notExists(realm)) return Cleared.NOTHING;
            // Without the file the game counts from the first place again.
            var places = Files.notExists(saved) ? Optional.of(new SavedPlaces(0, List.of())) : RealmRecovery.placesOnDisk(saved);
            if (places.isEmpty()) {
                LOGGER.info("The ground of closed arenas stays in this save: once not all of it was known, or something could not be let out");
                return Cleared.NOTHING;
            }
            return delete(groundOfClosed(places.get(), world, realm));
        } catch (IOException | RuntimeException failure) {
            doubtful = true;
            LOGGER.warn("The ground of closed arenas stays in this save from now on", failure);
            return Cleared.NOTHING;
        }
    }

    private static List<Path> groundOfClosed(SavedPlaces places, Path world, Path realm) throws IOException {
        var kept = new ArrayList<Vec3>();
        for (Arena arena : places.arenas()) {
            Vec3 centre = arena.centre();
            if (!Double.isFinite(centre.x) || !Double.isFinite(centre.z) || !isUsed(Region.at(centre), places.nextSlot())) {
                throw new IOException("Arena " + arena.id() + " lies in no used place: " + centre);
            }
            kept.add(centre);
        }
        // After a crash there can be an arena here that the file does not know yet. The one after it shares no region with a known one.
        Vec3 next = RealmService.centreForSlot(places.nextSlot());
        if (next != null) kept.add(next);
        var ground = new ArrayList<Path>();
        for (String storage : STORAGES) {
            Path folder = realm.resolve(storage);
            if (Files.notExists(folder)) continue;
            checkInside(world, folder);
            try (var files = Files.newDirectoryStream(folder)) {
                for (Path file : files) {
                    Region region = regionOf(file.getFileName().toString());
                    if (region == null || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                    if (isCentreOfUnused(region, places.nextSlot())) throw new IOException("The saved arenas are older than " + file);
                    if (isUsed(region, places.nextSlot()) && kept.stream().noneMatch(centre -> isNear(region, centre))) ground.add(file);
                }
            }
        }
        return ground;
    }

    /** The world itself may stand on a link; below it no link may lead anywhere else. */
    private static void checkInside(Path world, Path folder) throws IOException {
        Path home = world.toAbsolutePath().normalize();
        Path wanted = folder.toAbsolutePath().normalize();
        if (!wanted.startsWith(home) || !folder.toRealPath().equals(world.toRealPath().resolve(home.relativize(wanted)))) {
            throw new IOException(folder + " is not a folder of the world " + world);
        }
    }

    @Nullable
    private static Region regionOf(String file) {
        var region = REGION_FILE.matcher(file);
        if (region.matches()) return new Region(Integer.parseInt(region.group(1)), Integer.parseInt(region.group(2)));
        var chunk = CHUNK_FILE.matcher(file);
        if (!chunk.matches()) return null;
        var pos = new ChunkPos(Integer.parseInt(chunk.group(1)), Integer.parseInt(chunk.group(2)));
        return new Region(pos.getRegionX(), pos.getRegionZ());
    }

    /**
     * Whether a used place reaches into this region. The centre of a place is the corner of four regions, and even with the widest arena
     * and the farthest view no chunk is made two regions away from it. So each region can have the ground of two columns and two rows.
     */
    private static boolean isUsed(Region region, long nextSlot) {
        int column = Math.floorDiv(region.x(), CELL_REGIONS);
        int row = Math.floorDiv(region.z(), CELL_REGIONS);
        return isUsed(column, row, nextSlot) || isUsed(column + 1, row, nextSlot)
                || isUsed(column, row + 1, nextSlot) || isUsed(column + 1, row + 1, nextSlot);
    }

    /** The region behind the centre of a place, into which no place before it reaches. */
    private static boolean isCentreOfUnused(Region region, long nextSlot) {
        int column = Math.floorDiv(region.x(), CELL_REGIONS);
        int row = Math.floorDiv(region.z(), CELL_REGIONS);
        return column * CELL_REGIONS == region.x() && row * CELL_REGIONS == region.z() && isUsed(column, row, Long.MAX_VALUE)
                && !isUsed(column, row, nextSlot);
    }

    private static boolean isUsed(int column, int row, long nextSlot) {
        return column >= 0 && column < RealmService.CELLS_PER_ROW && row >= 0 && row < RealmService.CELLS_PER_ROW
                && (long) row * RealmService.CELLS_PER_ROW + column < nextSlot;
    }

    /** Goes by the arena itself and not by the grid, and rather keeps a region too many. */
    private static boolean isNear(Region region, Vec3 centre) {
        return isNear(region.x(), centre.x) && isNear(region.z(), centre.z);
    }

    private static boolean isNear(int region, double centre) {
        double from = (double) region * REGION_BLOCKS;
        return from <= centre + RealmService.CELL_SIZE && from + REGION_BLOCKS >= centre - RealmService.CELL_SIZE;
    }

    private static Cleared delete(List<Path> ground) {
        int files = 0;
        long bytes = 0;
        int left = 0;
        IOException first = null;
        for (Path file : ground) {
            try {
                long size = Files.size(file);
                Files.delete(file);
                files++;
                bytes += size;
            } catch (IOException failure) {
                left++;
                if (first == null) first = failure;
            }
        }
        if (files > 0) LOGGER.info("The ground of closed arenas has left the save: {} files, {} MB", files, megabytes(bytes));
        if (left > 0) LOGGER.warn("{} files of closed arenas could not be deleted; the next start tries again. The first: {}", left, first.toString());
        return new Cleared(files, bytes);
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1_000_000.0);
    }
}
