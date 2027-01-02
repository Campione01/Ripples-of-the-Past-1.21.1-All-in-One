package rotp.addons.softandwet.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetClips;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetPopTargeting;
import rotp.addons.softandwet.SoftAndWetSelection;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.addons.softandwet.ladder.BubbleLadders;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.addons.softandwet.shooting.ShootingPlace;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.power.AbilityIconCanvas;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.subsystems.target.ActionTargetRange;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

public final class BubbleActionAbility extends StandEntityAbility {
    /** Where the Stand stands for the moves without a shot, and where every shot starts. */
    private static final double FRONT_BLOCKS = 0.5;

    private final Move move;

    public BubbleActionAbility(AbilityType<?> type, AbilityId abilityId, Move move) {
        super(type, abilityId, Action::new);
        this.move = move;
        autoSummonMode = AutoSummonMode.DISABLED;
        useAbilityTypeResourceNamespace();
        partsRequired(StandPart.ARMS);
        resolveLevelToUnlock(move.resolve);
        isSubAbility = move.replaces != null;
        setDefaultPhaseLength(ActionPhase.WINDUP, move.windup);
        setDefaultPhaseLength(ActionPhase.PERFORM, move.perform);
        setDefaultPhaseLength(ActionPhase.RECOVERY, move.recovery);
        if (move.held) {
            setButtonHoldPhase(ActionPhase.PERFORM);
        }
        if (move == Move.PLUNDER_SPREAD) {
            standUserWalkSpeed(PLUNDER_SPREAD_WALK);
        }
        // the two on SHIFT: 1.16 let a SHIFT variation shout while its user sneaks
        if (move == Move.PLUNDER_SPREAD || move == Move.CHARGED_BOMB) {
            setPlaysVoiceLineOnSneak();
        }
    }

    @Override
    public Ability replaceWithSubAbility(Power<?> context, AvailableAbilities abilities) {
        if (move.replaces != null && abilities != null && Shooting.isOn(context.getUser())) {
            abilities.replaceOtherAbilityWith(context, move.replaces, this);
        }
        return null;
    }

    @Override
    public String getSpriteName(Power<?> context) {
        return move == Move.PLUNDER && context != null && context.getUser() != null
                ? "plunder_" + SoftAndWetSelection.selectedKind(context.getUser()).name().toLowerCase(java.util.Locale.ROOT)
                : super.getSpriteName(context);
    }

    @Override
    public void drawAbilityIcon(Power<?> context, AbilityIconCanvas canvas) {
        Runnable icon = () -> super.drawAbilityIcon(context, canvas);
        if (move == Move.PLUNDER_SPREAD && context instanceof StandPower power) {
            canvas.cooling(power.getAbilityCooldownRatio(BubbleVolleyAbility.SPREAD_RECHARGE, 0), icon);
            return;
        }
        icon.run();
    }

    @Override
    public Component getName(Power<?> context) {
        return move == Move.PLUNDER && context != null && context.getUser() != null
                ? Component.translatable(
                        "rotp_sw.plunder." + SoftAndWetSelection.selectedKind(context.getUser()).name().toLowerCase(java.util.Locale.ROOT))
                : super.getName(context);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return SoftAndWetClips.forAbility(move.id);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return move.isShot() ? move.cost * Shooting.price(context.getUser()) : move.cost;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        if (!(context instanceof StandPower power) || !power.isSummoned()
                || !SoftAndWetAddon.hasSoftAndWet(power.getUser())) {
            return ConditionCheck.NEGATIVE;
        }
        if (move == Move.PLUNDER_SPREAD && BubbleVolleyAbility.hasSpread(power.getUser())) {
            return ConditionCheck.POSITIVE;
        }
        ConditionCheck ready = readiness(power.getUser());
        return ready.isPositive() ? StandAbilityStamina.check(this, power, getStaminaCost(power), move.held) : ready;
    }

    private ConditionCheck readiness(LivingEntity user) {
        return switch (move) {
            case PLUNDER_SPREAD -> ConditionCheck.noMessage(BubbleVolleyAbility.spreadReady(user));
            case EXPLOSIVE_BUBBLE, RAPID_FIRE, CHARGED_BOMB -> shootingReadiness(user);
            case ITEM_BUBBLE -> {
                ConditionCheck shooting = shootingReadiness(user);
                yield !shooting.isPositive() || Shooting.canItemBubble(user) ? shooting : refusal("no_item");
            }
            case GO_BEYOND -> Shooting.canGoBeyond(user) ? ConditionCheck.POSITIVE
                    : refusal(Shooting.hasExplosiveSpin(user) ? "no_target" : "no_spin");
            case WATER_SHIELD -> Shooting.waterShieldCooldown(user) > 0 ? ConditionCheck.POSITIVE : refusal("no_water");
            case ENCASE_FLOAT -> Encasement.isEncased(user) ? ConditionCheck.POSITIVE : refusal("not_encased");
            default -> ConditionCheck.POSITIVE;
        };
    }

    private static ConditionCheck shootingReadiness(LivingEntity user) {
        return Shooting.isOn(user) ? ConditionCheck.noMessage(Shooting.canShoot(user)) : refusal("shooting_off");
    }

    private static ConditionCheck refusal(String key) {
        return ConditionCheck.createNegative("soft_and_wet_" + key);
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
            InputMethod method, float time, BufferingState bufferingState) {
        if (!level.isClientSide() && move == Move.PLUNDER_SPREAD && BubbleVolleyAbility.hasSpread(user)) {
            BubbleVolleyAbility.popSpread(user);
            var stand = StandPower.get(user).getSummonedStandEntity();
            var current = stand != null ? rotp.core.powersystem.entityaction.LivingComponentAction.getCurEntityAction(stand) : null;
            if (current instanceof Action action && action.ability == this) {
                action.finishSpread = true;
            }
            bufferingState.isActionSuccess = true;
            return null;
        }
        return super.onKeyPress(level, user, extraClientInput, method, time, bufferingState);
    }

    public enum Move {
        PLUNDER("plunder", -1, 3, 2, 10, PLUNDER_COST, PLUNDER_COOLDOWN, false, null),
        PLUNDER_SPREAD("plunder_spread", 2, 0, PLUNDER_SPREAD_TICKS, 10, PLUNDER_SPREAD_COST, 0, false, null),
        PLUNDER_REDIRECT("plunder_redirect", 1, 0, 1, 0, PLUNDER_REDIRECT_COST, 0, true, null),
        SHOOTING_MODE("shooting_mode", 3, 0, 6, 0, 0, SHOOTING_MODE_COOLDOWN, false, null),
        CHARGED_BOMB("charged_bomb", 3, CHARGED_BOMB_WINDUP, 2, 12, CHARGED_BOMB_STAMINA, CHARGED_BOMB_COOLDOWN, false, null),
        GO_BEYOND("go_beyond", 4, GO_BEYOND_WINDUP, 2, 20, GO_BEYOND_STAMINA, 0, false, null),
        WATER_SHIELD("water_shield", 2, 0, WATER_SHIELD_TICKS, 0, WATER_SHIELD_STAMINA, 0, false, null),
        ENCASEMENT_BUBBLE("encasement_bubble", 1, 6, 2, 10, ENCASE_COST, ENCASE_COOLDOWN, false, null),
        ENCASE_FLOAT("encase_float", 1, 0, 1, 0, 0, 0, true, null),
        ENCASE_SELF("encase_self", 1, 0, 6, 6, ENCASE_SELF_COST, ENCASE_COOLDOWN, false, null),
        BUBBLE_LADDER("bubble_ladder", 1, 0, LADDER_STEPS * LADDER_INTERVAL, 8, LADDER_COST, LADDER_COOLDOWN, false, null),
        EXPLOSIVE_BUBBLE("explosive_bubble", 3, 0, 2, 2, EXPLOSIVE_BUBBLE_STAMINA, 0, false, "punch"),
        RAPID_FIRE("rapid_fire", 3, 0, 1, 2, EXPLOSIVE_BUBBLE_STAMINA, 0, true, "barrage"),
        ITEM_BUBBLE("item_bubble", 3, 4, 2, 8, ITEM_BUBBLE_STAMINA, ITEM_BUBBLE_COOLDOWN, false, "heavy_punch");

        public final String id;
        public final int resolve;
        public final String replaces;
        final int windup, perform, recovery, cost, cooldown;
        final boolean held;

        Move(String id, int resolve, int windup, int perform, int recovery,
                int cost, int cooldown, boolean held, String replaces) {
            this.id = id;
            this.resolve = resolve;
            this.windup = windup;
            this.perform = perform;
            this.recovery = recovery;
            this.cost = cost;
            this.cooldown = cooldown;
            this.held = held;
            this.replaces = replaces;
        }

        /** The shots of shooting mode, which strain the user. */
        boolean isShot() {
            return switch (this) {
                case EXPLOSIVE_BUBBLE, RAPID_FIRE, CHARGED_BOMB, ITEM_BUBBLE -> true;
                default -> false;
            };
        }

        /** The moves that send bubbles where the user looks, and the one into and out of shooting mode. */
        boolean standsAside() {
            return isShot() || this == PLUNDER || this == PLUNDER_SPREAD || this == GO_BEYOND || this == SHOOTING_MODE;
        }
    }

    private static final class Action extends EntityActionInstance {
        private boolean started;
        private boolean finishSpread;
        private int emitted;
        private PlunderKind spreadingKind;
        private BubbleLadders.Trail ladderTrail;

        private Action(EntityActionType type) {
            super(type);
        }

        private BubbleActionAbility bubbleAbility() {
            return (BubbleActionAbility) ability;
        }

        @Override
        public boolean refusesOwnAbilityPressedAgain() {
            return bubbleAbility().move != Move.PLUNDER_SPREAD && super.refusesOwnAbilityPressedAgain();
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            if (bubbleAbility().move.standsAside()) {
                setStandOffset(-ShootingPlace.RIGHT_BLOCKS, ShootingPlace.FRONT_BLOCKS,
                        StandOffsetFromUser.Rotations.HEAD, false);
            } else {
                setStandOffset(0, FRONT_BLOCKS, StandOffsetFromUser.Rotations.HEAD, false);
            }
        }

        @Override
        public void onButtonStopHold() {
            Move move = bubbleAbility().move;
            if (move == Move.ENCASE_FLOAT && getPowerUser() != null) {
                Encasement.stopLift(getPowerUser());
            }
            if (move.held) {
                startRecovery();
            }
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM || !(level() instanceof ServerLevel level)) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (user == null || !SoftAndWetAddon.hasSoftAndWet(user)) {
                startRecovery();
                return;
            }
            StandPower power = StandPower.get(user);
            BubbleActionAbility ability = bubbleAbility();
            Move move = ability.move;
            if (move.held) {
                tickHeld(level, user, power, ability);
                return;
            }
            if (!started) {
                started = true;
                boolean ready = move == Move.GO_BEYOND || ability.readiness(user).isPositive();
                float cost = ability.getStaminaCost(power);
                if (!ready || !StandAbilityStamina.canPay(ability, power, cost, false)) {
                    startRecovery();
                    return;
                }
                if (!start(user, power, ability, cost)) {
                    startRecovery();
                    return;
                }
            }
            if (move == Move.PLUNDER_SPREAD) {
                if (finishSpread) {
                    startRecovery();
                } else if (emitted < PLUNDER_SPREAD_COUNT && getPhaseTick() >= emitted * PLUNDER_SPREAD_INTERVAL) {
                    spread(user);
                    emitted++;
                }
            } else if (move == Move.BUBBLE_LADDER
                    && emitted < LADDER_STEPS && getPhaseTick() >= emitted * LADDER_INTERVAL) {
                BubbleLadders.place(user, ladderTrail, emitted++);
            }
        }

        /** A Stand beside its user shoots from the height of its eyes, but before the user, where the aim runs. */
        private Vec3 origin(LivingEntity user) {
            LivingEntity performer = getPerformer();
            Vec3 eyes = performer.getEyePosition();
            if (performer instanceof StandEntity stand && stand.isFollowingUser() && !stand.isArmsOnlyMode()) {
                Vec3 beforeUser = new PlaceBeforeUser(stand).getPosition(user);
                eyes = eyes.add(stand.collideNextPos(beforeUser).subtract(stand.position()));
            }
            return eyes.add(ActionTargetRange.standLooker(user).getLookAngle().scale(0.45));
        }

        private boolean start(LivingEntity user, StandPower power, BubbleActionAbility ability, float cost) {
            Move move = ability.move;
            Vec3 origin = origin(user);
            int cooldown = move.cooldown;
            boolean firstShot = move.isShot() && !Shooting.isStrained(user);
            boolean applied = switch (move) {
                case PLUNDER -> BubbleVolleyAbility.spawn(user, origin, ActionTargetRange.standLooker(user).getLookAngle(),
                        SoftAndWetSelection.selectedKind(user), false);
                case PLUNDER_SPREAD -> {
                    spreadingKind = SoftAndWetSelection.selectedKind(user);
                    BubbleVolleyAbility.startSpreadCooldown(user);
                    yield true;
                }
                case SHOOTING_MODE -> Shooting.toggle(user);
                case EXPLOSIVE_BUBBLE -> Shooting.fire(user, origin);
                case CHARGED_BOMB -> Shooting.chargedBomb(user, origin);
                case ITEM_BUBBLE -> Shooting.itemBubble(user, origin);
                case GO_BEYOND -> {
                    cooldown = SoftAndWetConfig.goBeyondCooldown();
                    yield Shooting.goBeyond(user);
                }
                case WATER_SHIELD -> {
                    cooldown = Shooting.waterShield(user);
                    yield cooldown > 0;
                }
                case ENCASEMENT_BUBBLE -> Encasement.place(user) != null;
                case ENCASE_SELF -> Encasement.encaseSelf(user);
                case BUBBLE_LADDER -> {
                    ladderTrail = BubbleLadders.Trail.start(user);
                    yield true;
                }
                default -> false;
            };
            if (applied) {
                StandAbilityStamina.consume((Ability) ability, power, cost, false);
                if (cooldown > 0) {
                    power.setAbilityCooldown(move.id, cooldown);
                }
                if (firstShot || move == Move.PLUNDER) {
                    shout(user);
                }
            }
            return applied;
        }

        // 1.16: .shout(JOSUKE_BUBBLE_SHOOT) on every bubble move
        private void shout(LivingEntity user) {
            bubbleAbility().sayShout(user, SoftAndWetAddon.JOSUKE_BUBBLE_SHOOT);
        }

        private void tickHeld(ServerLevel level, LivingEntity user, StandPower power, BubbleActionAbility ability) {
            float cost = ability.getStaminaCost(power);
            if (!ability.readiness(user).isPositive() || !StandAbilityStamina.canPay(ability, power, cost, true)) {
                startRecovery();
                return;
            }
            switch (ability.move) {
                case RAPID_FIRE -> {
                    boolean firstShot = !Shooting.isStrained(user);
                    if (Shooting.fire(user, origin(user))) {
                        StandAbilityStamina.consume((Ability) ability, power, cost, true);
                        if (firstShot) {
                            shout(user);
                        }
                    }
                }
                case PLUNDER_REDIRECT -> {
                    Vec3 point = aimPoint(user);
                    BubbleVolleyAbility.owned(level, user.getUUID()).forEach(bubble -> bubble.redirect(point));
                    StandAbilityStamina.consume((Ability) ability, power, cost, true);
                }
                case ENCASE_FLOAT -> Encasement.lift(user);
                default -> { }
            }
        }

        private void spread(LivingEntity user) {
            var random = user.getRandom();
            LivingEntity looker = ActionTargetRange.standLooker(user);
            float yaw = looker.getYRot() + (random.nextFloat() - 0.5F) * PLUNDER_SPREAD_APERTURE;
            float pitch = -PLUNDER_SPREAD_PITCH_MIN
                    - random.nextFloat() * (PLUNDER_SPREAD_PITCH_MAX - PLUNDER_SPREAD_PITCH_MIN);
            boolean released = BubbleVolleyAbility.spawn(user, looker.getEyePosition(),
                    Vec3.directionFromRotation(new Vec2(pitch, yaw)), spreadingKind, true);
            if (released && emitted == 0) {
                shout(user);
            }
        }
    }

    /** The place of the moves without a shot, by the core's arithmetic, for a Stand that stands elsewhere. */
    private static final class PlaceBeforeUser extends StandOffsetFromUser {
        private PlaceBeforeUser(StandEntity stand) {
            super(stand, stand.offsetFromUser.idleOffset, stand.offsetFromUser.idleRotations);
            grabOffset(stand.offsetFromUser.grabIdleOffset);
            setOffset(new Vec3(0, stand.Y_OFFSET, FRONT_BLOCKS), Rotations.HEAD, false);
        }

        // For a Stand that has its user already, the core's constructor asks for the place before any offset is set.
        @Override
        public Vec3 getAbsoluteOffset(LivingEntity user, boolean lerp) {
            return getRelativeOffset() == null ? Vec3.ZERO : super.getAbsoluteOffset(user, lerp);
        }
    }

    private static Vec3 aimPoint(LivingEntity user) {
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 eyes = looker.getEyePosition();
        Vec3 end = eyes.add(looker.getLookAngle().scale(SoftAndWetPopTargeting.range(user)));
        Vec3 stop = user.level().clip(new ClipContext(
                eyes, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user)).getLocation();
        return TargetContacts.projectileRay(user.level(), user, eyes, stop,
                looker.getBoundingBox().expandTowards(stop.subtract(eyes)).inflate(1), 0.3F,
                (contact, body) -> body instanceof LivingEntity && body != looker
                        && !PerceptionBlockers.isBlocked(user, body))
                // The aim margin exceeds the bubble's contact radius. Steer into the target.
                .map(hit -> hit.contact() == hit.owner() ? hit.contact().position()
                        : hit.contact().getBoundingBox().getCenter()).orElse(stop);
    }
}
