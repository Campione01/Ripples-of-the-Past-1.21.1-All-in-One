package rotp.addons.ger.state;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

public final class GerZeroingRules {
    private static final TagKey<DimensionType> BLOCKS_ZEROING = TagKey.create(
            Registries.DIMENSION_TYPE, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "blocks_zeroing"));

    private GerZeroingRules() {}

    public static boolean blocked(Level level) {
        return level.dimensionTypeRegistration().is(BLOCKS_ZEROING);
    }
}
