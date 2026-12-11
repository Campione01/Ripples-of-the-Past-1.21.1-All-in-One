package rotp.addons.waytoheaven.ability;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.stand.WorldEffects;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;

import rotp.addons.waytoheaven.WayToHeavenAddon;
import rotp.addons.waytoheaven.evolution.HeavenEvolutionService;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

public final class CMoonHeavenRiteAbility
        extends StandEntityAbility {
    public static final int TARGET_Y = 125;
    public static final double TARGET_RADIUS = 5.0D;
    public static final float STAMINA_PER_TICK = 1.0F;
    private static final int LEVITATION_DURATION = 10;
    private static final int NATIVE_LEVITATION_LEVEL = 4;
    private static final WorldEffects.Bounds GRAVITY_STRENGTH =
            new WorldEffects.Bounds(1, NATIVE_LEVITATION_LEVEL);

    public CMoonHeavenRiteAbility(
            AbilityType<?> abilityType,
            AbilityId abilityId) {
        super(
                abilityType,
                abilityId,
                CMoonRiteAction::new);
        partsRequired(StandPart.ARMS);
        resolveLevelToUnlock(4);
        standAutoSummonMode(AutoSummonMode.OFF_ARM);
        setDefaultPhaseLength(
                ActionPhase.BUTTON_CHARGE, 0);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        // A ritual keeps its 1.16 half walk speed (owner rule of 2026-10-15,
        // 1.16 InitStands standUserWalkSpeed(0.5f)); the core applies the
        // registered value in every phase but RECOVERY.
        standUserWalkSpeed(0.5F);
    }

    @Override
    public String getResourceNamespace() {
        return WayToHeavenAddon.MOD_ID;
    }

    // 1.16 held cmoon_heaven (holdType) in PERFORM: tickHeldAction reran
    // checkRequirements every tick (the Stand's stun, its arms, the
    // power), so the rite counts as held through its whole PERFORM.
    @Override
    public boolean isActionHeld(EntityActionInstance action) {
        return action.getPhase() == ActionPhase.PERFORM
                || super.isActionHeld(action);
    }

    // 1.16's client sent no press of a held action while the power held
    // another (ActionsOverlayGui.onActionClick): the press waits in the
    // input buffer until the held guard or barrage is let go.
    @Override
    public boolean isHoldAction() {
        return true;
    }

    @Override
    public Component getName(Power<?> context) {
        LivingEntity user =
                context != null ? context.getUser() : null;
        if (user == null) {
            return super.getName(context);
        }
        return abilityName(
                context,
                ".param",
                Math.round(user.getX()),
                TARGET_Y,
                Math.round(user.getZ()));
    }

    @Override
    public ConditionCheck checkSpecificConditions(
            Power<?> context) {
        LivingEntity user =
                context != null ? context.getUser() : null;
        if (!HeavenEvolutionService.isStandUser(
                user,
                WayToHeavenAddon.CMOON_ID)) {
            return ConditionCheck.createNegative(
                    "no_madeinheaven");
        }
        return super.checkSpecificConditions(context);
    }

    /** The Heaven Quest publishes the caster's active lift in that caster's level. */
    public static List<WorldEffects.Effect> worldEffects(ServerLevel level) {
        return level.getExistingData(WayToHeavenAddon.ACTIVE_GRAVITY_RITES.get())
                .map(actions -> actions.stream()
                        .map(action -> action.worldEffect(level))
                        .filter(Objects::nonNull)
                        .toList())
                .orElseGet(List::of);
    }

    public static final class CMoonRiteAction
            extends EntityActionInstance {
        private @Nullable String gravityEffectId;
        private @Nullable ServerLevel gravityLevel;
        private @Nullable RiteLevitation levitation;
        private int levitationLevel = NATIVE_LEVITATION_LEVEL;

        public CMoonRiteAction(
                EntityActionType ability) {
            super(ability);
        }

        // 1.16 cmoon_heaven was holdType() with no recovery: another Stand
        // action pressed during the rite replaced it at once (isCancelable),
        // and any other action of the power ended the hold
        // (stopHeldAction(false))
        @Override
        public boolean isHoldTypeStandAction() {
            return true;
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM
                    || level().isClientSide()) {
                return;
            }
            LivingEntity user = getPowerUser();
            StandPower power =
                    user != null
                            ? StandPower.get(user)
                            : null;
            if (!HeavenEvolutionService.isStandUser(
                    user, WayToHeavenAddon.CMOON_ID)) {
                forceStop();
                syncPhaseChanges();
                return;
            }
            // 1.16 StandEntityTask paid staminaCostTick(1) and ignored the
            // result: the rite holds on an empty bar
            StandAbilityStamina.consume(
                    ability, power, STAMINA_PER_TICK, true);

            if (Math.abs(user.getY() - TARGET_Y)
                    <= TARGET_RADIUS) {
                if (!HeavenEvolutionService.evolveCMoon(user)) {
                    ConditionCheck.sendActionFailedMessage(
                            ability instanceof Ability abilityObject
                                    ? abilityObject
                                    : null,
                            ConditionCheck.createNegative(
                                    "evolution_failed"),
                            user);
                    forceStop();
                    syncPhaseChanges();
                }
                return;
            }

            if (level() instanceof ServerLevel serverLevel) {
                refreshLevitation(serverLevel, user);
                serverLevel.sendParticles(
                        ParticleTypes.ELECTRIC_SPARK,
                        user.getX(),
                        user.getY() + 1.0D,
                        user.getZ(),
                        30,
                        0.5D,
                        0.5D,
                        0.5D,
                        1.0D);
            }
        }

        private void refreshLevitation(ServerLevel level, LivingEntity user) {
            MobEffectInstance current = user.getEffect(MobEffects.LEVITATION);
            if (currentRiteLevitation(user) != null) {
                user.addEffect(new RiteLevitation(LEVITATION_DURATION, levitationLevel, null));
            }
            else if (current == null || current.getAmplifier() < levitationLevel - 1
                    || (current.getAmplifier() == levitationLevel - 1
                        && current.endsWithin(LEVITATION_DURATION - 1))) {
                // The previous rite's short tail yields to a fresh cast; keep its unrelated effect stack.
                MobEffectInstance external = current instanceof RiteLevitation previous && previous.riteOwned
                        ? previous.hiddenEffect : current;
                RiteLevitation next = new RiteLevitation(LEVITATION_DURATION, levitationLevel, external);
                if (current == null) {
                    user.addEffect(next);
                }
                else {
                    user.forceAddEffect(next, user);
                }
                if (user.getEffect(MobEffects.LEVITATION) == next) {
                    levitation = next;
                }
            }
            if (currentRiteLevitation(user) != null && gravityLevel != level) {
                untrackGravity();
                if (gravityEffectId == null) {
                    gravityEffectId = UUID.randomUUID().toString();
                }
                gravityLevel = level;
                level.getData(WayToHeavenAddon.ACTIVE_GRAVITY_RITES.get()).add(this);
            }
        }

        private @Nullable RiteLevitation currentRiteLevitation(LivingEntity user) {
            return levitation != null && levitation.riteOwned && user.getEffect(MobEffects.LEVITATION) == levitation
                    ? levitation : null;
        }

        private @Nullable WorldEffects.Effect worldEffect(ServerLevel level) {
            if (getPhase() != ActionPhase.PERFORM || !(getPerformer() instanceof StandEntity stand)
                    || stand.level() != level || !stand.isAlive() || stand.getCurStandAction() != this) {
                return null;
            }
            LivingEntity user = getPowerUser();
            if (user == null || !user.isAlive() || user.level() != level
                    || !HeavenEvolutionService.isStandUser(user, WayToHeavenAddon.CMOON_ID)) {
                return null;
            }
            RiteLevitation active = currentRiteLevitation(user);
            return active == null ? null : new WorldEffects.Effect(gravityEffectId, user, WorldEffects.Type.GRAVITY,
                    ((Ability) ability).getName(null),
                    new WorldEffects.Magnitude(active.getAmplifier() + 1, "level"), GRAVITY_STRENGTH,
                    by -> cancelGravity(user, active), (by, strength) -> alterGravity(user, active, strength));
        }

        private boolean alterGravity(LivingEntity user, RiteLevitation active, double strength) {
            if (strength != Math.rint(strength)) {
                return false;
            }
            int newLevel = (int) strength;
            MobEffectInstance external = active.externalEffect(0);
            if (external != null && newLevel <= external.getAmplifier()) {
                return false;
            }
            if (newLevel != levitationLevel) {
                RiteLevitation next = new RiteLevitation(active.getDuration(), newLevel, external);
                user.forceAddEffect(next, user);
                if (user.getEffect(MobEffects.LEVITATION) != next) {
                    return false;
                }
                levitation = next;
                levitationLevel = newLevel;
            }
            return true;
        }

        private boolean cancelGravity(LivingEntity user, RiteLevitation active) {
            MobEffectInstance external = active.externalEffect(0);
            if (external != null) {
                user.forceAddEffect(external, user);
                if (user.getEffect(MobEffects.LEVITATION) != external) {
                    return false;
                }
            }
            else if (!user.removeEffect(MobEffects.LEVITATION)) {
                return false;
            }
            onButtonStopHold();
            return true;
        }

        private void untrackGravity() {
            if (gravityLevel != null) {
                gravityLevel.getData(WayToHeavenAddon.ACTIVE_GRAVITY_RITES.get()).remove(this);
                gravityLevel = null;
            }
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance newAction) {
            untrackGravity();
        }

        @Override
        protected boolean shouldHoldPhaseAtEnd() {
            return getPhase() == ActionPhase.PERFORM;
        }

        @Override
        public void onButtonStopHold() {
            forceStop();
            untrackGravity();
            if (!level().isClientSide()) {
                syncPhaseChanges();
            }
        }
    }

    /** Keeps other sources of vanilla Levitation available when this rite's contribution ends. */
    private static final class RiteLevitation extends MobEffectInstance {
        private boolean riteOwned = true;

        private RiteLevitation(int duration, int level, @Nullable MobEffectInstance external) {
            super(MobEffects.LEVITATION, duration, level - 1, false, false, false, external);
        }

        private @Nullable MobEffectInstance externalEffect(int expiringWithin) {
            MobEffectInstance external = hiddenEffect;
            while (external != null && external.endsWithin(expiringWithin)) {
                external = external.hiddenEffect;
            }
            return external;
        }

        @Override
        public boolean update(MobEffectInstance incoming) {
            if (!riteOwned || incoming instanceof RiteLevitation) {
                return super.update(incoming);
            }
            int amplifier = incoming.getAmplifier();
            if (amplifier > getAmplifier()
                    || (amplifier == getAmplifier() && !incoming.endsWithin(getDuration()))) {
                MobEffectInstance external = hiddenEffect;
                boolean changed = super.update(incoming);
                // The native update can enqueue a copy of the outgoing rite, which the hold renews itself.
                hiddenEffect = external;
                riteOwned = false;
                return changed;
            }
            if (hiddenEffect == null) {
                hiddenEffect = new MobEffectInstance(incoming);
            }
            else {
                hiddenEffect.update(incoming);
            }
            return false;
        }

        @Override
        public boolean tick(LivingEntity user, Runnable onExpiration) {
            if (!riteOwned || hiddenEffect == null) {
                return super.tick(user, onExpiration);
            }
            if (getDuration() == 1) {
                hiddenEffect = externalEffect(1);
            }
            return super.tick(user, () -> {
                riteOwned = false;
                onExpiration.run();
            });
        }
    }
}
