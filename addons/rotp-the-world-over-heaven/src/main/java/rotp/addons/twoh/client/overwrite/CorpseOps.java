package rotp.addons.twoh.client.overwrite;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * The Saint's Corpse's writes on the page (owner decision 4): another player is never written on through his corpse,
 * and a write the server cannot carry out yet is not listed at all rather than shown as a dead row.
 */
public final class CorpseOps {
    private static final String PART_PREFIX = "saint_corpse_";

    private CorpseOps() {}

    /** Provider operations sharing this display group declare their own allowed subjects. */
    public static boolean listed(OwModel.OpDef op, boolean switchedOff, int targetBits,
            OwCodes.TargetKind target, int row) {
        return op.external() ? !switchedOff && OwRows.offersExternal(op, target, row)
                : listed(op.group(), switchedOff, targetBits);
    }

    /** Whether the page lists an operation of {@code group} on a target with these bits. */
    public static boolean listed(OwCodes.Group group, boolean switchedOff, int targetBits) {
        if (group != OwCodes.Group.CORPSE) {
            return true;
        }
        return !switchedOff && (targetBits & OwModel.T_PLAYER) == 0;
    }

    /** The part a rearrangement option names ({@code rotp_d4c:saint_corpse_left_arm}), or null for anything else. */
    @Nullable
    public static String part(String option) {
        ResourceLocation id = ResourceLocation.tryParse(option);
        if (id == null || !id.getPath().startsWith(PART_PREFIX)) {
            return null;
        }
        return id.getPath().substring(PART_PREFIX.length()).toLowerCase(Locale.ROOT);
    }
}
