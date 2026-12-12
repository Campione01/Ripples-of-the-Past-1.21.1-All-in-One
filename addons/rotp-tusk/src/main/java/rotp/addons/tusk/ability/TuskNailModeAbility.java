package rotp.addons.tusk.ability;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskState;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

public final class TuskNailModeAbility extends EntityActionAbility {
    public TuskNailModeAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Toggle::new);
    }

    static boolean usesNails(Power<?> power) {
        TuskState state = TuskAddon.state(power.getUser());
        return state != null && (state.getAct() < TuskAddon.ACT_4 || state.isNailMode());
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.isAct4User(power.getUser()) && super.isAbilityAvailable(power);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return ConditionCheck.noMessage(power instanceof StandPower stand && stand.isSummoned()
                && !TuskAddon.state(power.getUser()).isChangingAct());
    }

    @Override
    public Ability replaceWithSubAbility(Power<?> power, AvailableAbilities abilities) {
        if (usesNails(power)) {
            abilities.replaceOtherAbilityWith(power, "tusk_heavy_punch", power.getAbility("tusk_hole_mark"));
        }
        return null;
    }

    // the slot lights up while the mouse fires nails; the base icon stays the fallback (AbilityIconSprites.iconOrBase)
    @Override
    public String getSpriteName(Power<?> context) {
        TuskState state = context != null ? TuskAddon.state(context.getUser()) : null;
        return state != null && state.isNailMode() ? super.getSpriteName(context) + "_on" : super.getSpriteName(context);
    }

    private static final class Toggle extends EntityActionInstance {
        private Toggle(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!getPerformer().level().isClientSide()) {
                TuskState state = TuskAddon.state(getPerformer());
                state.toggleNailMode();
                if (getPerformer() instanceof Player player) {
                    player.displayClientMessage(state.isNailMode() ? Component.translatable("gui.rotp_t.nail_mode.on")
                            : Component.translatable("gui.rotp_t.nail_mode.off"), true);
                }
            }
        }
    }
}
