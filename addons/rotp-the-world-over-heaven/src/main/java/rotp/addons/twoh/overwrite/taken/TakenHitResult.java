package rotp.addons.twoh.overwrite.taken;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * What came back, and what of the blow had to stay.
 *
 * @param points health and absorption that the body really has back
 * @param price souls for those points, never more than the offer said just before
 */
public record TakenHitResult(float points, long price, boolean placeLeft, boolean gearLeft, boolean stateLeft) {
    public static Component nothingToTakeBack() {
        return Component.translatable("rotp_twoh.hit_taken.none");
    }

    /** What of the blow had to stay; null when nothing did, as the body itself shows. */
    @Nullable
    public Component message() {
        String left = placeLeft ? "place" : gearLeft ? "gear" : stateLeft ? "state" : null;
        return left == null ? null : Component.translatable("rotp_twoh.hit_taken.done_" + left);
    }
}
