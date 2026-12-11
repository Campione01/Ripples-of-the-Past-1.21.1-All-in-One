package rotp.addons.twoh.overwrite.conversion.species;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

public record SpeciesRelations(List<String> allies, List<String> hostileToHim, List<String> fleeFromHim,
        boolean sharesNeutralAnger) {
    public SpeciesRelations(List<String> allies, List<String> hostileToHim, List<String> fleeFromHim) {
        this(allies, hostileToHim, fleeFromHim, false);
    }

    public static final SpeciesRelations EMPTY = new SpeciesRelations(List.of(), List.of(), List.of());

    public SpeciesRelations {
        allies = List.copyOf(allies);
        hostileToHim = List.copyOf(hostileToHim);
        fleeFromHim = List.copyOf(fleeFromHim);
    }

    public boolean allied(EntityType<?> observer) {
        return matches(allies, observer);
    }

    public boolean hostile(EntityType<?> observer) {
        return matches(hostileToHim, observer);
    }

    public boolean fleeing(EntityType<?> observer) {
        return matches(fleeFromHim, observer);
    }

    public static boolean matches(List<String> selectors, EntityType<?> type) {
        for (String selector : selectors) {
            if (selector.startsWith("#")) {
                var tag = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse(selector.substring(1)));
                if (type.is(tag)) return true;
            } else if (EntityType.getKey(type).equals(ResourceLocation.parse(selector))) {
                return true;
            }
        }
        return false;
    }

    SpeciesRelations merge(SpeciesRelations other) {
        return new SpeciesRelations(merge(allies, other.allies),
                merge(hostileToHim, other.hostileToHim), merge(fleeFromHim, other.fleeFromHim),
                sharesNeutralAnger || other.sharesNeutralAnger);
    }

    private static List<String> merge(List<String> old, List<String> added) {
        var joined = new LinkedHashSet<>(old);
        joined.addAll(added);
        return new ArrayList<>(joined);
    }
}
