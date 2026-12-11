package rotp.addons.twoh.client.morph;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A morphed guardian's beam sound, vanilla's GuardianAttackSoundInstance on the beam (ADDENDUM-61 section 4.2): the
 * guardian's attack loop at the caster, heard without falloff, its volume f² and its pitch 0.7 + 0.5 f as the lock fills
 * (f, the beam's animation scale). It stops as soon as its beam is no longer the caster's: ended, cancelled, replaced
 * by a new one or forgotten (vanilla's goes silent instead, as its guardian's attack time falls back to 0).
 */
@OnlyIn(Dist.CLIENT)
final class MorphBeamSound extends AbstractTickableSoundInstance {
    private final Entity caster;
    private final MorphAbilityFx.Beam beam;

    MorphBeamSound(Entity caster, MorphAbilityFx.Beam beam) {
        super(SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
        this.caster = caster;
        this.beam = beam;
        this.attenuation = SoundInstance.Attenuation.NONE;
        this.looping = true;
        this.delay = 0;
        follow();
    }

    @Override
    public boolean canPlaySound() {
        return !caster.isSilent();
    }

    /** It begins at volume 0 (the lock just started); the sound engine drops a silent start unless told otherwise. */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (MorphAbilityFx.sounding(beam) && !caster.isRemoved()) {
            follow();
        } else {
            stop();
        }
    }

    private void follow() {
        x = (float) caster.getX();
        y = (float) caster.getY();
        z = (float) caster.getZ();
        float f = beam.scale(0.0F);
        volume = MorphAbilityFx.beamVolume(f);
        pitch = MorphAbilityFx.beamPitch(f);
    }
}
