package rotp.addons.twoh.client.canonfx.fog.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.fog.real.RealDarkFogScreen;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.env.EyeLight;

/**
 * The dark fog on the affected player's own screen (ADDENDUM-54 section 3): in the GUI under every HUD element and over
 * the Haze film, in every camera mode (the fog hides the view; a third-person camera must not see through it), the same
 * with or without a shader pack. Classic: pixel smoke textures stretched over the screen as the pumpkin and powder snow
 * overlays, their smoke lit by the light at the eye, three violet sparks; realistic (the realistic dark fog's switch):
 * {@link RealDarkFogScreen}. Every opacity x vanilla's darknessEffectScale (0 draws nothing). The caster never has the
 * cue, so he never sees it.
 */
@OnlyIn(Dist.CLIENT)
public final class DarkFogLayer implements LayeredDraw.Layer {
    public static final DarkFogLayer INSTANCE = new DarkFogLayer();
    static final DarkFogWeights WEIGHTS = new DarkFogWeights();
    private static long shownSince = Long.MIN_VALUE;

    private DarkFogLayer() {}

    /** Each client tick (not paused): the weights follow the cue. */
    public static void tick(LocalPlayer player, ClientLevel level) {
        long now = level.getGameTime();
        int fog = DarkFogCue.fogLevel(player, now);
        WEIGHTS.tick(fog >= 0, Math.max(0, fog), DarkFogCue.erodedTicks(player, now));
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || WEIGHTS.idle()) {
            shownSince = Long.MIN_VALUE;
            return;
        }
        float setting = mc.options.darknessEffectScale().get().floatValue();
        float partial = delta.getGameTimeDeltaPartialTick(false);
        float fog = WEIGHTS.fog(partial);
        float lvl = WEIGHTS.level(partial);
        float wisp = WEIGHTS.wisp(partial);
        if (setting <= 0.0F || fog <= 0.0F && wisp <= 0.0F) {
            return;
        }
        long now = level.getGameTime();
        if (shownSince == Long.MIN_VALUE) {
            shownSince = now;
        }
        MobEffectInstance darkness = player.getEffect(MobEffects.DARKNESS);
        float blend = darkness == null ? 0.0F : darkness.getBlendFactor(player, partial);
        float pulse = DarkFogScreen.pulse(blend, player.tickCount - partial, setting);
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        float[] light = EyeLight.at(mc, level, player, eye, partial);
        if (RealFx.draws(RealFx.Item.DARK_FOG)) {
            float t = (now - shownSince + partial) / 20.0F;
            RealDarkFogScreen.INSTANCE.render(graphics, new RealDarkFogScreen.Params(
                    DarkFogScreen.breathed(DarkFogScreen.blend(lvl), pulse), fog,
                    DarkFogScreen.breathed(DarkFogScreen.WISP, pulse), wisp, t, t + DarkFogScreen.WISP_TIME, setting, light));
            return;
        }
        classic(graphics, now, fog, lvl, wisp, setting, pulse, light);
    }

    static void classic(GuiGraphics g, long tick, float fog, float lvl, float wisp, float setting, float pulse, float[] light) {
        int w = g.guiWidth();
        int h = g.guiHeight();
        int variant = DarkFogScreen.variant(tick);
        float zoom = DarkFogScreen.zoom(pulse);
        float[] a = DarkFogScreen.classicAlphas(fog, lvl, wisp, setting);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        texture(g, DarkFogScreen.Kind.I, variant, zoom, a[0], light, w, h);
        texture(g, DarkFogScreen.Kind.II, variant, zoom, a[1], light, w, h);
        if (fog > 0.0F) {
            int argb = Math.round(Math.min(1.0F, DarkFogScreen.SPARK_ALPHA * fog * setting) * 255.0F) << 24 | DarkFogScreen.SPARK;
            float cw = w / (float) DarkFogScreen.TEX_W;
            float ch = h / (float) DarkFogScreen.TEX_H;
            for (int[] c : DarkFogScreen.sparkCells(tick, lvl)) {
                g.pose().pushPose();
                g.pose().translate(c[0] * cw, c[1] * ch, 0.0F);
                g.pose().scale(cw, ch, 1.0F);
                g.fill(0, 0, 1, 1, argb);
                g.pose().popPose();
            }
        }
        texture(g, DarkFogScreen.Kind.WISP, variant, zoom, a[2], light, w, h);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    private static void texture(GuiGraphics g, DarkFogScreen.Kind kind, int variant, float zoom, float alpha, float[] light,
                                int w, int h) {
        if (alpha <= 0.0F) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(w * 0.5F, h * 0.5F, 0.0F);
        g.pose().scale(zoom, zoom, 1.0F);
        g.pose().translate(-w * 0.5F, -h * 0.5F, 0.0F);
        g.setColor(light[0], light[1], light[2], Math.min(1.0F, alpha));
        g.blit(DarkFogScreen.texture(kind, variant), 0, 0, w, h, 0.0F, 0.0F, DarkFogScreen.TEX_W, DarkFogScreen.TEX_H,
                DarkFogScreen.TEX_W, DarkFogScreen.TEX_H);
        g.pose().popPose();
    }

    public static void reset() {
        WEIGHTS.reset();
        shownSince = Long.MIN_VALUE;
        DarkFogCue.reset();
    }
}
