package rotp.addons.whitealbum.client;

import javax.annotation.Nullable;

import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.client.util.functions.ClientUtil;

import rotp.addons.whitealbum.WhiteAlbumAddon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * Leaves the outer sleeve of the wearer's skin out of the first-person arm under the suit, as the body's outer skin is left
 * out. It lies 0.25 off the arm and the suit's own arm 0.2, so it came through wherever the suit's outer sleeve is empty.
 */
@EventBusSubscriber(
        modid = WhiteAlbumAddon.MOD_ID,
        value = Dist.CLIENT)
public final class WhiteAlbumFirstPersonSleeve {
    /** All players share the model it is of, so it has to be back before anybody else is drawn. */
    @Nullable private static ModelPart hidden;

    private WhiteAlbumFirstPersonSleeve() {}

    // Last, so that hardly anyone cancels the arm afterwards: WhiteAlbumSuitLayer, drawn right after the arm, shows the sleeve again.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hide(RenderArmEvent event) {
        show();
        if (WhiteAlbumVisuals.resolveSuitArm(event.getPlayer(), ClientUtil.partialTick()) != null
                && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(event.getPlayer()) instanceof LivingEntityRenderer<?, ?> living
                && living.getModel() instanceof PlayerModel<?> model) {
            // Not by visible: vanilla sets that anew between the event and the arm.
            hidden = FirstPersonModelLayer.getArmOuter(model, event.getArm());
            hidden.skipDraw = true;
        }
    }

    // The arm was not drawn after all, or not to its end.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeABody(RenderPlayerEvent.Pre event) {
        show();
    }

    static void show() {
        if (hidden != null) {
            hidden.skipDraw = false;
            hidden = null;
        }
    }
}
