package rotp.addons.milagroman.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import rotp.addons.milagroman.Content;
import rotp.addons.milagroman.MilagromanAddon;

/** The dark outline of Milagro Man behind the one villager who has the curse: three seconds out of fifteen. */
final class VillagerShadow {
    private static final ResourceLocation TEXTURE = MilagromanAddon.id("textures/entity/milagro_shadow.png");
    private static final int CYCLE_TICKS = 300;
    private static final int SHOWN_TICKS = 60;
    private static final float FADE_TICKS = 4.0F;
    private static final float TALLER = 1.3F;
    private static final float BEHIND_BLOCKS = 13.0F / 16.0F;
    private static final int RED = 30;
    private static final int GREEN = 24;
    private static final int BLUE = 34;

    private VillagerShadow() {}

    static void render(RenderLivingEvent.Post<?, ?> event) {
        if (!(event.getEntity() instanceof Villager villager) || !villager.hasData(Content.CURSED_VILLAGER)) return;
        var viewer = Minecraft.getInstance().player;
        ModelPart model = BoxModels.get(BoxModels.SPIRIT);
        if (viewer == null || model == null || villager.isInvisibleTo(viewer)) return;
        float time = Math.floorMod(villager.level().getGameTime(), CYCLE_TICKS) + event.getPartialTick();
        float shown = Mth.clamp(Math.min(time, SHOWN_TICKS - time) / FADE_TICKS, 0.0F, 1.0F);
        if (shown <= 0.02F) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        float yaw = Mth.rotLerp(event.getPartialTick(), villager.yBodyRotO, villager.yBodyRot);
        float radians = yaw * Mth.DEG_TO_RAD;
        pose.translate(Mth.sin(radians) * BEHIND_BLOCKS, 0.0F, -Mth.cos(radians) * BEHIND_BLOCKS);
        pose.scale(TALLER, TALLER, TALLER);
        SpiritRenderer.stand(pose, yaw);
        SpiritRenderer.pose(model, 0.0F);
        model.render(pose, event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(TEXTURE)), event.getPackedLight(),
                OverlayTexture.NO_OVERLAY, FastColor.ARGB32.color((int) (shown * 255.0F), RED, GREEN, BLUE));
        pose.popPose();
    }
}
