package rotp.addons.twoh.client.canonfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The two cues the canon FX play themselves, at their point (CANON-FX.md 3.2, 3.3): the whirlwind as it rises and the
 * wind pressure's thump. The audio lane provides them in sounds.json; read by name, a name it lacks stays silent. The
 * server plays neither.
 */
@OnlyIn(Dist.CLIENT)
public final class CanonFxSounds {
    public static final ResourceLocation WHIRLWIND = TheWorldOverHeavenAddon.id("twoh.whirlwind");
    public static final ResourceLocation WIND_PRESSURE = TheWorldOverHeavenAddon.id("twoh.wind_pressure");
    private static final RandomSource RANDOM = RandomSource.create();

    private CanonFxSounds() {}

    public static void at(ResourceLocation event, Vec3 at, float volume) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        if (sounds.getSoundEvent(event) == null) {
            return;
        }
        sounds.play(new SimpleSoundInstance(event, SoundSource.PLAYERS, volume, 1.0F, RANDOM, false, 0,
                SoundInstance.Attenuation.LINEAR, at.x, at.y, at.z, false));
    }
}
