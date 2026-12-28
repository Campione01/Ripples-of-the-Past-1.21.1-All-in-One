package rotp.addons.twoh.overwrite;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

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
        return OverwriteStates.standRecallLocked(target) && LivingOverwriteHandlers.enforcing()
                && !HostileWrites.hasWholeCorpse(null, target);
    }

    /**
     * Whether a negation on {@code target} could end anything of a Stand's: whether anyone but these two holds one, here
     * or as a player who is away. What the Stands' owners keep for themselves cannot be asked beforehand.
     */
    static boolean othersPossible(ServerPlayer author, LivingEntity target) {
        if (PlayerStandRegistry.get(author.server).snapshot().holdings().entrySet().stream().anyMatch(player ->
                !player.getKey().equals(author.getUUID()) && !player.getKey().equals(target.getUUID())
                        && !player.getValue().isEmpty())) {
            return true;
        }
        for (var level : author.server.getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (!(entity instanceof LivingEntity living)) continue;
                var user = StandUtil.getStandUser(living);
                if (user != author && user != target && (user instanceof StandEntity || StandSlots.holdsAnyStand(user))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static AABB around(ServerPlayer author, double radius) {
        return AABB.ofSize(author.position(), 2 * radius, 2 * radius, 2 * radius);
    }

    /** Ends what others' Stands do within {@code radius} blocks of the author; whether anything was seen to end. */
    static boolean endAround(ServerPlayer author, double radius, ResourceLocation source) {
        var trace = new NegationTrace(author.serverLevel(), around(author, radius));
        StandNullificationEvent.post(author, author.position(), radius, source);
        return trace.ended();
    }

    /** Ends what others' Stands do to {@code target}; whether anything was seen to end. */
    static boolean endOn(ServerPlayer author, LivingEntity target, ResourceLocation source) {
        var trace = new NegationTrace(author.serverLevel(), target.getBoundingBox());
        StandNullificationEvent.postStandTarget(author, target, source);
        return trace.ended();
    }

    /** Whether a field around the author would take a status effect from anyone, as the core's nullification does. */
    static boolean clearsEffects(ServerPlayer author, double radius) {
        return !author.serverLevel().getEntitiesOfClass(LivingEntity.class, around(author, radius), living -> living != author
                && living.isAlive() && living.getActiveEffects().stream().anyMatch(effect -> living instanceof Player
                        || living instanceof Enemy && effect.getEffect().value().getCategory()
                                == MobEffectCategory.BENEFICIAL)).isEmpty();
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
                matchesSingleSeal(record, ability) && OverwriteStates.active(target, record)
                        && !HostileWrites.liftsSeal(record.author(), target));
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
