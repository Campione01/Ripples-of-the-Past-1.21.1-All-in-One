package rotp.addons.madeinheaven.client.cinematic;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.core.api.client.render.ClientSkyRenderContext;
import rotp.core.api.client.render.ClientSkyRenderer;

import net.minecraft.client.renderer.GameRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** The cinematic's sky without shaders: the black hole, then the Big Bang; plain colours if their programs did not load. */
@OnlyIn(Dist.CLIENT)
final class UniverseSkyRenderer implements ClientSkyRenderer {
    static final UniverseSkyRenderer INSTANCE = new UniverseSkyRenderer();
    private static final float DISTANCE = 100.0F;

    private UniverseSkyRenderer() {}

    @Override
    public void render(ClientSkyRenderContext context) {
        UniverseCinematicClient.Frame frame = UniverseCinematicClient.frame(context.partialTick());
        if (frame == null) {
            return;
        }
        Vector3f hole = frame.holeDirection();
        boolean drawn = frame.sky() == CinematicTimeline.Sky.BLACK_HOLE
                ? BlackHoleSky.draw(context.frustumMatrix(), context.projectionMatrix(), UniverseSkyPass.Mask.NONE, hole,
                        CinematicTimeline.hole(frame.elapsed()), frame.seconds())
                : BigBangSky.draw(context.frustumMatrix(), context.projectionMatrix(), UniverseSkyPass.Mask.NONE, hole,
                        CinematicTimeline.bigBang(frame.elapsed()), frame.seconds());
        if (!drawn) {
            float bang = frame.sky() == CinematicTimeline.Sky.BIG_BANG ? 1.0F - CinematicTimeline.bigBang(frame.elapsed()) : 0.0F;
            plain(context.frustumMatrix(), 0.01F + 0.9F * bang, 0.005F + 0.75F * bang, 0.02F + 0.55F * bang);
        }
    }

    @Override
    public boolean suppressVanillaClouds() {
        return true;
    }

    // One colour on the inside of a box around the camera.
    private static void plain(Matrix4f view, float red, float green, float blue) {
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            float d = DISTANCE;
            float[][] faces = {
                    {-d, -d, -d, -d, -d, d, d, -d, d, d, -d, -d},
                    {-d, d, -d, d, d, -d, d, d, d, -d, d, d},
                    {-d, -d, -d, d, -d, -d, d, d, -d, -d, d, -d},
                    {-d, -d, d, -d, d, d, d, d, d, d, -d, d},
                    {-d, -d, -d, -d, d, -d, -d, d, d, -d, -d, d},
                    {d, -d, -d, d, -d, d, d, d, d, d, d, -d}};
            for (float[] face : faces) {
                for (int corner = 0; corner < 4; corner++) {
                    builder.addVertex(view, face[corner * 3], face[corner * 3 + 1], face[corner * 3 + 2])
                            .setColor(red, green, blue, 1.0F);
                }
            }
            BufferUploader.drawWithShader(builder.buildOrThrow());
        }
        finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
        }
    }
}
