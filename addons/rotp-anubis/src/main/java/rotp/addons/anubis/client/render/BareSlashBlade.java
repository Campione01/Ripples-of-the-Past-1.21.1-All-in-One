package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.compat.SlashBladeKind;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.host.Hosts;

/**
 * A blade of SlashBlade in the hand of a creature the sword has: those always have it out, but that mod draws nothing in a hand and
 * shows a blade without a combo in its scabbard at the waist. So the bare blade is drawn here, and there only the scabbard is left.
 */
final class BareSlashBlade {
    // As the core lays it in a Stand's hand (SlashBladeInHand, open to nobody), here from where the game begins to draw a held thing.
    private static final float GRIP_Y_BLOCKS = -1.7F / 16;
    private static final float GRIP_Z_BLOCKS = 1.2F / 16;
    private static final float BLOCKS_OF_A_UNIT = 0.9375F / 128;
    private static final float GRIP_Y_UNITS = 3.6F;

    /** In the hand of whoever is being drawn now. */
    @Nullable
    private static ItemStack inHand;

    private BareSlashBlade() {}

    /** @return false when it is not for us to draw, or SlashBlade is not the one we know: then nothing changes at the waist either */
    static boolean draw(LivingEntity body, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        // By the hold and not by the stack: a player's disguise is a creature with a copy of what they have.
        if (!(body instanceof Mob) || GripView.of(body) == null || !(Hosts.kindOf(stack) instanceof SlashBladeKind)) {
            return false;
        }
        inHand = null;
        pose.pushPose();
        pose.translate(0, GRIP_Y_BLOCKS, GRIP_Z_BLOCKS);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.mulPose(Axis.XP.rotationDegrees(100));
        pose.mulPose(Axis.YN.rotationDegrees(90));
        pose.scale(BLOCKS_OF_A_UNIT, BLOCKS_OF_A_UNIT, BLOCKS_OF_A_UNIT);
        pose.translate(0, -GRIP_Y_UNITS, 0);
        SlashBladeLight.duringBare(body, 0, () -> inHand = SheathedSlashBlade.parts(stack, false, pose, buffers, light) ? stack : null);
        pose.popPose();
        return inHand != null;
    }

    /** Whether the bare blade of this very stack has been drawn in the hand already: the waist comes after the hands. */
    static boolean isInHand(ItemStack stack) {
        return inHand == stack;
    }

    static void bodyIsDrawn() {
        inHand = null;
    }
}
