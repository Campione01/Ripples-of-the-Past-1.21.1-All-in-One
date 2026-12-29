package rotp.addons.d4c;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.stand.StandSlots;
import rotp.core.init.ModEntityAttributes;

/** One contribution per part, on the holder. Each Stand reads its user's punch rate and cooldown share. */
final class D4CCorpseAttributes {
    private static final Bonus RANGE = total("left_arm_range", ModEntityAttributes.STAND_MAX_RANGE, 0.20);
    private static final Bonus BLOCK = add("left_arm_block", Attributes.BLOCK_INTERACTION_RANGE, 1.5);
    private static final Bonus ENTITY = add("left_arm_entity", Attributes.ENTITY_INTERACTION_RANGE, 1.5);
    private static final Bonus COOLDOWN = total("heart_cooldown", ModEntityAttributes.STAND_COOLDOWN, -0.15);
    private static final Bonus PUNCH = total("right_arm_punch", ModEntityAttributes.STAND_PUNCH_RATE, 0.20);
    private static final Bonus ATTACK = total("right_arm_attack", Attributes.ATTACK_SPEED, 0.10);
    private static final Bonus ARMOR = total("thorax_armor", Attributes.ARMOR, 0.25);
    private static final Bonus TOUGHNESS = total("thorax_toughness", Attributes.ARMOR_TOUGHNESS, 0.20);
    private static final Bonus KNOCKBACK = add("thorax_knockback", Attributes.KNOCKBACK_RESISTANCE, 0.25);
    private static final Bonus FALL = total("legs_fall", Attributes.FALL_DAMAGE_MULTIPLIER, -0.50);
    private static final Bonus SAFE = add("legs_safe", Attributes.SAFE_FALL_DISTANCE, 4);
    private static final Bonus TERRAIN = new Bonus(Attributes.MOVEMENT_EFFICIENCY,
            new AttributeModifier(D4CCorpseTravel.LEGS_EFFICIENCY_ID, 1, Operation.ADD_VALUE));

    private D4CCorpseAttributes() {}

    private static Bonus total(String id, Holder<Attribute> attribute, double amount) {
        return new Bonus(attribute, new AttributeModifier(D4CAddon.id("corpse/" + id), amount, Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static Bonus add(String id, Holder<Attribute> attribute, double amount) {
        return new Bonus(attribute, new AttributeModifier(D4CAddon.id("corpse/" + id), amount, Operation.ADD_VALUE));
    }

    private record Bonus(Holder<Attribute> attribute, AttributeModifier modifier) {
        void apply(LivingEntity holder, boolean active) {
            var map = holder.getAttributes();
            if (!map.hasAttribute(attribute) || map.hasModifier(attribute, modifier.id()) == active) return;
            var instance = map.getInstance(attribute);
            if (active) instance.addTransientModifier(modifier);
            else instance.removeModifier(modifier.id());
        }
    }

    // Read the current inventory even between custody scans.
    static Set<Item> parts(ServerPlayer player) {
        if (!player.isAlive()) return Set.of();
        Set<Item> parts = new HashSet<>();
        for (ResourceLocation id : D4CSaintCorpse.absorbed(player)) {
            Item part = D4CSaintCorpse.part(id);
            if (part != null) parts.add(part);
        }
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !D4CSaintCorpse.isCorpse(stack) || !D4CPhase2BService.countsAsRealCorpse(player, stack)) continue;
            if (D4CCorpseRegistry.isWrapper(stack.getItem())) parts.addAll(D4CCorpseRegistry.wrappedKinds(stack.getItem()));
            else parts.add(stack.getItem());
        }
        ItemStack cursor = player.containerMenu.getCarried();
        if (D4CSaintCorpse.isPart(cursor.getItem()) && D4CPhase2BService.countsAsRealCorpse(player, cursor)) {
            parts.add(cursor.getItem());
        }
        return parts;
    }

    static void apply(LivingEntity holder, Set<Item> parts) {
        boolean left = parts.contains(D4CAddon.SAINT_CORPSE_LEFT_ARM.get());
        boolean right = parts.contains(D4CAddon.SAINT_CORPSE_RIGHT_ARM.get());
        boolean thorax = parts.contains(D4CAddon.SAINT_CORPSE_THORAX.get());
        boolean legs = parts.contains(D4CAddon.SAINT_CORPSE_LEGS.get());
        RANGE.apply(holder, left);
        // Slot zero takes the user's range. Extra Stands take their base range from their own stats.
        int slots = StandSlots.extraSlots(holder);
        for (int slot = 1; slot <= slots; slot++) {
            var power = StandSlots.power(holder, slot);
            var stand = power == null ? null : power.getSummonedStandEntity();
            if (stand != null) RANGE.apply(stand, left);
        }
        COOLDOWN.apply(holder, parts.contains(D4CAddon.SAINT_CORPSE_HEART.get()));
        PUNCH.apply(holder, right);
        if (holder instanceof Player) {
            BLOCK.apply(holder, left);
            ENTITY.apply(holder, left);
            ATTACK.apply(holder, right);
        }
        ARMOR.apply(holder, thorax);
        TOUGHNESS.apply(holder, thorax);
        KNOCKBACK.apply(holder, thorax);
        FALL.apply(holder, legs);
        SAFE.apply(holder, legs);
        TERRAIN.apply(holder, legs);
        D4CCorpseTravel.refreshRider(holder, legs);
    }
}
