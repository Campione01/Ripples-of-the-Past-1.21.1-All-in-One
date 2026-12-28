package rotp.addons.twoh.overwrite;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ConcretePowderBlock;
import net.minecraft.world.level.block.CoralBlock;
import net.minecraft.world.level.block.CoralFanBlock;
import net.minecraft.world.level.block.CoralPlantBlock;
import net.minecraft.world.level.block.WeatheringCopper;

final class WorldConversions {
    private WorldConversions() {}

    static Map<ResourceLocation, ResourceLocation> sources() {
        return sources(Runnable::run);
    }

    static Map<ResourceLocation, ResourceLocation> sources(Consumer<Runnable> steps) {
        var sources = new TreeMap<ResourceLocation, ResourceLocation>(ResourceLocation::compareNamespaced);
        // Use dirt for both outputs. Coarse dirt already has a recipe that consumes dirt.
        if (Tillables.contains(Blocks.DIRT)) {
            recordSource(sources, Blocks.DIRT, Blocks.FARMLAND);
        }
        var path = ShovelItem.getShovelPathingState(Blocks.DIRT.defaultBlockState());
        if (path != null) {
            recordSource(sources, Blocks.DIRT, path.getBlock());
        }
        recordSource(sources, Blocks.PUMPKIN, Blocks.CARVED_PUMPKIN);
        var concrete = BuiltInRegistries.BLOCK.byNameCodec().fieldOf("concrete").codec();
        BuiltInRegistries.BLOCK.forEach(block -> steps.accept(() -> {
            var state = block.defaultBlockState();
            var stripped = AxeItem.getAxeStrippingState(state);
            if (stripped != null) {
                recordSource(sources, block, stripped.getBlock());
            }
            // Follow only forward steps so scraping and unwaxing cannot seed cycles.
            WeatheringCopper.getNext(block).ifPresent(next -> recordSource(sources, block, next));
            HoneycombItem.getWaxed(state).ifPresent(waxed -> recordSource(sources, block, waxed.getBlock()));
            // Coral fans and plants die outside water. Their codecs name the dry variant.
            if (block instanceof CoralPlantBlock plant) {
                CoralPlantBlock.CODEC.codec().encodeStart(JsonOps.INSTANCE, plant)
                        .flatMap(data -> CoralBlock.DEAD_CORAL_FIELD.codec().parse(JsonOps.INSTANCE, data))
                        .result().ifPresent(target -> recordSource(sources, block, target));
            } else if (block instanceof CoralFanBlock fan) {
                CoralFanBlock.CODEC.codec().encodeStart(JsonOps.INSTANCE, fan)
                        .flatMap(data -> CoralBlock.DEAD_CORAL_FIELD.codec().parse(JsonOps.INSTANCE, data))
                        .result().ifPresent(target -> recordSource(sources, block, target));
            }
            if (block instanceof ConcretePowderBlock powder) {
                // The block codec exposes the private hardening target.
                ConcretePowderBlock.CODEC.codec().encodeStart(JsonOps.INSTANCE, powder)
                        .flatMap(data -> concrete.parse(JsonOps.INSTANCE, data))
                        .result().ifPresent(target -> recordSource(sources, block, target));
            }
        }));
        return Collections.unmodifiableMap(sources);
    }

    // The vanilla table exposes inputs, but reading the result would require running a world mutation.
    private static final class Tillables extends HoeItem {
        private Tillables(Tier tier, Properties properties) {
            super(tier, properties);
        }

        @SuppressWarnings("deprecation")
        private static boolean contains(Block block) {
            return TILLABLES.containsKey(block);
        }
    }

    private static void recordSource(Map<ResourceLocation, ResourceLocation> sources, Block from, Block to) {
        var source = from.asItem();
        var target = to.asItem();
        if (source != Items.AIR && target != Items.AIR && source != target) {
            sources.putIfAbsent(BuiltInRegistries.ITEM.getKey(target), BuiltInRegistries.ITEM.getKey(source));
        }
    }
}
