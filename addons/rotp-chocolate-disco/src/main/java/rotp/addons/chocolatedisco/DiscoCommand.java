package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.*;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.chocolatedisco.hazard.HazardDrop;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;

final class DiscoCommand extends Ability {
    private final String command;

    DiscoCommand(AbilityType<?> type, AbilityId id) {
        super(type, id);
        command = type.registryKey.getPath();
        if (DROP.equals(command)) cooldown(16);
        if (ANCHOR.equals(command)) cooldown(10);
    }

    static ConditionCheck summoned(Power<?> power) {
        DiscoGrid grid = DiscoView.grid(power.getUser());
        if (grid != null && !grid.acceptsInput()) return ConditionCheck.NEGATIVE;
        return power instanceof StandPower stand && stand.isSummoned()
                ? ConditionCheck.POSITIVE
                : ConditionCheck.createNegative(Component.translatable("rotp_chocolatedisco.summon_first"));
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        ConditionCheck ready = summoned(power);
        if (ready.isPositive() && DROP.equals(command)) {
            DiscoGrid grid = DiscoView.grid(power.getUser());
            if (grid == null || grid.origin() == null
                    || (grid.anchored() && grid.cellAt(power.getUser().blockPosition()) < 0)) {
                return ConditionCheck.createNegative(Component.translatable("rotp_chocolatedisco.stand_on_grid"));
            }
            if (!HazardDrop.canDrop(power.getUser())) {
                return ConditionCheck.createNegative(Component.translatable("rotp_chocolatedisco.need_hazard"));
            }
        }
        return ready.isPositive() ? checkPerformerStun(power) : ready;
    }

    @Override
    public float getStaminaCost(Power<?> power) {
        DiscoGrid grid = DiscoView.grid(power.getUser());
        return switch (command) {
            case ANCHOR, TRACK -> 5;
            case DROP -> grid == null ? 15 : grid.warpCost(15);
            case DEFLECT -> grid == null ? 10 : grid.warpCost(10);
            default -> 0;
        };
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extra,
            InputMethod method, float resolveTime, BufferingState state) {
        if (level.isClientSide() || !DROP.equals(command)) {
            return super.onKeyPress(level, user, extra, method, resolveTime, state);
        }
        // The core applies a cooldown to a successful press. A rejected transfer never started.
        DiscoGrid grid = DiscoView.grid(user);
        state.isActionSuccess = grid != null && grid.drop();
        return null;
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extra) {
        if (level.isClientSide()) return;
        DiscoGrid grid = DiscoView.grid(user);
        if (grid == null) return;
        switch (command) {
            case TRACK -> grid.aimEntity();
            case DROP -> grid.drop();
            case ANCHOR -> grid.toggleAnchor();
            case DEFLECT -> grid.deflect();
        }
    }
}
