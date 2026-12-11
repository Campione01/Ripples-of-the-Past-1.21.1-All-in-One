package rotp.addons.ger.client.evolution;

import rotp.addons.ger.evolution.GerEvolutionTimeline;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The evolution on the screen (DESIGN-ger-evo.md 5.5, 5.6): the three gold pulses of the flash over everything, and
 * the camera's shake at the stab and at the burst. Both weaken with distance and follow the vanilla options for
 * lightning flashes and screen effects.
 */
public final class GerEvolutionScreenFx implements LayeredDraw.Layer {
    private static final float NEAR = 16.0F;
    private static final float FAR = 48.0F;
    private static final float HIDDEN_FLASH_CAP = 0.2F;

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.level == null) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        float alpha = 0.0F;
        for (EvolutionView view : GerEvolutionClient.views()) {
            LivingEntity user = user(minecraft.level, view);
            if (user == null || view.ended()) {
                continue;
            }
            float t = view.time(partialTick);
            float flash = Math.max(EvolutionView.flashPulse(t, GerEvolutionTimeline.FLASH, 0.85F),
                    Math.max(EvolutionView.flashPulse(t, GerEvolutionTimeline.FLASH + 4, 0.45F),
                            EvolutionView.flashPulse(t, GerEvolutionTimeline.FLASH + 8, 0.25F)));
            if (flash > 0.0F) {
                float distance = (float) GerEvolutionClient.wound(view, user).distanceTo(camera);
                alpha = Math.max(alpha, flash * nearness(distance));
            }
        }
        if (minecraft.options.hideLightningFlash().get()) {
            alpha = Math.min(alpha, HIDDEN_FLASH_CAP);
        }
        if (alpha > 0.0F) {
            int a = Mth.clamp(Math.round(alpha * 255), 0, 255);
            graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), FastColor.ARGB32.color(a, 255, 236, 160));
        }
    }

    private static float nearness(float distance) {
        return Mth.clamp((FAR - distance) / (FAR - NEAR), 0.0F, 1.0F);
    }

    public static void shakeCamera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        float partialTick = (float) event.getPartialTick();
        Vec3 camera = event.getCamera().getPosition();
        float strength = 0.0F;
        float clock = 0.0F;
        for (EvolutionView view : GerEvolutionClient.views()) {
            LivingEntity user = user(minecraft.level, view);
            if (user == null || view.ended()) {
                continue;
            }
            boolean own = user == minecraft.player;
            if (!own && GerEvolutionClient.wound(view, user).distanceTo(camera) > NEAR) {
                continue;
            }
            float t = view.time(partialTick);
            float s = Math.max(decay(t, GerEvolutionTimeline.IMPACT, 4, 0.6F),
                    decay(t, GerEvolutionTimeline.SHATTER, 8, 1.5F));
            if (s > strength) {
                strength = s;
                clock = t;
            }
        }
        strength *= minecraft.options.screenEffectScale().get().floatValue();
        if (strength <= 0.0F) {
            return;
        }
        // about 30 Hz: 1.5 periods a tick
        float phase = clock * 1.5F * Mth.TWO_PI;
        event.setRoll(event.getRoll() + strength * Mth.sin(phase));
        event.setYaw(event.getYaw() + strength * 0.6F * Mth.sin(phase * 1.37F + 1.1F));
    }

    private static float decay(float t, int start, int ticks, float peak) {
        float u = t - start;
        return u < 0.0F || u >= ticks ? 0.0F : peak * (1.0F - u / ticks);
    }

    private static LivingEntity user(ClientLevel level, EvolutionView view) {
        Entity entity = level.getEntity(view.userId);
        return entity instanceof LivingEntity user && GerEvolutionClient.seesDetached(user) ? user : null;
    }
}
