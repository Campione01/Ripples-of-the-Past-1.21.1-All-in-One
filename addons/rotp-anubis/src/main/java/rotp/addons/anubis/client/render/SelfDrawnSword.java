package rotp.addons.anubis.client.render;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import rotp.addons.anubis.client.render.SwordAlone.Attitude;
import rotp.addons.anubis.client.render.SwordAlone.Rest;

/**
 * A sword of another mod that draws itself and tells nobody where its blade is. In nobody's hand it looks as its own mod has it lie on
 * the ground: a blade of SlashBlade stands there with its scabbard beside it. One in its scabbard lies flat, as large as that
 * ({@link SheathedSlashBlade}).
 */
final class SelfDrawnSword {
    private static final String SLASHBLADE = "slashblade";
    /** What that mod puts in the place of its own blades on the ground. */
    private static final ResourceLocation SLASHBLADE_ON_THE_GROUND = ResourceLocation.fromNamespaceAndPath(SLASHBLADE, "blade_item_entity");
    private static final float ABOVE_THE_GROUND_BLOCKS = 0.15F;
    private static final float LIES_ABOVE_THE_GROUND_BLOCKS = 0.04F;
    /** From the picture of a thing on the ground, which is lifted a little, to about the length of a sword. */
    private static final float LIES_LARGER = 1.8F;
    private static final float LIFTED_BLOCKS = 0.15F;

    /** Nobody knows its shape, so the line round it is that of a slim box. */
    private static final AABB BOX_STANDING = new AABB(-0.15, 0, -0.15, 0.15, 1.2, 0.15);
    private static final AABB BOX_LYING = new AABB(-0.15, 0, -0.6, 0.15, 0.12, 0.6);
    /** Of SlashBlade: its models are known, and much longer than that. */
    private static final AABB BOX_IN_ITS_SCABBARD = new AABB(-0.2, 0, -1.06, 0.15, 0.12, 1.06);
    private static final float LINE_ALPHA = 0.4F;

    /** Never in the world: only its renderer is asked, and that asks for a thing on the ground. */
    private static final Map<Entity, ItemEntity> PICTURES = new WeakHashMap<>();

    private SelfDrawnSword() {}

    /** Each picture knows its level, and would keep that for good. */
    static void forgetAll() {
        PICTURES.clear();
    }

    /** @param hasShade whether a second blade stands behind it, as long as its own is out */
    static void draw(ItemStack stack, Entity where, Attitude attitude, boolean hasShade, float ageTicks, PoseStack pose,
            MultiBufferSource buffers, int light) {
        float yawDegrees = attitude.yawDegrees();
        boolean inTheAir = attitude.settled() < 1;
        boolean isSlashBlades = isSlashBlades(stack);
        if (isSlashBlades && attitude.rest() == Rest.LIES
                && SheathedSlashBlade.draw(stack, attitude, where.getBbHeight() / 2, pose, buffers, light)) {
            return;
        }
        ItemEntity picture = isSlashBlades ? picture(where) : null;
        if (picture != null) {
            picture.setItem(stack);
            picture.setPos(where.position());
            picture.setOnGround(!inTheAir);
            picture.tickCount = (int) ageTicks;
            Runnable draws = () -> Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(picture)
                    .render(picture, -yawDegrees, ageTicks - picture.tickCount, pose, buffers, light);
            if (hasShade && attitude.rest() != Rest.LIES) {
                SlashBladeLight.duringBare(null, ageTicks, draws);
            } else {
                draws.run();
            }
            return;
        }
        if (attitude.rest() == Rest.LIES && !inTheAir) {
            pose.pushPose();
            pose.translate(0, LIES_ABOVE_THE_GROUND_BLOCKS, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-yawDegrees));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.scale(LIES_LARGER, LIES_LARGER, LIES_LARGER);
            pose.translate(0, -LIFTED_BLOCKS, 0);
            onTheGround(stack, where, hasShade, ageTicks, pose, buffers, light);
            pose.popPose();
            return;
        }
        pose.pushPose();
        pose.translate(0, inTheAir ? where.getBbHeight() / 2 : ABOVE_THE_GROUND_BLOCKS, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-yawDegrees));
        if (inTheAir) {
            pose.mulPose(Axis.XP.rotationDegrees(attitude.turnDegrees()));
        }
        onTheGround(stack, where, hasShade, ageTicks, pose, buffers, light);
        pose.popPose();
    }

    static void outline(ItemStack stack, Attitude attitude, PoseStack pose, VertexConsumer lines) {
        AABB box = attitude.rest() != Rest.LIES ? BOX_STANDING : isSlashBlades(stack) ? BOX_IN_ITS_SCABBARD : BOX_LYING;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-attitude.yawDegrees()));
        LevelRenderer.renderLineBox(pose, lines, box, 0, 0, 0, LINE_ALPHA);
        pose.popPose();
    }

    static boolean isSlashBlades(ItemStack stack) {
        return SLASHBLADE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
    }

    private static void onTheGround(ItemStack stack, Entity where, boolean hasShade, float ageTicks, PoseStack pose, MultiBufferSource buffers,
            int light) {
        ItemRenderer items = Minecraft.getInstance().getItemRenderer();
        if (hasShade) {
            SwordPaint.noteShadeAlone(stack, ItemDisplayContext.GROUND, items.getModel(stack, where.level(), null, where.getId()), ageTicks, pose,
                    light);
        }
        items.renderStatic(stack, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, pose, buffers, where.level(), where.getId());
    }

    @Nullable
    private static ItemEntity picture(Entity where) {
        ItemEntity known = PICTURES.get(where);
        if (known == null || known.level() != where.level()) {
            known = BuiltInRegistries.ENTITY_TYPE.getOptional(SLASHBLADE_ON_THE_GROUND).map(type -> type.create(where.level()))
                    .filter(ItemEntity.class::isInstance).map(ItemEntity.class::cast).orElse(null);
            if (known != null) {
                PICTURES.put(where, known);
            }
        }
        return known;
    }
}
