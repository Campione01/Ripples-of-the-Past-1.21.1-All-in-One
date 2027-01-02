package rotp.addons.twoh.overwrite.taken;

import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

/**
 * Who struck and with what, read while the damage runs. Hits with an equal key can be one blow; a lasting one repeats more
 * slowly than an attacker does. A running one is an effect or a fire that no known blow brought.
 */
public record HitSource(Object key, @Nullable UUID attacker, HitKind kind, @Nullable Component who, Component what,
        boolean power, boolean lasting, boolean running) {
    static final TagKey<DamageType> SURROUNDINGS = tag("surroundings");
    static final HitSource UNKNOWN = new HitSource(HitKind.OTHER, null, HitKind.OTHER, null, HitKind.OTHER.words(),
            false, false, false);
    private static final TagKey<DamageType> NOT_A_HIT = tag("not_a_hit");

    private static TagKey<DamageType> tag(String name) {
        return TagKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("hit_taken/" + name));
    }

    /** A Stand hands a hit on to its user in a source of its own. */
    public static DamageSource unlinked(DamageSource source) {
        return source instanceof StandLinkDamageSource link ? link.actualSource : source;
    }

    /** A command, the void, or what a move of their own costs a being. */
    static boolean isNone(LivingEntity being, DamageSource source) {
        if (source.is(NOT_A_HIT)) return true;
        var scope = PowerAbilityScope.current();
        return source.getEntity() == null && source.getDirectEntity() == null && scope != null && scope.user() == being;
    }

    /** Null for what a being does to its own body; its own arrow or explosive still counts. */
    @Nullable
    static HitSource of(LivingEntity being, DamageSource source) {
        var stand = StandDamageContext.attackerOf(source);
        LivingEntity attacker = attacker(source, stand);
        Entity direct = source.getDirectEntity();
        HitKind kind = HitKind.of(source);
        if (attacker == being) {
            return direct == null || direct instanceof LivingEntity ? null
                    : new HitSource(source.typeHolder(), null, kind, null, direct.getName(), false, false, false);
        }
        if (stand != null && (kind == HitKind.BLOW || kind == HitKind.OTHER)) kind = HitKind.STAND;
        if (attacker == null && source instanceof LimitBreakingHits.Attribution away && away.attackerId() != null) {
            Component name = away.attackerName() == null ? null : Component.literal(away.attackerName());
            return new HitSource(away.attackerId(), away.attackerId(), kind, name, kind.words(), true, false, false);
        }
        if (attacker == null) {
            return new HitSource(source.typeHolder(), null, kind, null, direct == null ? kind.words() : direct.getName(),
                    false, direct == null && source.is(SURROUNDINGS), false);
        }
        var scope = PowerAbilityScope.current();
        return new HitSource(attacker.getUUID(), attacker.getUUID(), kind, attacker.getDisplayName(),
                what(source, kind, attacker, stand), stand != null || scope != null && scope.user() == attacker, false, false);
    }

    /** An effect that hurts by itself, or without one the fire on the body. The core still knows an effect that a Stand gave. */
    static HitSource running(LivingEntity being, DamageSource source, @Nullable Holder<MobEffect> effect) {
        LivingEntity giver = attacker(source);
        Component who = giver == null || giver == being ? null : giver.getDisplayName();
        return effect == null ? new HitSource(DamageTypes.ON_FIRE, null, HitKind.FIRE, who, HitKind.FIRE.words(), false, false, true)
                : new HitSource(effect, null, HitKind.EFFECT, who, effect.value().getDisplayName(), false, false, true);
    }

    /** The user of the Stand that struck, the owner of the missile or of the blast; null when nobody is there who did it. */
    @Nullable
    public static LivingEntity attacker(DamageSource source) {
        return attacker(source, StandDamageContext.attackerOf(source));
    }

    @Nullable
    private static LivingEntity attacker(DamageSource source, @Nullable StandDamageContext.Owner stand) {
        if (stand != null) return stand.power().getUser();
        return StandNullificationEvent.standUserOf(source.getEntity() != null ? source.getEntity() : source.getDirectEntity());
    }

    private static Component what(DamageSource source, HitKind kind, LivingEntity attacker,
            @Nullable StandDamageContext.Owner stand) {
        Entity direct = source.getDirectEntity();
        Component other = stand != null ? stand.type().getName(stand.power())
                : direct != null && direct != attacker ? direct.getName() : kind.words();
        var scope = PowerAbilityScope.current();
        if (scope == null || scope.user() != attacker || scope.powerClass() == null || scope.sourceId() == null) return other;
        // A move's id is the id of its power with the name of the move behind it.
        String path = scope.sourceId().getPath();
        int name = path.lastIndexOf('/');
        Power<?> power = scope.powerClass().of(attacker, name > 0 ? scope.sourceId().withPath(path.substring(0, name)) : null);
        var move = power == null || !power.hasPower() ? null : power.getMoveset().getAbility(path.substring(name + 1));
        if (move == null) return other;
        // Ability.getName() loads the client's Stand skins. Some moves have a text only there, or none, and some names have
        // room for numbers that only the skill bar knows.
        String key = move.getTranslationKey();
        return Language.getInstance().getOrDefault(key).contains("%s") ? other : Component.translatableWithFallback(key, "%s", other);
    }
}
