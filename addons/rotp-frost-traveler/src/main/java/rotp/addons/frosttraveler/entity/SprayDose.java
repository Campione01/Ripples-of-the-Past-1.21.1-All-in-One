package rotp.addons.frosttraveler.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.alchemy.PotionContents;
import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.state.CreamOngoingEffects;
import rotp.core.powersystem.standpower.StandPower;

/** The projectile UUID identifies this dose, even after the projectile is gone. */
public final class SprayDose {
    private final PotionContents contents;
    private final boolean healing;
    private long revision;
    @Nullable private UUID suppressedBy;
    private boolean spent;

    SprayDose(PotionContents contents, boolean healing) {
        this.contents = contents;
        this.healing = healing;
    }

    @Nullable
    public static SprayDose of(@Nullable Entity projectile) {
        if (projectile instanceof SprayBulletEntity attack) {
            return attack.dose;
        }
        return projectile instanceof HealSprayEntity heal ? heal.dose : null;
    }

    public boolean eligible(boolean healing) {
        if (spent || suppressedBy != null || healing != this.healing || !contents.hasEffects()) {
            return false;
        }
        for (var effect : contents.getAllEffects()) {
            if (!effect.getEffect().value().isBeneficial()) {
                return !healing;
            }
        }
        return healing;
    }

    public long revision() {
        return revision;
    }

    public boolean suppress(boolean healing, UUID record) {
        if (!eligible(healing)) {
            return false;
        }
        suppressedBy = record;
        revision++;
        return true;
    }

    public boolean ownedBy(UUID record) {
        return !spent && record.equals(suppressedBy);
    }

    @Nullable
    public UUID suppression() {
        return suppressedBy;
    }

    public void restore(UUID record) {
        if (ownedBy(record)) {
            suppressedBy = null;
            revision++;
        }
    }

    void apply(UUID shot, @Nullable LivingEntity owner, LivingEntity target) {
        if (owner == null || spent || !contents.hasEffects()) {
            return;
        }
        spent = true;
        List<MobEffectInstance> withheld = new ArrayList<>();
        contents.forEachEffect(effect -> {
            var type = effect.getEffect().value();
            if (type.isInstantenous()) {
                if (suppressedBy == null) {
                    type.applyInstantenousEffect(owner, owner, target, effect.getAmplifier(), 0.25D);
                }
            } else {
                // PotionContents supplies a fresh copy, including the effect's flags and cures.
                effect.duration = Math.max(20, effect.getDuration() / 8);
                if (suppressedBy == null) {
                    CreamOngoingEffects.applySpray(target, owner, effect, shot, healing);
                } else if (target.canBeAffected(effect)) {
                    withheld.add(effect);
                }
            }
        });
        if (suppressedBy != null) {
            if (target.isAlive() && !withheld.isEmpty()) {
                CreamOngoingEffects.holdSpray(target, owner, withheld, shot, healing, suppressedBy);
            }
            return;
        }
        StandPower power = StandPower.get(owner);
        if (power != null && power.getPowerType() == FrostTravelerAddon.CREAM_STARTER.get()) {
            power.addExp(0.01F);
        }
    }
}
