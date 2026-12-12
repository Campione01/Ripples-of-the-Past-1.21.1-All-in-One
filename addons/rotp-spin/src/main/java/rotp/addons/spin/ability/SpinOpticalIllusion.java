package rotp.addons.spin.ability;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.entity.SpinIllusionEntity;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;

public final class SpinOpticalIllusion extends SpinActionAbility {
    public static final int DURATION = 120;
    public static final int COOLDOWN = 140;
    public static final int ENERGY = 20;

    public SpinOpticalIllusion(AbilityType<?> type, AbilityId id) {
        super(type, id, 4, IllusionAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) return check;
        if (!(context.getUser() instanceof Player player) || !hasTwoBalls(player)) {
            return ConditionCheck.createNegative("rotp_spin.two_steel_balls");
        }
        return hasEnergy(player, ENERGY) ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("no_energy_spin");
    }

    private static boolean hasTwoBalls(Player player) {
        return player.getInventory().countItem(SpinAddon.STEEL_BALL.get()) >= 2;
    }

    public static LivingEntity substitute(Mob observer, LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || !player.hasEffect(ModStatusEffects.FULL_INVISIBILITY)) {
            return target;
        }
        return observer.level().getEntitiesOfClass(SpinIllusionEntity.class, observer.getBoundingBox().inflate(32),
                decoy -> decoy.isAlive() && decoy.ownerId().equals(player.getUUID()))
                .stream().findFirst().<LivingEntity>map(decoy -> decoy).orElse(target);
    }

    private static final class IllusionAction extends EntityActionInstance {
        private IllusionAction(EntityActionType type) {
            super(type);
        }

        @Override
        public void actionPerformStart() {
            if (!(getPowerUser() instanceof ServerPlayer player) || !(level() instanceof ServerLevel server)
                    || !(ability instanceof SpinOpticalIllusion illusion) || !hasTwoBalls(player)
                    || !hasEnergy(player, ENERGY)) return;
            SpinIllusionEntity decoy = new SpinIllusionEntity(SpinAddon.ILLUSION.get(), server);
            decoy.placeBeside(player);
            if (!server.addFreshEntity(decoy)) return;
            spend(player, ENERGY);
            player.addEffect(new MobEffectInstance(ModStatusEffects.FULL_INVISIBILITY, DURATION, 0, false, false, false));
            illusion.beginCooldown(player, COOLDOWN);
            for (Mob mob : server.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16),
                    mob -> mob.getTarget() == player)) {
                mob.setTarget(decoy);
            }
            server.sendParticles(ParticleTypes.ENCHANT, decoy.getX(), decoy.getY(0.5), decoy.getZ(),
                    16, 0.4, 0.6, 0.4, 0.1);
        }
    }
}
