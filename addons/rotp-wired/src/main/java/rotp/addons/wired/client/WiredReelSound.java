package rotp.addons.wired.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.wired.WiredAddon;
import rotp.addons.wired.WiredData;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.client.sound.sounds.EntityStoppableSoundInstance;

/** The winch's loop: one for a user while either line is winding, both lines or one, fading as the winding ends. */
public final class WiredReelSound {
    private static final int FADE_OUT_TICKS = 8;

    private WiredReelSound() {}

    /** Client side, on each state of the user's winch. */
    public static void update(LivingEntity user, WiredData data) {
        // one that is fading is still active and swells again; one the engine never took is not, and is tried anew
        if (!winding(data) || data.reelSound() instanceof EntityStoppableSoundInstance playing && !playing.isStopped()
                && Minecraft.getInstance().getSoundManager().isActive(playing)) return;
        EntityStoppableSoundInstance loop = new EntityStoppableSoundInstance(WiredAddon.reelLoop(),
                user.getSoundSource(), 1, 1, true, user, user.level().random.nextLong(),
                () -> !winding(data), FADE_OUT_TICKS);
        data.reelSound(loop);
        ClientsideSoundsHelper.playNonVanillaClassSound(loop);
    }

    private static boolean winding(WiredData data) {
        return data.active() && (data.reeling(0) || data.reeling(1));
    }
}
