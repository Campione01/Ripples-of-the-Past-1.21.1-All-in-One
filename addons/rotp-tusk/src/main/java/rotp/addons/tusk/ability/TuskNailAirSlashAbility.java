package rotp.addons.tusk.ability;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.NailAirBladeEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.util.NailAirSlashMotion;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

public final class TuskNailAirSlashAbility extends EntityActionAbility {
    private static final float STAMINA_PER_TICK = 2;
    private static final int CHARGE_TICKS = 10;
    private static final int SLASH_TICKS = 60;
    private static final ActionAnimIdentifier LEFT = ActionAnimIdentifier.getOrCreate("tusk_air_slash_left", false);
    private static final ActionAnimIdentifier RIGHT = ActionAnimIdentifier.getOrCreate("tusk_air_slash_right", false);

    private final boolean scatter;

    public TuskNailAirSlashAbility(AbilityType<?> type, AbilityId id) {
        this(type, id, false);
    }

    public TuskNailAirSlashAbility(AbilityType<?> type, AbilityId id, boolean charged) {
        super(type, id, ability -> new SlashAction(ability, charged));
        scatter = charged;
        if (!scatter) {
            setButtonHoldPhase(ActionPhase.PERFORM);
        }
        setDefaultPhaseLength(ActionPhase.PERFORM, scatter ? CHARGE_TICKS : SLASH_TICKS);
    }

    @Override
    public Ability replaceWithSubAbility(Power<?> power, AvailableAbilities abilities) {
        abilities.replaceOtherAbilityWith(power, scatter ? "tusk_heavy_punch" : "guard", this);
        return null;
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.act(power.getUser()) < TuskAddon.ACT_4 && super.isAbilityAvailable(power);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return checkSlash(power, true);
    }

    private static ConditionCheck checkSlash(Power<?> power, boolean firstTick) {
        LivingEntity user = power.getUser();
        TuskState state = TuskAddon.state(user);
        if (state == null || state.getAct() >= TuskAddon.ACT_4
                || !(power instanceof StandPower stand) || !stand.isSummoned() || !user.isAlive()
                || user.isUsingItem() || TuskTimeStop.frozen(user) || NailAirSlashMotion.arm(user, state) == null
                || state.isChangingAct() || state.isCharging() || state.isShockwaving()
                || state.isNailLeaping() || state.holes().active()) {
            return ConditionCheck.NEGATIVE;
        }
        if (stand.isStaminaInfinite()) {
            return ConditionCheck.POSITIVE;
        }
        // Resolve and an ongoing slash keep their original two-point threshold.
        if (!firstTick || ResolveModeEffect.getResolveEffectLvl(user) >= 0) {
            return ConditionCheck.noMessage(stand.getStamina() >= STAMINA_PER_TICK);
        }
        return stand.getStamina() >= stand.getStaminaCostShare(STAMINA_PER_TICK)
                ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("not_enough_stamina");
    }

    @Override
    public ResourceLocation getEntityAnimSet(LivingEntity user) {
        return TuskNailShotAbility.PLAYER_ANIM_SET;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        LivingEntity user = action.getPerformer();
        TuskState state = TuskAddon.state(user);
        return state != null && NailAirSlashMotion.arm(user, state) == HumanoidArm.LEFT ? LEFT : RIGHT;
    }

    private static final class SlashAction extends EntityActionInstance {
        private final boolean charged;

        private SlashAction(EntityActionType ability, boolean charged) {
            super(ability);
            this.charged = charged;
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPerformer();
            if (!charged && !user.level().isClientSide()) {
                voice(user);
                playSound(user, TuskAddon.ACT2_CHARGE);
            }
        }

        @Override
        public void actionTick() {
            LivingEntity user = getPerformer();
            if (user.level().isClientSide() || getPhase() != ActionPhase.PERFORM) {
                return;
            }
            StandPower power = StandPower.get(user);
            if (power == null || !checkSlash(power, getPhaseTick() < 1).isPositive()
                    || !power.consumeStamina(STAMINA_PER_TICK, true)) {
                startRecovery();
                return;
            }
            int tick = (int) getPhaseTick() + 1;
            if (charged) {
                if (tick == CHARGE_TICKS) {
                    finishCharge(user);
                }
            } else if (NailAirSlashMotion.shouldEmit(tick, NailAirSlashMotion.readyCount(user))) {
                NailAirBladeEntity blade = new NailAirBladeEntity(user, user.level());
                blade.setPos(NailAirSlashMotion.muzzle(user));
                blade.attachToHand();
                Vec3 direction = NailAirSlashMotion.direction(user, user.getRandom().nextDouble(), user.getRandom().nextDouble());
                blade.shoot(direction.x, direction.y, direction.z, 0.4F * blade.size(), 0);
                user.level().addFreshEntity(blade);
            }
        }

        @Override
        public void onButtonStopHold() {
            if (!charged) {
                startRecovery();
            }
        }

        private static void finishCharge(LivingEntity user) {
            TuskState state = TuskAddon.state(user);
            HumanoidArm arm = NailAirSlashMotion.arm(user, state);
            if (arm == null) {
                return;
            }
            NailAirBladeEntity burst = new NailAirBladeEntity(user, user.level());
            burst.setChargeBurst(NailAirSlashMotion.readyCount(user));
            burst.setPos(user.position().add(0, user.getBbHeight() * 0.5, 0));
            if (user.level().addFreshEntity(burst)) {
                burst.tick();
                state.startAirThrow(arm);
                voice(user);
                playSound(user, TuskAddon.TUSK_NAIL_LEAP);
            }
        }

        private static void voice(LivingEntity user) {
            if (user.getRandom().nextFloat() < 0.25F) {
                playSound(user, TuskAddon.TUSK_NAIL_AIR_SLASH);
            }
        }

        private static void playSound(LivingEntity user, Holder<SoundEvent> sound) {
            user.level().playSound(null, user.getX(), user.getY(), user.getZ(), sound.value(),
                    user.getSoundSource(), 1.0F, 1.0F);
        }
    }
}
