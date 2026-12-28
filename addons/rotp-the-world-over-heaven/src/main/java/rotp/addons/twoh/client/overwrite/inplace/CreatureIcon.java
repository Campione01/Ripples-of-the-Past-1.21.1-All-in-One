package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.math.Axis;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.objects.Object2ObjectSortedMaps;

import org.lwjgl.opengl.GL11;

import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.Portraits;
import rotp.addons.twoh.client.overwrite.inplace.PictureExtent.Face;
import rotp.addons.twoh.client.overwrite.inplace.PictureExtent.Fit;
import rotp.addons.twoh.client.overwrite.inplace.PictureExtent.Skin;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;

/**
 * A creature as the core's lifeform pages draw it, but in even, full light, from slightly above, and as large as its slot
 * lets it be, so that it is known at a glance. The size goes by what is seen of it: a bat is far smaller than its hitbox, a
 * phantom's wings reach out of its own, and a bee's are hardly there. Client thread only.
 */
final class CreatureIcon {
    /** The longer side of what is seen of it, in GUI pixels. */
    private static final float LONGER_SIDE = 0.72F * PickLook.SLOT_SIZE;
    private static final int HALF = LineIcons.SIZE / 2;
    /** How far in front of the picture it stands. */
    private static final float DEPTH = 100;
    private static final View USUAL = new View(20, 35);
    /** For what is so much wider than high, all wings or legs: from the usual side little more than its edge is seen. */
    private static final View FLAT = new View(35, 45);
    private static final float FLAT_FROM = 1.7F;
    /** How the core stands it there itself: turned to its side, seen from below, and in front of the picture. */
    private static final float CORE_ASIDE = 25;
    private static final float CORE_BELOW = 10;
    private static final float CORE_DEPTH = 50;
    /** The game draws nothing of what is clearer than a tenth. */
    private static final int LEAST_ALPHA = 26;
    /** A larger texture is not looked through: what has it is seen whole. */
    private static final int MOST_TEXELS = 2048 * 2048;
    /** For so long kinds not seen before may hold up one frame; the others follow in the next ones. */
    private static final long NEW_KINDS_NANOS = 10_000_000;

    /** Degrees from above, and from right before it to its side. */
    private record View(float above, float aside) {}

    /** How a kind is shown; without a fit it cannot be drawn. */
    private record Shown(View view, @Nullable Fit fit) {}

    private static final Map<EntityType<?>, Shown> KINDS = new HashMap<>();
    /** Loading the resources anew makes other renderers, and with them the models may be others. */
    private static Map<EntityType<?>, EntityRenderer<?>> measuredWith = Map.of();
    private static long spentThisFrame;

    private CreatureIcon() {}

    /** To be called before the creatures of a frame are drawn. */
    static void nextFrame() {
        spentThisFrame = 0;
    }

    /**
     * Draws it in the middle of these 16 x 16 pixels. False, with nothing drawn, for what is no creature or cannot be drawn;
     * true also while a kind that has not been seen before waits for one of the next frames.
     */
    static boolean draw(GuiGraphics g, ResourceLocation id, int x, int y) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null || !Portraits.drawn(false, SpawnEggItem.byId(type) != null, OwState.isCreature(type))) {
            return false;
        }
        Map<EntityType<?>, EntityRenderer<?>> renderers = Minecraft.getInstance().getEntityRenderDispatcher().renderers;
        if (renderers != measuredWith) {
            KINDS.clear();
            measuredWith = renderers;
        }
        Shown shown = KINDS.get(type);
        if (shown == null) {
            if (spentThisFrame > NEW_KINDS_NANOS) {
                return true;
            }
            long since = Util.getNanos();
            shown = look(type);
            KINDS.put(type, shown);
            spentThisFrame += Util.getNanos() - since;
        }
        Fit fit = shown.fit();
        if (fit == null) {
            return false;
        }
        Canvas canvas = new Canvas(new FullLight(g.bufferSource()));
        canvas.pose().mulPose(g.pose().last().pose());
        canvas.pose().translate(x + HALF, y + HALF, DEPTH);
        canvas.pose().scale(fit.scale(), fit.scale(), fit.scale());
        canvas.pose().translate(-fit.x(), -fit.y(), 0);
        return model(canvas, type, shown.view());
    }

    private static Shown look(EntityType<?> type) {
        PictureExtent extent = extent(type, USUAL);
        View view = extent != null && extent.stretch() > FLAT_FROM ? FLAT : USUAL;
        if (view == FLAT) {
            extent = extent(type, view);
        }
        return new Shown(view, extent == null ? null : extent.fit(LONGER_SIDE, LineIcons.SIZE));
    }

    /** What is seen of it in GUI pixels, as the core draws it in a slot of the same size. */
    @Nullable
    private static PictureExtent extent(EntityType<?> type, View view) {
        Taken taken = new Taken();
        return model(new Canvas(taken), type, view) ? taken.extent() : null;
    }

    private static boolean model(GuiGraphics g, EntityType<?> type, View view) {
        // the dragon's own renderer takes its direction from its flight, not from the body the core turns
        float coreAside = measuredWith.get(type) instanceof EnderDragonRenderer ? 0 : CORE_ASIDE;
        PoseStack pose = g.pose();
        pose.mulPose(Axis.XP.rotationDegrees(-view.above()));
        pose.mulPose(Axis.YP.rotationDegrees(coreAside - view.aside()));
        pose.mulPose(Axis.XP.rotationDegrees(-CORE_BELOW));
        pose.translate(0, 0, -CORE_DEPTH);
        return LifeformPortrait.renderModel(g, EntitySubtype.base(type), -HALF, -HALF, LineIcons.SIZE);
    }

    /** The name the graphics card has for the texture this draws with; 0 without one. */
    private static int texture(RenderType type) {
        int before = RenderSystem.getShaderTexture(0);
        RenderSystem.setShaderTexture(0, 0);
        type.setupRenderState();
        int id = RenderSystem.getShaderTexture(0);
        type.clearRenderState();
        RenderSystem.setShaderTexture(0, before);
        return id;
    }

    /** A texture as it lies ready in the graphics card: a resource pack's, or one put together. Null for one that is too large. */
    @Nullable
    private static NativeImage download(int id) {
        RenderSystem.bindTexture(id);
        int width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (width <= 0 || height <= 0 || (long) width * height > MOST_TEXELS) {
            return null;
        }
        NativeImage texture = new NativeImage(width, height, false);
        texture.downloadTexture(0, false);
        return texture;
    }

    private static Skin skin(NativeImage texture) {
        int width = texture.getWidth();
        int height = texture.getHeight();
        return (u, v) -> texture.getPixelRGBA(Math.floorMod((int) Math.floor(u * width), width),
                Math.floorMod((int) Math.floor(v * height), height)) >>> 24 >= LEAST_ALPHA;
    }

    /**
     * What creatures have on them of the blocks, such as mushrooms. All blocks lie in one texture that is often far too large to
     * be downloaded, but each of its pictures is still at hand.
     */
    private static final class BlockSkin implements Skin {
        private final TextureAtlas blocks;
        /** Most points lie in the same picture as the one before. */
        @Nullable
        private TextureAtlasSprite last;

        BlockSkin(TextureAtlas blocks) {
            this.blocks = blocks;
        }

        private static boolean holds(@Nullable TextureAtlasSprite picture, float u, float v) {
            return picture != null && u >= picture.getU0() && u < picture.getU1() && v >= picture.getV0() && v < picture.getV1();
        }

        @Override
        public boolean shows(float u, float v) {
            if (!holds(last, u, v)) {
                last = blocks.getTextures().values().stream().filter(each -> holds(each, u, v)).findFirst().orElse(null);
            }
            if (last == null) {
                return false;
            }
            int width = last.contents().width();
            int height = last.contents().height();
            int x = (int) ((u - last.getU0()) / (last.getU1() - last.getU0()) * width);
            int y = (int) ((v - last.getV0()) / (last.getV1() - last.getV0()) * height);
            return last.getPixelRGBA(0, Math.min(x, width - 1), Math.min(y, height - 1)) >>> 24 >= LEAST_ALPHA;
        }
    }

    /** Draws into other buffers than the screen's, and does not cut at the frame the core has for it. */
    private static final class Canvas extends GuiGraphics {
        Canvas(MultiBufferSource.BufferSource to) {
            super(Minecraft.getInstance(), to);
        }

        @Override
        public void enableScissor(int left, int top, int right, int bottom) {}

        @Override
        public void disableScissor() {}
    }

    /** Buffers that keep nothing themselves. */
    private abstract static class Passing extends MultiBufferSource.BufferSource {
        Passing() {
            super(null, Object2ObjectSortedMaps.emptyMap());
        }

        @Override
        public abstract VertexConsumer getBuffer(RenderType type);

        @Override
        public abstract void endLastBatch();

        @Override
        public abstract void endBatch();

        @Override
        public abstract void endBatch(RenderType type);
    }

    /** Takes what is drawn into it apart into its faces, and draws nothing. */
    private static final class Taken extends Passing {
        private final Map<RenderType, Corners> drawn = new LinkedHashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return drawn.computeIfAbsent(type, each -> new Corners());
        }

        @Override
        public void endLastBatch() {}

        @Override
        public void endBatch() {}

        @Override
        public void endBatch(RenderType type) {}

        @Nullable
        PictureExtent extent() {
            TextureAtlas blocks = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
            List<Face> faces = new ArrayList<>();
            List<NativeImage> textures = new ArrayList<>();
            try {
                drawn.forEach((type, corners) -> {
                    int id = texture(type);
                    Skin skin = id == blocks.getId() ? new BlockSkin(blocks) : null;
                    NativeImage texture = id == 0 || skin != null ? null : download(id);
                    if (texture != null) {
                        textures.add(texture);
                        skin = skin(texture);
                    }
                    corners.faces(type.mode(), skin, faces);
                });
                return PictureExtent.of(faces);
            }
            finally {
                textures.forEach(NativeImage::close);
            }
        }
    }

    /** x, y, u and v of every vertex drawn into it. */
    private static final class Corners implements VertexConsumer {
        private final FloatArrayList values = new FloatArrayList();

        /** Adds the faces these make; lines, such as those of a hitbox, are no part of a creature. */
        void faces(VertexFormat.Mode mode, @Nullable Skin skin, List<Face> to) {
            int corners = switch (mode) {
                case QUADS -> 4;
                case TRIANGLES, TRIANGLE_STRIP -> 3;
                default -> 0;
            };
            int step = mode == VertexFormat.Mode.TRIANGLE_STRIP ? 1 : corners;
            for (int i = 0; corners > 0 && (i + corners) * Face.CORNER <= values.size(); i += step) {
                to.add(new Face(skin, Arrays.copyOfRange(values.elements(), i * Face.CORNER, (i + corners) * Face.CORNER)));
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            values.add(x);
            values.add(y);
            values.add(0);
            values.add(0);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            values.set(values.size() - 2, u);
            values.set(values.size() - 1, v);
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
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    private static final class FullLight extends Passing {
        private final MultiBufferSource.BufferSource to;

        FullLight(MultiBufferSource.BufferSource to) {
            this.to = to;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new Lit(to.getBuffer(type));
        }

        @Override
        public void endLastBatch() {
            to.endLastBatch();
        }

        @Override
        public void endBatch() {
            to.endBatch();
        }

        @Override
        public void endBatch(RenderType type) {
            to.endBatch(type);
        }
    }

    /** Turns every face up, to where both lights of an inventory come from, so that none is darker than its texture. */
    private record Lit(VertexConsumer to) implements VertexConsumer {
        private static final float UP = -1;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            to.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            to.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            to.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            to.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            to.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            to.setNormal(0, UP, 0);
            return this;
        }

        @Override
        public VertexConsumer misc(VertexFormatElement element, int... data) {
            to.misc(element, data);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float normalX,
                float normalY, float normalZ) {
            to.addVertex(x, y, z, color, u, v, overlay, light, 0, UP, 0);
        }
    }
}
