package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;

/** The canvas of the game itself. */
final class CoatPaint implements CoatCanvas {
    private static final long GLINT_ACROSS_MILLIS = 110000;
    private static final long GLINT_DOWN_MILLIS = 30000;
    private static final float GLINT_SIN = Mth.sin(Mth.PI / 18);
    private static final float GLINT_COS = Mth.cos(Mth.PI / 18);

    private final CoatGrid grid;
    private final float wholeUntil;
    private final PoseStack.Pose pose;
    private final MultiBufferSource buffers;
    private final int light;
    private final Vector3f right;
    private final Vector3f above;
    @Nullable
    private RenderType type;
    @Nullable
    private VertexConsumer into;

    private boolean leftOut;

    /**
     * @param wholeUntil how far up from its root the steel is whole, 1 for all of it
     * @param inWindow whether this is a picture of a being in a window, where up is down and nobody turns their head
     */
    CoatPaint(CoatGrid grid, float wholeUntil, PoseStack.Pose pose, MultiBufferSource buffers, int light, boolean inWindow) {
        this.grid = grid;
        this.wholeUntil = wholeUntil;
        this.pose = pose;
        this.buffers = buffers;
        this.light = light;
        Quaternionf view = inWindow ? new Quaternionf().rotationX((float) Math.PI) : Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        Matrix3f toModel = new Matrix3f(pose.pose()).transpose();
        right = toModel.transform(view.transform(new Vector3f(1, 0, 0))).normalize();
        above = toModel.transform(view.transform(new Vector3f(0, 1, 0))).normalize();
    }

    @Override
    public void at(Vector3f place) {
        leftOut = !grid.isThere(place, wholeUntil);
    }

    @Override
    public void texel(Vector3f[] corners, Vector3f normal, int rgb, int ownLight) {
        if (leftOut) {
            return;
        }
        VertexConsumer texels = into(AnubisRenderTypes.TEXELS);
        for (Vector3f corner : corners) {
            vertex(texels, corner, Tones.argb(rgb, 1), 0.5F, 0.5F, ownLight == NO_LIGHT ? normal : null, ownLight);
        }
    }

    @Override
    public void picture(CoatPicture picture, Vector3f[] corners, float[] us, float[] vs, int tint, float alpha, @Nullable Vector3f normal,
            int ownLight) {
        if (leftOut) {
            return;
        }
        ResourceLocation file = switch (picture.kept) {
            case PARTICLES -> TextureAtlas.LOCATION_PARTICLES;
            case BLOCKS -> InventoryMenu.BLOCK_ATLAS;
            case FILE -> picture.id;
        };
        TextureAtlasSprite sprite = picture.kept == CoatPicture.Kept.FILE ? null
                : ((TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(file)).getSprite(picture.id);
        VertexConsumer vertices = into(switch (picture.how) {
            case SOLID -> RenderType.entityCutoutNoCull(file);
            case VEIL -> AnubisRenderTypes.veil(file);
            case GLOW -> AnubisRenderTypes.glow(file);
            case GLINT -> AnubisRenderTypes.glint(file);
        });
        if (picture.how == CoatPicture.How.GLINT) {
            glint(vertices, corners, us, vs);
            return;
        }
        int argb = Tones.argb(tint, alpha);
        for (int i = 0; i < corners.length; i++) {
            vertex(vertices, corners[i], argb, sprite == null ? us[i] : sprite.getU(us[i]), sprite == null ? vs[i] : sprite.getV(vs[i]), normal, ownLight);
        }
    }

    /** Turned, moved and as strong as the game does it with the glint of an item (RenderStateShard.setupGlintTexturing). */
    private void glint(VertexConsumer vertices, Vector3f[] corners, float[] us, float[] vs) {
        Options options = Minecraft.getInstance().options;
        long time = (long) (Util.getMillis() * options.glintSpeed().get() * 8);
        float across = time % GLINT_ACROSS_MILLIS / (float) GLINT_ACROSS_MILLIS;
        float down = time % GLINT_DOWN_MILLIS / (float) GLINT_DOWN_MILLIS;
        int strength = Math.round(options.glintStrength().get().floatValue() * 255);
        int argb = 0xFF000000 | strength << 16 | strength << 8 | strength;
        for (int i = 0; i < corners.length; i++) {
            vertex(vertices, corners[i], argb, GLINT_COS * us[i] - GLINT_SIN * vs[i] - across, GLINT_SIN * us[i] + GLINT_COS * vs[i] + down, null,
                    NO_LIGHT);
        }
    }

    @Override
    public Vector3f right() {
        return right;
    }

    @Override
    public Vector3f above() {
        return above;
    }

    private void vertex(VertexConsumer vertices, Vector3f place, int argb, float u, float v, @Nullable Vector3f normal, int ownLight) {
        vertices.addVertex(pose, place.x, place.y, place.z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(Tones.atLeast(light, ownLight));
        if (normal != null) {
            vertices.setNormal(pose, normal.x, normal.y, normal.z);
        } else {
            // Straight up, where the game's two lamps leave no side of a thing darker than another.
            vertices.setNormal(0, 1, 0);
        }
    }

    /** The game ends one batch when another is asked for, so none is kept beyond that. */
    private VertexConsumer into(RenderType wanted) {
        if (into == null || type != wanted) {
            type = wanted;
            into = buffers.getBuffer(wanted);
        }
        return into;
    }
}
