package rotp.addons.anubis.strike;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentTarget;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeInfusion;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.host.Hosts;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.AttributeUtil;
import rotp.core.util.functions.DamageUtil;

/** What happens to one being or thing the blade comes to on its way, when it is meant. */
final class BladeHit {
    /** What the game itself gives to every hit. */
    private static final float PUSH_OF_ANY_HIT = 0.4F;
    /** As in the game: a step of knockback of an enchantment, in strength of push. */
    static final float PUSH_OF_A_KNOCKBACK_STEP = 0.5F;
    private static final float STATISTIC_PER_DAMAGE_POINT = 10;

    /** Whom a stroke is cutting at this moment that leaves armour as it was; the game's event about armour does not say. */
    @Nullable
    private static LivingEntity cutThroughArmour;

    private BladeHit() {}

    static boolean leavesArmourWhole(LivingEntity being) {
        return being == cutThroughArmour;
    }

    /** @return whether they were hurt by it, or whatever flew there has turned back */
    static boolean land(Wielder wielder, Stroke stroke, Sweep.Met met, float damagePoints) {
        LivingEntity body = wielder.body();
        Entity struck = met.body();
        if (!mayStrike(body, struck)) {
            return false;
        }
        if (struck instanceof Projectile shot && shot.getType().is(EntityTypeTags.REDIRECTABLE_PROJECTILE)) {
            return shot.deflect(ProjectileDeflection.AIM_DEFLECT, body, wielder.holder(), true);
        }
        ServerLevel level = (ServerLevel) body.level();
        BladeInfusion infusion = (stroke == Stroke.PHASING || stroke == Stroke.DRAW_SLASH)
                && BladeInfusions.runs(wielder.holder()) ? wielder.grip().infusion() : null;
        BladeDamage damage = BladeDamage.of(wielder, stroke, infusion == null ? 0 : infusion.armourPassed());
        boolean opensUp = struck instanceof LivingEntity living && WindUps.isWindingUp(living);
        float amount = damagePoints * (opensUp ? stroke.intoWindUpScale() : 1);
        float knockbackSteps;
        if (wielder.lent()) {
            LentBlade blade = LentBlade.of(wielder);
            amount += blade.edgeInAStroke(level, struck, damage);
            knockbackSteps = blade.knockbackSteps(level, struck, damage);
        } else {
            amount = EnchantmentHelper.modifyDamage(level, wielder.sword(), struck, damage, amount);
            knockbackSteps = EnchantmentHelper.modifyKnockback(level, wielder.sword(), struck, damage,
                    (float) AttributeUtil.getValueOrDefault(body, Attributes.ATTACK_KNOCKBACK, 0));
        }
        if (infusion != null) amount *= BladeInfusions.STROKE_SCALE;
        float push = stroke.pushStrength() + knockbackSteps * PUSH_OF_A_KNOCKBACK_STEP;
        damage.forTheCore().jojo_ripples$modifyKnockback(push - PUSH_OF_ANY_HIT, 1);

        float healthBefore = struck instanceof LivingEntity living ? living.getHealth() : 0;
        if (!hurt(body, met.contact(), damage, amount)) {
            return false;
        }
        runEnchantments(wielder, struck, damage, level);
        if (struck instanceof LivingEntity living) {
            body.setLastHurtMob(living);
            wielder.holder().setLastHurtMob(living);
            if (body instanceof Player player) {
                player.awardStat(Stats.DAMAGE_DEALT, Math.round((healthBefore - living.getHealth()) * STATISTIC_PER_DAMAGE_POINT));
                // What another mod's sword does at a blow of its own stays with its own blows.
                if (Hosts.kindOf(wielder.sword()).hasScabbard() && wielder.sword().hurtEnemy(living, player)) {
                    wielder.sword().postHurtEnemy(living, player);
                }
            }
            BladeBonds.onBlow(wielder, living, infusion);
        }
        return true;
    }

    private static boolean mayStrike(LivingEntity body, Entity struck) {
        if (body instanceof StandEntity stand) {
            return stand.canAttackEntity(struck);
        }
        if (!struck.isAttackable() || struck.skipAttackInteraction(body)) {
            return false;
        }
        if (body instanceof Player player) {
            // Only the event: the game's own hook would also tell the item, and a foreign sword would begin a move of its own.
            return !NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, struck)).isCanceled();
        }
        return !(struck instanceof LivingEntity living) || body.canAttack(living);
    }

    private static boolean hurt(LivingEntity body, Entity contact, BladeDamage damage, float amount) {
        LivingEntity before = cutThroughArmour;
        cutThroughArmour = damage.passesMatter() && contact instanceof LivingEntity living ? living : null;
        try {
            return body instanceof StandEntity stand
                    ? EntityActionInstance.standEntityAttack(stand, contact, damage, amount, false)
                    : DamageUtil.hurtThroughInvulTicks(contact, damage, amount);
        } finally {
            cutThroughArmour = before;
        }
    }

    private static void runEnchantments(Wielder wielder, Entity struck, BladeDamage damage, ServerLevel level) {
        if (!wielder.lent()) {
            EnchantmentHelper.doPostAttackEffectsWithItemSource(level, struck, damage, wielder.sword());
        } else if (wielder.hand() == InteractionHand.OFF_HAND) {
            // For a Stand the core has done it already, but only with what lies in its main hand.
            ItemStack sword = wielder.sword();
            EnchantedItemInUse inUse = new EnchantedItemInUse(sword, EquipmentSlot.MAINHAND, wielder.body());
            ItemEnchantments enchantments = Objects.requireNonNull(
                    sword.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
            enchantments.entrySet().forEach(entry -> entry.getKey().value()
                    .doPostAttack(level, entry.getIntValue(), inUse, EnchantmentTarget.ATTACKER, struck, damage));
        }
    }
}
