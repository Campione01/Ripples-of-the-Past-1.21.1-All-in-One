package rotp.addons.scarymonsters.kind;

import java.util.List;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;

/**
 * A kind's variant for its source (KINDS-v2, art v3): the first of the kind's variants whose entity type tag
 * {@code <namespace>:variant/<kind>/<variant>} holds the source's type, else the first variant; none for a kind
 * without variants. Other mods' creatures join a variant through its tag.
 */
public final class DinosaurVariants {
    private static final ResourceLocation BRACHIOSAURUS = DinosaurKinds.id("brachiosaurus");
    private static final ResourceLocation DEINONYCHUS = DinosaurKinds.id("deinonychus");

    private DinosaurVariants() {}

    public static String pick(DinosaurKind kind, Entity source) {
        List<String> variants = kind.profile().variants();
        if (variants.isEmpty()) return "";
        for (String variant : variants) {
            if (source.getType().is(tag(kind, variant))) return variant;
        }
        return variants.getFirst();
    }

    public static String pick(DinosaurKind kind, LivingEntity source, ScaryDinosaurType size) {
        String variant = pick(kind, source);
        List<String> morphs = kind.profile().morphs();
        if (!variant.isEmpty() || morphs.isEmpty()) return variant;
        if (kind.id().equals(BRACHIOSAURUS) && morphs.contains("juvenile")) {
            return size == ScaryDinosaurType.MEDIUM ? "juvenile" : "";
        }
        if (kind.id().equals(DEINONYCHUS) && morphs.contains("alpha")) {
            return source.getRandom().nextInt(8) == 0 ? "alpha" : "";
        }
        var biome = source.level().getBiome(source.blockPosition());
        for (String morph : morphs) if (biome.is(morphTag(kind, morph))) return morph;
        return "";
    }

    private static TagKey<Biome> morphTag(DinosaurKind kind, String morph) {
        return TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(kind.id().getNamespace(),
                "morph/" + kind.id().getPath() + "/" + morph));
    }

    public static TagKey<EntityType<?>> tag(DinosaurKind kind, String variant) {
        return TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(kind.id().getNamespace(),
                "variant/" + kind.id().getPath() + "/" + variant));
    }
}
