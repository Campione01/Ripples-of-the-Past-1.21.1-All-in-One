package rotp.addons.scarymonsters.client;

import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.KindTint;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.ModelFormat;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;

final class ScaryDinosaurArt {
    static final ResourceLocation SELF_FORM_ANIMATIONS = id("scarymonsters");

    private ScaryDinosaurArt() {}

    static ResourceLocation geometry(ScaryDinosaurType type) {
        return geometry(modelId(type));
    }

    static ResourceLocation texture(ScaryDinosaurType type) {
        return texture(modelId(type));
    }

    static ResourceLocation animations(ScaryDinosaurType type) {
        return modelId(type);
    }

    /** A kind's model id names its geometry, texture and clips: {@code geo/<path>.geo.json} and so on. */
    static ResourceLocation modelId(ScaryDinosaurType type) {
        return id(assetName(type));
    }

    static ResourceLocation geometry(ResourceLocation model) {
        return model.withPath("geo/" + model.getPath() + ".geo.json");
    }

    static ResourceLocation texture(ResourceLocation model) {
        return model.withPath("textures/entity/" + model.getPath() + ".png");
    }

    private static final Map<String, ResourceLocation> VARIANT_TEXTURES = new ConcurrentHashMap<>();

    /** A variant's texture: the model's texture with {@code _<variant>} (art v3). */
    static ResourceLocation variantTexture(ResourceLocation model, String variant) {
        return VARIANT_TEXTURES.computeIfAbsent(model + "#" + variant,
                key -> model.withPath("textures/entity/" + model.getPath() + "_" + variant + ".png"));
    }

    /**
     * The texture a kind wears on its own model: its variant's, the default (first) variant's for a dinosaur without a
     * variant the kind knows, or the model's own for a kind without variants.
     */
    static ResourceLocation kindTexture(ResourceLocation model, List<String> variants, String variant) {
        if (variants.isEmpty()) return texture(model);
        return variantTexture(model, variants.contains(variant) ? variant : variants.getFirst());
    }

    /**
     * The texture of a kind with palettes (W: biome morphs, the juvenile, the alpha): its base, unless the dinosaur's
     * variant is one of its kind's palettes; a kind with source variants keeps their rule.
     */
    static ResourceLocation kindTexture(ResourceLocation model, List<String> variants, List<String> morphs,
            String variant) {
        if (variants.isEmpty() && morphs.contains(variant)) return variantTexture(model, variant);
        return kindTexture(model, variants, variant);
    }

    /** The size class whose model this is, for the possessed clips only those three have. */
    @Nullable
    static ScaryDinosaurType legacyType(ResourceLocation model) {
        for (ScaryDinosaurType type : ScaryDinosaurType.values()) {
            if (modelId(type).equals(model)) return type;
        }
        return null;
    }

    static ResourceLocation controlledAnimations(ScaryDinosaurType type) {
        return id(assetName(type) + "_controlled");
    }

    @Nullable
    static ResourceLocation sharedControlledAnimations(ScaryDinosaurType type) {
        // The shared idle and walk both key the last tail link, which the small rig lacks.
        return type == ScaryDinosaurType.SMALL ? null : SELF_FORM_ANIMATIONS;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ScaryMonstersAddon.MOD_ID, path);
    }

    private static String assetName(ScaryDinosaurType type) {
        return type == ScaryDinosaurType.MEDIUM ? "dinosaur" : "dinosaur_" + type.id();
    }

    /**
     * An object dinosaur's tint (owner, 2026-11-25; design 4.2): its material colour mixed 35% toward white, so a wooden
     * table makes a wood-brown ankylosaur while its carved accents keep their hue; -1 (none) for a creature's dinosaur.
     */
    static int tint(int material) {
        return KindTint.mix(material);
    }

    /**
     * Draws a model whose kind tints it by bone (realism g1): each bone's own cubes in its colour (KindTint), as
     * {@link ModelPart#render} would draw the tree otherwise.
     */
    static void renderTinted(ModelPart root, PoseStack stack, VertexConsumer buffer, int light, int overlay, int color,
            Map<String, String> rules, int material) {
        renderBone("", root, stack, buffer, light, overlay, color, rules, material);
    }

    private static void renderBone(String name, ModelPart part, PoseStack stack, VertexConsumer buffer, int light,
            int overlay, int color, Map<String, String> rules, int material) {
        if (!part.visible || part.cubes.isEmpty() && part.children.isEmpty()) return;
        stack.pushPose();
        part.translateAndRotate(stack);
        if (!part.skipDraw) {
            int tint = KindTint.boneColor(rules, name, material);
            int tinted = tint == -1 ? color : FastColor.ARGB32.multiply(color, tint);
            for (ModelPart.Cube cube : part.cubes) cube.compile(stack.last(), buffer, light, overlay, tinted);
        }
        part.children.forEach((child, childPart) -> renderBone(KindTint.boneOf(name, child), childPart, stack, buffer,
                light, overlay, color, rules, material));
        stack.popPose();
    }

    /** The head (tou) and the first neck bone (bozi...) on its way to the trunk; null where the rig has none. */
    record LookBones(@Nullable ModelPart neck, @Nullable ModelPart head) {}

    private static final String HEAD = "\u5934";
    private static final String NECK = "\u8116\u5b50";

    static LookBones lookBones(ModelPart root) {
        List<ModelPart> path = new java.util.ArrayList<>();
        List<String> names = new java.util.ArrayList<>();
        if (!pathTo(root, HEAD, path, names)) return new LookBones(null, null);
        for (int index = 0; index < names.size() - 1; index++) {
            if (names.get(index).startsWith(NECK)) return new LookBones(path.get(index), path.getLast());
        }
        return new LookBones(null, path.getLast());
    }

    private static boolean pathTo(ModelPart part, String name, List<ModelPart> path, List<String> names) {
        for (Map.Entry<String, ModelPart> child : part.children.entrySet()) {
            path.add(child.getValue());
            names.add(child.getKey());
            if (child.getKey().equals(name) || pathTo(child.getValue(), name, path, names)) return true;
            path.removeLast();
            names.removeLast();
        }
        return false;
    }

    static ModelPart bakeGeometry(Reader reader) {
        return ParseModEntityModel.parse(JsonParser.parseReader(reader), ModelFormat.GECKO).bakeRoot();
    }

    @Nullable
    static RotpAnimDefinition clip(ActionAnimIdentifier name, @Nullable AnimationSet own,
            @Nullable AnimationSet controlled, @Nullable AnimationSet sharedControlled) {
        RotpAnimDefinition clip = controlled != null ? controlled.getNamedAnim(name) : null;
        if (clip == null && sharedControlled != null) clip = sharedControlled.getNamedAnim(name);
        if (clip == null && own != null) clip = own.getNamedAnim(name);
        return clip;
    }
}
