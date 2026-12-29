package rotp.addons.d4c;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.core.init.ModStatusEffects;

@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCorpseProtection {
    private D4CCorpseProtection() {}

    // Added sees the incoming layer after the left eye and before vanilla merges it with the active one.
    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        LivingEntity holder = event.getEntity();
        MobEffectInstance incoming = event.getEffectInstance();
        if (holder.level().isClientSide() || incoming.getDuration() <= 0
                || incoming.getEffect().value().getCategory() != MobEffectCategory.HARMFUL
                || !hindersMovement(incoming)
                || !D4CCorpseService.holdsPart(holder, D4CAddon.SAINT_CORPSE_SPINE.get())
                || holder.hasEffect(D4CAddon.LOVE_TRAIN)
                        && D4CCorpseService.crossesLoveTrain(holder, event.getEffectSource())) return;

        for (var layer = incoming; layer != null && layer != event.getOldEffectInstance(); layer = layer.hiddenEffect) {
            if (layer.duration > 0) layer.duration = (int) Math.ceil(layer.duration * 0.4D);
        }
    }

    private static boolean hindersMovement(MobEffectInstance effect) {
        if (effect.is(MobEffects.MOVEMENT_SLOWDOWN) || effect.is(MobEffects.DIG_SLOWDOWN)
                || effect.is(MobEffects.LEVITATION) || effect.is(ModStatusEffects.MISSHAPEN_LEGS)
                || effect.is(ModStatusEffects.SENSORY_OVERLOAD)) return true;

        // Freeze, stun and immobilization declare their own movement penalties, as can other effects.
        boolean[] penalty = {false};
        effect.getEffect().value().createModifiers(effect.getAmplifier(), (attribute, modifier) -> {
            if (modifier.amount() < 0 && (attribute.equals(Attributes.MOVEMENT_SPEED)
                    || attribute.equals(Attributes.FLYING_SPEED) || attribute.equals(NeoForgeMod.SWIM_SPEED)
                    || attribute.equals(Attributes.JUMP_STRENGTH) || attribute.equals(Attributes.STEP_HEIGHT)
                    || attribute.equals(Attributes.MOVEMENT_EFFICIENCY)
                    || attribute.equals(Attributes.WATER_MOVEMENT_EFFICIENCY))) penalty[0] = true;
        });
        return penalty[0];
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onArmorHurt(ArmorHurtEvent event) {
        LivingEntity holder = event.getEntity();
        if (event.getArmorMap().isEmpty() || !hasThorax(holder)) return;
        event.getArmorMap().forEach((slot, entry) -> {
            if (entry.newDamage >= 1.0F && entry.armorItemStack.isDamageableItem()) {
                entry.newDamage = reducedWear(holder, slot, (int) entry.newDamage);
            }
        });
    }

    // Wolf armor, enchantments and helmets in sunlight pay durability outside ArmorHurtEvent.
    public static int directArmorWear(LivingEntity holder, EquipmentSlot slot, int wear) {
        var piece = holder.getItemBySlot(slot);
        return wear > 0 && piece.getItem() instanceof ArmorItem && piece.isDamageableItem() && hasThorax(holder)
                ? reducedWear(holder, slot, wear) : wear;
    }

    private static boolean hasThorax(LivingEntity holder) {
        return !holder.level().isClientSide() && D4CCorpseService.holdsPart(holder, D4CAddon.SAINT_CORPSE_THORAX.get());
    }

    private static int reducedWear(LivingEntity holder, EquipmentSlot slot, int wear) {
        // NeoForge truncates wear before Unbreaking. Carry the saved tenths separately for each worn slot.
        String key = "rotp_d4c:thorax_saved_tenths/" + slot.getName();
        var data = holder.getPersistentData();
        long saved = 3L * wear + data.getByte(key);
        if (saved % 10 == 0) data.remove(key);
        else data.putByte(key, (byte) (saved % 10));
        return wear - (int) (saved / 10);
    }
}
