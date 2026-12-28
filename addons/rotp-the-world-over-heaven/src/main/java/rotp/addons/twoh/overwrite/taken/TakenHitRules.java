package rotp.addons.twoh.overwrite.taken;

import java.io.IOException;
import java.io.UncheckedIOException;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.realm.RealmPricing;

/**
 * data/rotp_twoh/rotp_twoh/hit_taken.json: how long a blow can be taken back, which hits are one blow, what it costs and
 * how far the way back may be. The grace is what the server allows beyond the time it shows.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public record TakenHitRules(int windowTicks, int graceTicks, int joinTicks, int joinTicksWithoutAttacker,
        double leastPriceSouls, double pricePerPointSouls, double shortestThrowBlocks, double farthestReturnBlocks) {
    private static final ResourceLocation DATA = TheWorldOverHeavenAddon.id("rotp_twoh/hit_taken.json");
    private static final Codec<TakenHitRules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(1, 1200).fieldOf("window_ticks").forGetter(TakenHitRules::windowTicks),
            Codec.intRange(0, 100).fieldOf("grace_ticks").forGetter(TakenHitRules::graceTicks),
            Codec.intRange(0, 200).fieldOf("join_ticks").forGetter(TakenHitRules::joinTicks),
            Codec.intRange(0, 200).fieldOf("join_ticks_without_attacker").forGetter(TakenHitRules::joinTicksWithoutAttacker),
            Codec.doubleRange(0, 1_000_000).fieldOf("least_price_souls").forGetter(TakenHitRules::leastPriceSouls),
            Codec.doubleRange(0, 1_000_000).fieldOf("price_per_point_souls").forGetter(TakenHitRules::pricePerPointSouls),
            Codec.doubleRange(0, 64).fieldOf("shortest_throw_blocks").forGetter(TakenHitRules::shortestThrowBlocks),
            Codec.doubleRange(0, 256).fieldOf("farthest_return_blocks").forGetter(TakenHitRules::farthestReturnBlocks)
    ).apply(instance, TakenHitRules::new));

    private static volatile TakenHitRules current;

    /** The server's own; null on the client of a remote server. */
    public static TakenHitRules current() {
        return current;
    }

    /** Whole souls for points that come back to this player, with the server's multipliers and the price in their own Heaven. */
    long price(ServerPlayer player, float points) {
        double realm = RealmPricing.quote(player, player, RealmPrice.EVENT, false).factor();
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
        return new OverwriteCost(OverwriteDefinitions.current().tuning())
                .price(Math.max(leastPriceSouls, pricePerPointSouls * points), 1, 1, 1, false, realm, multiplier).souls();
    }

    @SubscribeEvent
    public static void onReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    private static final class Loader extends SimplePreparableReloadListener<TakenHitRules> {
        @Override
        protected TakenHitRules prepare(ResourceManager resources, ProfilerFiller profiler) {
            try (var reader = resources.openAsReader(DATA)) {
                return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
                        .getOrThrow(error -> new IllegalArgumentException("Cannot read " + DATA + ": " + error));
            } catch (IOException error) {
                throw new UncheckedIOException("Cannot read " + DATA, error);
            }
        }

        @Override
        protected void apply(TakenHitRules loaded, ResourceManager resources, ProfilerFiller profiler) {
            current = loaded;
        }
    }
}
