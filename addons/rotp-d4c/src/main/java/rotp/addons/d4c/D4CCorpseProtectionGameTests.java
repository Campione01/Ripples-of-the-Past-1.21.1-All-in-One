package rotp.addons.d4c;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.item.enchantment.effects.DamageItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.nullification.StandStatusOrigins;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseProtectionGameTests {
    private static final String BATCH = "d4c_corpse_protection";
    private static final Vec3 POSITION = new Vec3(1.5D, 2.0D, 1.5D);

    private D4CCorpseProtectionGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void spineShortensOnlyIncomingMovementPenaltiesOnce(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "SpineWearer", POSITION);
            Item spine = D4CAddon.SAINT_CORPSE_SPINE.get();
            ItemStack carried = issue(helper, registry, holder, spine);
            holder.setItemSlot(EquipmentSlot.OFFHAND, carried);
            apply(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 100, 40);
            apply(helper, holder, MobEffects.DIG_SLOWDOWN, 101, 41);
            apply(helper, holder, MobEffects.LEVITATION, 100, 40);
            apply(helper, holder, ModStatusEffects.IMMOBILIZE, 100, 40);
            apply(helper, holder, MobEffects.POISON, 100, 100);
            apply(helper, holder, MobEffects.MOVEMENT_SPEED, 100, 100);
            holder.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50));
            duration(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 40);
            holder.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            apply(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 100, 100);

            PowerClass.STAND.attachGet(holder).setStand(ModStands.STAR_PLATINUM.get());
            holder.setItemSlot(EquipmentSlot.OFFHAND, carried);
            helper.assertTrue(D4CCorpseEvents.absorb(holder, carried).isEmpty()
                    && D4CSaintCorpse.hasAbsorbed(holder, spine), "Could not absorb the carried spine");
            holder.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            apply(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 100, 40);
            helper.assertTrue(registry.setLimit(spine, 2), "Could not issue a second spine");
            holder.setItemSlot(EquipmentSlot.OFFHAND, issue(helper, registry, holder, spine));
            holder.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            apply(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 100, 40);
            holder.removeEffect(MobEffects.LEVITATION);
            apply(helper, holder, MobEffects.LEVITATION, MobEffectInstance.INFINITE_DURATION,
                    MobEffectInstance.INFINITE_DURATION);
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void completeCorpseKeepsTheLeftEyeAndLoveTrainRules(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "SpineWhole", POSITION);
            ServerPlayer source = D4CCorpseTestPlayers.silent(helper, "SpineSource", POSITION.add(2, 0, 0));
            holder.setItemSlot(EquipmentSlot.MAINHAND, issue(helper, registry, holder, D4CAddon.COMPLETE_SAINT_CORPSE.get()));
            apply(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 150, 60);
            var incoming = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1);
            StandStatusOrigins.apply(holder, incoming, source);
            duration(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 20);
            helper.assertTrue(incoming.getDuration() == 100
                    && StandStatusOrigins.hasTrackedEffect(holder, MobEffects.MOVEMENT_SLOWDOWN),
                    "The Stand layer lost its origin or modified the caller's effect");
            StandStatusOrigins.clear(holder, ignored -> false);
            duration(helper, holder, MobEffects.MOVEMENT_SLOWDOWN, 60);

            holder.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            hit(helper, holder, 16.0F);
            helper.assertTrue(holder.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 3,
                    "The whole corpse did not spare one of four points of wear");
            apply(helper, holder, D4CAddon.LOVE_TRAIN, 100, 100);
            helper.assertFalse(holder.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 100), source),
                    "Ordinary Levitation crossed Love Train");
            try (var ignored = HitAnswerExemptions.register(D4CAddon.id("spine_test_crossing"),
                    (victim, damage) -> victim == holder && damage.getDirectEntity() == source)) {
                holder.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 100), source);
                duration(helper, holder, MobEffects.LEVITATION, 100);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void thoraxSparesThreeOfTenSmallHitsPerSlotAcrossALoad(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "ThoraxWearer", POSITION);
            holder.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            holder.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            holder.setItemSlot(EquipmentSlot.OFFHAND, issue(helper, registry, holder, D4CAddon.SAINT_CORPSE_THORAX.get()));
            for (int i = 0; i < 3; i++) hit(helper, holder, 1.0F);
            wear(helper, holder, 3);
            var saved = holder.saveWithoutId(new CompoundTag());
            holder.discard();
            ServerPlayer loaded = D4CCorpseTestPlayers.silent(helper, holder.getGameProfile(), POSITION);
            loaded.load(saved);
            for (int i = 0; i < 7; i++) hit(helper, loaded, 1.0F);
            wear(helper, loaded, 7);
            loaded.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            for (int i = 0; i < 4; i++) hit(helper, loaded, 1.0F);
            wear(helper, loaded, 11);
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void enchantmentWearIsSparedOnlyOnWornArmor(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "ThoraxEnchant", POSITION);
            holder.setItemSlot(EquipmentSlot.OFFHAND, issue(helper, registry, holder, D4CAddon.SAINT_CORPSE_THORAX.get()));
            holder.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            holder.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            var armor = new EnchantedItemInUse(holder.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST, holder);
            var sword = new EnchantedItemInUse(holder.getMainHandItem(), EquipmentSlot.MAINHAND, holder);
            var cost = new DamageItem(LevelBasedValue.constant(2.0F));
            for (int i = 0; i < 5; i++) {
                cost.apply(holder.serverLevel(), 1, armor, holder, holder.position());
                cost.apply(holder.serverLevel(), 1, sword, holder, holder.position());
            }
            helper.assertTrue(armor.itemStack().getDamageValue() == 7 && sword.itemStack().getDamageValue() == 10,
                    "The thorax must spare the worn armor alone");
            holder.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            for (int i = 0; i < 5; i++) cost.apply(holder.serverLevel(), 1, armor, holder, holder.position());
            helper.assertTrue(armor.itemStack().getDamageValue() == 17, "An unworn chestplate stayed protected");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void absorbedPartsProtectTheWolfAndItsBodyArmor(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "ArmorOwner", POSITION);
            Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, 3, 2, 1);
            try {
                wolf.tame(owner);
                PowerClass.STAND.attachGet(wolf).setStand(ModStands.STAR_PLATINUM.get());
                wolf.setBodyArmorItem(new ItemStack(Items.WOLF_ARMOR));
                float health = wolf.getHealth();
                hit(helper, wolf, 9.75F);
                helper.assertTrue(wolf.getBodyArmorItem().getDamageValue() == 10, "Wolf armor wear control");
                var parts = List.of(D4CAddon.SAINT_CORPSE_THORAX.get(), D4CAddon.SAINT_CORPSE_SPINE.get());
                for (Item part : parts) {
                    owner.setItemSlot(EquipmentSlot.MAINHAND, issue(helper, registry, owner, part));
                    helper.assertTrue(D4CCompanions.absorb(owner, wolf, owner.getMainHandItem()), "Wolf rejected " + part);
                }
                apply(helper, wolf, MobEffects.MOVEMENT_SLOWDOWN, 100, 40);
                hit(helper, wolf, 9.75F);
                helper.assertTrue(wolf.getBodyArmorItem().getDamageValue() == 17 && wolf.getHealth() == health,
                        "The thorax must spare three points of wolf armor without changing damage absorption");
                for (Item part : parts) {
                    helper.assertTrue(D4CCompanions.extract(owner, wolf, part), "Could not return " + part);
                }
                apply(helper, wolf, MobEffects.MOVEMENT_SLOWDOWN, 100, 100);
                hit(helper, wolf, 9.75F);
                helper.assertTrue(wolf.getBodyArmorItem().getDamageValue() == 27, "Wolf armor stayed protected");
            } finally {
                wolf.discard();
            }
        });
        helper.succeed();
    }

    private static ItemStack issue(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer holder, Item item) {
        ItemStack stack = new ItemStack(item);
        helper.assertTrue(registry.allocateForIssue(stack, false, holder), "Could not issue " + item);
        return stack;
    }

    private static void apply(GameTestHelper helper, LivingEntity holder, Holder<MobEffect> type, int ticks, int expected) {
        helper.assertTrue(holder.addEffect(new MobEffectInstance(type, ticks)), "Could not apply " + type);
        duration(helper, holder, type, expected);
    }

    private static void duration(GameTestHelper helper, LivingEntity holder, Holder<MobEffect> type, int expected) {
        var effect = holder.getEffect(type);
        helper.assertTrue(effect != null && effect.getDuration() == expected, "Expected " + expected + " ticks of "
                + type + ", got " + effect);
    }

    private static void hit(GameTestHelper helper, LivingEntity holder, float amount) {
        holder.invulnerableTime = 0;
        helper.assertTrue(holder.hurt(holder.damageSources().cactus(), amount), "Cactus hit did not land");
    }

    private static void wear(GameTestHelper helper, ServerPlayer holder, int expected) {
        for (var slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST)) {
            int actual = holder.getItemBySlot(slot).getDamageValue();
            helper.assertTrue(actual == expected, slot + " lost " + actual + " durability, expected " + expected);
        }
    }
}
