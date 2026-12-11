package rotp.addons.maidinheaven.client;

import rotp.addons.maidinheaven.MihSounds;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Her voice, at her: the Voice/Speech slider, a linear fade over the sound's 24 blocks, following her as she moves. */
final class MonologueVoiceSound extends AbstractTickableSoundInstance {
    private final Entity maid;

    MonologueVoiceSound(Entity maid, float volume) {
        super(MihSounds.MONOLOGUE.get(), SoundSource.VOICE, SoundInstance.createUnseededRandom());
        this.maid = maid;
        this.volume = volume;
        this.looping = false;
        this.attenuation = Attenuation.LINEAR;
        follow();
    }

    @Override
    public void tick() {
        if (maid.isRemoved() || maid instanceof LivingEntity living && living.isDeadOrDying()) {
            stop();
            return;
        }
        follow();
    }

    private void follow() {
        x = maid.getX();
        y = maid.getY() + maid.getBbHeight() * 0.85D;
        z = maid.getZ();
    }
}
