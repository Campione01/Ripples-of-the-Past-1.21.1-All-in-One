package rotp.addons.scarymonsters.client;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.entity.PlayerVessels;
import rotp.core.client.entityrender.entities.SimpleEntityRenderer;
import rotp.core.client.entityrender.parsemodel.loader.ResourceModelEntry;
import rotp.core.client.entityrender.parsemodel.loader.RotpGeckoModelLoader;
import rotp.core.core.JojoMod;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

/**
 * The 1.16 renderer switched to the {@code scarymonsters} geometry, texture and clips while a
 * player was controlling the dinosaur; a wild one used the {@code dinosaur} set. It also scaled the
 * whole model by the source creature's bounding box (see {@link ScaryDinosaurEntity#getSourceWidth()}).
 */
public final class ScaryDinosaurRenderer extends SimpleEntityRenderer<
        ScaryDinosaurEntity, ScaryDinosaurModel> {
    private static final ResourceLocation DINOSAUR_TEXTURE =
            ScaryDinosaurArt.texture(ScaryDinosaurType.MEDIUM);
    private static final ResourceLocation CONTROLLED_TEXTURE =
            ScaryMonstersAddon.id("textures/entity/scarymonsters.png");
    /** The 1.16 reference box (1.2 x 1.8) that maps to the 0.6 base scale, clamped to [0.3, 3]. */
    private static final float REFERENCE_WIDTH = 1.2F;
    private static final float REFERENCE_HEIGHT = 1.8F;
    private static final float BASE_SCALE = 0.6F;
    private static final float MIN_SCALE = 0.3F;
    private static final float MAX_SCALE = 3.0F;
    /** The loader puts the geometry's ground (y 0) at model y 24, i.e. 1.5 blocks. */
    private static final float MODEL_GROUND_Y = 24.0F / 16.0F;
    /** GeckoLib's GeoEntityRenderer.render lifted every model 0.01 off the ground. */
    private static final float GECKO_LIFT = 0.01F;

    /** The medium model is the renderer's own (the jojo_ripples geometry 1.16 shipped); every other one is looked up. */
    private static final ResourceLocation DEFAULT_MODEL = ScaryDinosaurArt.modelId(ScaryDinosaurType.MEDIUM);
    private static final Map<ResourceLocation, Optional<TypeModel>> MODELS = new HashMap<>();
    /** Whether a texture is in the resources, asked once per texture and reload. */
    private static final Map<ResourceLocation, Boolean> TEXTURES = new HashMap<>();
    @Nullable private static ResourceManager resources;
    private final ResourceModelEntry controlledModel;

    private record TypeModel(ScaryDinosaurModel model, ResourceLocation texture, ResourceLocation animations) {}

    static void reloadTypeModels(ResourceManager manager) {
        resources = manager;
        MODELS.clear();
        TEXTURES.clear();
        DinosaurGaits.reload(manager);
        for (ScaryDinosaurType type : ScaryDinosaurType.values()) load(ScaryDinosaurArt.modelId(type));
    }

    @Nullable
    private static TypeModel load(ResourceLocation id) {
        if (id.equals(DEFAULT_MODEL) || resources == null) return null;
        return MODELS.computeIfAbsent(id, ScaryDinosaurRenderer::bake).orElse(null);
    }

    private static Optional<TypeModel> bake(ResourceLocation id) {
        ResourceLocation texture = ScaryDinosaurArt.texture(id);
        var geometry = resources.getResource(ScaryDinosaurArt.geometry(id));
        if (geometry.isEmpty()) return Optional.empty();
        try (var reader = geometry.get().openAsReader()) {
            var model = new ScaryDinosaurModel(ScaryDinosaurArt.bakeGeometry(reader), id,
                    ScaryDinosaurArt.legacyType(id));
            return Optional.of(new TypeModel(model, texture, id));
        } catch (IOException | RuntimeException error) {
            JojoMod.getLogger().warn("Could not load Scary Monsters dinosaur model {}", id, error);
            return Optional.empty();
        }
    }

    /** The kind's own model, else (art not made yet) its size class's model; null means the renderer's default. */
    @Nullable
    private static TypeModel typeModel(ScaryDinosaurEntity entity) {
        if (usesSelfForm(entity)) return null;
        TypeModel model = load(entity.getKind().model());
        if (usable(entity, model)) return model;
        if (entity.getKind().model().equals(DEFAULT_MODEL)) return null;
        model = load(ScaryDinosaurArt.modelId(entity.getDinosaurType()));
        return usable(entity, model) ? model : null;
    }

    private static boolean usable(ScaryDinosaurEntity entity, @Nullable TypeModel model) {
        return model != null && ScaryDinosaurModel.hasRequiredAnimations(model.animations())
                && present(texture(entity, model));
    }

    private static boolean present(ResourceLocation texture) {
        return resources != null && TEXTURES.computeIfAbsent(texture, id -> resources.getResource(id).isPresent());
    }

    /** The kind's texture on its own model (by variant or palette); a size model it falls back on wears that model's own. */
    private static ResourceLocation texture(ScaryDinosaurEntity entity, TypeModel type) {
        var kind = entity.getKind();
        return type.animations().equals(kind.model())
                ? ScaryDinosaurArt.kindTexture(type.animations(), kind.profile().variants(), kind.profile().morphs(),
                        entity.getVariant())
                : type.texture();
    }

    public ScaryDinosaurRenderer(EntityRendererProvider.Context context) {
        super(context);
        initTexture(DINOSAUR_TEXTURE, false);
        initResourceModel(
                JojoMod.resLoc("scary_monsters_dinosaur"),
                ScaryDinosaurModel::new,
                false);
        controlledModel = RotpGeckoModelLoader.getInstance()
                .getModelContainer(JojoMod.resLoc("scary_monsters_dinosaur_controlled"));
        controlledModel.rendererInit(
                root -> new ScaryDinosaurModel(root, ScaryDinosaurModel.CONTROLLED_ANIMS));
    }

    private static boolean usesSelfForm(ScaryDinosaurEntity entity) {
        return entity.isPlayerControlled() && !entity.hasPossessedPlayer();
    }

    @Override
    protected boolean shouldRender(ScaryDinosaurEntity entity) {
        return super.shouldRender(entity) && !hiddenFromRider(entity);
    }

    private static boolean hiddenFromRider(ScaryDinosaurEntity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer viewer = minecraft.player;
        return viewer != null && DinosaurPresentation.hiddenFromRider(entity.hasPossessedPlayer(),
                viewer.getVehicle() == entity, PlayerVessels.isBound(viewer), minecraft.getCameraEntity() == viewer,
                minecraft.options.getCameraType().isFirstPerson());
    }

    @Override
    protected ScaryDinosaurModel getEntityModel(ScaryDinosaurEntity entity) {
        TypeModel type = typeModel(entity);
        if (type != null) return type.model();
        if (usesSelfForm(entity)) {
            ScaryDinosaurModel model = controlledModel.getModel();
            if (model != null) {
                return model;
            }
        }
        return super.getEntityModel(entity);
    }

    @Override
    public ResourceLocation getTextureLocation(ScaryDinosaurEntity entity) {
        TypeModel type = typeModel(entity);
        if (type != null) return texture(entity, type);
        return usesSelfForm(entity) ? CONTROLLED_TEXTURE : DINOSAUR_TEXTURE;
    }

    /**
     * GeckoLib turned the model to the body's yaw and gave the head the look from it. The core passes the entity's own yaw
     * as the look, which left the body facing south and the head turned by that yaw.
     */
    @Override
    protected void rotateModel(ScaryDinosaurModel model, ScaryDinosaurEntity entity, float partialTick, float yRotation,
            float xRotation, PoseStack poseStack) {
        float body = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float head = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        model.setupAnim(entity, 0.0F, 0.0F, entity.tickCount + partialTick, DinosaurPresentation.lookYaw(body, head),
                xRotation);
        model.faceBody(body);
    }

    /**
     * 1.16 GeckoLib drew the geometry's y 0 at the entity's feet (0.01 above). The core's default offset is for
     * projectiles (half the box height), which left the feet 0.9 blocks, times the source scale, under the ground.
     */
    @Override
    protected void offsetFromDimensions(
            ScaryDinosaurEntity entity,
            ScaryDinosaurModel model,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        poseStack.translate(0.0F, -(MODEL_GROUND_Y + GECKO_LIFT), 0.0F);
    }

    public static float sourceScale(ScaryDinosaurEntity entity) {
        if (!usesSelfForm(entity)) return entity.getSourceScale() * entity.getScale();
        float width = entity.getSourceWidth();
        float height = entity.getSourceHeight();
        if (width <= 0.0F || height <= 0.0F) {
            return 1.0F;
        }
        float areaRatio = width * height / (REFERENCE_WIDTH * REFERENCE_HEIGHT);
        return Mth.clamp(Mth.sqrt(areaRatio) * BASE_SCALE, MIN_SCALE, MAX_SCALE);
    }

    @Override
    public void render(
            ScaryDinosaurEntity entity,
            float yRotation,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        EmergeSourceRenderer.render(entity, partialTick, poseStack, buffer);
        if (entity.isCuring()) yRotation += Mth.cos(entity.tickCount * 3.25F) * (float) Math.PI * 0.4F;
        float scale = sourceScale(entity);
        if (scale == 1.0F) {
            super.render(entity, yRotation, partialTick, poseStack, buffer, packedLight);
            return;
        }
        poseStack.pushPose();
        poseStack.scale(scale, scale, scale);
        super.render(entity, yRotation, partialTick, poseStack, buffer, packedLight);
        poseStack.popPose();
    }
}
