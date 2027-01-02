package rotp.addons.achtungbaby.entity;

import rotp.addons.achtungbaby.AchtungBabyAddon;
import rotp.addons.achtungbaby.AchtungBabyService;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class AchtungBabyStandEntity extends StandEntity {
    private static final int KEPT_TICKS = 10;

    public AchtungBabyStandEntity(
            EntityType<? extends AchtungBabyStandEntity> type,
            Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    public boolean canHoldItems() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        noPhysics = true;
        LivingEntity user = getUser();
        if (!level().isClientSide() && user != null && user.isAlive()) {
            AchtungBabyService.keepStandInvisibility(user);
            // 1.16 AchtungBabyEntity.tick also gave the user Jump Boost II and Speed II while the Stand was out (now
            // theirs by nature, no potion effects), and turned a vampire user's sun burn into sun resistance. They are
            // kept up the same short way as the invisibility, so they end with the Stand however it goes.
            NativeGifts.lend(user, AchtungBabyAddon.ACHTUNG_BABY.getId(), NativeGift.JUMP, 2, KEPT_TICKS);
            NativeGifts.lend(user, AchtungBabyAddon.ACHTUNG_BABY.getId(), NativeGift.SPEED, 2, KEPT_TICKS);
            if (isVampire(user)
                    && (user.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN)
                            || user.hasEffect(ModStatusEffects.SUN_RESISTANCE))) {
                user.removeEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
                keepEffect(user, ModStatusEffects.SUN_RESISTANCE, 0);
            }
        }
    }

    // Only when missing, weaker or about to run out, so a longer potion of the same level is left alone and the
    // attributes are not rebuilt every tick.
    private static void keepEffect(
            LivingEntity user, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = user.getEffect(effect);
        if (current == null
                || current.getAmplifier() < amplifier
                || current.endsWithin(5)) {
            user.addEffect(new MobEffectInstance(
                    effect, KEPT_TICKS, amplifier, false, false, false));
        }
    }

    private static boolean isVampire(LivingEntity user) {
        PlayerPower power = PlayerPower.get(user);
        return power != null
                && power.holds(ModPlayerPowers.VAMPIRISM);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canCollideWith(Entity entity) {
        return false;
    }
}
