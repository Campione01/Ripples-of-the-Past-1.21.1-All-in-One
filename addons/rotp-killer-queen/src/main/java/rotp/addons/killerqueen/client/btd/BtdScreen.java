package rotp.addons.killerqueen.client.btd;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import rotp.addons.killerqueen.KillerQueenAddon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Drawing in the GUI pass for Bites the Dust's screens: textured quads with vertex alpha through a blended render
 * type, and flat fills, at a depth within the calling layer. Nothing here changes the render state by hand or
 * touches the world's image, so it looks the same with or without a shader pack (DESIGN-btd.md 4.7).
 */
@OnlyIn(Dist.CLIENT)
final class BtdScreen {
    static final ResourceLocation NEBULA = texture("nebula");
    static final ResourceLocation STREAKS = texture("streaks");
    static final ResourceLocation FIREBALL = texture("fireball_flash");
    static final ResourceLocation SMOKE = texture("smoke_wipe");
    static final ResourceLocation TUNNEL_WHITE = texture("tunnel_white");
    static final ResourceLocation VORTEX = texture("vortex_ring");
    static final ResourceLocation CLOUDS = texture("clouds_lavender");
    static final ResourceLocation BURST = texture("burst_red");
    static final ResourceLocation TEAR = texture("tear_black");
    static final ResourceLocation TUNNEL_BLUE = texture("tunnel_blue");
    static final ResourceLocation DEATH = texture("death_vignette");
    /** The donor's eye mark, 64 x 64. */
    static final ResourceLocation EYE_MARK = KillerQueenAddon.id("textures/power/bites_za_dust.png");

    /**
     * Above the next few layers' content, for the host HUD and the target cue, which sit low in the GUI's layer stack.
     * A layer at the top of a long stack has only 200 of depth left (BtdSequenceTimeline.LAYER_Z), so the sequence
     * draws at its own depth instead.
     */
    static final float DEPTH = 1000.0F;

    private BtdScreen() {}

    private static ResourceLocation texture(String name) {
        return KillerQueenAddon.id("textures/btd/" + name + ".png");
    }

    /** The sequence's textures by the names BtdSequenceTimeline gives them. */
    static ResourceLocation named(String name) {
        return switch (name) {
            case "nebula" -> NEBULA;
            case "streaks" -> STREAKS;
            case "fireball_flash" -> FIREBALL;
            case "smoke_wipe" -> SMOKE;
            case "tunnel_white" -> TUNNEL_WHITE;
            case "vortex_ring" -> VORTEX;
            case "clouds_lavender" -> CLOUDS;
            case "burst_red" -> BURST;
            case "tear_black" -> TEAR;
            case "tunnel_blue" -> TUNNEL_BLUE;
            case "death_vignette" -> DEATH;
            default -> texture(name);
        };
    }

    /**
     * Part (u0..u1, v0..v1) of a texture centred at (cx, cy), drawn {@code width} x {@code height} on screen, turned by
     * {@code degrees}, tinted and faded.
     */
    static void image(GuiGraphics graphics, ResourceLocation texture, float u0, float v0, float u1, float v1,
            float cx, float cy, float width, float height, float degrees,
            float red, float green, float blue, float alpha) {
        image(graphics, texture, u0, v0, u1, v1, cx, cy, width, height, degrees, red, green, blue, alpha, DEPTH);
    }

    /** The same at depth {@code z} within the calling layer. */
    static void image(GuiGraphics graphics, ResourceLocation texture, float u0, float v0, float u1, float v1,
            float cx, float cy, float width, float height, float degrees,
            float red, float green, float blue, float alpha, float z) {
        if (alpha <= 0.003F || width <= 0.0F || height <= 0.0F) {
            return;
        }
        graphics.flush();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(cx, cy, z);
        if (degrees != 0.0F) {
            pose.mulPose(Axis.ZP.rotationDegrees(degrees));
        }
        Matrix4f matrix = pose.last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.text(texture));
        int r = channel(red);
        int g = channel(green);
        int b = channel(blue);
        int a = channel(alpha);
        float x0 = -width / 2.0F;
        float y0 = -height / 2.0F;
        float x1 = width / 2.0F;
        float y1 = height / 2.0F;
        buffer.addVertex(matrix, x0, y1, 0.0F).setColor(r, g, b, a).setUv(u0, v1).setLight(LightTexture.FULL_BRIGHT);
        buffer.addVertex(matrix, x1, y1, 0.0F).setColor(r, g, b, a).setUv(u1, v1).setLight(LightTexture.FULL_BRIGHT);
        buffer.addVertex(matrix, x1, y0, 0.0F).setColor(r, g, b, a).setUv(u1, v0).setLight(LightTexture.FULL_BRIGHT);
        buffer.addVertex(matrix, x0, y0, 0.0F).setColor(r, g, b, a).setUv(u0, v0).setLight(LightTexture.FULL_BRIGHT);
        pose.popPose();
        graphics.flush();
    }

    /** A whole texture centred at (cx, cy). */
    static void image(GuiGraphics graphics, ResourceLocation texture, float cx, float cy, float width, float height,
            float degrees, float red, float green, float blue, float alpha) {
        image(graphics, texture, 0.0F, 0.0F, 1.0F, 1.0F, cx, cy, width, height, degrees, red, green, blue, alpha);
    }

    /** A square texture covering the whole screen at {@code zoom}, turned by {@code degrees}. */
    static void cover(GuiGraphics graphics, ResourceLocation texture, float zoom, float degrees, float alpha) {
        float side = Math.max(graphics.guiWidth(), graphics.guiHeight()) * 1.45F * zoom;
        image(graphics, texture, graphics.guiWidth() / 2.0F, graphics.guiHeight() / 2.0F, side, side, degrees,
                1.0F, 1.0F, 1.0F, alpha);
    }

    /** One part of a texture (u0..u1 of its width) stretched over a screen rectangle. */
    static void slice(GuiGraphics graphics, ResourceLocation texture, float u0, float u1,
            float x, float y, float width, float height, float alpha) {
        image(graphics, texture, u0, 0.0F, u1, 1.0F, x + width / 2.0F, y + height / 2.0F, width, height, 0.0F,
                1.0F, 1.0F, 1.0F, alpha);
    }

    /** A flat colour over the whole screen. */
    static void fill(GuiGraphics graphics, int rgb, float alpha) {
        fill(graphics, 0, 0, graphics.guiWidth(), graphics.guiHeight(), rgb, alpha);
    }

    static void fill(GuiGraphics graphics, int x0, int y0, int x1, int y1, int rgb, float alpha) {
        fill(graphics, x0, y0, x1, y1, rgb, alpha, DEPTH);
    }

    /** The same at depth {@code z} within the calling layer. */
    static void fill(GuiGraphics graphics, int x0, int y0, int x1, int y1, int rgb, float alpha, float z) {
        if (alpha <= 0.003F || x1 <= x0 || y1 <= y0) {
            return;
        }
        graphics.flush();
        graphics.fill(x0, y0, x1, y1, Math.round(z), (channel(alpha) << 24) | (rgb & 0xFFFFFF));
        graphics.flush();
    }

    /** 0 below {@code from}, 1 above {@code to}, smooth in between. */
    static float ramp(float t, float from, float to) {
        return BtdSequenceTimeline.ramp(t, from, to);
    }

    /** Up over {@code rise}, flat, down over {@code fall}, inside [from, to]. */
    static float pulse(float t, float from, float to, float rise, float fall) {
        return BtdSequenceTimeline.pulse(t, from, to, rise, fall);
    }

    private static int channel(float value) {
        return Mth.clamp(Math.round(value * 255.0F), 0, 255);
    }
}
