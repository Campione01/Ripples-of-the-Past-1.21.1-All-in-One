package rotp.addons.heyya;

import java.util.OptionalDouble;
import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.client.util.functions.ClientUtil;
import org.lwjgl.opengl.GL11;

@EventBusSubscriber(modid = HeyYaMod.MOD_ID, value = Dist.CLIENT)
public final class ForesightRenderer {
    private static final RenderType OUTLINE = RenderType.create("rotp_heyya_outline",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536,
            RenderType.CompositeState.builder().setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                    .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.empty()))
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));
    private static final RenderType MOTE = RenderType.create("rotp_heyya_arrow",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 512,
            RenderType.CompositeState.builder().setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));

    private ForesightRenderer() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || ClientRenderCompatibility.isIrisShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null) return;
        ForesightPayload mark = ForesightPayload.current(mc.player);
        if (mark == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        AABB box = target(mc.level, mark);
        if (box == null) return;

        Camera camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        Vec3 origin = mc.player.getEyePosition(ClientUtil.partialTick(mc.player)).add(0, -0.28, 0)
                .add(new Vec3(camera.getLeftVector()).scale(-0.32));
        float age = mc.level.getGameTime() - mark.pingAt() + partial;
        var buffers = WorldRenderBuffers.ordered(mc.renderBuffers().bufferSource());
        PoseStack poses = event.getPoseStack();
        VertexConsumer lines = buffers.getBuffer(OUTLINE);
        LevelRenderer.renderLineBox(poses, lines, box.inflate(0.035).move(-eye.x, -eye.y, -eye.z),
                1.0F, 0.78F, 0.18F, 1.0F);
        // NO_DEPTH_TEST leaves the incoming depth state untouched, even if another pass enabled it.
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        RenderSystem.disableDepthTest();
        try {
            buffers.endBatch(OUTLINE);
            arrow(poses, buffers.getBuffer(MOTE), camera, origin, box.getCenter(), age);
            buffers.endBatch(MOTE);
        } finally {
            if (depthTest) RenderSystem.enableDepthTest();
        }
    }

    @Nullable
    private static AABB target(ClientLevel level, ForesightPayload mark) {
        if (mark.contact().isPresent()) {
            var contact = mark.contact().get();
            Entity target = level.getEntity(contact.id());
            if (target == null || !target.isAlive() || !contact.uuid().equals(target.getUUID())) return null;
            return target.getBoundingBox().move(target.getPosition(ClientUtil.partialTick(target)).subtract(target.position()));
        }
        BlockPos pos = mark.block().orElseThrow();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock) return state.getShape(level, pos).bounds().move(pos);
        return Foresight.rareOre(state) ? new AABB(pos) : null;
    }

    private static void arrow(PoseStack poses, VertexConsumer vertices, Camera camera, Vec3 start, Vec3 end, float age) {
        Vec3 position = start.lerp(end, 0.2 + 0.72 * (age % 40) / 40).subtract(camera.getPosition());
        Vec3 direction = end.subtract(start);
        double right = -direction.dot(new Vec3(camera.getLeftVector()));
        double up = direction.dot(new Vec3(camera.getUpVector()));
        float pixel = (float) Math.min(0.065, position.length() * 0.005);
        poses.pushPose();
        try {
            poses.translate(position.x, position.y, position.z);
            poses.mulPose(camera.rotation());
            poses.mulPose(Axis.ZP.rotation((float) Math.atan2(up, right)));
            poses.scale(pixel, pixel, pixel);
            // A seven-pixel stepped arrowhead and a short lime tail.
            stripe(poses, vertices, -5, 0, 1, 0xFFA2D638);
            for (int i = 0; i < 4; i++) stripe(poses, vertices, i, i + 1, 3.5F - i, 0xFFFCE67D);
        } finally {
            poses.popPose();
        }
    }

    private static void stripe(PoseStack poses, VertexConsumer vertices, float x0, float x1, float h, int color) {
        var matrix = poses.last().pose();
        vertices.addVertex(matrix, x0, -h, 0).setColor(color);
        vertices.addVertex(matrix, x1, -h, 0).setColor(color);
        vertices.addVertex(matrix, x1, h, 0).setColor(color);
        vertices.addVertex(matrix, x0, h, 0).setColor(color);
    }
}
