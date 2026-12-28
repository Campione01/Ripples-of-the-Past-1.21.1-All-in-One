package rotp.addons.twoh.overwrite.taken;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.Tags;
import rotp.core.init.ModDamageTypes;

/**
 * What sort of damage a blow was: the hint for its icon, and its words when nothing else names it. An arrow is what the
 * entity tag minecraft:arrows names; every other projectile is a shot.
 */
public enum HitKind {
    BLOW, ARROW, SHOT, BLAST, STAND, FIRE, FROST, LIGHTNING, FALL, IMPACT, THORNS, DROWNING, SUFFOCATION, HUNGER, MAGIC,
    EFFECT, OTHER;

    public Component words() {
        return Component.translatable("rotp_twoh.hit_taken.kind." + name().toLowerCase(Locale.ROOT));
    }

    public static HitKind of(DamageSource source) {
        if (source.is(DamageTypeTags.IS_EXPLOSION)) return BLAST;
        if (source.is(DamageTypeTags.IS_PROJECTILE)) {
            Entity direct = source.getDirectEntity();
            return direct != null && direct.getType().is(EntityTypeTags.ARROWS) ? ARROW : SHOT;
        }
        if (source.is(DamageTypeTags.IS_FIRE)) return FIRE;
        if (source.is(DamageTypeTags.IS_FREEZING)) return FROST;
        if (source.is(DamageTypeTags.IS_LIGHTNING)) return LIGHTNING;
        if (source.is(DamageTypeTags.IS_FALL)) return FALL;
        if (source.is(DamageTypeTags.IS_DROWNING)) return DROWNING;
        if (source.is(DamageTypeTags.DAMAGES_HELMET) || source.is(DamageTypes.FLY_INTO_WALL)
                || source.is(ModDamageTypes.ENTITY_FLEW_INTO)) return IMPACT;
        if (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH) || source.is(DamageTypes.THORNS)) return THORNS;
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return SUFFOCATION;
        if (source.is(DamageTypes.STARVE)) return HUNGER;
        if (source.is(Tags.DamageTypes.IS_MAGIC)) return MAGIC;
        return source.getEntity() != null ? BLOW : OTHER;
    }
}
