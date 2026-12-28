package rotp.addons.mandom.client.rewind;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * The registered void sound under the user's own rewind: a stereo recording, so it is his alone and not placed in
 * the world. It holds while his view retraces and fades out after it lands.
 */
final class MandomRewindVoidSound extends AbstractTickableSoundInstance {
    MandomRewindVoidSound(SoundEvent sound, float volume) {
        super(sound, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.volume = volume;
        this.looping = false;
        this.delay = 0;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
    }

    @Override
    public void tick() {
        float target = MandomRewindClient.voidVolume(this);
        if (target <= 0.0F) {
            stop();
            return;
        }
        this.volume = target;
    }

    void end() {
        stop();
    }
}
