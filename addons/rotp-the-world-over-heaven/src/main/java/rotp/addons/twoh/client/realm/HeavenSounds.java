package rotp.addons.twoh.client.realm;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The realm's own cues, played by each participant's client with no position, so the whole 45-block arena hears them alike
 * and each one meets that player's own picture (REALM-FX.md 4.7): the opening bell when the realm's first frame shows, the
 * close on either announced ending, the overtime warning once. They are read from sounds.json by name, registered or not;
 * a name it lacks stays silent. The lead-in's twoh.realm_gather and the voice lines are the server's, never played here.
 */
@OnlyIn(Dist.CLIENT)
public final class HeavenSounds {
    public static final ResourceLocation OPEN = HeavenRealm.id("twoh.realm");
    public static final ResourceLocation CLOSE = HeavenRealm.id("twoh.realm_close");
    public static final ResourceLocation OVERTIME = HeavenRealm.id("twoh.realm_overtime");
    private static final RandomSource RANDOM = RandomSource.create();

    private HeavenSounds() {}

    public static void play(ResourceLocation event) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        if (sounds.getSoundEvent(event) == null) {
            return;
        }
        sounds.play(new SimpleSoundInstance(event, SoundSource.PLAYERS, 1.0F, 1.0F, RANDOM, false, 0,
                SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true));
    }
}
