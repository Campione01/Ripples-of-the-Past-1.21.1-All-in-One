package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.host.Hosts;
import rotp.core.api.client.render.PlayerArmPoseProvider;
import rotp.core.api.client.render.PlayerArmPoseProviders;
import rotp.core.api.client.render.PlayerArmPoseQuery;

/**
 * A sword without a scabbard that its holder's Stand has: nothing of it is left to show, so the hand it came from is seen empty, by
 * everybody and by the holder. The stack is still there, in the slot and for the rules.
 */
public final class LentSword {
    private LentSword() {}

    static void register() {
        PlayerArmPoseProviders.register(AnubisAddon.id("lent_sword"), new PlayerArmPoseProvider() {
            @Nullable
            @Override
            public HumanoidModel.ArmPose armPose(PlayerArmPoseQuery query) {
                return leavesHandEmpty(query.stack()) ? HumanoidModel.ArmPose.EMPTY : null;
            }
        });
    }

    /** False for a lent blade that has a scabbard, ours or its own mod's: that stays with the holder and is drawn. */
    public static boolean leavesHandEmpty(ItemStack stack) {
        if (!SwordStacks.isLent(stack)) {
            return false;
        }
        HostKind kind = Hosts.kindOf(stack);
        return !kind.hasScabbard() && !kind.hasScabbardOfItsOwn();
    }
}
