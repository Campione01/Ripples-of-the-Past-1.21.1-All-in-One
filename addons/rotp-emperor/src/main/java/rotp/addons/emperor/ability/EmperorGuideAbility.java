package rotp.addons.emperor.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.emperor.EmperorAddon;
import rotp.addons.emperor.item.EmperorItem;
import rotp.addons.emperor.state.GuidedBulletEffect;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;

/** Direct hotbar shots and the item's guided mode share one server-side sequence. */
public final class EmperorGuideAbility extends Ability {
    public EmperorGuideAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        resolveLevelToUnlock(EmperorSetTargetAbility.RESOLVE_LEVEL);
    }

    @Override
    public Component getName(Power<?> context) {
        if (name().equals(EmperorAddon.MODE_NAME) && context != null && context.getUser() instanceof Player player
                && EmperorAddon.modeState(player).flight().guided()) {
            return abilityName(context, ".normal");
        }
        return super.getName(context);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck stun = checkPerformerStun(context);
        if (!stun.isPositive()) {
            return stun;
        }
        Player player = EmperorTargetModeAbility.activePlayer(context);
        if (player == null) {
            return ConditionCheck.createNegative("emperor_not_summoned");
        }
        boolean switching = name().equals(EmperorAddon.MODE_NAME);
        if (EmperorAddon.modeState(player).flight().busy()
                || !switching && player.getCooldowns().isOnCooldown(EmperorAddon.EMPEROR_ITEM.get())) {
            return ConditionCheck.NEGATIVE;
        }
        return switching ? ConditionCheck.POSITIVE
                : EmperorItem.checkShot(player, name().equals(EmperorAddon.GUIDED_BURST_NAME));
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (!level.isClientSide() && user instanceof Player player) {
            start(player);
        }
    }

    public boolean start(Player player) {
        StandPower power = StandPower.get(player);
        if (power == null || !isAbilityUnlocked(power) || !checkSpecificConditions(power).isPositive()) {
            return false;
        }
        GuidedBulletEffect flight = EmperorAddon.modeState(player).flight();
        if (!player.level().isClientSide()) {
            flight.begin(name().equals(EmperorAddon.MODE_NAME), name().equals(EmperorAddon.GUIDED_BURST_NAME));
            // the client greys the gun and these moves out while it runs
            EmperorAddon.syncMode(player);
        }
        return true;
    }
}
