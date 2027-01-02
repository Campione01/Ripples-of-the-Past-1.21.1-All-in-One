package rotp.addons.oasis.ability;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.item.LiquefiedItems;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** Liquefies what the wearer holds, and undoes it; with empty hands it undoes all the wearer has liquefied. */
public final class LiquefyItemAbility extends StandEntityAbility {
    public LiquefyItemAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Liquefy::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        cooldown(OasisSpec.LIQUEFY_COOLDOWN_TICKS);
    }

    @Override
    protected ConditionCheck checkStandEntityConditions(StandPower power, StandEntity stand) {
        ConditionCheck check = super.checkStandEntityConditions(power, stand);
        if (!check.isPositive()) {
            return check;
        }
        return power.getUser() instanceof Player wearer ? answer(LiquefiedItems.useOf(wearer)) : ConditionCheck.NEGATIVE;
    }

    private static ConditionCheck answer(LiquefiedItems.Use use) {
        return switch (use) {
            case LIQUEFY, UNDO, UNDO_ALL -> ConditionCheck.POSITIVE;
            case NO_ROOM -> ConditionCheck.createNegative("oasis_no_room");
            case NOTHING -> ConditionCheck.NEGATIVE;
        };
    }

    // Taken once something has been done.
    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    private static final class Liquefy extends EntityActionInstance {
        Liquefy(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (level().isClientSide() || !(getPowerUser() instanceof ServerPlayer wearer) || !(ability instanceof LiquefyItemAbility move)
                    || !(getPerformer() instanceof OasisControllerEntity stand) || !stand.isWorn()) {
                return;
            }
            LiquefiedItems.Use done = LiquefiedItems.use(wearer);
            ConditionCheck answer = answer(done);
            if (!answer.isPositive()) {
                // The bag has filled up since the press.
                ConditionCheck.sendActionFailedMessage(move, answer, wearer);
                return;
            }
            if (done == LiquefiedItems.Use.LIQUEFY) {
                level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(), OasisAddon.LIQUEFY.get(), wearer.getSoundSource(), 1, 1);
            }
            move.setCooldownOnUse(StandPower.get(wearer));
        }
    }
}
