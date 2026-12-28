package rotp.addons.scarymonsters.client;

import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.joml.Vector3f;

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

    /**
     * A possessed size model's own clips, if one is ever authored; without them it plays its own idle, walk and attack.
     * The self form's clips are the medium donor clips renamed onto the flat self-form rig: on the medium rig they miss
     * its leg groups and on the large one they tear the tail.
     */
    static ResourceLocation controlledAnimations(ScaryDinosaurType type) {
        return id(assetName(type) + "_controlled");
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

    /**
     * The head (tou) and the first neck bone (bozi...) on its way to the trunk; null where the rig has none. A flat rig
     * (head, neck and trunk side by side) has its neck beside the head and the joints its look turns them about.
     */
    record LookBones(@Nullable ModelPart neck, @Nullable ModelPart head, @Nullable FlatJoints flat) {}

    /**
     * Where a flat rig's neck meets its trunk and its head meets its neck, each in the space of the part that carries it
     * (the joint less that part's pivot, model part units, y down), so the joint moves with that part as a clip poses it.
     */
    record FlatJoints(ModelPart trunk, Vector3f neckOnTrunk, Vector3f headOnNeck) {}

    private static final String HEAD = "\u5934";
    private static final String NECK = "\u8116\u5b50";
    private static final String TRUNK = "\u8eab\u4f53";
    /**
     * The flat rigs' joints, found where the parts' cubes meet at rest (Blockbench, y up): the self form's neck on the
     * trunk at (1, 37.19, -1.99) and head on the neck at (1, 48.38, -12.66), both parts pivoting at (0, 26, 0); the
     * medium's at (1, 37.19, -1.99) on the trunk pivoting at (1, 34.08847, 7.46641) and (1, 48.2, -12.33) on the neck
     * pivoting at (0.66667, 35.33325, -5.64093).
     */
    private static final Map<ResourceLocation, Vector3f[]> FLAT_JOINTS = Map.of(
            SELF_FORM_ANIMATIONS, new Vector3f[] {new Vector3f(1.0F, -11.19F, -1.99F), new Vector3f(1.0F, -22.38F, -12.66F)},
            id("dinosaur"), new Vector3f[] {new Vector3f(0.0F, -3.10153F, -9.45641F),
                    new Vector3f(0.33333F, -12.86675F, -6.68907F)});

    static LookBones lookBones(ModelPart root) {
        List<ModelPart> path = new java.util.ArrayList<>();
        List<String> names = new java.util.ArrayList<>();
        if (!pathTo(root, HEAD, path, names)) return new LookBones(null, null, null);
        for (int index = 0; index < names.size() - 1; index++) {
            if (names.get(index).startsWith(NECK)) return new LookBones(path.get(index), path.getLast(), null);
        }
        return new LookBones(null, path.getLast(), null);
    }

    /** A model's look bones; a flat rig with known joints (the self form, the medium) turns about them. */
    static LookBones lookBones(ModelPart root, ResourceLocation model) {
        LookBones look = lookBones(root);
        Vector3f[] joints = FLAT_JOINTS.get(model);
        if (joints == null || look.neck() != null || look.head() == null) return look;
        List<ModelPart> path = new java.util.ArrayList<>();
        pathTo(root, HEAD, path, new java.util.ArrayList<>());
        ModelPart parent = path.size() > 1 ? path.get(path.size() - 2) : root;
        ModelPart neck = parent.children.get(NECK);
        ModelPart trunk = parent.children.get(TRUNK);
        if (neck == null || trunk == null) return look;
        return new LookBones(neck, look.head(), new FlatJoints(trunk, joints[0], joints[1]));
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
            @Nullable AnimationSet controlled) {
        RotpAnimDefinition clip = controlled != null ? controlled.getNamedAnim(name) : null;
        if (clip == null && own != null) clip = own.getNamedAnim(name);
        return clip;
    }
}
