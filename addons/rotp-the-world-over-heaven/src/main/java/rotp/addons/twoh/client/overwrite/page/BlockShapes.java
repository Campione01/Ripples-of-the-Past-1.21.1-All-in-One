package rotp.addons.twoh.client.overwrite.page;

import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;

import net.minecraft.network.chat.Component;

/**
 * The shapes of a block property written on the crosshair's block (block_harden, block_fireproof, block_no_fall,
 * block_stasis; BlockOverwrites.positions): the catalogue's list, each allowed or locked by the Saint's Corpse as the
 * server reads its limits: the connected blocks of one kind need {@code vein}, a cube of radius N needs
 * {@code cube_radius} of at least N (1 when the limits do not say). Erasing also takes all beings and things within
 * 4 or 8 blocks of the chosen target, which needs {@code max_radius}. Pure, but for the limits it is handed.
 */
public final class BlockShapes {
    private BlockShapes() {}

    /** A cube's or a sphere's radius by its shape name; 0 for the single target and the vein. */
    public static int radius(String shape) {
        return switch (shape) {
            case "cube1" -> 1;
            case "cube2" -> 2;
            case "cube3" -> 3;
            case "sphere4" -> 4;
            case "sphere8" -> 8;
            default -> 0;
        };
    }

    /** A shape's name: what it is written on. */
    public static Component label(String shape) {
        return Component.translatableWithFallback("gui.rotp_twoh.form.shape." + shape, OwText.words(shape));
    }

    /** Whether the limits' values allow this shape as the server reads them. */
    public static boolean allowed(String shape, Map<String, Double> values) {
        if ("vein".equals(shape)) {
            return values.getOrDefault("vein", 0.0) != 0;
        }
        return radius(shape) <= (shape.startsWith("sphere") ? values.getOrDefault("max_radius", 0.0)
                : values.getOrDefault("cube_radius", 1.0));
    }

    /** Why a shape cannot be chosen now, with the part or tier that lifts it; null when it can (or nothing is known). */
    @Nullable
    public static Component lock(String shape, @Nullable Limits limits) {
        if (limits == null || allowed(shape, limits.values())) {
            return null;
        }
        return CorpseLimitText.unlock(limits, v -> allowed(shape, v)).reason();
    }

    /**
     * The detail offers a shape choice: a block property (not the form change, whose picker has its own) with more than
     * one shape in the catalogue, on the crosshair's block; erasing, around a marked being too.
     */
    public static boolean offered(OpDef op, TargetKind kind) {
        return (kind == TargetKind.CROSSHAIR || kind == TargetKind.MARK && erases(op)) && op.shapes().size() > 1
                && !"form".equals(op.id().getPath());
    }

    static boolean erases(OpDef op) {
        return "erase".equals(op.id().getPath());
    }
}
