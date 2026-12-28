package rotp.addons.littlefeet.scale;

import rotp.addons.littlefeet.LittleFeetAddon;
import net.minecraft.resources.ResourceLocation;
import virtuoel.pehkui.api.ScaleModifier;
import virtuoel.pehkui.api.ScaleModifiers;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

public final class LittleFeetScaleTypes {
    private static ScaleType littleFeetScale;
    private static ScaleModifier sizeModifier;
    private static boolean initialized;

    private LittleFeetScaleTypes() {}

    public static synchronized void initialize() {
        if (initialized) {
            return;
        }

        ResourceLocation scaleId = LittleFeetAddon.id("little_feet");
        ResourceLocation sizeModifierId =
                LittleFeetAddon.id("little_feet_multiplier");
        sizeModifier = ScaleRegistries.register(
                ScaleRegistries.SCALE_MODIFIERS,
                sizeModifierId,
                new TypedScaleModifier(
                        LittleFeetScaleTypes::scale,
                        510.0F));

        littleFeetScale = ScaleRegistries.register(
                ScaleRegistries.SCALE_TYPES,
                scaleId,
                ScaleType.Builder.create()
                        .defaultTickDelay(1)
                        .defaultMinPositiveScale(
                                LittleFeetScaleService.MIN_SCALE)
                        .defaultPersistence(false)
                        .affectsDimensions()
                        .addDependentModifier(sizeModifier)
                        .build());

        ScaleTypes.BASE.getDefaultBaseValueModifiers()
                .add(sizeModifier);

        initialized = true;
    }

    public static ScaleType scale() {
        if (littleFeetScale == null) {
            throw new IllegalStateException(
                    "Little Feet scale type was used before initialization.");
        }
        return littleFeetScale;
    }

    /** @deprecated The core owns health. No Little Feet health type is registered. */
    @Deprecated
    public static ScaleType targetHealthScale() {
        return ScaleTypes.INVALID;
    }

    /** The original multiplier now applies to BASE alone. */
    public static ScaleModifier sizeAndStatsModifier() {
        return sizeModifier;
    }

    /** @deprecated The core calculates knockback. This modifier has no effect. */
    @Deprecated
    public static ScaleModifier knockbackModifier() {
        return ScaleModifiers.IDENTITY;
    }
}
