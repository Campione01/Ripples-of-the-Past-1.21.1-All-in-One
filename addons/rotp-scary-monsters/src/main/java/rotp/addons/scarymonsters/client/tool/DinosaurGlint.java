package rotp.addons.scarymonsters.client.tool;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.tool.DinosaurTools;

/**
 * The cyan glint of dinosaurized items (design 6.1): vanilla's glint render types with our textures. A wrapped
 * hasFoil call marks whether the glint it asks for is ours; the next glint type the foil buffers take is swapped and
 * the mark cleared, so every hasFoil call answers for exactly one glint buffer.
 *
 * <p>Vanilla samples the item glint at the block atlas UV times 8, so a 16px item sees 8 * 16 / atlas of the glint:
 * 1/8 at a 1024 atlas but about one texel at a modpack's 16384 one, which turns the glint into one blinking colour.
 * Our item glint scales by the atlas side instead (design 6.1, G1): every 16px item sees 1/8 of the texture. The
 * block entity renderer's shield draws from its own atlas, and the entity glints from model UVs; those keep vanilla's
 * sampling.</p>
 */
public final class DinosaurGlint extends RenderType {
    public static final ResourceLocation ITEM_TEXTURE = ScaryMonstersAddon.id("textures/misc/dinosaur_glint_item.png");
    public static final ResourceLocation ENTITY_TEXTURE = ScaryMonstersAddon.id("textures/misc/dinosaur_glint_entity.png");
    /** Vanilla's item glint scale (8) at a 1024 atlas: the atlas side that maps to a scale of 1. */
    public static final float ATLAS_PER_SCALE = 1024.0F / 8.0F;
    public static final TexturingStateShard ATLAS_GLINT_TEXTURING = new TexturingStateShard("scary_monsters_atlas_glint_texturing",
            DinosaurGlint::setupAtlasGlint, RenderSystem::resetTextureMatrix);

    public static final RenderType ARMOR_ENTITY = create("scary_monsters_armor_entity_glint", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS, 1536, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ARMOR_ENTITY_GLINT_SHADER)
                    .setTextureState(new TextureStateShard(ENTITY_TEXTURE, true, false))
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(EQUAL_DEPTH_TEST)
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setTexturingState(ENTITY_GLINT_TEXTURING)
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(false));
    public static final RenderType TRANSLUCENT = create("scary_monsters_glint_translucent", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS, 1536, CompositeState.builder()
                    .setShaderState(RENDERTYPE_GLINT_TRANSLUCENT_SHADER)
                    .setTextureState(new TextureStateShard(ITEM_TEXTURE, true, false))
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(EQUAL_DEPTH_TEST)
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setTexturingState(ATLAS_GLINT_TEXTURING)
                    .setOutputState(ITEM_ENTITY_TARGET)
                    .createCompositeState(false));
    public static final RenderType ITEM = create("scary_monsters_glint", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS, 1536, CompositeState.builder()
                    .setShaderState(RENDERTYPE_GLINT_SHADER)
                    .setTextureState(new TextureStateShard(ITEM_TEXTURE, true, false))
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(EQUAL_DEPTH_TEST)
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setTexturingState(ATLAS_GLINT_TEXTURING)
                    .createCompositeState(false));
    /** The item glint with vanilla's sampling, for the shield (its UVs are in the shield atlas, not the block atlas). */
    public static final RenderType ITEM_MODEL = create("scary_monsters_model_glint", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS, 1536, CompositeState.builder()
                    .setShaderState(RENDERTYPE_GLINT_SHADER)
                    .setTextureState(new TextureStateShard(ITEM_TEXTURE, true, false))
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(EQUAL_DEPTH_TEST)
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setTexturingState(GLINT_TEXTURING)
                    .createCompositeState(false));
    public static final RenderType ENTITY = create("scary_monsters_entity_glint", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS, 1536, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_GLINT_SHADER)
                    .setTextureState(new TextureStateShard(ENTITY_TEXTURE, true, false))
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(EQUAL_DEPTH_TEST)
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setOutputState(ITEM_ENTITY_TARGET)
                    .setTexturingState(ENTITY_GLINT_TEXTURING)
                    .createCompositeState(false));
    public static final RenderType ENTITY_DIRECT = create("scary_monsters_entity_glint_direct", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS, 1536, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_GLINT_DIRECT_SHADER)
                    .setTextureState(new TextureStateShard(ENTITY_TEXTURE, true, false))
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(EQUAL_DEPTH_TEST)
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setTexturingState(ENTITY_GLINT_TEXTURING)
                    .createCompositeState(false));
    /** All of ours, each drawn from a fixed buffer. */
    public static final List<RenderType> TYPES = List.of(ARMOR_ENTITY, TRANSLUCENT, ITEM, ITEM_MODEL, ENTITY, ENTITY_DIRECT);
    private static final Map<RenderType, RenderType> OURS = new IdentityHashMap<>(Map.of(
            RenderType.armorEntityGlint(), ARMOR_ENTITY, RenderType.glintTranslucent(), TRANSLUCENT,
            RenderType.glint(), ITEM, RenderType.entityGlint(), ENTITY, RenderType.entityGlintDirect(), ENTITY_DIRECT));
    private static final int NONE = 0, ATLAS = 1, MODEL = 2;
    private static final ThreadLocal<int[]> PENDING = ThreadLocal.withInitial(() -> new int[1]);
    private static TextureAtlasSprite sizedBy;
    private static float[] atlasScale = {8.0F, 8.0F};

    public enum Choice { NONE, VANILLA, DINOSAUR }

    private DinosaurGlint() {
        super("scary_monsters_glint_holder", DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 0, false, false,
                () -> {}, () -> {});
    }

    /** A dinosaurized item shows our glint whether or not it would have vanilla's. */
    public static Choice choose(boolean dinosaurized, boolean vanillaFoil) {
        return dinosaurized ? Choice.DINOSAUR : vanillaFoil ? Choice.VANILLA : Choice.NONE;
    }

    /** What a wrapped hasFoil call of an item drawn from the block atlas returns; it also marks its glint buffer. */
    public static boolean foil(ItemStack stack, boolean vanillaFoil) {
        return answer(choose(DinosaurTools.isDinosaurized(stack), vanillaFoil));
    }

    /** The same for the block entity renderer's items (shield, held trident), whose UVs are not block atlas UVs. */
    public static boolean foilModel(ItemStack stack, boolean vanillaFoil) {
        return answerModel(choose(DinosaurTools.isDinosaurized(stack), vanillaFoil));
    }

    /** Overwrites the mark either way, so a glint nobody took never leaks into the next one. */
    public static boolean answer(Choice choice) {
        PENDING.get()[0] = choice == Choice.DINOSAUR ? ATLAS : NONE;
        return choice != Choice.NONE;
    }

    public static boolean answerModel(Choice choice) {
        PENDING.get()[0] = choice == Choice.DINOSAUR ? MODEL : NONE;
        return choice != Choice.NONE;
    }

    /** The glint type a foil buffer takes: ours once after a marked hasFoil, else vanilla's. */
    public static RenderType swap(RenderType vanilla) {
        int[] pending = PENDING.get();
        int mode = pending[0];
        if (mode == NONE) return vanilla;
        pending[0] = NONE;
        if (mode == MODEL && vanilla == RenderType.glint()) return ITEM_MODEL;
        RenderType ours = OURS.get(vanilla);
        return ours != null ? ours : vanilla;
    }

    /** Vanilla's glints draw from fixed buffers, after the item; ours must too or EQUAL depth finds nothing to cover. */
    public static void registerBuffers(Consumer<RenderType> register) {
        TYPES.forEach(register);
    }

    /** The texture-matrix scale for an atlas: each 16px sprite then spans 1/8 of the glint texture, as at 1024. */
    public static float[] itemGlintScale(int atlasWidth, int atlasHeight) {
        if (atlasWidth <= 0 || atlasHeight <= 0) return new float[] {8.0F, 8.0F};
        return new float[] {atlasWidth / ATLAS_PER_SCALE, atlasHeight / ATLAS_PER_SCALE};
    }

    /** An atlas side from one of its sprites: a sprite of {@code texels} spans {@code to - from} of the atlas. */
    public static int atlasSide(int texels, float from, float to) {
        return to > from ? Math.round(texels / (to - from)) : 0;
    }

    /**
     * Vanilla's GLINT_TEXTURING with the scale of the current block atlas. TextureAtlas keeps its size to itself (its
     * getters are package-private in 21.1.197 and 21.1.257), so it is read off the atlas's missing sprite, again
     * whenever the atlas has been rebuilt.
     */
    private static void setupAtlasGlint() {
        Minecraft minecraft = Minecraft.getInstance();
        TextureAtlasSprite missing = minecraft.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS)
                .getSprite(MissingTextureAtlasSprite.getLocation());
        if (missing != sizedBy) {
            sizedBy = missing;
            atlasScale = itemGlintScale(atlasSide(missing.contents().width(), missing.getU0(), missing.getU1()),
                    atlasSide(missing.contents().height(), missing.getV0(), missing.getV1()));
        }
        long time = (long) (Util.getMillis() * minecraft.options.glintSpeed().get() * 8.0);
        float across = (float) (time % 110000L) / 110000.0F;
        float down = (float) (time % 30000L) / 30000.0F;
        Matrix4f matrix = new Matrix4f().translation(-across, down, 0.0F);
        matrix.rotateZ((float) (Math.PI / 18)).scale(atlasScale[0], atlasScale[1], 1.0F);
        RenderSystem.setTextureMatrix(matrix);
    }
}
