package rotp.addons.ger.state;

import net.minecraft.world.item.ItemStack;
import rotp.core.subsystems.history.image.StandProofHistory;

/** The core's rule for stand-proof items, for what Requiem takes or drops. */
public final class GerStandProof {
    private GerStandProof() {}

    public static boolean keepsStack(ItemStack stack) {
        return StandProofHistory.keepsStack(stack);
    }
}
