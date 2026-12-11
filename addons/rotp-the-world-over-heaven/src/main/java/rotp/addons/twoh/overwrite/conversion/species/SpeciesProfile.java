package rotp.addons.twoh.overwrite.conversion.species;

import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public record SpeciesProfile(ResourceLocation entityId, boolean allowed, String refusal,
        Map<String, SpeciesEntry> traits, Map<String, SpeciesEntry> weaknesses,
        SpeciesRelations relations, Map<AbilitySlot, SpeciesAbility> abilities) {
    public SpeciesProfile {
        traits = Map.copyOf(traits);
        weaknesses = Map.copyOf(weaknesses);
        abilities = Map.copyOf(abilities);
    }

    public Optional<SpeciesEntry> trait(String id) {
        return Optional.ofNullable(traits.get(id));
    }

    public Optional<SpeciesEntry> weakness(String id) {
        return Optional.ofNullable(weaknesses.get(id));
    }

    public Optional<SpeciesAbility> ability(AbilitySlot slot) {
        return Optional.ofNullable(abilities.get(slot));
    }
}
