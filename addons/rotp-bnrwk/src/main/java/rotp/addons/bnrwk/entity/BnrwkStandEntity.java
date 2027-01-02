package rotp.addons.bnrwk.entity;

import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import rotp.addons.bnrwk.BnrwkAddon;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class BnrwkStandEntity extends StandEntity {
    private boolean summonSoundPlayed;

    public BnrwkStandEntity(EntityType<? extends BnrwkStandEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!comesUnheard()) windUp();
    }

    @Override
    public void playStandSummonSound() {
        super.playStandSummonSound();
        // the body that comes to the arms of the arms' mode joins no level
        windUp();
    }

    private void windUp() {
        // 1.16 onAddedToWorld ran once per summon; the core also calls onAddedToLevel when a hidden section comes back. A copy
        // King Crimson's Epitaph makes of a Stand (EntitySimulations) would sound in the real level.
        if (!level().isClientSide() && !summonSoundPlayed && !EntitySimulations.isSimulated(this)) {
            summonSoundPlayed = true;
            level().playSound(null, getX(), getY(), getZ(), BnrwkAddon.SUMMON.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }
}
