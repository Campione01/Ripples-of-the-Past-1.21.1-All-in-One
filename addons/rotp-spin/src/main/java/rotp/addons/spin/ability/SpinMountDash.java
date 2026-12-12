package rotp.addons.spin.ability;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.addons.spin.SpinAddon;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;

public final class SpinMountDash extends SpinActionAbility {
    public static final int ENERGY = 20;
    public static final int DURATION = 20;
    public static final int COOLDOWN = 120;
    public static final double SPEED_MULTIPLIER = 1.45;

    public SpinMountDash(AbilityType<?> type, AbilityId id) {
        super(type, id, 3, DashAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) return check;
        LivingEntity rider = context.getUser();
        if (mount(rider) == null) return ConditionCheck.createNegative("rotp_spin.saddled_mount");
        return hasEnergy(rider, ENERGY) ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("no_energy_spin");
    }

    private static LivingEntity mount(LivingEntity rider) {
        return rider.getVehicle() instanceof LivingEntity mount && mount instanceof Saddleable saddle
                && saddle.isSaddled() && mount.getControllingPassenger() == rider ? mount : null;
    }

    public static boolean isDashing(ServerPlayer rider) {
        LivingEntity mount = mount(rider);
        return mount != null && mount.hasEffect(SpinAddon.MOUNT_DASH_BURST);
    }

    public static void stop(ServerPlayer rider) {
        LivingEntity mount = mount(rider);
        if (mount != null) mount.removeEffect(SpinAddon.MOUNT_DASH_BURST);
    }

    public static final class Burst extends MobEffect {
        public Burst() {
            super(MobEffectCategory.BENEFICIAL, 0xEBC659);
            addAttributeModifier(Attributes.MOVEMENT_SPEED, SpinAddon.id("mount_dash_speed"),
                    SPEED_MULTIPLIER - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(Attributes.STEP_HEIGHT, SpinAddon.id("mount_dash_step"),
                    0.5, AttributeModifier.Operation.ADD_VALUE);
        }
    }

    private static final class DashAction extends EntityActionInstance {
        private DashAction(EntityActionType type) {
            super(type);
        }

        @Override
        public void actionPerformStart() {
            if (!(getPowerUser() instanceof ServerPlayer rider) || !(level() instanceof ServerLevel server)
                    || !(ability instanceof SpinMountDash dash)) return;
            LivingEntity mount = mount(rider);
            if (mount == null || !spend(rider, ENERGY)) return;
            mount.addEffect(new MobEffectInstance(SpinAddon.MOUNT_DASH_BURST, DURATION, 0, false, false, false));
            dash.beginCooldown(rider, COOLDOWN);
            server.sendParticles(ParticleTypes.CLOUD, mount.getX(), mount.getY(0.25), mount.getZ(),
                    14, 0.45, 0.15, 0.45, 0.06);
        }
    }
}
