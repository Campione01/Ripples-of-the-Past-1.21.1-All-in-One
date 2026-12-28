package rotp.addons.anubis.memory;

import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.ledger.Attack;
import rotp.addons.anubis.ledger.Attack.Kind;
import rotp.addons.anubis.ledger.AttackSignature;
import rotp.addons.anubis.ledger.Opponent;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandDamageContext;

/** By what the spirit tells attacks apart, and which of them are of a special kind. */
final class Signatures {
    private Signatures() {}

    /** Null for harm that is no attack: nobody is behind it, or it works inside the body. */
    @Nullable
    static AttackSignature of(DamageSource source) {
        LivingEntity dealer = isNoAttack(source) ? null : dealer(source);
        return dealer == null ? null : new AttackSignature(Opponent.of(dealer), attack(source, dealer));
    }

    /** The being behind a hit: the user of a Stand, the shooter of a projectile, whoever lit the fuse. */
    @Nullable
    static LivingEntity dealer(DamageSource source) {
        LivingEntity origin = CreatureBonds.attackOrigin(source);
        if (origin != null) {
            return origin;
        }
        StandDamageContext.Owner stand = StandDamageContext.attackerOf(source);
        return stand == null ? null : stand.power().getUser();
    }

    private static boolean isNoAttack(DamageSource source) {
        return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypes.THORNS) || FateLedger.isFate(source)
                // Blood loss, poison, what a Stand hands on to its user: neither a shield nor a push has to do with it.
                || source.is(DamageTypeTags.BYPASSES_SHIELD) && source.is(DamageTypeTags.NO_KNOCKBACK);
    }

    private static Attack attack(DamageSource source, LivingEntity dealer) {
        ResourceLocation move = runningMove(dealer);
        if (move != null) {
            return Attack.move(move);
        }
        Entity thing = source.getDirectEntity();
        ResourceLocation damage = source.typeHolder().unwrapKey().map(ResourceKey::location).orElse(DamageTypes.GENERIC.location());
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            return new Attack(Kind.BLAST, damage, Optional.ofNullable(thing).map(Signatures::kindOf));
        }
        if (thing != null && !(thing instanceof LivingEntity)) {
            return new Attack(Kind.SHOT, kindOf(thing), Optional.of(damage));
        }
        ItemStack weapon = source.getWeaponItem();
        return new Attack(Kind.BLOW, damage, weapon == null || weapon.isEmpty() ? Optional.empty()
                : Optional.of(BuiltInRegistries.ITEM.getKey(weapon.getItem())));
    }

    private static ResourceLocation kindOf(Entity thing) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(thing.getType());
    }

    /** What the core says of the hit that lands now, long after the press as well. */
    @Nullable
    private static ResourceLocation runningMove(LivingEntity dealer) {
        PowerAbilityScope.Scope scope = PowerAbilityScope.current();
        ResourceLocation id = scope == null || scope.user() != dealer ? null : scope.sourceId();
        // For whatever has no name of its own it says only whose Stand or which projectile it is.
        return id == null || JojoRegistries.DEFAULT_STANDS_REG.containsKey(id) || BuiltInRegistries.ENTITY_TYPE.containsKey(id)
                ? null : id;
    }

    // -- Kinds ----------------------------------------------------------------------------------------------------------------

    /** Whether one look is not enough to know it. */
    static boolean isStrong(Attack attack) {
        Ability ability = abilityOf(attack);
        return attack.kind() == Kind.BLAST || ability instanceof StandEntityHeavyPunchAbility
                || ability instanceof StandEntityHeavyPunchChargedAbility;
    }

    static boolean isBarrage(Attack attack) {
        return abilityOf(attack) instanceof StandEntityBarrageAbility;
    }

    /** The core's name for a move is that of the Stand or power, a slash, and its own among the moves of that one. */
    @Nullable
    private static Ability abilityOf(Attack attack) {
        String path = attack.what().getPath();
        int slash = path.lastIndexOf('/');
        if (attack.kind() != Kind.MOVE || slash < 0) {
            return null;
        }
        ResourceLocation owner = attack.what().withPath(path.substring(0, slash));
        PowerType type = JojoRegistries.DEFAULT_STANDS_REG.get(owner);
        if (type == null) {
            type = JojoRegistries.PLAYER_POWER_TYPES_REG.get(owner);
        }
        return type == null ? null : type.getBaseMoveset().getAbility(path.substring(slash + 1));
    }
}
