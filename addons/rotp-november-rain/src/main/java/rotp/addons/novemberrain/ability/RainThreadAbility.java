package rotp.addons.novemberrain.ability;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandTuning;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;

import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.rainfx.RainColumnBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The rain thread (R775, owner 2026-12-16): light_rain's variation while the Stand's crosshair rests on a block within
 * reach, as a melee Stand's left click digs. The Stand pours one fine thread of water from its underside onto that
 * block, slanted as it must be (walls and tunnels) but always falling: a face above the underside is out of its reach.
 * Each hit, at a light punch's pace for speed 16.5, digs the block as a punch of strength 18.5 would (between Crazy
 * Diamond and Star Platinum: diamond tier, hardness under e^(18.5/4)), through the core's Stand block punch, and costs
 * 10 stamina. A dry sponge is soaked by the first hit and dug by the next. The thread does not rain on the zone.
 */
public final class RainThreadAbility extends NovemberRainStandAbility {
    public static final double STRENGTH = 18.5D;
    public static final double SPEED = 16.5D;
    public static final float STAMINA_PER_HIT = 10.0F;
    /** Ticks from one hit to the next: a light punch's mean windup and its recovery at SPEED. */
    public static final double HIT_INTERVAL = StandStatFormulas.getLightAttackWindupMean(SPEED, 0.0F, 0.0F, false)
            + StandStatFormulas.getLightAttackRecovery(SPEED, 0.0F);
    public static final int RECOVERY_TICKS = StandStatFormulas.getLightAttackRecovery(SPEED, 0.0F);
    public static final double RANGE_SQ = ActionTargetRange.DEFAULT_BLOCK_RANGE_SQ;
    /** The least the thread falls from the underside to the face it lands on. */
    public static final double MIN_FALL = 0.1D;

    /** Where a thread hit lands: the block, the face the Stand aims at, and that face's centre. */
    public record Hit(BlockPos pos, Direction face, Vec3 landing) {}

    public RainThreadAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, new Spec()
                .holdType()
                .dry()
                .standRecoveryTicks(RECOVERY_TICKS)
                .pose(RAIN_ANIM));
        isSubAbility = true;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        return base.isPositive() ? StandAbilityStamina.check(this, context, STAMINA_PER_HIT, false) : base;
    }

    /** Whether the hold's perform tick (0 at the press) is due a hit: the first at once, then one every HIT_INTERVAL. */
    public static boolean hitDue(int performTick) {
        return performTick == 0 || Math.floor(performTick / HIT_INTERVAL) != Math.floor((performTick - 1) / HIT_INTERVAL);
    }

    /** What a thread hit breaks, in the Stand's block rules (its tuning's tier and hardness share). */
    public static boolean canDig(BlockState state, Level level, BlockPos pos, @Nullable StandTuning tuning) {
        return StandEntityPunch.isBlockBreakableByStrength(STRENGTH, tuning, state, level, pos);
    }

    /**
     * The block the Stand aims at, when the thread reaches it: not air, within reach of the Stand, its face below the
     * underside, nothing in between. Null otherwise. Both sides.
     */
    @Nullable
    public Hit aimedHit(StandEntity stand, LivingEntity user) {
        ActionTarget target = getAimedTarget(stand, user);
        if (target.getType() != ActionTarget.TargetType.BLOCK || target.getBlockPos() == null) {
            return null;
        }
        BlockPos pos = target.getBlockPos();
        Level level = stand.level();
        if (level.getBlockState(pos).isAir() || !ActionTargetRange.isBlockWithinRange(stand, level, pos,
                RANGE_SQ * Mth.square(StandUserSize.stand(user).reachScale()))) {
            return null;
        }
        Direction face = target.getFace() != null ? target.getFace() : Direction.UP;
        Vec3 landing = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5D, face.getStepY() * 0.5D, face.getStepZ() * 0.5D);
        Vec3 emitter = emitter(stand);
        return landing.y <= emitter.y - MIN_FALL && clearLine(level, stand, emitter, pos, landing)
                ? new Hit(pos, face, landing) : null;
    }

    @Override
    protected void standTickPerform(NovemberRainAction action, Level level, StandEntity stand, LivingEntity user) {
        if (!(level instanceof ServerLevel server) || !hitDue(action.getPerformTicks())) {
            return;
        }
        Hit hit = aimedHit(stand, user);
        if (hit == null) {
            return;
        }
        StandPower power = stand.getUserPower();
        if (!StandAbilityStamina.consume((Ability) this, power, STAMINA_PER_HIT, false)) {
            action.startRecovery();
            return;
        }
        column(server, emitter(stand), hit.landing());
        if (RainBlocks.soakSponge(server, hit.pos(), stand)) {
            return;
        }
        StandEntityPunch.hitBlockTarget(new ActionTarget(hit.pos(), hit.face()), server, stand, !action.isUserCreative());
    }

    /**
     * Where the thread leaves the Stand: the tip of the cone under its body, sunk as the rain pose it pours in holds it
     * (the light_rain clip's first key).
     */
    public static Vec3 emitter(StandEntity stand) {
        return new Vec3(stand.getX(), RainColumnBounds.top(stand, stand.getX(), stand.getZ(), 0.0D), stand.getZ());
    }

    /** Whether the thread meets the aimed block first: nothing with a collision shape stands between. */
    public static boolean clearLine(Level level, StandEntity stand, Vec3 emitter, BlockPos pos) {
        return clearLine(level, stand, emitter, pos, Vec3.atCenterOf(pos));
    }

    /** As {@link #clearLine(Level, StandEntity, Vec3, BlockPos)}, along the thread itself: to where it lands. */
    public static boolean clearLine(Level level, StandEntity stand, Vec3 emitter, BlockPos pos, Vec3 landing) {
        BlockHitResult hit = level.clip(new ClipContext(emitter, landing, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, stand));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    /** The thread as a slanted drop column, from the emitter to the block's face, sent to every player in the level. */
    private static void column(ServerLevel level, Vec3 from, Vec3 to) {
        for (ServerPlayer player : level.players()) {
            level.sendParticles(player, NovemberRainAddon.RAIN_COLUMN.get(), true, from.x, from.y, from.z, 0,
                    to.x - from.x, to.y - from.y, to.z - from.z, 1.0D);
        }
    }
}
