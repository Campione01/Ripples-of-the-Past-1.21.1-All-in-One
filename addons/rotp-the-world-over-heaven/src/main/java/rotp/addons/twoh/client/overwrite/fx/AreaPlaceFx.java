package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealPlace;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload.Piece;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload.Stage;
import rotp.core.api.history.AreaShape;

/**
 * A place that goes back (rotp_twoh:area_picture). Its edge lies on the ground as a line, whole from the press until the
 * place is written or the writer stops ({@link RealPlace} says how it looks, in either style). In the last ticks the blocks that come back gather from the ground
 * ({@link ReturningFragment}), and those that go fall to dust as the place is written. Render thread only.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class AreaPlaceFx {
    /** A place whose end was never told goes by itself so long after its time. */
    private static final int LOST_TICKS = 40;
    private static final int READ_EVERY_TICKS = 10;
    private static final int MOST_FRAGMENTS = 1_500;
    private static final int MOST_FRAGMENTS_OF_A_BLOCK = 12;
    private static final int DUST_OF_A_BLOCK = 3;

    /** Those whose end has not come yet, by the number of the press. */
    private static final Map<Integer, Place> PLACES = new HashMap<>();

    /** Their edges, whole from the press on. */
    public static final RealPlace.Source EDGES = new RealPlace.Source() {
        @Override
        public boolean shown() {
            return !PLACES.isEmpty();
        }

        @Override
        public void trace(RealPlace.Border border) {
            for (var place : PLACES.values()) {
                for (int index = 0; index < place.ground.length; index++) {
                    float ground = place.ground[index];
                    if (Float.isNaN(ground)) continue;
                    var side = place.sides.get(index);
                    boolean alongX = side.out().getAxis() == Direction.Axis.Z;
                    int x = side.x() + (side.out() == Direction.EAST ? 1 : 0), z = side.z() + (side.out() == Direction.SOUTH ? 1 : 0);
                    // where it lies in the world and not its number, so that neighbours go on from one another
                    border.stretch(x, ground, z, alongX ? x + 1 : x, ground, alongX ? z : z + 1, Math.floorMod(alongX ? x : z, 256),
                            side.out().getAxis(), 1);
                }
            }
        }
    };

    /** One block's length of the edge: a column of the place and the side on which the next one is outside. */
    private record Side(int x, int z, Direction out) {}

    static final class Place {
        private final AreaShape shape;
        private final List<Side> sides;
        private final float[] ground;
        private List<Piece> pieces = List.of();
        private Stage stage;
        /** When it will be written, and how old it is now, both in ticks since its first picture. */
        private int writtenAtTicks;
        private int ageTicks;

        private Place(AreaShape shape) {
            this.shape = shape;
            this.sides = sides(shape);
            this.ground = new float[sides.size()];
        }

        Stage stage() {
            return stage;
        }
    }

    private AreaPlaceFx() {}

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AreaPicturePayload.receiveWith(AreaPlaceFx::accept));
    }

    static void accept(AreaPicturePayload told) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (told.stage() == Stage.STOPPED || told.stage() == Stage.WRITTEN) {
            var ended = PLACES.remove(told.id());
            // Whoever came near only for the end has seen no place about to change.
            if (ended == null) return;
            ended.stage = told.stage();
            return;
        }
        var place = PLACES.get(told.id());
        if (place == null) {
            place = new Place(AreaShape.around(told.centre(), told.radiusBlocks()));
            PLACES.put(told.id(), place);
            read(level, place);
        }
        place.stage = told.stage();
        place.writtenAtTicks = place.ageTicks + told.ticks();
        if (told.stage() == Stage.COMES) {
            place.pieces = told.pieces();
            gather(level, place, told.ticks());
            dust(level, place, told.ticks() + LOST_TICKS);
        }
    }

    // ---------------------------------------------------------------------------------------------- the blocks
    private static int allowed(int most) {
        return switch (Minecraft.getInstance().options.particles().get()) {
            case ALL -> most;
            case DECREASED -> most / 2;
            case MINIMAL -> most / 8;
        };
    }

    private static void gather(ClientLevel level, Place place, int ticks) {
        var coming = place.pieces.stream().filter(Piece::comes).toList();
        if (coming.isEmpty()) return;
        int fragments = allowed(MOST_FRAGMENTS);
        int each = Math.clamp(fragments / coming.size(), 1, MOST_FRAGMENTS_OF_A_BLOCK);
        for (var piece : coming.subList(0, Math.min(coming.size(), fragments))) {
            for (int n = 0; n < each; n++) ReturningFragment.add(level, place, piece, ticks);
        }
    }

    private static void dust(ClientLevel level, Place place, int waitTicks) {
        var going = place.pieces.stream().filter(piece -> !piece.comes()).toList();
        int fragments = allowed(MOST_FRAGMENTS);
        for (var piece : going.subList(0, Math.min(going.size(), fragments / DUST_OF_A_BLOCK))) {
            for (int n = 0; n < DUST_OF_A_BLOCK; n++) ReturningFragment.addDust(level, place, piece, waitTicks);
        }
    }

    // ---------------------------------------------------------------------------------------------- the edge
    private static List<Side> sides(AreaShape shape) {
        var sides = new ArrayList<Side>();
        int radius = shape.radiusBlocks();
        for (int x = shape.centre().getX() - radius; x <= shape.centre().getX() + radius; x++) {
            for (int z = shape.centre().getZ() - radius; z <= shape.centre().getZ() + radius; z++) {
                if (!shape.containsColumn(x, z)) continue;
                for (var out : Direction.Plane.HORIZONTAL) {
                    if (!shape.containsColumn(x + out.getStepX(), z + out.getStepZ())) sides.add(new Side(x, z, out));
                }
            }
        }
        return sides;
    }

    private static void read(ClientLevel level, Place place) {
        for (int index = 0; index < place.ground.length; index++) {
            var side = place.sides.get(index);
            place.ground[index] = ground(level, side.x(), side.z(), place.shape.centre().getY(), place.shape.radiusBlocks());
        }
    }

    /**
     * Where somebody walking out from the middle would tread in this column: the floor below its height, or the open
     * ground above where a hill stands in the way. NaN if there is none within the place, or its chunk is not here.
     */
    private static float ground(ClientLevel level, int x, int z, int middle, int reach) {
        if (level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) == null) return Float.NaN;
        var at = new BlockPos.MutableBlockPos(x, middle, z);
        if (height(level, at) > 0) {
            at.setY(Math.clamp(level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, middle, middle + reach));
        }
        for (; at.getY() >= middle - reach; at.move(Direction.DOWN)) {
            double height = height(level, at);
            if (height > 0) return (float) (at.getY() + height);
        }
        return Float.NaN;
    }

    /** How high what carries somebody lies in this block; 0 for an open one, and for leaves. */
    static double height(ClientLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.isAir() || state.is(BlockTags.LEAVES)) return 0;
        var shape = state.getCollisionShape(level, pos);
        return Math.max(shape.isEmpty() ? 0 : Math.min(1, shape.max(Direction.Axis.Y)), state.getFluidState().getOwnHeight());
    }

    // ---------------------------------------------------------------------------------------------- wiring
    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.isPaused()) return;
        PLACES.values().removeIf(place -> {
            place.ageTicks++;
            if (place.ageTicks % READ_EVERY_TICKS == 0) read(minecraft.level, place);
            return place.ageTicks > place.writtenAtTicks + LOST_TICKS;
        });
    }

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) PLACES.clear();
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PLACES.clear();
    }
}
