package rotp.addons.twoh.client.overwrite.page;

import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;

import net.minecraft.network.chat.Component;

/**
 * The shapes of a block property written on the crosshair's block (block_harden, block_fireproof, block_no_fall,
 * block_stasis; BlockOverwrites.positions): the catalogue's list, each allowed or locked by the Saint's Corpse as the
 * server reads its limits: the connected blocks of one kind need {@code vein}, a cube of radius N needs
 * {@code cube_radius} of at least N (1 when the limits do not say). Pure, but for the limits it is handed.
 */
public final class BlockShapes {
    private BlockShapes() {}

    /** A cube's radius by its shape name; 0 for the single block and the vein. */
    public static int radius(String shape) {
        return switch (shape) {
            case "cube1" -> 1;
            case "cube2" -> 2;
            case "cube3" -> 3;
            default -> 0;
        };
    }

    /** Whether the limits' values allow this shape as the server reads them. */
    public static boolean allowed(String shape, Map<String, Double> values) {
        if ("vein".equals(shape)) {
            return values.getOrDefault("vein", 0.0) != 0;
        }
        return radius(shape) <= values.getOrDefault("cube_radius", 1.0);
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
     * one shape in the catalogue, on the crosshair's block.
     */
    public static boolean offered(OpDef op, TargetKind kind) {
        return kind == TargetKind.CROSSHAIR && op.shapes().size() > 1 && !"form".equals(op.id().getPath());
    }
}
