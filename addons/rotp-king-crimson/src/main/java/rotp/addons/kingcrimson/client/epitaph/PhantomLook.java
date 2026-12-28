package rotp.addons.kingcrimson.client.epitaph;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import org.slf4j.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.util.mod.LogOnce;
import rotp.addons.kingcrimson.epitaph.PhantomNearCamera;
import rotp.addons.kingcrimson.epitaph.api.FateVisions;

/**
 * How a phantom looks. An entity is drawn by its own renderer through this: at full brightness, each texel pulled
 * most of the way to white and then tinted, a little short of opaque, and once more slightly larger and added on top
 * in the glow colour, for the rim. One class and one set of numbers, so that another look is another preset. The
 * numbers of the foreseen future are a first choice, to be set by looking.
 */
@OnlyIn(Dist.CLIENT)
public final class PhantomLook {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Epitaph: a bright pink-white copy with a magenta rim, unlike the dark crimson afterimage at a glance. */
    public static final PhantomLook EPITAPH_FUTURE = new PhantomLook(1.0F, 0.80F, 0.93F, 0.88F, 0.8F, 1.0F, 0.22F, 0.75F, 0.5F, 1.06F);
    /** A vision of fate (FateVisions.Look.GOLD): Epitaph's copy in gold, with an amber rim. */
    public static final PhantomLook FATE_GOLD = new PhantomLook(1.0F, 0.84F, 0.35F, 0.88F, 0.8F, 1.0F, 0.55F, 0.05F, 0.5F, 1.06F);

    /** The preset of a look; null is Epitaph's own. */
    public static PhantomLook of(@Nullable FateVisions.Look look) {
        return look == FateVisions.Look.GOLD ? FATE_GOLD : EPITAPH_FUTURE;
    }

    private final float red;
    private final float green;
    private final float blue;
    private final float alpha;
    private final int whiteOverlayU;
    private final float glowRed;
    private final float glowGreen;
    private final float glowBlue;
    private final float glowScale;
    /** The rim colour at full strength: the colour of the outline over the camera. */
    private final int outlineRgb;

    private PhantomLook(float red, float green, float blue, float alpha, float whiten, float glowRed, float glowGreen,
            float glowBlue, float glowStrength, float glowScale) {
        this.red = red;
        this.green = green;
        this.blue = blue;
        this.alpha = alpha;
        // The overlay the game flashes a creeper white with: the further along its row, the whiter.
        this.whiteOverlayU = OverlayTexture.u(whiten);
        this.glowRed = glowRed * glowStrength;
        this.glowGreen = glowGreen * glowStrength;
        this.glowBlue = glowBlue * glowStrength;
        this.glowScale = glowScale;
        this.outlineRgb = channel(glowRed) << 16 | channel(glowGreen) << 8 | channel(glowBlue);
    }

    /** What becomes of the faces of a phantom over the camera (PhantomNearCamera). */
    public enum Near {
        /** Drawn as any other. */
        KEEP,
        /** Drawn into the outline buffer alone, in the rim colour: a phantom over the camera in first person. */
        OUTLINE,
        /** Not drawn: a phantom over the eye of the future in a clip, where no outline pass follows. */
        DROP
    }

    /** Draws the entity at the origin of the pose, as its renderer draws it, in this look. */
    public void draw(EntityRenderer<? super Entity> renderer, Entity entity, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffer) {
        draw(renderer, entity, yaw, partialTick, pose, buffer, Near.KEEP);
    }

    /** The same, with the faces over the camera drawn as the near rule says. */
    public void draw(EntityRenderer<? super Entity> renderer, Entity entity, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffer, Near near) {
        ResourceLocation texture = textureOf(renderer, entity);
        RenderType translucent = texture != null ? RenderType.entityTranslucent(texture) : null;
        RenderType[] opaque = texture != null ? opaqueTypes(texture) : new RenderType[0];
        Outline outline = near == Near.OUTLINE && texture != null ? new Outline(texture, outlineRgb) : null;
        Near bodyNear = near == Near.OUTLINE && outline == null ? Near.DROP : near;
        // The splits of this draw: what they hold is given on before the next buffer is asked for, and at the end.
        List<NearCameraSplit> splits = new ArrayList<>();
        try {
            renderer.render(entity, yaw, partialTick, pose, type -> {
                finish(splits);
                RenderType used = translucent != null && isOneOf(type, opaque) ? translucent : type;
                return split(new Tinted(buffer.getBuffer(used), red, green, blue, alpha, whiteOverlayU, OverlayTexture.v(false)),
                        used, bodyNear, outline, splits);
            }, LightTexture.FULL_BRIGHT);
            finish(splits);
            if (texture == null) {
                return;
            }
            // The rim: the body alone again, a little larger about its middle, added on in the glow colour.
            RenderType glow = RenderType.eyes(texture);
            float middle = entity.getBbHeight() * 0.5F;
            pose.pushPose();
            try {
                pose.translate(0.0F, middle, 0.0F);
                pose.scale(glowScale, glowScale, glowScale);
                pose.translate(0.0F, -middle, 0.0F);
                // Over the camera the rim is no rim: those faces of it are left out.
                Near rimNear = near == Near.KEEP ? Near.KEEP : Near.DROP;
                renderer.render(entity, yaw, partialTick, pose, type -> {
                    finish(splits);
                    return type == translucent || isOneOf(type, opaque)
                            ? split(new Tinted(buffer.getBuffer(glow), glowRed, glowGreen, glowBlue, 1.0F, 0, OverlayTexture.v(false)),
                                    glow, rimNear, null, splits)
                            : NoVertices.INSTANCE;
                }, LightTexture.FULL_BRIGHT);
                finish(splits);
            }
            finally {
                pose.popPose();
            }
        }
        finally {
            if (outline != null) {
                outline.restore();
            }
        }
    }

    // Only quads are split; any other topology goes to the look whole.
    private static VertexConsumer split(VertexConsumer far, RenderType type, Near near, @Nullable Outline outline,
            List<NearCameraSplit> splits) {
        if (near == Near.KEEP || type.mode() != VertexFormat.Mode.QUADS) {
            return far;
        }
        NearCameraSplit split = new NearCameraSplit(far, outline);
        splits.add(split);
        return split;
    }

    // Every split of the draw stays listed: a renderer may still write to one it was given before the last buffer.
    private static void finish(List<NearCameraSplit> splits) {
        for (NearCameraSplit split : splits) {
            split.finish();
        }
    }

    private static int channel(float value) {
        return Math.max(0, Math.min(255, Math.round(value * 255.0F)));
    }

    // The outline buffer, taken only once a face is over the camera, in the rim colour; white again afterwards, as the
    // core's StandClassicObstructionLayer leaves it.
    private static final class Outline {
        private final ResourceLocation texture;
        private final int rgb;
        @Nullable
        private VertexConsumer consumer;

        private Outline(ResourceLocation texture, int rgb) {
            this.texture = texture;
            this.rgb = rgb;
        }

        private VertexConsumer get() {
            if (consumer == null) {
                Minecraft minecraft = Minecraft.getInstance();
                OutlineBufferSource buffers = minecraft.renderBuffers().outlineBufferSource();
                buffers.setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, 255);
                consumer = buffers.getBuffer(RenderType.outline(texture));
                minecraft.levelRenderer.requestOutlineEffect();
            }
            return consumer;
        }

        private void restore() {
            if (consumer != null) {
                Minecraft.getInstance().renderBuffers().outlineBufferSource().setColor(255, 255, 255, 255);
            }
        }
    }

    /** A particle made by a phantom takes the colour of the look. */
    public void tint(Particle particle) {
        particle.setColor(red, green, blue);
    }

    @Nullable
    private static ResourceLocation textureOf(EntityRenderer<? super Entity> renderer, Entity entity) {
        try {
            return renderer.getTextureLocation(entity);
        }
        catch (RuntimeException noTexture) {
            LogOnce.debug(LOGGER, renderer.getClass(), "Renderer {} gave no texture for a phantom",
                    renderer.getClass().getName(), noTexture);
            return null;
        }
    }

    // The game keeps one type per kind and texture, so a type is known by identity.
    private static RenderType[] opaqueTypes(ResourceLocation texture) {
        return new RenderType[] { RenderType.entitySolid(texture), RenderType.entityCutout(texture),
                RenderType.entityCutoutNoCull(texture), RenderType.entityCutoutNoCull(texture, false),
                RenderType.entityCutoutNoCullZOffset(texture), RenderType.entityCutoutNoCullZOffset(texture, false),
                RenderType.entitySmoothCutout(texture) };
    }

    private static boolean isOneOf(RenderType type, RenderType[] types) {
        for (RenderType candidate : types) {
            if (type == candidate) {
                return true;
            }
        }
        return false;
    }

    // Every vertex with its colour multiplied, its overlay the white one and its light full.
    private static final class Tinted implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float red;
        private final float green;
        private final float blue;
        private final float alpha;
        private final int overlayU;
        private final int overlayV;

        private Tinted(VertexConsumer delegate, float red, float green, float blue, float alpha, int overlayU, int overlayV) {
            this.delegate = delegate;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.alpha = alpha;
            this.overlayU = overlayU;
            this.overlayV = overlayV;
        }

        private int tinted(int color) {
            return FastColor.ARGB32.color((int) (FastColor.ARGB32.alpha(color) * alpha), (int) (FastColor.ARGB32.red(color) * red),
                    (int) (FastColor.ARGB32.green(color) * green), (int) (FastColor.ARGB32.blue(color) * blue));
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            delegate.setColor((int) (r * red), (int) (g * green), (int) (b * blue), (int) (a * alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(overlayU, overlayV);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(LightTexture.FULL_BRIGHT & 0xFFFF, LightTexture.FULL_BRIGHT >> 16 & 0xFFFF);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            delegate.setNormal(normalX, normalY, normalZ);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
                float normalX, float normalY, float normalZ) {
            delegate.addVertex(x, y, z, tinted(color), u, v, OverlayTexture.pack(overlayU, overlayV), LightTexture.FULL_BRIGHT,
                    normalX, normalY, normalZ);
        }
    }

    /**
     * Sends each quad of the model whole either way: to the look, or, when its middle is over the camera, to the outline
     * (null: nowhere). A vertex may come packed or field by field; it is held until its quad is whole
     * (PhantomNearCamera.QuadRouter), and what is held is given on at finish, before another buffer is asked for.
     */
    private static final class NearCameraSplit implements VertexConsumer {
        private final VertexConsumer far;
        @Nullable
        private final Outline near;
        private final PhantomNearCamera.QuadRouter router = new PhantomNearCamera.QuadRouter(true);
        private final float[] xyz = new float[12];
        private final int[] colors = new int[4];
        private final float[] uvs = new float[8];
        private final int[] overlays = new int[4];
        private final int[] lights = new int[4];
        private final float[] normals = new float[12];
        private int held;
        // The vertex being given field by field.
        private boolean open;
        private float x;
        private float y;
        private float z;
        private int color;
        private float u;
        private float v;
        private int overlay;
        private int light;
        private float normalX;
        private float normalY;
        private float normalZ;

        private NearCameraSplit(VertexConsumer far, @Nullable Outline near) {
            this.far = far;
            this.near = near;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            close();
            open = true;
            this.x = x;
            this.y = y;
            this.z = z;
            color = -1;
            u = 0.0F;
            v = 0.0F;
            overlay = OverlayTexture.NO_OVERLAY;
            light = LightTexture.FULL_BRIGHT;
            normalX = 0.0F;
            normalY = 1.0F;
            normalZ = 0.0F;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            color = FastColor.ARGB32.color(a, r, g, b);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            overlay = u & 0xFFFF | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            light = u & 0xFFFF | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            this.normalX = normalX;
            this.normalY = normalY;
            this.normalZ = normalZ;
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
                float normalX, float normalY, float normalZ) {
            close();
            hold(x, y, z, color, u, v, packedOverlay, packedLight, normalX, normalY, normalZ);
        }

        private void close() {
            if (open) {
                open = false;
                hold(x, y, z, color, u, v, overlay, light, normalX, normalY, normalZ);
            }
        }

        private void hold(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
                float normalX, float normalY, float normalZ) {
            int at = held++;
            xyz[at * 3] = x;
            xyz[at * 3 + 1] = y;
            xyz[at * 3 + 2] = z;
            colors[at] = color;
            uvs[at * 2] = u;
            uvs[at * 2 + 1] = v;
            overlays[at] = packedOverlay;
            lights[at] = packedLight;
            normals[at * 3] = normalX;
            normals[at * 3 + 1] = normalY;
            normals[at * 3 + 2] = normalZ;
            PhantomNearCamera.Route route = router.vertex(x, y, z);
            if (route == PhantomNearCamera.Route.PENDING) {
                return;
            }
            emit(route == PhantomNearCamera.Route.FAR ? far : near != null ? near.get() : null, held);
            held = 0;
        }

        // What is still held goes to the look as it is.
        void finish() {
            close();
            router.finish();
            emit(far, held);
            held = 0;
        }

        private void emit(@Nullable VertexConsumer to, int count) {
            if (to == null) {
                return;
            }
            for (int i = 0; i < count; i++) {
                to.addVertex(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2], colors[i], uvs[i * 2], uvs[i * 2 + 1], overlays[i],
                        lights[i], normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2]);
            }
        }
    }

    // For the layers that are no part of the rim.
    private static final class NoVertices implements VertexConsumer {
        private static final NoVertices INSTANCE = new NoVertices();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
                float normalX, float normalY, float normalZ) {
        }
    }
}
