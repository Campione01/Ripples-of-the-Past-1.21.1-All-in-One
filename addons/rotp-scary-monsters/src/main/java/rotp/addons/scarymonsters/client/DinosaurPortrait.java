package rotp.addons.scarymonsters.client;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Quaternionf;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind;

/** A kind's portrait on the Choose Dinosaur screen: a dinosaur of that kind and size, drawn as an inventory draws. */
final class DinosaurPortrait {
    private static final float FACING = 205.0F;
    private static final float CAMERA_PITCH = 10.0F;
    private static final Map<String, ScaryDinosaurEntity> PROXIES = new HashMap<>();

    private DinosaurPortrait() {}

    static void clear() {
        PROXIES.clear();
    }

    static void render(GuiGraphics graphics, DinosaurKind kind, ScaryDinosaurType size, int x, int y, int box) {
        ScaryDinosaurEntity entity = proxy(kind, size);
        if (entity == null) return;
        float height = entity.getBbHeight();
        float extent = Math.max(height, entity.getBbWidth() * 1.3F);
        if (extent <= 0.0F) return;
        float scale = box * 0.8F / extent;
        Quaternionf camera = new Quaternionf().rotateX(CAMERA_PITCH * Mth.DEG_TO_RAD);
        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI).mul(camera);
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        graphics.enableScissor(x, y, x + box, y + box);
        graphics.pose().pushPose();
        try {
            entity.setYRot(FACING);
            entity.yRotO = FACING;
            entity.yBodyRot = FACING;
            entity.yBodyRotO = FACING;
            entity.yHeadRot = FACING;
            entity.yHeadRotO = FACING;
            graphics.pose().translate(x + box / 2.0F, y + box / 2.0F, 50.0F);
            graphics.pose().scale(scale, scale, -scale);
            graphics.pose().translate(0.0F, height / 2.0F, 0.0F);
            graphics.pose().mulPose(pose);
            Lighting.setupForEntityInInventory();
            dispatcher.overrideCameraOrientation(camera.conjugate(new Quaternionf()).rotateY((float) Math.PI));
            dispatcher.setRenderShadow(false);
            RenderSystem.runAsFancy(() -> dispatcher.render(entity, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F, graphics.pose(),
                    graphics.bufferSource(), LightTexture.FULL_BRIGHT));
            graphics.flush();
        }
        catch (RuntimeException ignored) {
            // a kind's model that cannot be drawn shows an empty cell
        }
        finally {
            dispatcher.setRenderShadow(true);
            graphics.pose().popPose();
            Lighting.setupFor3DItems();
            graphics.disableScissor();
        }
    }

    @Nullable
    private static ScaryDinosaurEntity proxy(DinosaurKind kind, ScaryDinosaurType size) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return null;
        String key = kind.id() + "/" + size.id();
        ScaryDinosaurEntity proxy = PROXIES.get(key);
        if (proxy == null || proxy.level() != minecraft.level) {
            proxy = ScaryMonstersService.dinosaurType(kind.body()).create(minecraft.level);
            if (proxy == null) return null;
            proxy.showAs(kind, size);
            PROXIES.put(key, proxy);
        }
        return proxy;
    }
}
