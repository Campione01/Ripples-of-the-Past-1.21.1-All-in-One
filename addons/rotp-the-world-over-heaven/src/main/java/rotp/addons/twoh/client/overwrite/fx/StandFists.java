package rotp.addons.twoh.client.overwrite.fx;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector4f;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import rotp.core.api.client.render.LivingEntityRenderLayerProvider;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Where a TWOH Stand's fists are drawn this frame, read from its posed model (the hand, {@link #HAND_REACH} down the arm
 * from its pivot, as ArmamentTrails finds it), once a frame in the level's own entity pass: the charge links leave
 * from the fists of whatever the hold's clip does with them (Reality Overwrite holds them before the chest, Over Heaven
 * raises them over the shoulders). The overwrite effects draw after the entities, so a frame reads its own capture.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class StandFists implements LivingEntityRenderLayerProvider {
    static final float HAND_REACH = 0.625F;
    private static final StandFists INSTANCE = new StandFists();
    private static final Map<Integer, Vec3[]> FISTS = new HashMap<>();
    private static final Map<Integer, Long> FRAME = new HashMap<>();
    private static long frame;
    private static boolean inLevel;

    private StandFists() {}

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> LivingEntityRenderLayerExtensions.register(TheWorldOverHeavenAddon.id("overwrite_fists"),
                300, INSTANCE));
    }

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            frame++;
            inLevel = true;
            if (FRAME.size() > 64) {
                FRAME.values().removeIf(at -> frame - at > 1);
                FISTS.keySet().retainAll(FRAME.keySet());
            }
        }
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            inLevel = false;
        }
    }

    @Override
    public void render(LivingEntityRenderLayerContext context) {
        if (!inLevel || EntityMaskPostEffect.isCapturePass() || ClientRenderCompatibility.isIrisShadowPass()
                || !(context.entity() instanceof StandEntity stand)
                || !TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())) {
            return;
        }
        Long seen = FRAME.get(stand.getId());
        if (seen != null && seen == frame) {
            // an afterimage or a second draw of the same Stand in this frame
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        EntityRenderer<?> renderer = mc.getEntityRenderDispatcher().getRenderer(stand);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> living) || !(living.getModel() instanceof ArmedModel armed)) {
            return;
        }
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        PoseStack pose = context.poseStack();
        Vec3[] fists = new Vec3[2];
        for (HumanoidArm side : HumanoidArm.values()) {
            pose.pushPose();
            try {
                armed.translateToHand(side, pose);
                Vector4f p = new Vector4f(0.0F, HAND_REACH, 0.0F, 1.0F);
                pose.last().pose().transform(p);
                fists[side == HumanoidArm.LEFT ? 0 : 1] = camera.add(p.x(), p.y(), p.z());
            }
            finally {
                pose.popPose();
            }
        }
        FISTS.put(stand.getId(), fists);
        FRAME.put(stand.getId(), frame);
    }

    /** The Stand's fists as drawn in this frame or the one before (left, right); null when it was not drawn. */
    @Nullable
    static Vec3[] of(StandEntity stand) {
        Long seen = FRAME.get(stand.getId());
        return seen != null && frame - seen <= 1 ? FISTS.get(stand.getId()) : null;
    }
}
