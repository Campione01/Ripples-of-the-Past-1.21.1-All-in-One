package rotp.addons.ger.client.evolution;

import rotp.addons.ger.evolution.GerEvolutionTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The camera's shake at the stab and at the burst (DESIGN-ger-evo.md 5.6): for the user and for whoever stands near, as strong
 * as the vanilla option for screen effects says.
 */
public final class GerEvolutionScreenFx {
    private static final float NEAR = 16.0F;

    private GerEvolutionScreenFx() {}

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
        LivingEntity user = view.userIn(level);
        return user != null && GerEvolutionClient.seesDetached(user) ? user : null;
    }
}
