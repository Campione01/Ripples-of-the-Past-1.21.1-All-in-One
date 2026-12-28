package rotp.addons.ger.client.evolution;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.ger.client.evolution.real.EvoModel;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.standskin.StandSkin;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.EntityRenderState;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * A Stand's model with one of its skins as the evolution's picture needs it: plain numbers, the skin's texels, and every
 * bone's place in any pose of a clip. The model is this rig's own, no renderer draws it. Made off the render thread, posed on
 * it.
 */
final class EvolutionRig {
    private static final String TURNED_CUBE = ".*_r\\d+";
    private static final float PIXEL = 1.0F / 16.0F;
    /** Of 255: vanilla's entity shaders draw nothing under a tenth. */
    private static final int LEAST_ALPHA = 26;

    final EvoModel model;
    final EvoModel.Skin texels;
    final ResourceLocation texture;
    /** As the renderer draws it: across, and in height. */
    final float[] scale;
    private final StandEntityModel<StandEntity, StandEntityRenderState> stand;
    private final List<ModelPart> parts = new ArrayList<>();
    private final StandEntityRenderState state = new StandEntityRenderState();
    private final AnimFramePose frame = new AnimFramePose();
    private final Vector3f between = new Vector3f();

    /**
     * @param texture the picture this Stand's own renderer draws the skin with, null when it has none; asked on the render
     *                thread, for the core keeps what it has found in maps that only that thread may touch
     * @param cracks  the last crack stage over this skin, null for a skin that does not break
     */
    EvolutionRig(StandSkin skin, @Nullable ResourceLocation texture, @Nullable ResourceLocation cracks,
            ResourceManager resources) throws IOException {
        LayerDefinition definition = skin.getStandModelDef();
        if (definition == null) {
            throw new IOException("no model for the look " + skin.skinId);
        }
        if (texture == null) {
            throw new IOException("no picture for the look " + skin.skinId);
        }
        this.texture = texture;
        stand = new StandEntityModel<>(definition.bakeRoot());
        scale = skin.getModelScale();
        state.skin = skin;
        EntityRenderState.resetPose(stand);
        List<EvoModel.Bone> bones = new ArrayList<>();
        List<EvoModel.Face> faces = new ArrayList<>();
        collect("root", ((Model_1_21_2plus) stand).jojo_ripples$root(), -1, new PoseStack(), bones, faces);
        model = new EvoModel(bones, faces);
        for (EvoModel.Part part : EvoModel.Part.values()) {
            if (model.carrier(part) < 0) {
                throw new IOException("the model of " + skin.skinId + " has no " + part);
            }
        }
        texels = texels(resources, texture, cracks);
    }

    private void collect(String name, ModelPart part, int parent, PoseStack stack, List<EvoModel.Bone> bones,
            List<EvoModel.Face> faces) {
        if (!part.visible) {
            return;
        }
        stack.pushPose();
        part.translateAndRotate(stack);
        int bone = bones.size();
        bones.add(new EvoModel.Bone(name, parent, new Matrix4f(stack.last().pose()), name.matches(TURNED_CUBE)));
        parts.add(part);
        if (!part.skipDraw) {
            for (ModelPart.Cube cube : part.cubes) {
                for (ModelPart.Polygon polygon : cube.polygons) {
                    face(bone, polygon, faces);
                }
            }
        }
        for (Map.Entry<String, ModelPart> child : part.children.entrySet()) {
            collect(child.getKey(), child.getValue(), bone, stack, bones, faces);
        }
        stack.popPose();
    }

    /** The second corner of the game's polygon has one neighbour along u, the first, and one along v, the third. */
    private static void face(int bone, ModelPart.Polygon polygon, List<EvoModel.Face> faces) {
        ModelPart.Vertex corner = polygon.vertices[1];
        ModelPart.Vertex alongU = polygon.vertices[0];
        ModelPart.Vertex alongV = polygon.vertices[2];
        Vector3f at = new Vector3f(corner.pos).mul(PIXEL);
        Vector3f u = new Vector3f(alongU.pos).mul(PIXEL).sub(at);
        Vector3f v = new Vector3f(alongV.pos).mul(PIXEL).sub(at);
        if (u.lengthSquared() > 1.0E-10F && v.lengthSquared() > 1.0E-10F) {
            faces.add(new EvoModel.Face(bone, at, u, v, new Vector3f(polygon.normal), corner.u, corner.v, alongU.u, alongV.v));
        }
    }

    private static EvoModel.Skin texels(ResourceManager resources, ResourceLocation texture, @Nullable ResourceLocation cracks)
            throws IOException {
        try (NativeImage skin = read(resources, texture); NativeImage lines = cracks != null ? read(resources, cracks) : null) {
            int width = skin.getWidth();
            int height = skin.getHeight();
            boolean[] opaque = new boolean[width * height];
            boolean[] cracked = new boolean[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    opaque[y * width + x] = alpha(skin, x, y) >= LEAST_ALPHA;
                    cracked[y * width + x] = lines != null
                            && alpha(lines, x * lines.getWidth() / width, y * lines.getHeight() / height) > 128;
                }
            }
            return new Texels(width, height, opaque, cracked);
        }
    }

    private static NativeImage read(ResourceManager resources, ResourceLocation texture) throws IOException {
        try (InputStream in = resources.open(texture)) {
            return NativeImage.read(in);
        }
    }

    private static int alpha(NativeImage image, int x, int y) {
        return image.getPixelRGBA(x, y) >>> 24;
    }

    private record Texels(int width, int height, boolean[] opaqueTexels, boolean[] crackedTexels) implements EvoModel.Skin {
        @Override
        public boolean opaque(int x, int y) {
            return opaqueTexels[y * width + x];
        }

        @Override
        public boolean cracked(int x, int y) {
            return crackedTexels[y * width + x];
        }
    }

    /**
     * Where every bone of {@link #model} is.
     *
     * @param root from the model's space into the one the answer is in
     * @param tick how far into the clip
     * @param age  the clock of what sways with the Stand's age, in ticks
     */
    Matrix4f[] pose(Matrix4f root, RotpAnimDefinition clip, float tick, float age) {
        state.ageInTicks = age;
        state.action.pose = clip.calcAnimPose(AnimMolangVariables.set(0.0F, 0.0F, 0.0F), null, Math.max(tick, 0.0F) / 20.0F,
                1.0F, frame, between);
        stand.setupAnim(state);
        Matrix4f[] out = new Matrix4f[parts.size()];
        for (int i = 0; i < out.length; i++) {
            int parent = model.bones().get(i).parent();
            PoseStack own = new PoseStack();
            own.last().pose().set(parent < 0 ? root : out[parent]);
            parts.get(i).translateAndRotate(own);
            out[i] = own.last().pose();
        }
        return out;
    }
}
