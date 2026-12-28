package rotp.addons.ger.client.evolution;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzPackAccess;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Draws nothing: while an evolving user is held in the air it notes their body as their renderer has just posed it, for the
 * flame that goes round it ({@link EvolutionAir}). The model writes into a buffer of vanilla's, which every renderer accepts.
 */
final class EvolutionBody {
    private static final int LAYER_ORDER = 0;
    private static final int FLOATS_A_CORNER = 3;
    /** A body posed from another point of view, in a menu or a shadow, lies far from where its owner is. */
    private static final double FROM_ITS_OWNER_BLOCKS = 3.0D;
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 15);

    private EvolutionBody() {}

    static void register() {
        LivingEntityRenderLayerExtensions.register(GoldExperienceRequiemAddon.id("evolution_body"), LAYER_ORDER, EvolutionBody::note);
    }

    private static void note(LivingEntityRenderLayerContext context) {
        LivingEntity user = context.entity();
        EvolutionView view = GerEvolutionClient.view(user.getId());
        if (view == null || view.repeat || view.ended() || view.time(context.partialTick()) < GerEvolutionTimeline.RISE || user.isInvisible()
                || GerRtzPackAccess.inShadowPass()) {
            return;
        }
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vector3f middle = context.poseStack().last().pose().transformPosition(0.0F, 0.5F, 0.0F, new Vector3f());
        if (camera.add(middle.x, middle.y, middle.z).distanceTo(user.getPosition(context.partialTick()))
                > FROM_ITS_OWNER_BLOCKS * user.getScale()) {
            return;
        }
        BufferBuilder builder = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        context.renderModel(builder, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
        try (MeshData mesh = builder.build()) {
            if (mesh != null) {
                EvolutionAir.bodyOf(view, corners(mesh));
            }
        }
    }

    /** By the format its builder reports: a shader pack's has more in it. */
    private static float[] corners(MeshData mesh) {
        VertexFormat format = mesh.drawState().format();
        ByteBuffer bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
        int stride = format.getVertexSize();
        int place = bytes.position() + format.getOffset(VertexFormatElement.POSITION);
        float[] out = new float[mesh.drawState().vertexCount() * FLOATS_A_CORNER];
        for (int i = 0; i < out.length; i++) {
            out[i] = bytes.getFloat(place + i / FLOATS_A_CORNER * stride + i % FLOATS_A_CORNER * Float.BYTES);
        }
        return out;
    }
}
