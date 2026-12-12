package rotp.addons.spin.ability;

import java.util.function.Function;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinSkill;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;

public class SpinActionAbility extends EntityActionAbility {
    private final int requiredLesson;
    private final SpinSkill skill;

    protected SpinActionAbility(AbilityType<?> type, AbilityId id, int requiredLesson,
            Function<EntityActionType, ? extends EntityActionInstance> factory) {
        super(type, id, factory);
        this.requiredLesson = requiredLesson;
        String action = id.nameInMoveset();
        skill = SpinSkill.byId(action);
        spriteName = switch (action) {
            case SpinAddon.BODY_CHARGE_NAME, SpinAddon.CREATION_NAME -> SpinAddon.BALL_CHARGE_NAME;
            case SpinAddon.PUSH_NAME -> SpinAddon.BALL_STRIKE_NAME;
            case SpinAddon.TIGHTEN_SKIN_NAME, SpinAddon.MOUNT_DASH_NAME -> SpinAddon.BRACE_NAME;
            case SpinAddon.DISARM_NAME, SpinAddon.REDIRECT_NAME -> SpinAddon.BALL_THROW_NAME;
            case SpinAddon.SCAN_NAME, SpinAddon.VIBRATION_NAME -> SpinAddon.BALL_STEER_NAME;
            case SpinAddon.BARRAGE_NAME, SpinAddon.SHARD_DROP_NAME -> SpinAddon.BLOCK_THROW_NAME;
            case SpinAddon.ILLUSION_NAME -> SpinAddon.FRAME_NAME;
            default -> action;
        };
    }

    @Override
    public String getTranslationKey(String postfix) {
        String action = name();
        return "action.rotp_spin." + action.substring(action.lastIndexOf(':') + 1) + postfix;
    }

    @Override
    public ConditionCheck getUnlockConditionCheck(Power<?> context) {
        ConditionCheck check = super.getUnlockConditionCheck(context);
        if (!check.isPositive()) return check;
        return context.getCurTypeData() instanceof SpinData data
                && data.effectiveLesson(context.getUser()) >= requiredLesson
                && (skill == null || data.hasSkill(context.getUser(), skill))
                ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("not_unlocked");
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) return check;
        return context.getCurTypeData() instanceof SpinData data && !data.onCooldown(name())
                ? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
    }

    protected static SpinData data(LivingEntity user) {
        return SpinData.of(user).orElse(null);
    }

    protected static boolean spend(LivingEntity user, double amount) {
        return SpinData.consumeEnergy(user, (float) amount);
    }

    protected static boolean hasEnergy(LivingEntity user, double amount) {
        return SpinData.hasEnergy(user, (float) amount);
    }

    protected void beginCooldown(LivingEntity user, int ticks) {
        SpinData.setCooldown(user, name(), ticks);
    }
}
