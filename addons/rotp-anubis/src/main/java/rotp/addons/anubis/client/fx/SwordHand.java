package rotp.addons.anubis.client.fx;

import javax.annotation.Nullable;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.client.render.OurModels;
import rotp.addons.anubis.strike.MoveView;

/** In which hand of a body the spirit's sword is, as far as one can see. */
public final class SwordHand {
    private SwordHand() {}

    /** Null when neither has it. An empty scabbard does not count: then a Stand has the blade, and that Stand's hand has it. */
    @Nullable
    public static InteractionHand of(LivingEntity body) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = body.getItemInHand(hand);
            if (SwordStacks.isDisplay(stack) || Dwelling.of(stack) != null && !SwordStacks.isLent(stack)) {
                return hand;
            }
        }
        return null;
    }

    /** The same, or else the hand with steel of ours in which nobody lives. */
    @Nullable
    static InteractionHand ofAnyBlade(LivingEntity body) {
        InteractionHand withSpirit = of(body);
        if (withSpirit != null) {
            return withSpirit;
        }
        return OurModels.isOurs(body.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : OurModels.isOurs(body.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
    }

    /** What this hand does with the blade now, or null. */
    @Nullable
    public static MoveView move(LivingEntity body, InteractionHand hand, float partialTick) {
        MoveView move = MoveView.of(body, partialTick);
        return move != null && move.hand() == hand ? move : null;
    }

    public static HumanoidArm arm(LivingEntity body, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? body.getMainArm() : body.getMainArm().getOpposite();
    }

    /** 1 for a hand on the right of the body, -1 for one on its left. Null counts as the right one. */
    public static int side(LivingEntity body, @Nullable InteractionHand hand) {
        return hand != null && arm(body, hand) == HumanoidArm.LEFT ? -1 : 1;
    }
}
