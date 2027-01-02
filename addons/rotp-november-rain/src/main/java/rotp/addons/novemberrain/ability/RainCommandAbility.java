package rotp.addons.novemberrain.ability;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.core.client.input.InputHandler;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.HitResultUtil;

/** Click orders use Jodio's pick and tether even when the Stand is already stationed elsewhere. */
public final class RainCommandAbility extends Ability {
    private final boolean follow;

    public RainCommandAbility(AbilityType<?> type, AbilityId id, boolean follow) {
        super(type, id);
        this.follow = follow;
    }

    @Override
    public void writeExtraInput(FriendlyByteBuf buf, LivingEntity user, boolean isClientPlayer) {
        if (follow && isClientPlayer) {
            buf.writeBoolean(InputHandler.getInstance().isVariationKeyHeld());
        }
    }

    private boolean crushSelected(Power<?> power) {
        return follow && power != null && power.getUser() != null && power.getUser().level().isClientSide()
                && InputHandler.getInstance().isVariationKeyHeld();
    }

    @Override
    public String getSpriteName(Power<?> power) {
        return crushSelected(power) ? "follow_rain_crush" : super.getSpriteName(power);
    }

    @Override
    public Component getName(Power<?> power) {
        return crushSelected(power) ? abilityName(power, ".crush") : super.getName(power);
    }

    private record Destination(Vec3 point, LivingEntity target) {}

    private Destination destination(LivingEntity user, NovemberRainStandEntity stand) {
        ActionTarget aim = LivingComponentAction.getAimTarget(user);
        if (aim.getType() == ActionTarget.TargetType.EMPTY || aim.getEntity() == stand
                || follow && aim.getType() == ActionTarget.TargetType.BLOCK) {
            // Survival's vanilla camera pick ends short of the tether. Extend the same ray,
            // then measure the actual destination from the user's feet, including vertical travel.
            double ray = NovemberRainStandEntity.tether(user) + user.getEyeHeight();
            LivingEntity looker = ActionTargetRange.standLooker(stand, user);
            aim = HitResultUtil.clip(looker.getEyePosition(), looker.getLookAngle(), ray, ray, user.level(),
                    e -> e != stand && e instanceof LivingEntity && e.isPickable(), user, 0, true, 0, ClipContext.Block.OUTLINE);
        }
        if (follow) {
            return aim.getMainEntity() instanceof LivingEntity target && target != user && target != stand
                    && target.isAlive() && target.level() == user.level() ? new Destination(target.position(), target) : null;
        }
        BlockPos block = aim.getBlockPos();
        // a client's aim can name any block: reading one in an absent chunk would load it
        if (block == null || !user.level().isLoaded(block)) {
            return null;
        }
        var state = user.level().getBlockState(block);
        if (state.isAir()) {
            return null;
        }
        VoxelShape shape = state.getShape(user.level(), block);
        double height = shape.isEmpty() ? 1.0D : shape.max(Direction.Axis.Y);
        return new Destination(Vec3.atBottomCenterOf(block).add(0, height, 0), null);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        if (!(context instanceof StandPower power) || !(power.getSummonedStandEntity() instanceof NovemberRainStandEntity stand)) {
            return ConditionCheck.NEGATIVE;
        }
        ConditionCheck stun = checkPerformerStun(context);
        if (!stun.isPositive()) {
            return stun;
        }
        Destination dest = destination(power.getUser(), stand);
        if (dest == null) {
            return ConditionCheck.NEGATIVE;
        }
        return NovemberRainStandEntity.withinTether(power.getUser(), dest.point())
                ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("target_too_far");
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf input) {
        if (level.isClientSide() || !(StandUtil.getSummonedStand(user) instanceof NovemberRainStandEntity stand)) {
            return;
        }
        Destination dest = destination(user, stand);
        if (dest != null && NovemberRainStandEntity.withinTether(user, dest.point())) {
            boolean crush = follow && input != null && input.isReadable() && input.readBoolean();
            if (stand.canOrderRain(dest.target(), crush)) {
                stand.sendRain(dest.point(), dest.target(), crush);
            }
        }
    }
}
