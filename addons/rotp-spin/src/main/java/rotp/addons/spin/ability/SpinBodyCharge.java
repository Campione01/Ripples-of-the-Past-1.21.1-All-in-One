package rotp.addons.spin.ability;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.SpinConfig;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.type.EntityActionType;

public final class SpinBodyCharge extends SpinLessonAbilities.HoldAbility {
    public SpinBodyCharge(AbilityType<?> type, AbilityId id) {
        super(type, id, 1, 1200, ChargeAction::new);
        setCancelHeldOnGettingAttacked();
    }

    private static final class ChargeAction extends SpinLessonAbilities.HoldAction {
        private ChargeAction(EntityActionType type) {
            super(type);
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM || !(getPowerUser() instanceof ServerPlayer player)
                    || !(level() instanceof ServerLevel server)) return;
            var energy = player.getData(SpinAddon.ENERGY);
            float max = SpinConfig.ENERGY_MAX.get().floatValue();
            energy.set(energy.get() + 1.0F, max);
            if (++held % 4 == 0) {
                server.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY(0.5), player.getZ(),
                        4, 0.35, 0.45, 0.35, 0.01);
            }
            if (energy.get() >= max) stop();
        }
    }
}
