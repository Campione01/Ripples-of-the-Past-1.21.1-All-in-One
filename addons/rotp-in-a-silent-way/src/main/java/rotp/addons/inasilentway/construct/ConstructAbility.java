package rotp.addons.inasilentway.construct;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.inasilentway.ImbueUnderMouse;
import rotp.addons.inasilentway.SoundBank;
import rotp.addons.inasilentway.SoundKind;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.world.FinishedChunks;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** The Stand performs the slash. The released sound belongs to the user, independently of the body. */
final class ConstructAbility extends StandEntityAbility {
    enum Mode {
        // Forming the construct and releasing the learned sound are paid together.
        DEFLECT(15, 80),
        PLATFORM(10, 40),
        HOMUNCULUS(25, 120);

        final int shapingCost;
        final int cooldown;

        Mode(int shapingCost, int cooldown) {
            this.shapingCost = shapingCost;
            this.cooldown = cooldown;
        }
    }

    private final Mode mode;

    ConstructAbility(AbilityType<?> type, AbilityId id, Mode mode) {
        super(type, id, action -> new Release(action, mode));
        this.mode = mode;
        usageGroup = AbilityUsageGroup.SPECIAL;
        anim = ActionAnimIdentifier.getOrCreate("sound_release", false);
        setDefaultPhaseLength(ActionPhase.PERFORM, 14);
        cooldown(mode.cooldown, 0);
    }

    private static SoundKind sound(LivingEntity user, Mode mode) {
        return mode == Mode.HOMUNCULUS ? SoundKind.selected(user) : SoundKind.WHOOSH;
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        LivingEntity user = context != null ? context.getUser() : null;
        return mode.shapingCost + (user != null ? sound(user, mode).stamina() : 0);
    }

    @Override
    public Ability replaceWithSubAbility(Power<?> context, AvailableAbilities abilities) {
        Ability imbue = ImbueUnderMouse.insteadOf(this, context);
        return imbue != null ? imbue : super.replaceWithSubAbility(context, abilities);
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod input) {
        // No cost or cooldown on a refused spawn, including a target lost between press and perform.
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        var check = super.checkSpecificConditions(power);
        LivingEntity user = power != null ? power.getUser() : null;
        if (!check.isPositive() || user == null) {
            return check;
        }
        return checkRelease(user, mode, mode == Mode.HOMUNCULUS ? aim(user) : null);
    }

    private static ConditionCheck checkRelease(LivingEntity user, Mode mode, @Nullable BlockHitResult origin) {
        if (user.level() instanceof ServerLevel level && ActiveConstructs.full(level, user, mode)) {
            return ConditionCheck.createNegative(Component.translatableWithFallback(
                    "rotp_inasilentway.message.construct_limit", "Two of these sounds are already active."));
        }
        if (!SoundBank.get(user).has(sound(user, mode))) {
            return ConditionCheck.createNegative(Component.translatableWithFallback(
                    "rotp_inasilentway.message.no_sound_left", "Capture the required sound first. Select a sound for the homunculus."));
        }
        if (mode == Mode.HOMUNCULUS && origin == null) {
            return ConditionCheck.createNegative(Component.translatableWithFallback(
                    "rotp_inasilentway.message.aim_at_surface", "Aim at a nearby block or water surface."));
        }
        return ConditionCheck.POSITIVE;
    }

    @Nullable
    private static BlockHitResult aim(LivingEntity user) {
        StandEntity stand = StandUtil.getSummonedStand(user);
        LivingEntity viewer = stand != null && stand.isManuallyControlled() ? stand : user;
        Level level = user.level();
        Vec3 start = viewer.getEyePosition();
        Vec3 look = viewer.getLookAngle();
        double range = SoundHomunculus.range(user);
        Vec3 end = start.add(look.scale(range));
        // A distant unloaded chunk must not hide a valid surface directly in front of the user.
        for (int reach = (int) Math.ceil(range); reach > 0; reach--) {
            AABB bounds = new AABB(start, end);
            if (FinishedChunks.areReady(level, BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                    BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))) {
                break;
            }
            if (reach == 1) return null;
            end = start.add(look.scale(reach - 1));
        }
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY, viewer));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        var state = level.getBlockState(hit.getBlockPos());
        return state.getFluidState().is(FluidTags.WATER) || !state.getCollisionShape(level, hit.getBlockPos()).isEmpty()
                ? hit : null;
    }

    // The mob has no crosshair. Pick its surface or a shield direction at the think,
    // then let the normal server action own animation, cost, cooldown and release.
    boolean pressForMob(Mob mob, StandPower power, LivingEntity target, @Nullable Vec3 incoming) {
        if (!isAbilityUnlocked(power) || !checkMainModLogicConditions(power).isPositive()
                || !super.checkSpecificConditions(power).isPositive()) return false;
        BlockHitResult surface = null;
        if (mode == Mode.HOMUNCULUS) {
            surface = mob.level().clip(new ClipContext(mob.getEyePosition(),
                    mob.position().subtract(0, power.getSummonedStandEntity().getMaxRange(), 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mob));
            if (surface.getType() != HitResult.Type.BLOCK) return false;
        }
        if (!checkRelease(mob, mode, surface).isPositive()) return false;
        var pressed = StandSlots.press(mob, StandSlots.slotOf(power), this, null, InputMethod.CLICK);
        if (pressed == null) return false;
        AbilityInput.keyRelease(pressed.keyId, mob);
        if (!(pressed.action instanceof Release release)) return false;
        release.mobTarget = target;
        release.surface = surface;
        release.incoming = incoming;
        return true;
    }

    private static final class Release extends EntityActionInstance {
        @Nullable private LivingEntity mobTarget;
        @Nullable private BlockHitResult surface;
        @Nullable private Vec3 incoming;
        private final Mode mode;

        Release(EntityActionType ability, Mode mode) {
            super(ability);
            this.mode = mode;
        }

        @Override
        public boolean refusesOwnAbilityPressedAgain() {
            return true;
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel level) || user == null || !user.isAlive()) {
                return;
            }
            StandPower power = getPerformer() instanceof StandEntity stand ? stand.getUserPower() : null;
            if (power == null || !(ability instanceof ConstructAbility move)) {
                return;
            }
            if (mobTarget != null && user instanceof Mob mob) {
                if (!mobTarget.isAlive() || mobTarget.level() != level || MobStandAI.think(mob) != MobStandAI.Think.PRESS) return;
                if (mode == Mode.HOMUNCULUS && SoundKind.friendly(mob, mobTarget)) return;
                if (mode == Mode.DEFLECT && !SoundKind.friendly(mob, mobTarget)) return;
            }
            BlockHitResult origin = mode == Mode.HOMUNCULUS ? (surface != null ? surface : aim(user)) : null;
            ConditionCheck check = checkRelease(user, mode, origin);
            if (!check.isPositive()) {
                ConditionCheck.sendActionFailedMessage(move, check, user);
                return;
            }
            SoundKind kind = sound(user, mode);
            Entity entity = switch (mode) {
                case DEFLECT -> incoming != null ? KanaConstruct.protect(user, mobTarget, incoming)
                        : KanaConstruct.shield(user);
                case PLATFORM -> KanaConstruct.platform(user);
                case HOMUNCULUS -> new SoundHomunculus(user, origin, kind);
            };
            if (mobTarget != null && entity instanceof SoundHomunculus chaser) chaser.pursue(mobTarget);
            if (!level.addFreshEntity(entity)) {
                return;
            }
            ActiveConstructs.track(level, entity);
            StandAbilityStamina.consume(ability, power, mode.shapingCost + kind.stamina(), false);
            move.setCooldownOnUse(power);
        }
    }
}
