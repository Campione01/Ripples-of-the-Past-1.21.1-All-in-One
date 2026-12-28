package rotp.addons.anubis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.host.Hosts;

/** A blade in the air: point first when somebody has thrown it, else it whirls. Nothing is ever written over it. */
final class FlyingSword extends EntityRenderer<FlyingBlade> {
    private static final float SHADOW_BLOCKS = 0.15F;

    FlyingSword(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = SHADOW_BLOCKS;
    }

    @Override
    public void render(FlyingBlade blade, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        ItemStack sword = blade.getItem();
        if (!sword.isEmpty()) {
            float partial = FxTime.partialOf(blade);
            float age = blade.tickCount + partial;
            SwordAlone.draw(sword, blade, LooseWatch.of(blade).attitude(partial),
                    BladeLights.View.of(sword, Hosts.kindOf(sword).isBare(sword), blade.isAimed() ? age / ColdLight.TICKS : -1), age, pose, buffers,
                    light);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(FlyingBlade blade) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
