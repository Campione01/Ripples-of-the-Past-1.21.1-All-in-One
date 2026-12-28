package rotp.addons.madeinheaven.state;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import rotp.addons.madeinheaven.AgingConfig;
import rotp.addons.madeinheaven.MadeInHeavenAddon;

/** One allowance per server, even when a catch-up includes more than one dimension. */
@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
public final class WorldAging {
    private static final int CROWN_LAYERS = 5;

    private final RandomSource random = RandomSource.create();
    final ItemAging items = new ItemAging();
    final BlockAging blocks = new BlockAging(items);
    private final BlockPos.MutableBlockPos sample = new BlockPos.MutableBlockPos();
    private long turn;
    private int pending;
    private long[] fires = new long[0];
    private ServerLevel[] levels = new ServerLevel[0];

    void seed(long seed) {
        random.setSeed(seed);
    }

    void reset() {
        items.reset();
        turn = 0;
        clearFires();
    }

    private void clearFires() {
        while (pending > 0) {
            levels[--pending] = null;
        }
    }

    private void dropFires(int count) {
        int kept = pending - count;
        System.arraycopy(fires, count, fires, 0, kept);
        System.arraycopy(levels, count, levels, 0, kept);
        while (pending > kept) {
            levels[--pending] = null;
        }
    }

    // Placement runs before the post-tick sampler. Spend the same budget on these fires first.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof ServerPlayer player
                && fire(event.getPlacedBlock()) && AgingConfig.ENABLED.get() && AgingConfig.FIRE.get()
                && event.getPos().closerThan(player.blockPosition(), AgingConfig.radius() + 1.0)) {
            TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
            if (state.worldAccelerates() && state.covers(level)) {
                state.aging.enqueueFire(level, event.getPos());
            }
        }
    }

    static boolean fire(BlockState state) {
        return state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE);
    }

    void enqueueFire(ServerLevel level, BlockPos pos) {
        int size = Math.min(AgingConfig.POSITIONS.get(), AgingConfig.CHANGES.get());
        if (fires.length < size) {
            fires = java.util.Arrays.copyOf(fires, size);
            levels = java.util.Arrays.copyOf(levels, size);
        }
        if (pending < size) {
            levels[pending] = level;
            fires[pending++] = pos.asLong();
        }
    }

    void tick(MinecraftServer server, TimeAccelerationState state, long rate) {
        if (!state.worldAccelerates() || rate <= 0L) {
            return;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        items.tick(players, state, rate);
        if (!AgingConfig.ENABLED.get() || players.isEmpty()) {
            blocks.begin(0, 0, rate);
            clearFires();
            return;
        }
        // Square-root scaling keeps the first phases visible without replaying a day's random ticks.
        double share = Math.min(1.0D, Math.sqrt((double) rate
                / TimeAccelerationRates.dayTicksPerTick(TimeAccelerationRates.TOP_PHASE)));
        blocks.begin(Math.max(1, (int) (AgingConfig.POSITIONS.get() * share)),
                Math.max(1, (int) (AgingConfig.CHANGES.get() * share)), rate);
        int done = 0;
        while (done < pending && blocks.available()) {
            sample.set(fires[done]);
            blocks.examine(levels[done++], sample, true);
        }
        // a fire past this tick's budget goes out on the next one
        dropFires(done);

        int radius = AgingConfig.radius();
        int side = 2 * radius + 1;
        int tiles = (side + 30) / 16;
        int count = players.size();
        // Walk each player's square in 16x16 tiles, interleaving players. The cursor survives
        // exhaustion of either budget. A missing chunk consumes its turn without acquiring a ticket.
        while (blocks.available()) {
            ServerPlayer player = players.get((int) (turn % count));
            long round = turn++ / count;
            ServerLevel level = player.serverLevel();
            if (!state.covers(level)) {
                blocks.checks++;
                continue;
            }
            int tile = (int) (round % (tiles * tiles));
            int x = (((player.getBlockX() - radius) >> 4) + tile % tiles) * 16 + random.nextInt(16);
            int z = (((player.getBlockZ() - radius) >> 4) + tile / tiles) * 16 + random.nextInt(16);
            if (Math.abs(x - player.getBlockX()) > radius || Math.abs(z - player.getBlockZ()) > radius) {
                blocks.checks++;
                continue;
            }
            LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) {
                blocks.checks++;
                continue;
            }
            int center = player.getBlockY();
            int layer = random.nextInt(4);
            int y = layer < 2 ? surface(chunk, x, z)
                    : layer == 2 ? center + random.nextInt(9) - 4 : center + random.nextInt(side) - radius;
            if (Math.abs(y - center) > radius) {
                y = center + random.nextInt(side) - radius;
            }
            blocks.examine(level, chunk, sample.set(x, y, z), false);
        }
    }

    /** The top of a column. While leaves fall, any layer of a crown, or it would be eaten away from above, column by column. */
    private int surface(LevelChunk chunk, int x, int z) {
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        return blocks.withering > 0.0D && chunk.getBlockState(sample.set(x, top, z)).getBlock() instanceof LeavesBlock
                ? top - random.nextInt(CROWN_LAYERS) : top;
    }
}
