package rotp.addons.twoh.overwrite.conversion.species;

public record SpeciesAbility(int cooldownTicks, SpeciesEntry settings) {
    public SpeciesAbility {
        if (cooldownTicks < 0) {
            throw new IllegalArgumentException("Negative ability cooldown");
        }
        java.util.Objects.requireNonNull(settings);
    }

    public String type() {
        return settings.type();
    }
}
