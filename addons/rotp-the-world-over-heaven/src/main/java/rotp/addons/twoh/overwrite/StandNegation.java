package rotp.addons.twoh.overwrite;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

public final class StandNegation {
    private StandNegation() {}

    static boolean hasSummonedStand(LivingEntity target) {
        return StandSlots.powers(target).stream().anyMatch(StandPower::isSummoned);
    }

    static boolean recall(LivingEntity target, Limits limits) {
        if (!hasSummonedStand(target)) {
            return false;
        }
        OverwriteStates.lockStandRecall(target, Math.round(20 * limits.number("lock_seconds", 10)));
        StandSlots.unsummonAll(target);
        return true;
    }

    static boolean recallLocked(LivingEntity target) {
        return LivingOverwriteHandlers.enforcing() && OverwriteStates.standRecallLocked(target);
    }

    static List<ResourceLocation> sealableAbilities(LivingEntity target) {
        return StandSlots.powers(target).stream().filter(StandPower::hasPower)
                .flatMap(power -> power.getMoveset().abilities.values().stream())
                .map(StandNegation::abilityKey).filter(Objects::nonNull).distinct().sorted().toList();
    }

    static boolean canSeal(LivingEntity target, String option, Limits limits) {
        ResourceLocation selected = ResourceLocation.tryParse(option);
        if (selected == null || !sealableAbilities(target).contains(selected)) {
            return false;
        }
        var current = OverwriteStates.records(target).stream()
                .filter(record -> record.handler() == Handler.SEAL_ABILITY && OverwriteStates.active(target, record))
                .map(OverwriteStates.StateRecord::option).distinct().toList();
        return current.contains(option) || current.size() < limits.number("max_abilities", 3);
    }

    @Nullable
    static ConditionCheck refusal(Ability ability, Power<?> power, LivingEntity user) {
        if (!(power instanceof StandPower stand) || !LivingOverwriteHandlers.enforcing()) {
            return null;
        }
        if (LivingOverwriteHandlers.forbids(user, "stand")
                || !stand.isSummoned() && ability instanceof StandEntityAbility && recallLocked(user)) {
            return ConditionCheck.NEGATIVE;
        }
        return singleSealed(user, ability) ? ConditionCheck.NEGATIVE : null;
    }

    @Nullable
    static ConditionCheck wholeSealRefusal(Ability ability, Power<?> power, LivingEntity user) {
        return power instanceof StandPower stand && StandOverwrites.sealedBy(user, stand, ability)
                ? ConditionCheck.NEGATIVE : null;
    }


    public static boolean sealsZeroing(LivingEntity target, String abilityName) {
        if (!LivingOverwriteHandlers.enforcing()) {
            return false;
        }
        return StandSlots.powers(target).stream().filter(StandPower::hasPower)
                .filter(power -> ZeroingAbilities.isRegistered(power.getPowerType().getId(), abilityName))
                .map(power -> power.getAbility(abilityName))
                .filter(Objects::nonNull).anyMatch(ability -> sealed(target, ability));
    }

    /** Query for the existing single-skill restriction and an active seal on the ability's own Stand. */
    public static boolean sealed(LivingEntity target, Ability ability) {
        return LivingOverwriteHandlers.enforcing() && singleSealed(target, ability)
                || StandSlots.powers(target).stream().anyMatch(stand -> StandOverwrites.sealedBy(target, stand, ability));
    }

    private static boolean singleSealed(LivingEntity target, Ability ability) {
        return OverwriteStates.records(target).stream().anyMatch(record ->
                matchesSingleSeal(record, ability) && OverwriteStates.active(target, record));
    }

    public static boolean matchesSingleSeal(OverwriteStates.StateRecord record, Ability ability) {
        ResourceLocation key = abilityKey(ability);
        return record.handler() == Handler.SEAL_ABILITY && key != null && record.option().equals(key.toString());
    }

    @Nullable
    private static ResourceLocation abilityKey(Ability ability) {
        var type = ability.abilityId.powerTypeId();
        if (type == null || ability.isPassive()) {
            return null;
        }
        if (!ability.endsOtherHoldOnPress() && !ZeroingAbilities.isRegistered(type, ability.abilityId.nameInMoveset())) {
            return null;
        }
        String name = ability.abilityId.nameInMoveset();
        String path = type.getPath() + "/" + name;
        ResourceLocation readable = ResourceLocation.tryBuild(type.getNamespace(), path);
        return readable != null && !name.startsWith("_encoded/") ? readable
                : type.withSuffix("/_encoded/" + HexFormat.of().formatHex(name.getBytes(StandardCharsets.UTF_8)));
    }
}
