package rotp.addons.ger.gametest;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.dimension.DimensionType;

/** The standalone GER server has no dimension pack. Scope the tag to one synchronous test step. */
final class GerBlockedDimension implements AutoCloseable {
    private final Registry<DimensionType> registry;
    private final Map<TagKey<DimensionType>, List<Holder<DimensionType>>> original = new IdentityHashMap<>();

    static GerBlockedDimension block(ServerLevel level) {
        return new GerBlockedDimension(level);
    }

    private GerBlockedDimension(ServerLevel level) {
        registry = level.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE);
        var tag = TagKey.create(Registries.DIMENSION_TYPE,
                ResourceLocation.fromNamespaceAndPath("jojo_ripples", "blocks_zeroing"));
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(tag, List.of());
        var modified = new IdentityHashMap<>(original);
        modified.put(tag, List.of(level.dimensionTypeRegistration()));
        registry.bindTags(modified);
    }

    @Override public void close() {
        registry.bindTags(original);
    }
}
