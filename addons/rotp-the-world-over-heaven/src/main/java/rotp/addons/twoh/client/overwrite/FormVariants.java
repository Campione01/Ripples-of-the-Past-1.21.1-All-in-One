package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.FormKind;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;

/**
 * Which thresholds of the Saint's Corpse a form change meets (the coordinator's ruling, 2026-11-27), by what it changes
 * and into what: an owned ordinary item made from empty space is graded by the left arm and has no threshold
 * ({@link #ITEM_CREATION}); every other change needs three parts with the spine ({@link #CHANGE}); making anything but an
 * item from nothing ({@link #CREATION}), turning the living into the non-living or back ({@link #CROSS_CATEGORY}) and
 * changing a player or oneself ({@link #PLAYER}) need all ten. The names are the gates' variants in the corpse-limits
 * data; the server decides the same from the targets it validates. Pure.
 */
public final class FormVariants {
    public static final String ITEM_CREATION = "item_creation";
    public static final String CHANGE = "change";
    public static final String CREATION = "creation";
    public static final String CROSS_CATEGORY = "cross_category";
    public static final String PLAYER = "player";

    /** What a form change starts from. */
    public enum Source {
        EMPTY, BLOCK, FLUID, OBJECT, ITEM, LIVING, PLAYER, SELF
    }

    private FormVariants() {}

    /** The source of a page target; null for one that cannot be changed (a dead record, the world). */
    @Nullable
    public static Source source(TargetKind kind, boolean player, @Nullable OwCodes.CrosshairKind crosshair) {
        return switch (kind) {
            case MARK -> player ? Source.PLAYER : Source.LIVING;
            case CROSSHAIR -> crosshair == null ? null : switch (crosshair) {
                case BLOCK -> Source.BLOCK;
                case FLUID -> Source.FLUID;
                case ENTITY -> Source.OBJECT;
            };
            case CROSSHAIR_FRONT -> Source.EMPTY;
            case SELF -> Source.SELF;
            case HELD -> Source.ITEM;
            default -> null;
        };
    }

    /** The variants of one change: from {@code source} into a {@code result} that is or is not a living thing. */
    public static List<String> of(Source source, FormKind result, boolean resultLiving) {
        var sourceKind = switch (source) {
            case EMPTY -> FormTarget.EMPTY;
            case BLOCK -> FormTarget.BLOCK;
            case FLUID -> FormTarget.FLUID;
            case OBJECT -> FormTarget.OBJECT;
            case ITEM -> FormTarget.ITEM;
            case LIVING, PLAYER, SELF -> FormTarget.ENTITY;
        };
        var resultKind = switch (result) {
            case BLOCK -> FormTarget.BLOCK;
            case ITEM -> FormTarget.ITEM;
            case ENTITY -> resultLiving ? FormTarget.ENTITY : FormTarget.OBJECT;
        };
        String variant = TwohCorpseLimits.formParams(sourceKind, resultKind, false, 0, 1).variant();
        if (variant.equals(ITEM_CREATION)) return List.of(variant);

        if (source == Source.BLOCK && resultKind == FormTarget.ENTITY) {
            return List.of(variant, CHANGE);
        }
        List<String> out = new ArrayList<>();
        out.add(CHANGE);
        if (!variant.equals(CHANGE)) out.add(variant);
        if (source == Source.PLAYER || source == Source.SELF) out.add(PLAYER);
        return out;
    }

    /** The variants every change from this source has, whatever it becomes: what the operation's row shows locked. */
    public static List<String> mandatory(Source source) {
        return switch (source) {
            case EMPTY -> List.of();
            case PLAYER, SELF -> List.of(CHANGE, PLAYER);
            default -> List.of(CHANGE);
        };
    }

    /** The limit the operation's row shows for this source: creating an item from empty space, else changing. */
    public static String section(Source source) {
        return source == Source.EMPTY ? CorpseLimitText.CREATION : CorpseLimitText.CHANGE;
    }

    /** Whether the values now let an item of this scarcity and rarity be created from empty space. */
    public static boolean creationAllows(Map<String, Double> values, double scarcity, String rarity) {
        double max = values.getOrDefault("max_scarcity", Double.POSITIVE_INFINITY);
        boolean commonOnly = values.getOrDefault("common_only", 0.0) != 0;
        return scarcity <= max && (!commonOnly || "COMMON".equals(rarity));
    }

    /** Whether the values let a change end in a creature this scarce (the starter's cap, lifted by spine and three). */
    public static boolean creatureChangeAllows(Map<String, Double> values, double scarcity) {
        return scarcity <= values.getOrDefault("max_creature_scarcity", Double.POSITIVE_INFINITY);
    }

    /**
     * Whether the values let a block or an item change end in this one: below the 3 x 3 x 3 tier only what one could
     * own (TwohItemForms.ownMaterialsOnly), held to creation's own scarcity and rarity.
     */
    public static boolean ownChangeAllows(Map<String, Double> values, double scarcity, String rarity) {
        boolean ownOnly = values.getOrDefault("previously_owned", 0.0) != 0
                && values.getOrDefault("max_side", 7.0) < 3;
        return !ownOnly || creationAllows(values, scarcity, rarity);
    }

    /** How many items one creation may make: the stack size, held to the values' cap. */
    public static int maxCount(Map<String, Double> values, int stack) {
        double cap = values.getOrDefault("max_count", Double.POSITIVE_INFINITY);
        return (int) Math.max(1, Math.min(stack, cap));
    }
}
