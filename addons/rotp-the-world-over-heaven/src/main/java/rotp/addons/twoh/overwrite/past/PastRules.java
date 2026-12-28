package rotp.addons.twoh.overwrite.past;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * data/rotp_twoh/rotp_twoh/past.json: what a past keeps, what counts as one event, how far a rewrite reaches and what it
 * costs. What a life is worth is not here: it comes from {@link rotp.addons.twoh.overwrite.OverwriteCost}. Nor is what
 * one's own wound costs: that is the price of the last blow taken back, in hit_taken.json.
 *
 * @param lacedTicks how long an effect lasts that is said to have been in a meal
 * @param standWays how a Stand came, by the source that the core names when it is given
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public record PastRules(Log log, Join join, Age age, Reach reach, Prices prices, int lacedTicks,
        Map<ResourceLocation, PastDeed.Way> standWays) {
    private static final ResourceLocation DATA = TheWorldOverHeavenAddon.id("rotp_twoh/past.json");
    private static final Codec<Double> SOULS = Codec.doubleRange(0, 1_000_000);

    /**
     * @param entries ordinary entries of a being
     * @param entriesLong ordinary entries of a player or a marked being
     * @param largestShare how much of the places one kind may fill once the log is full
     * @param bodyMaxBytes the largest body that is kept, as the game counts a tag in memory
     * @param weightMaxBytes all bodies, craters and contents of blocks in one log together, counted the same way
     * @param blastMaxBlocks a blast that broke more is told, but cannot be taken back here
     */
    public record Log(int entries, int entriesLong, double largestShare, long keepTicks, int bodyMaxBytes, int weightMaxBytes,
            int blastMaxBlocks, double leastHealingPoints, double leastMoveBlocks) {
        private static final Codec<Log> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(1, 1024).fieldOf("entries").forGetter(Log::entries),
                Codec.intRange(1, 1024).fieldOf("entries_long").forGetter(Log::entriesLong),
                Codec.doubleRange(0, 1).fieldOf("largest_share").forGetter(Log::largestShare),
                Codec.LONG.fieldOf("keep_ticks").forGetter(Log::keepTicks),
                Codec.intRange(0, 1 << 20).fieldOf("body_max_bytes").forGetter(Log::bodyMaxBytes),
                Codec.intRange(0, 1 << 24).fieldOf("weight_max_bytes").forGetter(Log::weightMaxBytes),
                Codec.intRange(0, 4096).fieldOf("blast_max_blocks").forGetter(Log::blastMaxBlocks),
                Codec.doubleRange(0, 1024).fieldOf("least_healing_points").forGetter(Log::leastHealingPoints),
                Codec.doubleRange(0, 1024).fieldOf("least_move_blocks").forGetter(Log::leastMoveBlocks)
        ).apply(instance, Log::new));
    }

    /**
     * @param actMaxBlocks how many blocks that somebody moves within one tick are taken for the work of their hands
     * @param batchMaxBlocks how many of them are one entry
     */
    public record Join(int fightGapTicks, int fightSpanTicks, int lastingGapTicks, int actMaxBlocks, int batchGapTicks, int batchMaxBlocks,
            int chaseGapTicks) {
        private static final Codec<Join> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, 72_000).fieldOf("fight_gap_ticks").forGetter(Join::fightGapTicks),
                Codec.intRange(0, 72_000).fieldOf("fight_span_ticks").forGetter(Join::fightSpanTicks),
                Codec.intRange(0, 72_000).fieldOf("lasting_gap_ticks").forGetter(Join::lastingGapTicks),
                Codec.intRange(1, 4096).fieldOf("act_max_blocks").forGetter(Join::actMaxBlocks),
                Codec.intRange(0, 72_000).fieldOf("batch_gap_ticks").forGetter(Join::batchGapTicks),
                Codec.intRange(1, 4096).fieldOf("batch_max_blocks").forGetter(Join::batchMaxBlocks),
                Codec.intRange(0, 72_000).fieldOf("chase_gap_ticks").forGetter(Join::chaseGapTicks)
        ).apply(instance, Join::new));
    }

    /** The older it is, the more its rewrite costs: up to freshTicks the plain price, up to recentTicks the first factor. */
    public record Age(long freshTicks, long recentTicks, double recentFactor, double oldFactor) {
        private static final Codec<Age> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("fresh_ticks").forGetter(Age::freshTicks),
                Codec.LONG.fieldOf("recent_ticks").forGetter(Age::recentTicks),
                Codec.doubleRange(0, 1000).fieldOf("recent_factor").forGetter(Age::recentFactor),
                Codec.doubleRange(0, 1000).fieldOf("old_factor").forGetter(Age::oldFactor)
        ).apply(instance, Age::new));

        double factor(long ticksAgo) {
            return ticksAgo <= freshTicks ? 1 : ticksAgo <= recentTicks ? recentFactor : oldFactor;
        }
    }

    /**
     * @param kinBlocks how far away those are who take up a grudge for one of their own
     * @param foeBlocks how far a being looks for another enemy
     * @param seatBlocks how near somebody has to be to sit on it instead
     * @param undoBlocks how far somebody may have gone from where a rewrite brought them for its undo to take them back
     */
    public record Reach(double kinBlocks, double foeBlocks, double seatBlocks, double undoBlocks) {
        private static final Codec<Reach> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.doubleRange(0, 128).fieldOf("kin_blocks").forGetter(Reach::kinBlocks),
                Codec.doubleRange(0, 128).fieldOf("foe_blocks").forGetter(Reach::foeBlocks),
                Codec.doubleRange(0, 128).fieldOf("seat_blocks").forGetter(Reach::seatBlocks),
                Codec.doubleRange(0, 1024).fieldOf("undo_blocks").forGetter(Reach::undoBlocks)
        ).apply(instance, Reach::new));
    }

    /** Souls before the being's own factor, its age and the server's multipliers. */
    public record Prices(Wounds wounds, Ties ties, Shapes shapes, World world) {
        private static final Codec<Prices> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Wounds.CODEC.fieldOf("wounds").forGetter(Prices::wounds),
                Ties.CODEC.fieldOf("ties").forGetter(Prices::ties),
                Shapes.CODEC.fieldOf("shapes").forGetter(Prices::shapes),
                World.CODEC.fieldOf("world").forGetter(Prices::world)
        ).apply(instance, Prices::new));
    }

    /**
     * @param wholeHealthSouls for somebody else's whole health; a part of it costs that part
     * @param effectSouls to take an effect away, or bring one back that is no benefit
     * @param benefitShare how much of a benefit's own price it costs to bring it back
     */
    public record Wounds(double wholeHealthSouls, double leastSouls, double effectSouls, double benefitShare) {
        private static final Codec<Wounds> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SOULS.fieldOf("whole_health_souls").forGetter(Wounds::wholeHealthSouls),
                SOULS.fieldOf("least_souls").forGetter(Wounds::leastSouls),
                SOULS.fieldOf("effect_souls").forGetter(Wounds::effectSouls),
                Codec.doubleRange(0, 10).fieldOf("benefit_share").forGetter(Wounds::benefitShare)
        ).apply(instance, Wounds::new));
    }

    public record Ties(double ownerSouls, double grudgeSouls, double smallSouls, double tradeSouls) {
        private static final Codec<Ties> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SOULS.fieldOf("owner_souls").forGetter(Ties::ownerSouls),
                SOULS.fieldOf("grudge_souls").forGetter(Ties::grudgeSouls),
                SOULS.fieldOf("small_souls").forGetter(Ties::smallSouls),
                SOULS.fieldOf("trade_souls").forGetter(Ties::tradeSouls)
        ).apply(instance, Ties::new));
    }

    public record Shapes(double formerSouls, double ageSouls, double cageSouls) {
        private static final Codec<Shapes> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SOULS.fieldOf("former_souls").forGetter(Shapes::formerSouls),
                SOULS.fieldOf("age_souls").forGetter(Shapes::ageSouls),
                SOULS.fieldOf("cage_souls").forGetter(Shapes::cageSouls)
        ).apply(instance, Shapes::new));
    }

    public record World(double fallSouls, double moveSouls, double crossingFactor, double thingSouls, double blockSouls,
            double blastSouls) {
        private static final Codec<World> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SOULS.fieldOf("fall_souls").forGetter(World::fallSouls),
                SOULS.fieldOf("move_souls").forGetter(World::moveSouls),
                Codec.doubleRange(0, 1000).fieldOf("crossing_factor").forGetter(World::crossingFactor),
                SOULS.fieldOf("thing_souls").forGetter(World::thingSouls),
                SOULS.fieldOf("block_souls").forGetter(World::blockSouls),
                SOULS.fieldOf("blast_souls").forGetter(World::blastSouls)
        ).apply(instance, World::new));
    }

    private static final Codec<PastRules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Log.CODEC.fieldOf("log").forGetter(PastRules::log),
            Join.CODEC.fieldOf("join").forGetter(PastRules::join),
            Age.CODEC.fieldOf("age").forGetter(PastRules::age),
            Reach.CODEC.fieldOf("reach").forGetter(PastRules::reach),
            Prices.CODEC.fieldOf("prices").forGetter(PastRules::prices),
            Codec.intRange(1, 72_000).fieldOf("laced_ticks").forGetter(PastRules::lacedTicks),
            Codec.unboundedMap(ResourceLocation.CODEC, PastDeed.Way.CODEC).fieldOf("stand_ways").forGetter(PastRules::standWays)
    ).apply(instance, PastRules::new));

    private static volatile PastRules current;

    /** The server's own; null on the client of a remote server. */
    public static PastRules current() {
        return current;
    }

    @SubscribeEvent
    public static void onReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    private static final class Loader extends SimplePreparableReloadListener<PastRules> {
        @Override
        protected PastRules prepare(ResourceManager resources, ProfilerFiller profiler) {
            try (var reader = resources.openAsReader(DATA)) {
                return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
                        .getOrThrow(error -> new IllegalArgumentException("Cannot read " + DATA + ": " + error));
            } catch (IOException error) {
                throw new UncheckedIOException("Cannot read " + DATA, error);
            }
        }

        @Override
        protected void apply(PastRules loaded, ResourceManager resources, ProfilerFiller profiler) {
            current = loaded;
        }
    }
}
