package rotp.addons.tusk.client.render.nail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.act1.Act1ProjectileModel;
import rotp.addons.tusk.client.act1.NailColors;
import rotp.addons.tusk.entity.NailEntity;
import rotp.core.client.rendertype.ModRenderTypes;

public class NailRenderer extends EntityRenderer<NailEntity> {
    private static final ResourceLocation ACT1 = TuskAddon.id("textures/reference/tusk_one.png");
    private static final ResourceLocation ACT2 = TuskAddon.id("textures/reference/tusk_two.png");
    private final ModelPart act1 = Act1ProjectileModel.createLayer().bakeRoot();

    public NailRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(NailEntity nail) {
        return nail.getAct() == TuskAddon.ACT_1 ? ACT1 : ACT2;
    }

    @Override
    public void render(NailEntity nail, float yaw, float partial, PoseStack stack, MultiBufferSource buffers,
            int light) {
        renderNail(nail, partial, stack, buffers, light);
        super.render(nail, yaw, partial, stack, buffers, light);
    }

    private void renderNail(NailEntity nail, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        float age = nail.tickCount + partial;
        act1.getChild("nail1").yRot = age;
        act1.getChild("nail2").yRot = -age;
        ModelPart cross = act1.getChild("act_2");
        Vec3 movement = nail.getDeltaMovement();
        cross.yRot = (float) Math.atan2(movement.x, movement.z);
        cross.getChild("nail2_2").zRot = -age;
        cross.getChild("nail2_3").zRot = age;
        boolean blue = !nail.isGolden() && !nail.isInfiniteNail();
        stack.pushPose();
        stack.scale(1.6F, 1.6F, 1.6F);
        stack.translate(0.0, nail.isPointShot() ? -1.5 : -1.3, 0.0);
        act1.render(stack, buffers.getBuffer(RenderType.entityTranslucent(getTextureLocation(nail))), light,
                OverlayTexture.NO_OVERLAY, blue ? NailColors.BLUE : NailColors.GOLD);
        stack.popPose();
        if (nail.getAct() == TuskAddon.ACT_1) {
            renderTrail(nail, partial, stack, buffers);
        }
    }

    /** The shot's trail as pixel cells (PixelTrail), each a square facing the camera. */
    private void renderTrail(NailEntity nail, float partial, PoseStack stack, MultiBufferSource buffers) {
        List<Vec3> points = nail.getTrail();
        if (points.size() < 2) {
            return;
        }
        Vec3 anchor = nail.getPosition(partial);
        VertexConsumer consumer = buffers.getBuffer(ModRenderTypes.standGlow());
        Matrix4f pose = stack.last().pose();
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        Vector3f right = camera.transform(new Vector3f(1.0F, 0.0F, 0.0F));
        Vector3f up = camera.transform(new Vector3f(0.0F, 1.0F, 0.0F));
        PixelTrail.cells(points, (x, y, z, size, alpha) -> {
            int argb = NailColors.argb(NailColors.BLUE_R, NailColors.BLUE_G, NailColors.BLUE_B, alpha);
            float cx = (float) (x - anchor.x);
            float cy = (float) (y - anchor.y);
            float cz = (float) (z - anchor.z);
            float h = (float) size * 0.5F;
            corner(pose, consumer, cx, cy, cz, right, up, -h, -h, argb);
            corner(pose, consumer, cx, cy, cz, right, up, h, -h, argb);
            corner(pose, consumer, cx, cy, cz, right, up, h, h, argb);
            corner(pose, consumer, cx, cy, cz, right, up, -h, h, argb);
        });
    }

    private static void corner(Matrix4f pose, VertexConsumer consumer, float cx, float cy, float cz, Vector3f right,
            Vector3f up, float r, float u, int argb) {
        consumer.addVertex(pose, cx + right.x * r + up.x * u, cy + right.y * r + up.y * u, cz + right.z * r + up.z * u)
                .setColor(argb);
    }
}
