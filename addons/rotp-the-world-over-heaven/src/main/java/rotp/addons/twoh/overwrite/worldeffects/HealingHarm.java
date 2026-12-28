package rotp.addons.twoh.overwrite.worldeffects;

import static rotp.core.api.entity.LivingRevivalKind.LETHAL_DAMAGE_RESCUE;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

/**
 * Gives a being what a harm would have taken from it, where a world rule turns that harm into healing. The harm itself does
 * not happen: no wound, no cry, no wear, nobody to be angry with. A being that is a thing takes no harm, so none heals it.
 */
public final class HealingHarm {
    /** After a harm the game lets only what exceeds it through for so long. */
    private static final int PAUSE_TICKS = 10;
    private static final float FREEZE_HURTS_EXTRA_FACTOR = 5;
    private static final Map<LivingEntity, Counted> COUNTED = new WeakHashMap<>();

    /** @param tick the being's own age when its pause began */
    private record Counted(int tick, float amount) {}

    private HealingHarm() {}

    /**
     * To be called before the armour of the aura registers itself: that one would stop most of these harms first, and he whom
     * it shields would be the only one whom they do not heal.
     */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, HealingHarm::onIncoming);
    }

    private static void onIncoming(LivingIncomingDamageEvent event) {
        LivingEntity hit = event.getEntity();
        DamageSource source = event.getSource();
        if (!(hit.level() instanceof ServerLevel level) || LivingRevivalBlockers.isBlocked(hit, LETHAL_DAMAGE_RESCUE)
                || !TwohWorldRuleHooks.healsDamage(hit, source)) return;
        event.setCanceled(true);
        LivingEntity body = hit;
        float loss = pastDefences(level, hit, source, counted(hit, source, reaching(hit, source, event.getAmount())));
        if (hit instanceof StandEntity stand) {
            loss = pastStand(stand, source, loss);
            if (stand.requiresUser() && stand.getUser() != null) body = stand.getUser();
        }
        loss = pastResolve(body, source, loss);
        if (loss > 0) body.heal(loss);
    }

    private static float reaching(LivingEntity hit, DamageSource source, float amount) {
        if (hit.isDamageSourceBlocked(source)) return 0;
        return source.is(DamageTypeTags.IS_FREEZING) && hit.getType().is(EntityTypeTags.FREEZE_HURTS_EXTRA_TYPES)
                ? amount * FREEZE_HURTS_EXTRA_FACTOR : amount;
    }

    /** What of it counts so soon after the harm before, be that one that wounded or one that healed. */
    private static float counted(LivingEntity hit, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_COOLDOWN)) return amount;
        Counted last = COUNTED.get(hit);
        int since = last == null ? PAUSE_TICKS : hit.tickCount - last.tick();
        // A new body of the same player starts at age zero.
        boolean paused = since >= 0 && since < PAUSE_TICKS;
        float before = Math.max(paused ? last.amount() : 0, hit.invulnerableTime > PAUSE_TICKS ? hit.lastHurt : 0);
        if (amount <= before) return 0;
        COUNTED.put(hit, new Counted(paused ? last.tick() : hit.tickCount, amount));
        return amount - before;
    }

    /** As LivingEntity#actuallyHurt reckons it, but no armour wears and no statistic counts. */
    private static float pastDefences(ServerLevel level, LivingEntity hit, DamageSource source, float amount) {
        if (amount > 0 && !source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            amount = CombatRules.getDamageAfterAbsorb(hit, amount, source, hit.getArmorValue(),
                    (float) hit.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        }
        if (source.is(DamageTypeTags.BYPASSES_EFFECTS)) return amount;
        amount = pastResistance(hit, source, amount);
        return amount <= 0 || source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS) ? amount
                : CombatRules.getDamageAfterMagicAbsorb(amount, EnchantmentHelper.getDamageProtection(level, hit, source));
    }

    private static float pastResistance(LivingEntity body, DamageSource source, float amount) {
        var resistance = body.getEffect(MobEffects.DAMAGE_RESISTANCE);
        return resistance == null || source.is(DamageTypeTags.BYPASSES_RESISTANCE) ? amount
                : Math.max(0, amount * (25 - (resistance.getAmplifier() + 1) * 5) / 25F);
    }

    /** What a Stand passes on to its user when it does not guard. */
    private static float pastStand(StandEntity stand, DamageSource source, float amount) {
        LivingEntity user = stand.getUser();
        if (user != null && !source.is(DamageTypeTags.BYPASSES_EFFECTS) && !DefencePiercing.piercesDamageCaps(source)) {
            amount = pastResistance(user, source, amount);
        }
        return !stand.canBlockDamage(source) || DefencePiercing.piercesMitigation(source) ? amount
                : amount * (1 - StandStatFormulas.getPhysicalResistance(stand.getDurability(), stand.getAttackDamage(), 0, amount));
    }

    private static float pastResolve(LivingEntity body, DamageSource source, float amount) {
        StandPower power = StandPower.get(body);
        return power == null || DefencePiercing.piercesMitigation(source) ? amount
                : amount * (1 - power.resolveCounter.getResolveDmgReduction(power, body));
    }
}
