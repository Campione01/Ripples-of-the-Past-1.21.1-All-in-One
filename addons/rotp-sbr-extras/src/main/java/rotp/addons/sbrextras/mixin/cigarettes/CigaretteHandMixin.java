package rotp.addons.sbrextras.mixin.cigarettes;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.cigarettes.CigaretteItem;
import rotp.addons.sbrextras.client.cigarettes.CigarettePose;

@Mixin(PlayerItemInHandLayer.class)
public abstract class CigaretteHandMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void extras$held(LivingEntity user, ItemStack stack, ItemDisplayContext context, HumanoidArm arm,
            PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (!(stack.getItem() instanceof CigaretteItem)
                || !(((RenderLayer<?, ?>) (Object) this).getParentModel() instanceof HumanoidModel<?> model)) {
            return;
        }
        boolean mouthLayer = user instanceof AbstractClientPlayer && CigarettePose.smoking(user)
                && CigarettePose.arm(user) == arm && ModList.get().isLoaded("rotp_nextalbum");
        if (!mouthLayer) {
            CigarettePose.render(model, user, stack, arm, pose, buffers, light,
                    Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        }
        ci.cancel();
    }
}
