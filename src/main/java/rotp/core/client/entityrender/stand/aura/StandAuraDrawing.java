package rotp.core.client.entityrender.stand.aura;

import rotp.core.config.client.StandAuraLook;
import rotp.core.config.client.StandAuraSettings;

/**
 * What one aura is drawn with.
 *
 * @param shape     whose shares of the band the shader draws, never {@link StandAuraLook#CUSTOM}
 * @param flowSpeed of its patterns, as a multiple of the usual
 */
record StandAuraDrawing(StandAuraSettings numbers, StandAuraLook shape, float flowSpeed) {
    /** @param scene whether an add-on has settled this aura's colour: the player's look and speed are not of it then */
    static StandAuraDrawing of(StandAuraSettings settings, boolean scene) {
        return scene
                ? new StandAuraDrawing(settings.forScenes(), StandAuraLook.CLASSIC, 1.0F)
                : new StandAuraDrawing(settings, settings.shape(), settings.flowSpeed);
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
        return (Math.floorMod(tickCount, wrapTicks) + partialTick) * 0.05F * flowSpeed;
    }
}
