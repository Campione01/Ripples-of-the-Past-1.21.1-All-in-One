package rotp.addons.madeinheaven.ability;

import java.util.Comparator;
import java.util.List;

import rotp.core.api.entity.TargetContact;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.StandingPlaces;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class TimeAuraAbility extends StandEntityAbility {
    public static final int HOLD_TICKS = 1000;
    public static final int COOLDOWN_TICKS = 50;
    public static final float START_STAMINA = 150.0F;
    public static final float TICK_STAMINA = 1.0F;
    public static final double RANGE = 5.0D;
    /** Between two leaps, and two strikes: as long as a struck being cannot be hurt again. 1.16 leapt on every tick. */
    public static final int STRIKE_INTERVAL_TICKS = 10;

    private static final Vec3[] TELEPORT_OFFSETS = {
        new Vec3(2.0D, 0.0D, 0.0D),
        new Vec3(-2.0D, 0.0D, 0.0D),
        new Vec3(0.0D, 0.0D, 2.0D),
        new Vec3(0.0D, 0.0D, -2.0D),
        new Vec3(1.4D, 0.0D, 1.4D),
        new Vec3(-1.4D, 0.0D, 1.4D),
        new Vec3(1.4D, 0.0D, -1.4D),
        new Vec3(-1.4D, 0.0D, -1.4D)
    };

    public TimeAuraAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, TimeAuraAction::new);
        partsRequired(StandPart.ARMS);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.PERFORM, HOLD_TICKS);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        cooldown(COOLDOWN_TICKS);
    }

    // 1.16 tpaura was holdType(1000): the whole aura is the hold, so a
    // release from any bind still ends it.
    @Override
    public boolean isActionHeld(EntityActionInstance action) {
        return action.getPhase() == ActionPhase.PERFORM
                || super.isActionHeld(action);
    }

    // 1.16's client sent no press of a held action while the power held
    // another (ActionsOverlayGui.onActionClick): the press waits in the
    // input buffer until that hold ends.
    @Override
    public boolean isHoldAction() {
        return true;
    }

    // 1.16 started a hold-only action's cooldown when the hold stopped,
    // not when the key went down (see TimeAuraAction.onActionCleared).
    @Override
    public boolean shouldSetCooldownOnKeyPress(
            InputMethod inputMethod) {
        return false;
    }

    // A living being the aura may blink to and strike. Owner report F09: it
    // fired with no mob around, on the user's own Stand. 1.16 never chose
    // that Stand because its StandEntity.isAlliedTo counted a Stand as the
    // ally of its user and of the user's allies, which the core restored
    // (A2-ALLY). Armor stands (the core's mannequins too) are no beings, and
    // nothing that cannot be hurt or seen as an enemy (spectators,
    // invulnerable entities) draws it either.
    public static boolean isEnemy(
            LivingEntity user, LivingEntity target) {
        return target != user
                && target.isAlive()
                && !target.isAlliedTo(user)
                && !(target instanceof ArmorStand)
                && target.canBeSeenAsEnemy();
    }

    public static final class TimeAuraAction
            extends EntityActionInstance {
        public TimeAuraAction(EntityActionType ability) {
            super(ability);
        }

        // 1.16 Tpaura had no stamina condition: StandEntityTask took the
        // 150 at perform start and the 1 every perform tick, and the aura
        // went on whatever consumeStamina returned.
        @Override
        public void actionPerformStart() {
            LivingEntity user = getPowerUser();
            if (user == null) {
                stopAndSynchronize();
                return;
            }
            if (!level().isClientSide()) {
                StandAbilityStamina.consume(
                        ability,
                        StandPower.get(user),
                        START_STAMINA,
                        false);
            }
        }

        // However the aura ends (release, 1000 ticks, another Stand action,
        // the Stand leaving), the cooldown starts then, as 1.16
        // stopHeldAction did.
        @Override
        public void onActionCleared(EntityActionInstance newAction) {
            super.onActionCleared(newAction);
            LivingEntity user = getPowerUser();
            StandPower power =
                    user != null ? StandPower.get(user) : null;
            if (power != null
                    && !level().isClientSide()
                    && ability instanceof TimeAuraAbility aura) {
                aura.setCooldownOnUse(power);
            }
        }

        // Server ticks of the perform, which runs several action ticks a
        // tick where its user's Stand actions run faster (STAND_ACTIONS; Made
        // in Heaven's mode B owner): there the aura strikes at the world's
        // pace, but stamina regenerates per server tick, so the upkeep and
        // the 1000-tick hold count server ticks. -1: not counted yet.
        private long countedGameTime = Long.MIN_VALUE;
        private int performTicks = -1;
        // The strike goes by action ticks, the leap by server ticks: at mode B's pace it would throw the view about again.
        private int actionTicksToStrike;
        private int nextLeapPerformTick;

        // A copy that joins a perform already held past its action-tick
        // length cannot know the server's count: it waits for the server's
        // stop.
        private boolean countPerformTick() {
            long gameTime = level().getGameTime();
            if (gameTime == countedGameTime) {
                return false;
            }
            countedGameTime = gameTime;
            if (performTicks >= 0) {
                performTicks++;
            }
            else {
                performTicks = getPhaseTick() < getCurPhaseLength()
                        ? Mth.floor(getPhaseTick()) + 1
                        : Integer.MIN_VALUE / 2;
            }
            return true;
        }

        @Override
        protected boolean shouldHoldPhaseAtEnd() {
            return getPhase() == ActionPhase.PERFORM
                    && performTicks < HOLD_TICKS;
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM) {
                return;
            }
            boolean serverTick = countPerformTick();
            if (level().isClientSide() || getPowerUser() == null) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (serverTick) {
                StandAbilityStamina.consume(
                        ability,
                        StandPower.get(user),
                        TICK_STAMINA,
                        true);
            }
            strike(user);
            // Held past its action-tick length, the perform ends by the
            // server's count, which a client's copy may not share.
            if (performTicks >= HOLD_TICKS
                    && getPhaseTick() >= getCurPhaseLength()
                    && !isOver()) {
                stopAndSynchronize();
            }
        }

        private void strike(LivingEntity user) {
            user.addEffect(new MobEffectInstance(
                    // 1.16 Tpaura: field_76429_m = Resistance.
                    MobEffects.DAMAGE_RESISTANCE,
                    100,
                    2,
                    false,
                    false));
            if (actionTicksToStrike > 0) {
                actionTicksToStrike--;
                return;
            }
            float size = StandUserSize.stand(user).moveSizeScale();
            List<Entity> candidates = TargetContacts.candidates(
                    level(), user,
                    user.getBoundingBox()
                            .inflate(RANGE * size, 4.0D * size, RANGE * size)
                            .expandTowards(0.0D, 6.0D * size, 0.0D),
                    contact -> TargetContacts.owner(contact) instanceof LivingEntity target
                            && isEnemy(user, target)
                            && (contact == target || contact.isPickable()));
            // The picks of all the ticks up to the next strike fall now: with several enemies around, one pick would
            // leave the others unhurt that 1.16 reached in the meantime. Whoever was struck cannot be hurt twice.
            for (int pick = 0; pick < STRIKE_INTERVAL_TICKS && strikeOne(user, candidates, size); pick++) {
                actionTicksToStrike = STRIKE_INTERVAL_TICKS - 1;
            }
        }

        private boolean strikeOne(
                LivingEntity user, List<Entity> candidates, float size) {
            candidates.removeIf(contact -> !isEnemy(
                    user, (LivingEntity) TargetContacts.owner(contact)));
            candidates.sort(Comparator.comparing(contact ->
                    ((LivingEntity) TargetContacts.owner(contact))
                            .hasEffect(ModStatusEffects.BLEEDING)));
            List<TargetContact> enemies = TargetContacts.partContacts(
                    candidates, user.position(), (contact, owner) -> true);
            if (enemies.isEmpty()) {
                return false;
            }
            int unbled = 0;
            while (unbled < enemies.size()
                    && !((LivingEntity) enemies.get(unbled).owner()).hasEffect(
                            ModStatusEffects.BLEEDING)) {
                unbled++;
            }
            int poolSize = unbled > 0
                    ? unbled
                    : enemies.size();
            TargetContact target = enemies.get(
                    user.getRandom().nextInt(poolSize));
            if (performTicks >= nextLeapPerformTick
                    && teleportAroundTarget(level(), user, target.contact())) {
                nextLeapPerformTick = performTicks + STRIKE_INTERVAL_TICKS;
            }
            target.contact().hurt(
                    user.damageSources().mobAttack(user), 7.0F);
            applyBleeding((LivingEntity) target.owner());
            // The limb closest to the blink need not be the one closest to the user.
            for (TargetContact nearby : TargetContacts.partContacts(
                    candidates, target.contact().position(),
                    (contact, owner) -> owner != target.owner()
                            && contact.distanceToSqr(target.contact()) < 9.0D * size * size)) {
                nearby.contact().hurt(
                        user.damageSources().mobAttack(user), 5.0F);
                applyBleeding((LivingEntity) nearby.owner());
            }
            return true;
        }

        @Override
        public void onButtonStopHold() {
            stopAndSynchronize();
        }

        // 1.16 StandEntityAction.isCancelable: a hold-only task with no
        // recovery gave way to any other Stand action at once. isOfAbility,
        // not identity: a client's action holds the base-moveset instance of
        // its ability, not its user's own.
        @Override
        public boolean canBeCancelledInto(
                EntityActionType cancellingAbility) {
            return !isOfAbility(cancellingAbility);
        }

        // 1.16 tpaura (Tpaura) was a holdType(1000) Stand action
        @Override
        public boolean isHoldTypeStandAction() {
            return true;
        }

        private void stopAndSynchronize() {
            forceStop();
            if (!level().isClientSide()) {
                syncPhaseChanges();
            }
        }

        private static void applyBleeding(
                LivingEntity target) {
            if (!target.hasEffect(ModStatusEffects.BLEEDING)) {
                target.addEffect(new MobEffectInstance(
                        ModStatusEffects.BLEEDING,
                        500,
                        2,
                        false,
                        false));
            }
        }

        /** @return whether there was a place to leap to */
        private static boolean teleportAroundTarget(
                Level level,
                LivingEntity user,
                Entity target) {
            EntityDimensions size = user.getDimensions(user.getPose());
            Vec3 firstFree = null;
            int start = user.getRandom().nextInt(
                    TELEPORT_OFFSETS.length);
            for (int index = 0;
                    index < TELEPORT_OFFSETS.length;
                    index++) {
                Vec3 base = target.position().add(
                        TELEPORT_OFFSETS[
                                (start + index)
                                        % TELEPORT_OFFSETS.length]);
                for (int y = -1; y <= 2; y++) {
                    Vec3 candidate =
                            base.add(0.0D, y, 0.0D);
                    if (StandingPlaces.canStand(level, user, size, candidate, user.getY())) {
                        user.teleportTo(
                                candidate.x,
                                candidate.y,
                                candidate.z);
                        return true;
                    }
                    if (firstFree == null && StandingPlaces.freeWithoutLava(level, user, size, candidate, user.getY())) {
                        BlockPos floor = BlockPos.containing(candidate).below();
                        if (!level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) {
                            firstFree = candidate;
                        }
                    }
                }
            }
            if (firstFree == null) {
                return false;
            }
            user.teleportTo(firstFree.x, firstFree.y, firstFree.z);
            return true;
        }
    }
}
