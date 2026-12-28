package rotp.addons.anubis.client.render;

import java.util.function.ToDoubleFunction;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.client.fx.Moment;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.strike.MoveView;

/**
 * Draws a sword itself, texel by texel out of its own picture, for the few moments in which part of its blade is not all there: on its
 * way through things, and when it comes into another hand.
 */
final class LooseSteel {
    private static final float SOFT_ALPHA = 0.45F;
    /** From the point inward. */
    private static final float SOFT_SHARE = 0.5F;
    private static final int SOFT_STEPS = 4;
    private static final float SOLID_AGAIN_TICKS = 3;
    private static final float BESIDE_ITSELF_BLOCKS = 0.5F / 16;
    private static final float BESIDE_ITSELF_ALPHA = 0.18F;
    private static final int COMES_IN_STEPS = 3;

    private LooseSteel() {}

    /** Whether it has drawn the sword; else that is as whole as ever and the game draws it. */
    static boolean draw(BladeShape shape, ItemStack stack, Mood mood, @Nullable MoveView move, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, float partialTick) {
        float soft = softness(move);
        float comes = mood.since(Moment.HANDED_OVER, partialTick);
        if (soft <= 0 && comes < 0) {
            return false;
        }
        float softFrom = softFrom(soft);
        float there = there(comes);
        VertexConsumer steel = ItemRenderer.getFoilBufferDirect(buffers, Sheets.translucentCullBlockSheet(), true, stack.hasFoil());
        // Whatever is whole first: behind something see-through that is already there it would not be drawn any more.
        draw(shape, stack, cell -> cell.along() > there || cell.along() > softFrom ? 0 : 1, 0, pose, steel, light, overlay);
        draw(shape, stack, cell -> cell.along() > there || cell.along() <= softFrom ? 0 : SOFT_ALPHA, 0, pose, steel, light, overlay);
        if (soft > 0) {
            float shiver = BESIDE_ITSELF_BLOCKS * (0.7F + 0.3F * Mth.sin(mood.ticks(partialTick) * 9));
            ToDoubleFunction<BladeCell> beside = cell -> cell.along() > softFrom ? BESIDE_ITSELF_ALPHA * soft : 0;
            draw(shape, stack, beside, shiver, pose, steel, light, overlay);
            draw(shape, stack, beside, -shiver, pose, steel, light, overlay);
        }
        return true;
    }

    /** How far up from the root the blade is there and solid, 1 for all of it. */
    static float wholeUntil(Mood mood, @Nullable MoveView move, float partialTick) {
        return Math.min(softFrom(softness(move)), there(mood.since(Moment.HANDED_OVER, partialTick)));
    }

    private static float softFrom(float soft) {
        return 1 - SOFT_SHARE * Mth.ceil(soft * SOFT_STEPS) / SOFT_STEPS;
    }

    private static float there(float comes) {
        return comes < 0 ? 1 : (Mth.floor(comes / Moment.HANDED_OVER.ticks() * COMES_IN_STEPS) + 1F) / COMES_IN_STEPS;
    }

    /** 0 for solid steel; grows while the arm draws back, and is gone soon after the blade has come through. */
    private static float softness(@Nullable MoveView move) {
        if (move == null || move.act() != HolderAct.PHASING) {
            return 0;
        }
        return switch (move.phase()) {
            case WINDUP -> move.phaseTicks() / Math.max(1, move.phaseLengthTicks());
            case PERFORM -> 1;
            case RECOVERY -> Math.max(0, 1 - move.phaseTicks() / SOLID_AGAIN_TICKS);
            default -> 0;
        };
    }

    private static void draw(BladeShape shape, ItemStack stack, ToDoubleFunction<BladeCell> alpha, float asideBlocks, PoseStack pose,
            VertexConsumer steel, int light, int overlay) {
        ItemColors colours = Minecraft.getInstance().getItemColors();
        Vector3f aside = new Vector3f(shape.across()).mul(asideBlocks);
        for (BladeCell cell : shape.cells()) {
            float share = (float) alpha.applyAsDouble(cell);
            if (share <= 0) {
                continue;
            }
            int tint = cell.tintIndex() < 0 ? -1 : colours.getColor(stack, cell.tintIndex());
            int argb = FastColor.ARGB32.color(Math.round(255 * share), tint);
            for (int i = 0; i < 4; i++) {
                Vector3f corner = cell.corners()[i];
                steel.addVertex(pose.last(), corner.x + aside.x, corner.y + aside.y, corner.z + aside.z).setColor(argb)
                        .setUv(cell.atlasUs()[i], cell.atlasVs()[i]).setOverlay(overlay).setLight(light)
                        .setNormal(pose.last(), cell.normal().x, cell.normal().y, cell.normal().z);
            }
        }
    }
}
