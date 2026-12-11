package rotp.addons.scarymonsters.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersConfig.DinosaurSettings;

public enum ScaryDinosaurType {
    SMALL("small", 0.5F, 1.625F),
    MEDIUM("medium", 1.7489771F, 3.6875F),
    LARGE("large", 1.9375F, 4.84375F);

    private final String id;
    private final EntityDimensions standingDimensions;

    ScaryDinosaurType(String id, float width, float height) {
        this.id = id;
        this.standingDimensions = EntityDimensions.scalable(width, height);
    }

    // The standing body uses the neutral rig's height and centered frontal width.
    public EntityDimensions standingDimensions() {
        return standingDimensions;
    }

    public String id() {
        return id;
    }

    public static ScaryDinosaurType fromId(String id) {
        return switch (id) {
            case "small" -> SMALL;
            case "large" -> LARGE;
            default -> MEDIUM;
        };
    }

    public static ScaryDinosaurType byMaxHealth(double maxHealth) {
        if (maxHealth <= ScaryMonstersConfig.SMALL_SOURCE_MAX_HEALTH.get()) return SMALL;
        if (maxHealth <= ScaryMonstersConfig.MEDIUM_SOURCE_MAX_HEALTH.get()) return MEDIUM;
        return LARGE;
    }

    public DinosaurSettings settings() {
        return switch (this) {
            case SMALL -> ScaryMonstersConfig.SMALL_DINOSAUR;
            case MEDIUM -> ScaryMonstersConfig.MEDIUM_DINOSAUR;
            case LARGE -> ScaryMonstersConfig.LARGE_DINOSAUR;
        };
    }

    public float scaleForSource(float width, float height) {
        if (width <= 0.0F || height <= 0.0F) return 1.0F;
        double referenceArea = ScaryMonstersConfig.SOURCE_REFERENCE_WIDTH.get()
                * ScaryMonstersConfig.SOURCE_REFERENCE_HEIGHT.get();
        double scale = Math.sqrt((double) width * height / referenceArea) * ScaryMonstersConfig.SOURCE_REFERENCE_SCALE.get();
        double min = settings().minScale().get();
        return (float) Mth.clamp(scale, min, Math.max(min, settings().maxScale().get()));
    }
}
