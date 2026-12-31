package rotp.core.client.entityrender.stand.aura;

import rotp.core.config.client.StandAuraLook;
import rotp.core.config.client.StandAuraSettings;

import net.minecraft.world.entity.Entity;

/**
 * What one aura is drawn with.
 *
 * @param shape     whose shares of the band the shader draws, never {@link StandAuraLook#CUSTOM}
 * @param flowSpeed of its patterns, as a multiple of the usual
 * @param motion    of its body; {@link StandAuraMotion#REST} for an aura that does not answer to movement
 */
record StandAuraDrawing(StandAuraSettings numbers, StandAuraLook shape, float flowSpeed, StandAuraMotion motion) {
    /** @param scene whether an add-on has settled this aura's colour: the player's look and speed are not of it then */
    static StandAuraDrawing of(StandAuraSettings settings, boolean scene) {
        return scene
                ? new StandAuraDrawing(settings.forScenes(), StandAuraLook.CLASSIC, 1.0F, StandAuraMotion.REST)
                : new StandAuraDrawing(settings, settings.shape(), settings.flowSpeed, StandAuraMotion.REST);
    }

    /** The drawing of {@code body}'s ordinary aura, which answers to its movement; a scene's is as its add-on has settled it. */
    static StandAuraDrawing of(StandAuraSettings settings, boolean scene, Entity body) {
        StandAuraDrawing still = of(settings, scene);
        return scene || !settings.reactToMovement
                ? still
                : new StandAuraDrawing(still.numbers, still.shape, still.flowSpeed, StandAuraMotion.of(body));
    }

    /**
     * The clock of the band's patterns, in seconds. It wraps as the mist's does, sooner when it runs fast: a player's ticks
     * go on for hours, and past half an hour the shader's hash had so few values left that the pattern stood in upright
     * stripes.
     */
    float seconds(int tickCount, float partialTick) {
        int wrapTicks = flowSpeed > 1.0F
                ? Math.round(StandAuraMist.NOISE_TIME_WRAP / flowSpeed)
                : StandAuraMist.NOISE_TIME_WRAP;
        float ticks = Math.floorMod(tickCount, wrapTicks) + partialTick;
        double ahead = motion.flowTicks(partialTick);
        if (ahead > 0.0D) {
            ticks = (float) ((ticks + ahead) % wrapTicks);
        }
        return ticks * 0.05F * flowSpeed;
    }
}
