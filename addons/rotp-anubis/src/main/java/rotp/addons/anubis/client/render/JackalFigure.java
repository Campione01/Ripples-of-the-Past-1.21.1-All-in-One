package rotp.addons.anubis.client.render;

import java.util.List;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.client.fx.SpiritLook;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityrender.HiddenModelPartsUtil;
import rotp.core.client.entityrender.entities.SimpleEntityModel;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;

/** The jackal of a Stand skin: model, pictures and clips. Its origin is the throat. Render thread only. */
final class JackalFigure {
    private static final ResourceLocation ID = AnubisAddon.id("anubis");
    private static final ResourceLocation TEXTURE = AnubisAddon.id("textures/entity/anubis.png");
    private static final ResourceLocation EYES = AnubisAddon.id("textures/entity/glow/anubis.png");
    /** The mist under its chest lets things shine through; so it comes after everything else, or they would be missing there. */
    private static final String MIST = "chest_mist";
    private static final float GROUND_BLOCKS = 24 / 16F;
    private static final int WHITE = 0xFFFFFFFF;

    @Nullable
    private static JackalFigure last;

    private final SpiritLook look;
    private final StandSkin skin;
    private final SimpleEntityModel<LivingEntity> model;
    private final List<ModelPart> parts;
    @Nullable
    private final ModelPart mist;
    private final float[] bodyHeights;
    private final float[] mistHeights;

    private JackalFigure(SpiritLook look, StandSkin skin, SimpleEntityModel<LivingEntity> model) {
        this.look = look;
        this.skin = skin;
        this.model = model;
        Model_1_21_2plus named = (Model_1_21_2plus) model;
        parts = named.jojo_ripples$allParts();
        mist = named.jojo_ripples$getAnyDescendantWithName(MIST).orElse(null);
        pose(new AnimFramePose());
        bodyHeights = heights(mesh(false, new PoseStack()));
        mistHeights = heights(mesh(true, new PoseStack()));
    }

    /** The figure of a look, or of the first one as long as that has none. Null while no skin is loaded that has one. */
    @Nullable
    static JackalFigure of(SpiritLook look) {
        StandSkinsLoader loader = StandSkinsLoader.getInstance();
        if (loader == null) {
            return null;
        }
        StandSkin own = loader.getSkinById(look.skin());
        StandSkin skin = own == null ? loader.getDefaultSkin(ID) : own;
        if (skin == null) {
            return null;
        }
        if (last == null || last.skin != skin) {
            SimpleEntityModel<LivingEntity> model = skin.getModel(ID, JackalFigure::bake);
            last = model == null ? null : new JackalFigure(own == null ? SpiritLook.MANGA : look, skin, model);
        }
        return last;
    }

    /** Whose figure it is. */
    SpiritLook look() {
        return look;
    }

    private static SimpleEntityModel<LivingEntity> bake(LayerDefinition layer) {
        SimpleEntityModel<LivingEntity> model = new SimpleEntityModel<>(layer.bakeRoot());
        ((Model_1_21_2plus) model).jojo_ripples$initRoot(model.root());
        HiddenModelPartsUtil.initHiddenParts(model);
        return model;
    }

    /** From the numbers of a model at rest, which count blocks downward from the throat, to units above the ground. */
    private static float[] heights(Mesh atRest) {
        float[] ys = atRest.ys();
        for (int i = 0; i < ys.length; i++) {
            ys[i] = (GROUND_BLOCKS - ys[i]) * 16;
        }
        return ys;
    }

    /**
     * The pose of a clip, which is the caller's own then.
     *
     * @param leftHanded for a sword in the left hand: everything the other way round, but not where it looks
     * @param headDown degrees
     * @param headTurn degrees to the right
     */
    AnimFramePose clip(String name, float ticks, boolean leftHanded, float headDown, float headTurn) {
        RotpAnimDefinition clip = skin.getStandAnimation(set -> set.getNamedAnim(ActionAnimIdentifier.getOrCreate(name, false)));
        if (clip == null) {
            return new AnimFramePose();
        }
        RotpAnimDefinition ofHand = leftHanded ? clip.mirrored() : clip;
        return ofHand.calcAnimPose(AnimMolangVariables.set(headDown, headTurn, 0), null, ofHand.getAnimTime(ticks), 1).deepCopy();
    }

    /**
     * @param place where its throat is and how it is turned, seen from the camera; in blocks, its x to its left and y down
     * @param opacity of the whole figure, 0 to 1
     * @param eyes how much of the light in its eyes is there, 0 to 1
     */
    void draw(AnimFramePose pose, Matrix4f place, Edge edge, float opacity, float eyes, MultiBufferSource.BufferSource buffers, int light) {
        PoseStack stack = new PoseStack();
        stack.mulPose(place);
        pose(pose);
        Mesh body = mesh(false, stack);
        Mesh cloud = mesh(true, stack);
        ResourceLocation texture = skin.getTexture(TEXTURE);
        ToIntFunction<Float> thin = share -> Tones.argb(Tones.WHITE, share * opacity);
        if (opacity >= 1) {
            draw(body, bodyHeights, edge, share -> share >= 1 ? WHITE : 0, RenderType.entityCutoutNoCull(texture), buffers, light);
        }
        if (opacity < 1 || edge != Edge.NONE) {
            draw(body, bodyHeights, edge, share -> isThin(share * opacity) ? WHITE : 0, AnubisRenderTypes.outside(texture), buffers, light);
            draw(body, bodyHeights, edge, share -> isThin(share * opacity) ? thin.applyAsInt(share) : 0, AnubisRenderTypes.veil(texture),
                    buffers, light);
        }
        draw(cloud, mistHeights, edge, thin, RenderType.entityTranslucent(texture), buffers, light);
        if (eyes > 0) {
            draw(body, bodyHeights, edge, share -> Tones.argb(Tones.WHITE, share * eyes), AnubisRenderTypes.shining(skin.getTexture(EYES)),
                    buffers, LightTexture.FULL_BRIGHT);
        }
    }

    private static boolean isThin(float share) {
        return share > 0 && share < 1;
    }

    /** Each pass is finished before the next begins: what comes later counts on what is there. */
    private static void draw(Mesh mesh, float[] heights, Edge edge, ToIntFunction<Float> argb, RenderType type,
            MultiBufferSource.BufferSource buffers, int light) {
        VertexConsumer to = buffers.getBuffer(type);
        mesh.draw(heights, edge, argb, to, light);
        buffers.endBatch(type);
    }

    private void pose(AnimFramePose pose) {
        parts.forEach(ModelPart::resetPose);
        HiddenModelPartsUtil.reset(model);
        RotpAnimDefinition.animate(model, pose);
    }

    private Mesh mesh(boolean ofMist, PoseStack stack) {
        parts.forEach(part -> part.skipDraw = (part == mist) != ofMist);
        Mesh mesh = new Mesh();
        model.root().render(stack, mesh, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        return mesh;
    }
}
