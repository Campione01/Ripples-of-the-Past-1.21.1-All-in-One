package rotp.addons.anubis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.ground.LooseBlade;

/**
 * A sword out of everybody's hands: it turns over in the air, bare it stands in the ground, in its scabbard it leans or lies there.
 * Nothing is ever written over it; whoever could take it up now sees a line round it, as round a block.
 */
final class LooseSword extends EntityRenderer<LooseBlade> {
    private static final float SHADOW_BLOCKS = 0.15F;

    LooseSword(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = SHADOW_BLOCKS;
    }

    @Override
    public void render(LooseBlade blade, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        ItemStack sword = blade.sword();
        if (sword.isEmpty()) {
            // Somebody has it, and this is only just being told.
            return;
        }
        // One that flies to whoever has taken it up has had its last tick.
        float partial = blade.isRemoved() ? 1 : FxTime.partialOf(blade);
        LooseWatch watch = LooseWatch.of(blade);
        SwordAlone.Attitude attitude = watch.attitude(partial);
        BladeLights.View view = BladeLights.View.of(sword, blade.isBare(), watch.waiting().run(partial), watch.waiting().stirsTicks(partial));
        SwordAlone.draw(sword, blade, attitude, view, blade.tickCount + partial, pose, buffers, light);
        if (isAimedAt(blade)) {
            SwordAlone.outline(sword, blade, attitude, pose, buffers.getBuffer(RenderType.lines()));
        }
    }

    /** The game aims at it only for an empty hand, and only as far as that reaches. */
    private static boolean isAimedAt(LooseBlade blade) {
        Minecraft mc = Minecraft.getInstance();
        return mc.hitResult instanceof EntityHitResult aim && aim.getEntity() == blade && !mc.options.hideGui;
    }

    @Override
    public ResourceLocation getTextureLocation(LooseBlade blade) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
