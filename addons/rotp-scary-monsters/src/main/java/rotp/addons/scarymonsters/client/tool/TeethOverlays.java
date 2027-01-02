package rotp.addons.scarymonsters.client.tool;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemModelGenerator;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersClientConfig;
import rotp.addons.scarymonsters.tool.DinosaurTools;

/**
 * The teeth of dinosaurized items on screen (design 6.5.3-6.5.5) and, in the same layer, their scales: made the first time an item or armour texture is
 * drawn, from the texture as the current resource packs give it, kept until the next resource reload. Render thread
 * only.
 */
public final class TeethOverlays {
    /** 1/512 of a block in model units: the overlay's faces sit just in front of the item's, so depth (not the batch
     * order, which Iris may change) puts the bitten texels over the item's own. */
    public static final float PUSH = 16.0F / 512.0F;
    private static final RandomSource RANDOM = RandomSource.create(42L);
    private static final float EDGE = 1.0E-4F;
    private static final Map<BakedModel, Optional<BakedModel>> BY_MODEL = new IdentityHashMap<>();
    private static final Map<String, Optional<BakedModel>> BY_SPRITES = new HashMap<>();
    private static final Map<String, Optional<ArmourTeeth>> BY_ARMOUR = new HashMap<>();
    /** Each teeth pass's render type, with the block atlas rectangle (u0, u1, v0, v1) of its item's first layer. */
    private static final Map<RenderType, float[]> GLINT_RECTS = new IdentityHashMap<>();
    private static final List<ResourceLocation> TEXTURES = new ArrayList<>();
    private static int serial;

    private TeethOverlays() {}

    /** The render passes of a dinosaurized flat item with the teeth pass added after them. */
    public static List<BakedModel> withTeeth(List<BakedModel> passes, ItemStack stack) {
        if (passes.isEmpty() || !DinosaurTools.isDinosaurized(stack) || !ScaryMonstersClientConfig.teeth()) return passes;
        BakedModel teeth = passes.size() == 1
                ? BY_MODEL.computeIfAbsent(passes.getFirst(), model -> Optional.ofNullable(overlay(List.of(model)))).orElse(null)
                : overlay(passes);
        if (teeth == null) return passes;
        List<BakedModel> withTeeth = new ArrayList<>(passes.size() + 1);
        withTeeth.addAll(passes);
        withTeeth.add(teeth);
        return withTeeth;
    }

    /**
     * The render type of the teeth pass: vanilla's own for items, on the overlay texture. {@code direct} is the flag of
     * vanilla's item renderer for what goes straight to the screen (the GUI, the hand, every flat item): under Fabulous
     * graphics the other type draws into the item entity target, which is never shown there.
     */
    public static RenderType itemType(ResourceLocation texture, boolean direct) {
        return direct ? RenderType.entityTranslucentCull(texture) : RenderType.itemEntityTranslucentCull(texture);
    }

    /**
     * Moves every face 1/512 block along its own normal (design 6.5.3): the front and back of the overlay, and each
     * edge face the way it is seen from, so a bitten texel and its edges are never coplanar with the item's.
     */
    public static List<BlockElement> push(List<BlockElement> elements) {
        for (BlockElement element : elements) {
            for (Direction face : element.faces.keySet()) {
                boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                switch (face.getAxis()) {
                    case X -> {
                        if (positive) element.to.x += PUSH;
                        else element.from.x -= PUSH;
                    }
                    case Y -> {
                        if (positive) element.to.y += PUSH;
                        else element.from.y -= PUSH;
                    }
                    case Z -> {
                        if (positive) element.to.z += PUSH;
                        else element.from.z -= PUSH;
                    }
                }
            }
        }
        return elements;
    }

    /** Worn armour on the vanilla humanoid model: the hanging teeth, then the bitten ones and the scales as a decal like a trim. */
    public static void armour(ItemStack stack, PoseStack poseStack, MultiBufferSource buffer, LivingEntity entity,
            EquipmentSlot slot, int light, HumanoidModel<?> model) {
        if (!(stack.getItem() instanceof ArmorItem armour) || !DinosaurTools.isDinosaurized(stack)
                || !ScaryMonstersClientConfig.teeth()) return;
        // a mod's own armour model has no humanoid texture layout to follow: glint only
        if (ClientHooks.getArmorModel(entity, stack, slot, model) != model) return;
        boolean inner = slot == EquipmentSlot.LEGS;
        ResourceLocation texture = baseLayer(stack, armour, entity, inner, slot);
        if (texture == null) return;
        ArmourTeeth teeth = BY_ARMOUR.computeIfAbsent(texture + (inner ? "#inner" : "#outer"),
                key -> Optional.ofNullable(armourTeeth(texture, inner))).orElse(null);
        if (teeth == null) return;
        if (teeth.hang() != null) model.renderToBuffer(poseStack, buffer.getBuffer(teeth.hang()), light, OverlayTexture.NO_OVERLAY);
        if (teeth.bite() != null) model.renderToBuffer(poseStack, buffer.getBuffer(teeth.bite()), light, OverlayTexture.NO_OVERLAY);
    }

    /**
     * The foil buffer of one render pass. The teeth pass's own UVs run over its overlay texture, so its glint would see
     * the whole glint texture where the item sees an eighth; its glint consumer gets the UVs of the item's sprite instead,
     * so the teeth glint continues the item's.
     */
    public static VertexConsumer foilBuffer(MultiBufferSource source, RenderType type, boolean item, boolean glint,
            Operation<VertexConsumer> original) {
        float[] rect = glint ? GLINT_RECTS.get(type) : null;
        if (rect == null) return original.call(source, type, item, glint);
        RenderType glintType = DinosaurGlint.swap(RenderType.glint());
        return VertexMultiConsumer.create(new AtlasUv(source.getBuffer(glintType), rect), source.getBuffer(type));
    }

    public static void reload(ResourceManager manager) {
        var textures = Minecraft.getInstance().getTextureManager();
        TEXTURES.forEach(textures::release);
        TEXTURES.clear();
        BY_MODEL.clear();
        BY_SPRITES.clear();
        BY_ARMOUR.clear();
        GLINT_RECTS.clear();
    }

    /** Passes vertices on with UVs mapped from 0-1 onto an atlas rectangle (u0, u1, v0, v1). */
    public static final class AtlasUv implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float[] rect;

        public AtlasUv(VertexConsumer delegate, float[] rect) {
            this.delegate = delegate;
            this.rect = rect;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(rect[0] + u * (rect[1] - rect[0]), rect[2] + v * (rect[3] - rect[2]));
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }

    @Nullable
    private static BakedModel overlay(List<BakedModel> passes) {
        List<TextureAtlasSprite> layers = layers(passes);
        if (layers.isEmpty()) return null;
        StringBuilder key = new StringBuilder();
        for (TextureAtlasSprite layer : layers) key.append(layer.contents().name()).append('|');
        return BY_SPRITES.computeIfAbsent(key.toString(), name -> Optional.ofNullable(itemOverlay(name, layers))).orElse(null);
    }

    /**
     * The layer textures of a flat item model: each layer vanilla's ItemModelGenerator extrudes has a south quad over
     * the whole 0-16 square. A model without one (a 3D or custom model) gets no teeth, only the glint.
     */
    private static List<TextureAtlasSprite> layers(List<BakedModel> passes) {
        List<TextureAtlasSprite> layers = new ArrayList<>();
        for (BakedModel pass : passes) {
            if (pass.isCustomRenderer()) return List.of();
            for (BakedQuad quad : pass.getQuads((BlockState) null, null, RANDOM)) {
                if (quad.getDirection() == Direction.SOUTH && coversSquare(quad.getVertices())
                        && !layers.contains(quad.getSprite())) {
                    layers.add(quad.getSprite());
                }
            }
        }
        return layers;
    }

    private static boolean coversSquare(int[] vertices) {
        int stride = DefaultVertexFormat.BLOCK.getVertexSize() / 4;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i + 1 < vertices.length; i += stride) {
            float x = Float.intBitsToFloat(vertices[i]), y = Float.intBitsToFloat(vertices[i + 1]);
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        return Math.abs(minX) < EDGE && Math.abs(maxX - 1.0F) < EDGE && Math.abs(minY) < EDGE && Math.abs(maxY - 1.0F) < EDGE;
    }

    @Nullable
    private static BakedModel itemOverlay(String key, List<TextureAtlasSprite> layers) {
        SpriteContents first = layers.getFirst().contents();
        int width = first.width(), height = first.height();
        int[] mask = new int[width * height];
        for (TextureAtlasSprite layer : layers) {
            SpriteContents contents = layer.contents();
            if (contents.width() != width || contents.height() != height) continue;
            // the first animation frame is the top-left one; the atlas keeps the original image
            NativeImage image = contents.getOriginalImage();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if ((image.getPixelRGBA(x, y) >>> 24) >= DinosaurTeeth.ALPHA_MIN) mask[y * width + x] = 0xFF000000;
                }
            }
        }
        int[] layer = DinosaurScales.withTeeth(mask, DinosaurTeeth.overlay(mask, width, height), width, height, DinosaurScales.ITEM);
        if (empty(layer)) return null;
        int finer = DinosaurScales.finer(width, DinosaurScales.ITEM);
        NativeImage pixels = image(layer, width * finer, height * finer);
        ResourceLocation texture = register("teeth/" + Integer.toHexString(key.hashCode()), pixels);
        // the sprite reads the same pixels the texture owns; only the texture is ever closed (at reload)
        SpriteContents contents = new SpriteContents(texture, new FrameSize(width * finer, height * finer), pixels, ResourceMetadata.EMPTY);
        TextureAtlasSprite sprite = new OverlaySprite(texture, contents);
        List<BakedQuad> quads = new ArrayList<>();
        FaceBakery bakery = new FaceBakery();
        for (BlockElement element : push(new ItemModelGenerator().processFrames(-1, "layer0", contents))) {
            element.faces.forEach((face, data) -> quads.add(bakery.bakeQuad(element.from, element.to, data, sprite, face,
                    BlockModelRotation.X0_Y0, element.rotation, element.shade)));
        }
        RenderType direct = itemType(texture, true), layered = itemType(texture, false);
        TextureAtlasSprite firstLayer = layers.getFirst();
        float[] rect = {firstLayer.getU0(), firstLayer.getU1(), firstLayer.getV0(), firstLayer.getV1()};
        GLINT_RECTS.put(direct, rect);
        GLINT_RECTS.put(layered, rect);
        return new OverlayModel(List.copyOf(quads), sprite, direct, layered);
    }

    @Nullable
    private static ResourceLocation baseLayer(ItemStack stack, ArmorItem armour, LivingEntity entity, boolean inner,
            EquipmentSlot slot) {
        ArmorMaterial material = armour.getMaterial().value();
        IClientItemExtensions extensions = IClientItemExtensions.of(stack);
        int fallback = extensions.getDefaultDyeColor(stack);
        for (int i = 0; i < material.layers().size(); i++) {
            ArmorMaterial.Layer layer = material.layers().get(i);
            if (extensions.getArmorLayerTintColor(stack, entity, layer, i, fallback) != 0) {
                return ClientHooks.getArmorTexture(entity, stack, layer, inner, slot);
            }
        }
        return null;
    }

    @Nullable
    private static ArmourTeeth armourTeeth(ResourceLocation texture, boolean inner) {
        var resource = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (resource.isEmpty()) return null;
        int width, height;
        int[] argb;
        try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
            width = image.getWidth();
            height = image.getHeight();
            argb = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) argb[y * width + x] = argb(image.getPixelRGBA(x, y));
            }
        } catch (IOException e) {
            return null;
        }
        // the 64x32 humanoid armour layout, or a resource pack's larger copy of it
        if (width % 64 != 0 || width != height * 2) return null;
        int scale = width / 64;
        int[][] layout = inner ? DinosaurTeeth.ARMOUR_LAYER_2 : DinosaurTeeth.ARMOUR_LAYER_1;
        int[][] boxes = new int[layout.length][];
        for (int i = 0; i < layout.length; i++) {
            boxes[i] = new int[layout[i].length];
            for (int j = 0; j < layout[i].length; j++) boxes[i][j] = layout[i][j] * scale;
        }
        int[] layer = DinosaurScales.withTeeth(argb, DinosaurTeeth.armourOverlay(argb, width, height, boxes), width, height, DinosaurScales.ARMOUR);
        int finer = DinosaurScales.finer(width, DinosaurScales.ARMOUR);
        int fineWidth = width * finer, fineHeight = height * finer;
        int[] hang = new int[layer.length], bite = new int[layer.length];
        for (int i = 0; i < layer.length; i++) {
            if ((layer[i] >>> 24) == 0) continue;
            if ((argb[i / fineWidth / finer * width + i % fineWidth / finer] >>> 24) >= DinosaurTeeth.ALPHA_MIN) bite[i] = layer[i];
            else hang[i] = layer[i];
        }
        String name = "armour/" + Integer.toHexString(texture.hashCode()) + (inner ? "_inner" : "_outer");
        RenderType hangType = empty(hang) ? null
                : RenderType.armorCutoutNoCull(register(name + "_hang", image(hang, fineWidth, fineHeight)));
        // the decal factory is not memoized: one type per texture, made here
        RenderType biteType = empty(bite) ? null
                : RenderType.createArmorDecalCutoutNoCull(register(name + "_bite", image(bite, fineWidth, fineHeight)));
        return hangType == null && biteType == null ? null : new ArmourTeeth(hangType, biteType);
    }

    private static ResourceLocation register(String name, NativeImage image) {
        ResourceLocation texture = ScaryMonstersAddon.id("dynamic/" + name + "_" + serial++);
        Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(image));
        TEXTURES.add(texture);
        return texture;
    }

    private static NativeImage image(int[] argb, int width, int height) {
        NativeImage image = new NativeImage(width, height, true);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) image.setPixelRGBA(x, y, abgr(argb[y * width + x]));
        }
        return image;
    }

    private static boolean empty(int[] argb) {
        for (int pixel : argb) {
            if ((pixel >>> 24) != 0) return false;
        }
        return true;
    }

    /** NativeImage's ABGR and our ARGB differ only in where red and blue sit. */
    private static int abgr(int argb) {
        return (argb & 0xFF00FF00) | (argb & 0xFF) << 16 | (argb >> 16 & 0xFF);
    }

    private static int argb(int abgr) {
        return abgr(abgr);
    }

    private record ArmourTeeth(@Nullable RenderType hang, @Nullable RenderType bite) {}

    /** A whole texture as one sprite; no atlas, so no shrink against atlas bleeding (4 / 16 would pull UVs a quarter in). */
    private static final class OverlaySprite extends TextureAtlasSprite {
        OverlaySprite(ResourceLocation texture, SpriteContents contents) {
            super(texture, contents, contents.width(), contents.height(), 0, 0);
        }

        @Override
        public float uvShrinkRatio() {
            return 0.0F;
        }
    }

    private record OverlayModel(List<BakedQuad> quads, TextureAtlasSprite sprite, RenderType direct, RenderType layered)
            implements BakedModel {
        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return side == null ? quads : List.of();
        }

        @Override
        public boolean useAmbientOcclusion() {
            return false;
        }

        @Override
        public boolean isGui3d() {
            return false;
        }

        @Override
        public boolean usesBlockLight() {
            return false;
        }

        @Override
        public boolean isCustomRenderer() {
            return false;
        }

        @Override
        public TextureAtlasSprite getParticleIcon() {
            return sprite;
        }

        @Override
        public ItemTransforms getTransforms() {
            return ItemTransforms.NO_TRANSFORMS;
        }

        @Override
        public ItemOverrides getOverrides() {
            return ItemOverrides.EMPTY;
        }

        // NeoForge calls the flag "fabulous"; ItemRenderer.render gives it the one it calls getFoilBufferDirect by
        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return List.of(fabulous ? direct : layered);
        }
    }
}
