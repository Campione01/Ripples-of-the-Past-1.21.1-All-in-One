package rotp.addons.spin.ability;

import javax.annotation.Nullable;

import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.common.IShearable;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.item.SteelBallItem;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinSkill;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.util.functions.StatusEffectUtil;

/**
 * Adapts the GPL-3.0 sbraddon 0.1.2 steel ball techniques to ROTP's actions and Spin Energy.
 */
public final class SpinTechniques {
    private static final float PUSH_REACH = 4.0F;
    private static final int PUSH_COOLDOWN = 60;
    private static final float SKIN_ENERGY_PER_TICK = 0.5F;
    private static final int SKIN_DURATION = 100;
    private static final int BLEEDING_DURATION_REDUCTION = 4;
    private static final int BLEEDING_INTENSITY_INTERVAL = 20;
    private static final float TOOL_ENERGY = 1.0F;

    private SpinTechniques() {}

    public enum BallTechnique {
        NONE(null, 1.0F, 1.0F),
        DISARM(SpinSkill.THROW_DISARMING_BALL, 0.5F, 2.0F),
        REDIRECT(SpinSkill.THROW_REDIRECTING_BALL, 1.0F, 2.0F),
        SCAN(SpinSkill.THROW_SCANNING_BALL, 0.0F, 2.0F),
        VIBRATION(SpinSkill.VIBRATION_SENSE, 0.0F, 2.0F);

        @Nullable private final SpinSkill skill;
        private final float damageMultiplier;
        private final float energyMultiplier;

        BallTechnique(@Nullable SpinSkill skill, float damageMultiplier, float energyMultiplier) {
            this.skill = skill;
            this.damageMultiplier = damageMultiplier;
            this.energyMultiplier = energyMultiplier;
        }

        public boolean isSensing() { return this == SCAN || this == VIBRATION; }
        public float damageMultiplier() { return damageMultiplier; }
        public float energyMultiplier() { return energyMultiplier; }

        public boolean isAvailable(LivingEntity user) {
            return skill == null || hasSkill(user, skill);
        }
    }

    public static final class Push extends SpinActionAbility {
        public Push(AbilityType<?> type, AbilityId id) {
            super(type, id, 1, PushAction::new);
            setDefaultPhaseLength(ActionPhase.WINDUP, 4);
            setDefaultPhaseLength(ActionPhase.PERFORM, 2);
            setDefaultPhaseLength(ActionPhase.RECOVERY, 20);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            ConditionCheck check = super.checkSpecificConditions(context);
            if (!check.isPositive()) return check;
            LivingEntity user = context.getUser();
            return pushTarget(user, LivingComponentAction.getAimTarget(user)) == null
                    ? ConditionCheck.NEGATIVE : ConditionCheck.POSITIVE;
        }
    }

    private static final class PushAction extends EntityActionInstance {
        private PushAction(EntityActionType type) { super(type); }

        @Override
        public void onActionSet(EntityActionInstance previousAction) {
            if (getPowerUser() != null) captureActionTargetFromAim(getPowerUser());
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel server) || !(ability instanceof Push push)) return;
            LivingEntity user = getPowerUser();
            if (user == null || !hasSkill(user, SpinSkill.SPIN_PUSH)) return;
            LivingEntity target = pushTarget(user, getActionTargetSnapshot(server));
            if (target == null) return;
            target.stopRiding();
            target.knockback(2.0D, user.getX() - target.getX(), user.getZ() - target.getZ());
            target.hurtMarked = true;
            if (hasSkill(user, SpinSkill.SPIN_ROTATE_ENEMY)) SpinTechniqueEffects.rotate(target);
            push.beginCooldown(user, PUSH_COOLDOWN);
            user.swing(InteractionHand.MAIN_HAND, true);
            server.sendParticles(ParticleTypes.POOF, target.getX(), target.getY(0.5D), target.getZ(),
                    8, 0.25D, 0.35D, 0.25D, 0.08D);
            server.playSound(null, target, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    @Nullable
    private static LivingEntity pushTarget(LivingEntity user, @Nullable ActionTarget aim) {
        if (aim == null || aim.getType() != ActionTarget.TargetType.ENTITY
                || !HitResultUtil.isTargetWithinRange(aim, user, user.level(), 0.0D, PUSH_REACH)) return null;
        return aim.getMainEntity() instanceof LivingEntity target && validTarget(user, target)
                && (user.level().isClientSide() || user.hasLineOfSight(target)) ? target : null;
    }

    private static boolean validTarget(LivingEntity user, LivingEntity target) {
        return user.isAlive() && target.isAlive() && target.level() == user.level() && target != user
                && !target.isSpectator() && !target.isInvulnerable() && !(target instanceof ArmorStand || target instanceof StandEntity)
                && (!(user instanceof Player attacker && target instanceof Player victim) || attacker.canHarmPlayer(victim));
    }

    public static final class TightenSkin extends SpinActionAbility {
        public TightenSkin(AbilityType<?> type, AbilityId id) {
            super(type, id, 1, TightenSkinAction::new);
            setButtonHoldPhase(ActionPhase.PERFORM);
            setDefaultPhaseLength(ActionPhase.WINDUP, 1);
            setDefaultPhaseLength(ActionPhase.PERFORM, SKIN_DURATION);
            setDefaultPhaseLength(ActionPhase.RECOVERY, 5);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            ConditionCheck check = super.checkSpecificConditions(context);
            return check.isPositive() ? ready(context.getUser()) : check;
        }

        private static ConditionCheck ready(LivingEntity user) {
            if (!(user instanceof Player player) || player.isSpectator()) return ConditionCheck.NEGATIVE;
            if (SteelBallItem.handWithBall(player, false) == null) {
                return ConditionCheck.createNegative("rotp_spin.no_steel_ball_in_hand");
            }
            return hasEnergy(user, SKIN_ENERGY_PER_TICK) ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("no_energy_spin");
        }
    }

    static boolean isSkinTightened(LivingEntity user) {
        return LivingComponentAction.getCurEntityAction(user, PowerClass.PLAYER_POWER) instanceof TightenSkinAction action
                && !action.isOver() && action.getPhase() != ActionPhase.RECOVERY
                && user instanceof Player player && SteelBallItem.handWithBall(player, false) != null
                && hasSkill(user, SpinSkill.TIGHTEN_SKIN);
    }

    private static final class TightenSkinAction extends EntityActionInstance {
        private int treatmentTicks;

        private TightenSkinAction(EntityActionType type) { super(type); }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM || getPowerUser() == null) return;
            LivingEntity user = getPowerUser();
            if (level() instanceof ServerLevel server) {
                if (!hasSkill(user, SpinSkill.TIGHTEN_SKIN)
                        || !TightenSkin.ready(user).isPositive() || !SpinData.consumeEnergy(user, SKIN_ENERGY_PER_TICK)) {
                    onButtonStopHold();
                    return;
                }
                if (++treatmentTicks % 5 == 1) {
                    server.sendParticles(ParticleTypes.ENCHANTED_HIT, user.getX(), user.getY(0.55D), user.getZ(),
                            6, 0.35D, 0.4D, 0.35D, 0.07D);
                }
                if (!removeBleeding(user, user)) {
                    MobEffectInstance bleeding = user.getEffect(ModStatusEffects.BLEEDING);
                    if (bleeding != null) {
                        int intensity = treatmentTicks % BLEEDING_INTENSITY_INTERVAL == 0 && bleeding.getAmplifier() > 0 ? 1 : 0;
                        StatusEffectUtil.reduceEffect(user, ModStatusEffects.BLEEDING, BLEEDING_DURATION_REDUCTION, intensity);
                    }
                }
            }
            user.setDeltaMovement(user.getDeltaMovement().multiply(0.0D, 1.0D, 0.0D));
        }

        @Override
        public void onButtonStopHold() {
            if (getPhase() != ActionPhase.RECOVERY) {
                setPhaseStart(ActionPhase.RECOVERY);
                syncPhaseChanges();
            }
        }
    }

    /** The learned hemostasis upgrade applies during an actual treatment pulse. */
    public static boolean removeBleeding(LivingEntity healer, LivingEntity patient) {
        return !healer.level().isClientSide() && hasSkill(healer, SpinSkill.BLEEDING_REMOVAL)
                && patient.removeEffect(ModStatusEffects.BLEEDING);
    }

    public static final class SpecialThrow extends SpinActionAbility {
        private final BallTechnique technique;

        public SpecialThrow(AbilityType<?> type, AbilityId id, BallTechnique technique) {
            super(type, id, 1, SpecialThrowAction::new);
            this.technique = technique;
            setDefaultPhaseLength(ActionPhase.WINDUP, 5);
            setDefaultPhaseLength(ActionPhase.PERFORM, 1);
            setDefaultPhaseLength(ActionPhase.RECOVERY, 5);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            ConditionCheck check = super.checkSpecificConditions(context);
            return check.isPositive() ? ready(context.getUser()) : check;
        }

        private ConditionCheck ready(LivingEntity user) {
            if (!(user instanceof Player player) || player.isSpectator()) return ConditionCheck.NEGATIVE;
            InteractionHand hand = SteelBallItem.handWithBall(player, false);
            if (hand == null) return ConditionCheck.createNegative("rotp_spin.no_steel_ball_in_hand");
            if (player.getCooldowns().isOnCooldown(player.getItemInHand(hand).getItem())) return ConditionCheck.NEGATIVE;
            float cost = user.level().isClientSide() ? SpinData.of(user).map(SpinData::displayCost)
                    .orElseGet(() -> SpinConfig.BALL_SPIN_COST.get().floatValue()) : SpinConfig.BALL_SPIN_COST.get().floatValue();
            return hasEnergy(user, cost * technique.energyMultiplier())
                    ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("no_energy_spin");
        }
    }

    private static final class SpecialThrowAction extends EntityActionInstance {
        private SpecialThrowAction(EntityActionType type) { super(type); }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel server) || !(getPowerUser() instanceof ServerPlayer player)
                    || !(ability instanceof SpecialThrow action) || !action.technique.isAvailable(player)
                    || !action.ready(player).isPositive()) return;
            InteractionHand hand = SteelBallItem.handWithBall(player, false);
            if (hand != null && SteelBallItem.throwFromHand(server, player, hand, 0.0D, action.technique)) {
                player.swing(hand, true);
            }
        }
    }

    /** Invoke only after a damaging native steel ball collision has been accepted. */
    public static boolean onBallHit(BallTechnique technique, LivingEntity owner, LivingEntity target) {
        if (!(owner.level() instanceof ServerLevel server) || !validTarget(owner, target) || !technique.isAvailable(owner)) return false;
        return switch (technique) {
            case DISARM -> disarm(server, owner, target);
            case REDIRECT -> SpinTechniqueEffects.markRedirected(target);
            default -> false;
        };
    }

    private static boolean disarm(ServerLevel level, LivingEntity owner, LivingEntity target) {
        boolean holdsSomething = !target.getMainHandItem().isEmpty() || !target.getOffhandItem().isEmpty();
        // The ball flies outside the ability that threw it, so the question names it.
        if (holdsSomething && PowerEffectImmunity.isImmune(target, owner, PowerClass.PLAYER_POWER,
                SpinAddon.id(SpinAddon.DISARM_NAME), PowerEffectImmunity.Kind.INVENTORY)) return false;
        boolean dropped = false;
        target.stopUsingItem();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = target.getItemInHand(hand);
            if (held.isEmpty()) continue;
            ItemEntity drop = new ItemEntity(level, target.getX(), target.getY() + 0.1D, target.getZ(), held.copy());
            drop.setPickUpDelay(40);
            target.setItemInHand(hand, ItemStack.EMPTY);
            if (!level.addFreshEntity(drop)) {
                target.setItemInHand(hand, held);
                continue;
            }
            dropped = true;
        }
        if (dropped && target instanceof Mob mob) mob.setCanPickUpLoot(true);
        return dropped;
    }

    public static boolean isBallToolAction(ItemAbility action) {
        return action == ItemAbilities.AXE_STRIP || action == ItemAbilities.AXE_SCRAPE || action == ItemAbilities.AXE_WAX_OFF;
    }

    public static boolean prefersOffhandShield(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && player.getOffhandItem().is(Items.SHIELD)
                && !player.isSecondaryUseActive() && hasSkill(player, SpinSkill.UNEXPECTED_USAGES);
    }

    public static InteractionResult shearWithBall(ItemStack ball, Player player, LivingEntity target) {
        if (!canUseBallAsTool(player) || !(target instanceof IShearable shearable)) return InteractionResult.PASS;
        Level level = target.level();
        BlockPos pos = target.blockPosition();
        if (!shearable.isShearable(player, ball, level, pos)) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            if (!SpinData.consumeEnergy(player, TOOL_ENERGY)) return InteractionResult.PASS;
            for (ItemStack drop : shearable.onSheared(player, ball, level, pos)) {
                shearable.spawnShearedDrop(level, pos, drop);
            }
            target.gameEvent(GameEvent.SHEAR, player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    public static InteractionResult useBallOnBlock(UseOnContext context) {
        Player player = context.getPlayer();
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (player == null || !canUseBallAsTool(player) || prefersOffhandShield(player, context.getHand())
                || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand())) {
            return InteractionResult.PASS;
        }
        BlockState state = level.getBlockState(pos);
        for (BallToolUse use : BallToolUse.values()) {
            BlockState replacement = state.getToolModifiedState(context, use.action, level.isClientSide());
            if (replacement == null || replacement == state) continue;
            if (!level.isClientSide()) {
                if (!level.setBlock(pos, replacement, Block.UPDATE_ALL_IMMEDIATE)) return InteractionResult.PASS;
                SpinData.consumeEnergy(player, TOOL_ENERGY);
                if (player instanceof ServerPlayer serverPlayer) {
                    CriteriaTriggers.ITEM_USED_ON_BLOCK.trigger(serverPlayer, pos, context.getItemInHand());
                }
                level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, replacement));
                level.playSound(null, pos, use.sound, SoundSource.BLOCKS, 1.0F, 1.0F);
                if (use.particleEvent != 0) level.levelEvent(null, use.particleEvent, pos, 0);
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
        return InteractionResult.PASS;
    }

    private static boolean canUseBallAsTool(Player player) {
        return !player.isSpectator() && hasSkill(player, SpinSkill.UNEXPECTED_USAGES) && SpinData.hasEnergy(player, TOOL_ENERGY);
    }

    private static boolean hasSkill(LivingEntity user, SpinSkill skill) {
        return SpinData.of(user).map(data -> data.hasSkill(user, skill)).orElse(false);
    }

    private enum BallToolUse {
        STRIP(ItemAbilities.AXE_STRIP, SoundEvents.AXE_STRIP, 0),
        SCRAPE(ItemAbilities.AXE_SCRAPE, SoundEvents.AXE_SCRAPE, 3005),
        REMOVE_WAX(ItemAbilities.AXE_WAX_OFF, SoundEvents.AXE_WAX_OFF, 3004);

        private final ItemAbility action;
        private final SoundEvent sound;
        private final int particleEvent;

        BallToolUse(ItemAbility action, SoundEvent sound, int particleEvent) {
            this.action = action;
            this.sound = sound;
            this.particleEvent = particleEvent;
        }
    }
}
