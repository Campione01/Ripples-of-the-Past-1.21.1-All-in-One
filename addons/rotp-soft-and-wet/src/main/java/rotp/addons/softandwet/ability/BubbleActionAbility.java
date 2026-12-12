package rotp.addons.softandwet.ability;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetClips;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetSelection;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.addons.softandwet.ladder.BubbleLadders;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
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
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

public final class BubbleActionAbility extends StandEntityAbility {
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
    public void renderAbilityIcon(Power<?> context, GuiGraphics graphics, TextureAtlasSprite sprite, float x, float y, int color) {
        super.renderAbilityIcon(context, graphics, sprite, x, y, color);
        if (move == Move.PLUNDER_SPREAD && context instanceof StandPower power) {
            PowerHudControlsElement.renderCooldownFill(graphics, x - 3, y - 3,
                    power.getAbilityCooldownRatio(BubbleVolleyAbility.SPREAD_RECHARGE, 0));
        }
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
        return move.cost;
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
        return ready.isPositive() ? StandAbilityStamina.check(power, move.cost) : ready;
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
        if (Shooting.canShoot(user)) {
            return ConditionCheck.POSITIVE;
        }
        if (!Shooting.isOn(user)) {
            return refusal("shooting_off");
        }
        Shooting.State state = Shooting.state(user);
        return state != null && state.overheated() ? refusal("overheated") : ConditionCheck.NEGATIVE;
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
            setStandOffset(0, 0.5, StandOffsetFromUser.Rotations.HEAD, false);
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
                if (!ready || !StandAbilityStamina.canPay(power, move.cost)) {
                    startRecovery();
                    return;
                }
                if (!start(user, power, ability)) {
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

        private Vec3 origin(LivingEntity user) {
            return getPerformer().getEyePosition().add(user.getLookAngle().scale(0.45));
        }

        private boolean start(LivingEntity user, StandPower power, BubbleActionAbility ability) {
            Move move = ability.move;
            Vec3 origin = origin(user);
            int cooldown = move.cooldown;
            boolean applied = switch (move) {
                case PLUNDER -> BubbleVolleyAbility.spawn(user, origin, user.getLookAngle(),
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
                StandAbilityStamina.consume((Ability) ability, power, move.cost, false);
                if (cooldown > 0) {
                    power.setAbilityCooldown(move.id, cooldown);
                }
            }
            return applied;
        }

        private void tickHeld(ServerLevel level, LivingEntity user, StandPower power, BubbleActionAbility ability) {
            if (!ability.readiness(user).isPositive() || !StandAbilityStamina.canPay(power, ability.move.cost)) {
                startRecovery();
                return;
            }
            switch (ability.move) {
                case RAPID_FIRE -> {
                    if (Shooting.fire(user, origin(user))) {
                        StandAbilityStamina.consume((Ability) ability, power, EXPLOSIVE_BUBBLE_STAMINA, true);
                    }
                }
                case PLUNDER_REDIRECT -> {
                    Vec3 point = aimPoint(user);
                    BubbleVolleyAbility.owned(level, user.getUUID()).forEach(bubble -> bubble.redirect(point));
                    StandAbilityStamina.consume((Ability) ability, power, PLUNDER_REDIRECT_COST, true);
                }
                case ENCASE_FLOAT -> Encasement.lift(user);
                default -> { }
            }
        }

        private void spread(LivingEntity user) {
            var random = user.getRandom();
            float yaw = user.getYRot() + (random.nextFloat() - 0.5F) * PLUNDER_SPREAD_APERTURE;
            float pitch = -PLUNDER_SPREAD_PITCH_MIN
                    - random.nextFloat() * (PLUNDER_SPREAD_PITCH_MAX - PLUNDER_SPREAD_PITCH_MIN);
            BubbleVolleyAbility.spawn(user, user.getEyePosition(), Vec3.directionFromRotation(new Vec2(pitch, yaw)),
                    spreadingKind, true);
        }
    }

    private static Vec3 aimPoint(LivingEntity user) {
        Vec3 eyes = user.getEyePosition();
        Vec3 end = eyes.add(user.getLookAngle().scale(BUBBLE_CONTROL_RANGE));
        Vec3 stop = user.level().clip(new ClipContext(
                eyes, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(user.level(), user, eyes, stop,
                user.getBoundingBox().expandTowards(stop.subtract(eyes)).inflate(1),
                entity -> entity instanceof LivingEntity && !PerceptionBlockers.isBlocked(user, entity));
        return hit == null ? stop : hit.getLocation();
    }
}
