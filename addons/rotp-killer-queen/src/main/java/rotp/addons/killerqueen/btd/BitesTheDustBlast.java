package rotp.addons.killerqueen.btd;

import net.minecraft.world.damagesource.DamageTypes;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenConfig;
import rotp.core.api.damage.LateDefences;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.power.NativeGifts;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/**
 * The blast of Bites the Dust (owner, 2026-11-18): no code kill, but a fixed piercing part that ignores defence and
 * damage caps plus an explosion of a share of the target's own maximum health, dealt on the same tick. A totem still
 * saves its holder; Creative and spectator players take nothing.
 */
public final class BitesTheDustBlast {
    /**
     * Armour, enchantments, effects, shields, the hurt cooldown and the core's guard, caps and mitigation pass. It does
     * not pierce invulnerable states (jojo_ripples:pierces_invulnerability): an erase keeps its user out of the blast
     * (owner G3), and King Crimson's last chance answers it as it answers any killing hit.
     */
    public static final ResourceKey<DamageType> PIERCING_DAMAGE =
            ResourceKey.create(
                    Registries.DAMAGE_TYPE,
                    KillerQueenAddon.id("bite_the_dust"));
    /** An explosion (minecraft:is_explosion) that never scales with the difficulty. */
    public static final ResourceKey<DamageType> EXPLOSION_DAMAGE =
            ResourceKey.create(
                    Registries.DAMAGE_TYPE,
                    KillerQueenAddon.id("bite_the_dust_explosion"));

    private BitesTheDustBlast() {}

    /**
     * Blows the target up, crediting {@code attacker} where there is one. Returns whether the blast was dealt (false
     * for a Creative or spectator player, a dead target or a client).
     */
    public static boolean strike(
            LivingEntity target, @Nullable Entity attacker) {
        if (target.level().isClientSide()
                || !target.isAlive()
                || target instanceof Player player
                        && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        float explosion = target.getMaxHealth()
                * KillerQueenConfig.blastMaxHealthFraction();
        float piercing = KillerQueenConfig.blastPiercingDamage();
        // a player the server would not let the user harm (PvP off, the same team) is blown up all the same, uncredited
        Entity credit = attacker instanceof Player user
                && target instanceof Player victim
                && !victim.canHarmPlayer(user)
                        ? null
                        : attacker;
        int totems = totemsInHands(target);
        // one attack of two parts (EP3-02): a fate's dodge evades both, a result a fate carries on it is dealt once
        try (FateLedger.AttackScope blast = FateLedger.attackInstance()) {
            // the explosion first: the piercing part passes the hurt cooldown it starts, not the other way round
            if (explosion > 0.0F) {
                target.hurt(
                        source(target, EXPLOSION_DAMAGE, credit)
                                .orElseGet(() -> target.damageSources()
                                        .explosion(credit, credit)),
                        explosion);
            }
            if (!target.isAlive() || totemsInHands(target) < totems) {
                return true;
            }
            if (piercing > 0.0F) {
                LimitBreakingHits.hurt(target,
                        source(target, PIERCING_DAMAGE, credit)
                                .orElseGet(() -> source(target, DamageTypes.MAGIC, credit).orElseThrow()),
                        piercing);
            }
        }
        return true;
    }

    /**
     * What {@link #strike} would leave of its target, settled now and dealt later (method 2's press, DESIGN 3.3). A
     * creature that would have survived it by a rule of its own does so when the death comes due (FateLedger#settled).
     */
    public record Settled(boolean dies, float healthAfter, boolean totemUsed) {}

    /**
     * The dry run of {@link #strike}: the explosion part through armour and toughness, Resistance, the protection
     * enchantments, the core's LateDefences (Resolve) and absorption, in the order of LivingEntity's own absorb steps but
     * through the public helpers alone (the entity's methods would wear the armour and award statistics); the piercing
     * part through LateDefences, which true damage passes but for an add-on's share, and absorption; a hand totem saving
     * at 1 health. Null for a target the blast spares. Other mods' damage hooks are not asked.
     */
    @Nullable
    public static Settled settle(LivingEntity target, @Nullable Entity attacker) {
        if (target.level().isClientSide()
                || !target.isAlive()
                || target instanceof Player player
                        && (player.isCreative() || player.isSpectator())) {
            return null;
        }
        float health = target.getHealth();
        float absorption = target.getAbsorptionAmount();
        boolean totem = totemsInHands(target) > 0;
        float explosion = target.getMaxHealth() * KillerQueenConfig.blastMaxHealthFraction();
        if (explosion > 0.0F) {
            DamageSource source = source(target, EXPLOSION_DAMAGE, attacker)
                    .orElseGet(() -> target.damageSources().explosion(attacker, attacker));
            float damage = CombatRules.getDamageAfterAbsorb(
                    target, explosion, source, (float) target.getArmorValue(),
                    (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
            damage = Math.max(damage * (25 - NativeGifts.resistanceLevel(target) * 5) / 25.0F, 0.0F);
            if (damage > 0.0F && target.level() instanceof ServerLevel level) {
                float protection = EnchantmentHelper.getDamageProtection(level, target, source);
                if (protection > 0.0F) {
                    damage = CombatRules.getDamageAfterMagicAbsorb(damage, protection);
                }
            }
            damage = LateDefences.past(target, source, damage);
            float absorbed = Math.min(absorption, damage);
            absorption -= absorbed;
            health -= damage - absorbed;
        }
        if (health <= 0.0F) {
            return totem ? new Settled(false, 1.0F, true) : new Settled(true, 0.0F, false);
        }
        DamageSource piercingSource = source(target, PIERCING_DAMAGE, attacker)
                .orElseGet(() -> source(target, DamageTypes.MAGIC, attacker).orElseThrow());
        float piercing = LateDefences.past(target, piercingSource, KillerQueenConfig.blastPiercingDamage());
        float absorbed = Math.min(absorption, piercing);
        health -= piercing - absorbed;
        if (health <= 0.0F) {
            return totem ? new Settled(false, 1.0F, true) : new Settled(true, 0.0F, false);
        }
        return new Settled(false, health, false);
    }

    /** The blast as the target's invulnerability is asked about it: whether it can reach him at all now. */
    static boolean outOfReach(LivingEntity target) {
        return target.isInvulnerableTo(source(target, EXPLOSION_DAMAGE, null)
                .orElseGet(() -> target.damageSources().explosion(null, null)));
    }

    private static Optional<DamageSource> source(
            LivingEntity target,
            ResourceKey<DamageType> type,
            @Nullable Entity attacker) {
        Optional<Holder.Reference<DamageType>> holder =
                target.level().registryAccess()
                        .registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolder(type);
        // from the target's own place: no shield faces it and no knockback has a side
        return holder.map(value -> new DamageSource(
                value, null, attacker, target.position()));
    }

    static int totemsInHands(LivingEntity target) {
        int count = 0;
        for (InteractionHand hand : InteractionHand.values()) {
            if (target.getItemInHand(hand).is(Items.TOTEM_OF_UNDYING)) {
                count += target.getItemInHand(hand).getCount();
            }
        }
        return count;
    }
}
