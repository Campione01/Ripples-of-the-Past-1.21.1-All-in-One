package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.addons.twoh.ItemGrantService.Mode;
import rotp.addons.twoh.ItemGrantService.Result;
import rotp.addons.twoh.ItemGrantService.Settings;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemGrantPricing;
import rotp.addons.twoh.overwrite.ItemProperties;
import rotp.addons.twoh.overwrite.ItemProperties.Effect;
import rotp.addons.twoh.overwrite.NeverConsumed;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ItemGrantGameTests {
    private static final Settings FULL = new Settings(600, 4, 3, 3);
    private static final Settings BASE = new Settings(600, 4, 1, 1);
    private static final UUID AUTHOR = UUID.fromString("6f36d71a-9894-4da5-aac0-96cb2c81ef03");

    private ItemGrantGameTests() {}

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void aLastingEffectOnAnItemCostsAQuarterMoreThanTheLongestTimedOne(GameTestHelper helper) {
        var server = ItemGrantService.serverSettings();
        var ring = new ItemStack(Items.STICK);
        var speed = List.of(effect("speed", 1));
        helper.assertValueEqual(ItemGrantService.prepare(ring, Mode.AURA, speed, server.maxSeconds() * 20, server).cost(),
                80L, "Ten minutes of Speed on an item");
        helper.assertValueEqual(ItemGrantService.prepare(ring, Mode.AURA, speed, -1, server).cost(), 100L,
                "Lasting Speed on an item");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItems")
    public static void b48ProtectedDrinkAppliesRewrittenGrantWithoutExtraCooldown(GameTestHelper helper) {
        var cooldowns = new ItemCooldownTrace(helper);
        var player = cooldowns.player;
        var potion = new ItemStack(Items.POTION);
        potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.SWIFTNESS));
        var grant = new NeverConsumed(UUID.randomUUID(), AUTHOR);
        potion.set(NeverConsumed.TYPE.get(), grant);
        apply(helper, potion, Mode.MEAL, 12_000, effect("night_vision", 1));
        helper.assertValueEqual(potion.get(ItemGrantComponents.MEAL.get()).paidPerItem(), 280L,
                "B48 a protected potion must charge the native permanent-price increase");
        helper.assertValueEqual(ItemGrantService.permanentUsePrice(potion, FULL), 600L,
                "B48 retained native drink content must count its meal exactly once");
        var expected = potion.copy();
        eat(helper, player, potion);
        var retained = player.getMainHandItem();
        var nightVision = player.getEffect(MobEffects.NIGHT_VISION);
        helper.assertTrue(ItemStack.matches(expected, retained) && player.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && nightVision != null && nightVision.getDuration() == 12_000,
                "B48 the protected drink lost its stack, native effect or meal grant");
        cooldowns.assertNone(Items.POTION);

        var rewrite = ItemGrantService.prepare(retained, Mode.MEAL, List.of(effect("regeneration", 1)), 600, FULL);
        helper.assertTrue(rewrite.result() == Result.OK && rewrite.cost() == 1080
                        && rewrite.plan().apply(retained, AUTHOR),
                "B48 a protected potion rewrite must quote against its original native content");
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        player.removeEffect(MobEffects.NIGHT_VISION);
        expected = retained.copy();
        eat(helper, player, retained);
        var regeneration = player.getEffect(MobEffects.REGENERATION);
        helper.assertTrue(ItemStack.matches(expected, player.getMainHandItem())
                        && grant.equals(player.getMainHandItem().get(NeverConsumed.TYPE.get()))
                        && player.hasEffect(MobEffects.MOVEMENT_SPEED) && !player.hasEffect(MobEffects.NIGHT_VISION)
                        && regeneration != null && regeneration.getDuration() == 600
                        && !player.getInventory().contains(Items.GLASS_BOTTLE.getDefaultInstance()),
                "B48 the rewrite must replace only the old effect and retain one protected potion without a bottle");
        cooldowns.assertNone(Items.POTION);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b38OnlyWornAurasPulseAndSpendTheirBudgets(GameTestHelper helper) {
        var player = player(helper);
        var passive = helper.spawn(EntityType.PIG, 2, 1, 1);
        var server = helper.getLevel().getServer();
        var service = ItemAuraEquipment.INSTANCE;
        ItemStack stack = write(helper, Items.IRON_HELMET, Mode.AURA, 80, effect("speed", 1));

        player.getInventory().setItem(9, stack);
        player.detectEquipmentUpdates();
        passive.detectEquipmentUpdates();
        helper.assertValueEqual(service.pass(server, 4), 0, "Empty pass visited a passive entity");
        helper.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && ItemProperties.aura(stack).orElseThrow().ticks() == 80,
                "An aura in the backpack acted or spent its budget");

        player.getInventory().setItem(9, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.MAINHAND, stack);
        player.detectEquipmentUpdates();
        helper.assertValueEqual(service.pass(server, 4), 1, "Mainhand candidate count");
        var speed = player.getEffect(MobEffects.MOVEMENT_SPEED);
        helper.assertTrue(speed != null && speed.getDuration() == 60 && !speed.isVisible() && speed.showIcon(),
                "Aura did not give the silent 60-tick effect and icon from the main hand");
        helper.assertValueEqual(ItemProperties.aura(stack).orElseThrow().ticks(), 60, "Mainhand budget");

        player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.OFFHAND, stack);
        player.detectEquipmentUpdates();
        service.pass(server, 4);
        helper.assertValueEqual(ItemProperties.aura(stack).orElseThrow().ticks(), 40, "Offhand budget");

        player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.HEAD, stack);
        player.detectEquipmentUpdates();
        service.pass(server, 4);
        helper.assertValueEqual(ItemProperties.aura(stack).orElseThrow().ticks(), 20, "Armour budget");

        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.getInventory().setItem(9, stack);
        player.detectEquipmentUpdates();
        helper.assertValueEqual(service.pass(server, 4), 0, "Only an unequipped aura remained");
        for (int tick = 0; tick < 60; tick++) {
            player.doTick();
        }
        helper.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && ItemProperties.aura(stack).orElseThrow().ticks() == 20,
                "Backpack aura did not lapse in 60 ticks, or spent its budget while unequipped");

        player.getInventory().setItem(9, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.HEAD, stack);
        player.detectEquipmentUpdates();
        service.pass(server, 4);
        helper.assertTrue(ItemProperties.aura(stack).isEmpty() && player.hasEffect(MobEffects.MOVEMENT_SPEED),
                "The final active pass did not pulse and then remove its exhausted component");
        helper.assertValueEqual(service.pass(server, 4), 0, "Exhausted aura remained a candidate");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b38EachMobUsesTheFirstFourEquippedAurasAndKeepsTheStrongerEffect(GameTestHelper helper) {
        var mob = helper.spawn(EntityType.ZOMBIE, 2, 1, 1);
        var server = helper.getLevel().getServer();
        ItemStack strong = write(helper, Items.STICK, Mode.AURA, -1, effect("speed", 2));
        ItemStack weak = write(helper, Items.DIAMOND, Mode.AURA, 40, effect("speed", 1));
        ItemStack helmet = write(helper, Items.IRON_HELMET, Mode.AURA, 40, effect("night_vision", 1));
        ItemStack chest = write(helper, Items.IRON_CHESTPLATE, Mode.AURA, 40, effect("fire_resistance", 1));
        ItemStack legs = write(helper, Items.IRON_LEGGINGS, Mode.AURA, 40, effect("jump_boost", 1));
        mob.setItemSlot(EquipmentSlot.MAINHAND, strong);
        mob.setItemSlot(EquipmentSlot.OFFHAND, weak);
        mob.setItemSlot(EquipmentSlot.HEAD, helmet);
        mob.setItemSlot(EquipmentSlot.CHEST, chest);
        mob.setItemSlot(EquipmentSlot.LEGS, legs);
        try {
            mob.detectEquipmentUpdates();
            helper.assertValueEqual(ItemAuraEquipment.INSTANCE.pass(server, 4), 1, "Mob candidate count");
            var speed = mob.getEffect(MobEffects.MOVEMENT_SPEED);
            helper.assertTrue(speed != null && speed.getAmplifier() == 1 && mob.hasEffect(MobEffects.NIGHT_VISION)
                            && mob.hasEffect(MobEffects.FIRE_RESISTANCE) && !mob.hasEffect(MobEffects.JUMP),
                    "The mob did not get the strongest effect among the first four equipped auras");
            helper.assertTrue(ItemProperties.aura(strong).orElseThrow().ticks() == -1
                            && ItemProperties.aura(weak).orElseThrow().ticks() == 20
                            && ItemProperties.aura(legs).orElseThrow().ticks() == 40,
                    "The permanent or capped aura spent a finite budget");
        } finally {
            mob.discard();
        }
        helper.assertValueEqual(ItemAuraEquipment.INSTANCE.pass(server, 4), 0, "Removed mob remained a candidate");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39MealMakesAStickEdibleAndRemovalRestoresItsComponentPatch(GameTestHelper helper) {
        var player = player(helper);
        var stack = write(helper, Items.STICK, Mode.MEAL, 600, effect("regeneration", 2));
        var food = stack.get(DataComponents.FOOD);
        helper.assertTrue(food != null && food.nutrition() == 0 && food.saturation() == 0
                        && food.canAlwaysEat() && food.eatDurationTicks() == 32 && food.effects().size() == 1,
                "A non-food stack did not become the specified 32-tick neutral meal");
        helper.assertValueEqual(food.effects().getFirst().probability(), 1.0F, "Meal effect probability");
        eat(helper, player, stack.copy());
        var regeneration = player.getEffect(MobEffects.REGENERATION);
        helper.assertTrue(regeneration != null && regeneration.getDuration() == 600
                        && regeneration.getAmplifier() == 1 && player.getMainHandItem().isEmpty(),
                "The vanilla use entry point did not apply and consume the granted meal");

        var removed = ItemGrantService.prepare(stack, Mode.MEAL, List.of(), 0, FULL);
        helper.assertTrue(removed.result() == Result.OK && removed.cost() == 0 && removed.plan().apply(stack, AUTHOR)
                        && ItemProperties.meal(stack).isEmpty() && !stack.has(DataComponents.FOOD)
                        && stack.getComponentsPatch().isEmpty(),
                "Removing the grant did not restore the stick's absent FOOD and default patch");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39MealKeepsNativeFoodRestoresItAfterRewriteAndAppliesInfiniteEffects(GameTestHelper helper) {
        var player = player(helper);
        var apple = new ItemStack(Items.GOLDEN_APPLE);
        var original = apple.get(DataComponents.FOOD);
        apply(helper, apple, Mode.MEAL, -1, effect("night_vision", 1));
        var current = apple.get(DataComponents.FOOD);
        helper.assertTrue(current.nutrition() == original.nutrition() && current.saturation() == original.saturation()
                        && current.canAlwaysEat() == original.canAlwaysEat() && current.eatSeconds() == original.eatSeconds()
                        && current.usingConvertsTo().equals(original.usingConvertsTo())
                        && current.effects().subList(0, original.effects().size()).equals(original.effects()),
                "The grant changed the golden apple's ordinary food properties");
        eat(helper, player, apple.copy());
        var nightVision = player.getEffect(MobEffects.NIGHT_VISION);
        helper.assertTrue(nightVision != null && nightVision.isInfiniteDuration()
                        && player.hasEffect(MobEffects.REGENERATION) && player.hasEffect(MobEffects.ABSORPTION),
                "The infinite grant or the apple's own effects did not apply");

        apply(helper, apple, Mode.MEAL, 1200, effect("speed", 1));
        helper.assertValueEqual(apple.get(DataComponents.FOOD).effects().size(), original.effects().size() + 1,
                "A meal rewrite appended effects from the previous grant");
        apply(helper, apple, Mode.AURA, -1, effect("strength", 1));
        helper.assertTrue(ItemProperties.meal(apple).isEmpty() && ItemProperties.aura(apple).isPresent()
                        && apple.get(DataComponents.FOOD).equals(original),
                "Switching from meal to aura kept the previous grant or changed the original FOOD");
        apply(helper, apple, Mode.AURA, 0);
        helper.assertTrue(ItemProperties.aura(apple).isEmpty() && apple.get(DataComponents.FOOD).equals(original)
                        && apple.getComponentsPatch().isEmpty(),
                "The reset did not restore the exact original food stack");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39ArtificialShieldAndBowMealsOwnUseAndEarlyReleaseNeverShoots(GameTestHelper helper) {
        var player = player(helper);
        helper.assertTrue(new ItemStack(Items.SHIELD).getUseAnimation() == UseAnim.BLOCK
                        && new ItemStack(Items.BOW).getUseAnimation() == UseAnim.BOW,
                "The normal shield or bow lost its original use animation");
        var shield = write(helper, Items.SHIELD, Mode.MEAL, 600, effect("fire_resistance", 1));
        helper.assertTrue(shield.getUseDuration(player) == 32 && shield.getUseAnimation() == UseAnim.EAT,
                "An artificial shield meal did not replace the native blocking animation and duration");
        eat(helper, player, shield);
        helper.assertTrue(player.hasEffect(MobEffects.FIRE_RESISTANCE) && player.getMainHandItem().isEmpty(),
                "The shield did not complete the synthetic meal use");

        var bow = write(helper, Items.BOW, Mode.MEAL, 600, effect("speed", 1));
        var ammunition = new ItemStack(Items.ARROW);
        player.setItemInHand(InteractionHand.OFF_HAND, ammunition);
        player.setItemInHand(InteractionHand.MAIN_HAND, bow);
        player.gameMode.useItem(player, helper.getLevel(), bow, InteractionHand.MAIN_HAND);
        helper.assertTrue(player.isUsingItem() && bow.getUseAnimation() == UseAnim.EAT
                        && player.getUseItemRemainingTicks() == 32,
                "An artificial bow meal did not start as a 32-tick eat action");
        player.doTick();
        player.releaseUsingItem();
        var shots = helper.getLevel().getEntitiesOfClass(AbstractArrow.class, player.getBoundingBox().inflate(5),
                arrow -> arrow.getOwner() == player);
        try {
            helper.assertTrue(shots.isEmpty() && ammunition.getCount() == 1 && player.getMainHandItem() == bow
                            && !player.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "Releasing a bow meal early fired an arrow, consumed the meal, or applied its effect");
        } finally {
            shots.forEach(AbstractArrow::discard);
        }

        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        eat(helper, player, bow);
        helper.assertTrue(player.hasEffect(MobEffects.MOVEMENT_SPEED) && player.getMainHandItem().isEmpty(),
                "The granted bow could not be eaten without arrows");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39DrinkablePotionAppliesNativeContentsAndGrantAndReturnsNativeBottle(GameTestHelper helper) {
        var player = player(helper);
        var potion = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        player.setHealth(4);
        player.getFoodData().setFoodLevel(0);
        apply(helper, potion, Mode.MEAL, 600, effect("regeneration", 2), effect("instant_health", 1));
        var contents = potion.get(DataComponents.POTION_CONTENTS);
        helper.assertTrue(potion.getUseAnimation() == UseAnim.DRINK && potion.getUseDuration(player) == 32
                        && contents.potion().orElseThrow().equals(Potions.SWIFTNESS)
                        && contents.customEffects().size() == 2 && !potion.has(DataComponents.FOOD),
                "A drinkable meal must add its effects to the original native potion contents");
        eat(helper, player, potion);
        var regeneration = player.getEffect(MobEffects.REGENERATION);
        helper.assertTrue(player.hasEffect(MobEffects.MOVEMENT_SPEED) && regeneration != null
                        && regeneration.getDuration() == 600 && regeneration.getAmplifier() == 1
                        && player.getMainHandItem().is(Items.GLASS_BOTTLE),
                "The normal potion path lost its effects, grant or returned bottle");
        helper.assertValueEqual(player.getHealth(), 8.0F, "Native drink must apply its instant meal effect exactly once");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39SplashPotionMealFollowsVanillaImpactAndAttenuation(GameTestHelper helper) {
        var target = helper.spawn(EntityType.PIG, 2, 1, 2);
        var nearby = helper.spawn(EntityType.PIG, 2, 1, 4);
        var potion = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS);
        apply(helper, potion, Mode.MEAL, 600, effect("fire_resistance", 1));
        throwAndHit(helper, potion, target);

        var direct = target.getEffect(MobEffects.FIRE_RESISTANCE);
        var indirect = nearby.getEffect(MobEffects.FIRE_RESISTANCE);
        helper.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SPEED) && direct != null && direct.getDuration() == 600,
                "A direct splash hit must apply both the base potion and the full meal duration");
        helper.assertTrue(nearby.hasEffect(MobEffects.MOVEMENT_SPEED) && indirect != null && indirect.getDuration() == 300,
                "A nearby splash recipient must get vanilla distance attenuation of the meal");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39LingeringPotionMealUsesVanillaCloud(GameTestHelper helper) {
        // The empty template is one block wide. Only its chunk is guaranteed to tick entities.
        var target = helper.spawn(EntityType.PIG, 0, 1, 0);
        target.removeFreeWill();
        target.setNoGravity(true);
        var potion = PotionContents.createItemStack(Items.LINGERING_POTION, Potions.SWIFTNESS);
        apply(helper, potion, Mode.MEAL, 600, effect("fire_resistance", 1));
        throwAndHit(helper, potion, target);
        var clouds = helper.getLevel().getEntitiesOfClass(AreaEffectCloud.class, target.getBoundingBox().inflate(3));
        helper.assertTrue(clouds.size() == 1 && !target.hasEffect(MobEffects.FIRE_RESISTANCE)
                        && !target.hasEffect(MobEffects.MOVEMENT_SPEED),
                "A lingering meal must create a vanilla cloud and wait to apply its effects");
        var cloud = clouds.getFirst();
        helper.succeedWhen(() -> {
            var speed = target.getEffect(MobEffects.MOVEMENT_SPEED);
            var fireResistance = target.getEffect(MobEffects.FIRE_RESISTANCE);
            int speedTicks = speed == null ? 0 : speed.getDuration();
            int fireTicks = fireResistance == null ? 0 : fireResistance.getDuration();
            // Depending on entity tick order, the recipient may have already spent one tick of the dose.
            helper.assertTrue(cloud.tickCount >= cloud.getWaitTime() && speedTicks >= 899 && speedTicks <= 900
                            && fireTicks >= 599 && fireTicks <= 600,
                    "Expected Swiftness 899–900 ticks and Fire Resistance 599–600 ticks, got "
                            + speedTicks + " and " + fireTicks + " at cloud age " + cloud.tickCount
                            + " (wait " + cloud.getWaitTime() + ", entity ticking "
                            + helper.getLevel().isPositionEntityTicking(cloud.blockPosition()) + ")");
            cloud.discard();
        });
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39ThrownPotionsHonorCapsAndOrdinaryThrowsRejectOnlyMeals(GameTestHelper helper) {
        for (Item item : List.of(Items.SPLASH_POTION, Items.LINGERING_POTION)) {
            var potion = new ItemStack(item);
            refuse(helper, potion, Mode.MEAL, -1, FULL, Result.REFUSED, effect("speed", 1));
            refuse(helper, potion, Mode.MEAL, 12001, FULL, Result.REFUSED, effect("speed", 1));
            refuse(helper, potion, Mode.MEAL, 12000, FULL, Result.REFUSED, effect("resistance", 3));
            apply(helper, potion, Mode.MEAL, 12000, effect("resistance", 2));
            var granted = potion.get(DataComponents.POTION_CONTENTS).customEffects().getFirst();
            helper.assertTrue(granted.getDuration() == 12000 && granted.getAmplifier() == 1,
                    "A finite thrown potion grant must accept the duration and level at their configured caps");
        }
        for (Item item : List.of(Items.SNOWBALL, Items.EGG, Items.ENDER_PEARL, Items.WIND_CHARGE)) {
            var stack = new ItemStack(item);
            refuse(helper, stack, Mode.MEAL, 600, FULL, Result.NOT_EDIBLE, effect("speed", 1));
            helper.assertTrue(stack.getComponentsPatch().isEmpty(), "A refused thrown-item meal altered its target");
            apply(helper, stack, Mode.AURA, -1, effect("speed", 1));
            helper.assertTrue(ItemProperties.aura(stack).isPresent(), "An ordinary thrown item must still accept auras");
        }
        var potion = new ItemStack(Items.POTION);
        apply(helper, potion, Mode.MEAL, -1, effect("night_vision", 1));
        helper.assertTrue(potion.get(DataComponents.POTION_CONTENTS).customEffects().getFirst().isInfiniteDuration(),
                "A drinkable potion must still accept permanent effects");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b40GrantRulesRefuseUnsafeEffectsAndHonorTheEffectiveGrade(GameTestHelper helper) {
        var stack = new ItemStack(Items.IRON_SWORD);
        for (String id : List.of("bad_omen", "raid_omen", "trial_omen", "hero_of_the_village", "there_is_no_such_effect")) {
            refuse(helper, stack, Mode.MEAL, 1200, FULL, Result.REFUSED, effect(id, 1));
        }
        refuse(helper, stack, Mode.AURA, 1200, FULL, Result.REFUSED, effect("instant_health", 1));
        var instantMeal = write(helper, Items.STICK, Mode.MEAL, 1200, effect("instant_health", 1));
        helper.assertValueEqual(instantMeal.get(DataComponents.FOOD).effects().getFirst().effect().getDuration(), 1,
                "An instantaneous meal effect must fire once");
        refuse(helper, stack, Mode.AURA, 1200, FULL, Result.REFUSED, effect("resistance", 3));
        refuse(helper, stack, Mode.AURA, 1200, FULL, Result.REFUSED, effect("speed", 4));
        refuse(helper, stack, Mode.AURA, 1200, FULL, Result.REFUSED, effect("speed", 0));
        refuse(helper, stack, Mode.AURA, 1200, BASE, Result.REFUSED, effect("speed", 2));
        refuse(helper, stack, Mode.MEAL, 1200, BASE, Result.REFUSED, effect("speed", 1), effect("haste", 1));
        refuse(helper, stack, Mode.AURA, 1200, FULL, Result.REFUSED, effect("speed", 1), effect("speed", 2));
        refuse(helper, stack, Mode.AURA, 1200, FULL, Result.REFUSED, effect("speed", 1), effect("haste", 1),
                effect("night_vision", 1), effect("jump_boost", 1));
        refuse(helper, stack, Mode.AURA, 0, FULL, Result.REFUSED, effect("speed", 1));
        refuse(helper, stack, Mode.AURA, 12001, FULL, Result.REFUSED, effect("speed", 1));
        refuse(helper, new ItemStack(Items.STICK, 2), Mode.AURA, 1200, FULL, Result.REFUSED, effect("speed", 1));
        refuse(helper, new ItemStack(Items.ENCHANTED_BOOK), Mode.MEAL, 1200, FULL, Result.SPECIAL, effect("speed", 1));

        var coreLifecycleEffect = new Effect(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "spirit_vision"), 1);
        refuse(helper, stack, Mode.MEAL, 1200, FULL, Result.REFUSED, coreLifecycleEffect);
        var powerInflicted = TagKey.create(Registries.MOB_EFFECT,
                ResourceLocation.fromNamespaceAndPath("jojo_ripples", "power_inflicted"));
        withEffectTag(powerInflicted, MobEffects.MOVEMENT_SPEED, () ->
                refuse(helper, stack, Mode.MEAL, 1200, FULL, Result.REFUSED, effect("speed", 1)));

        var full = ItemGrantService.prepare(stack, Mode.AURA, List.of(effect("resistance", 2)), -1, FULL);
        helper.assertTrue(full.result() == Result.OK && full.cost() == 4800, "Loaded cap or weight did not allow Resistance II");
        helper.assertTrue(ItemGrantService.rules(Mode.AURA, BASE).stream()
                        .anyMatch(rule -> rule.effect().equals(effect("resistance", 1).effect()) && rule.maxLevel() == 1),
                "Catalog advertised a level higher than the passed grade cap");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b40PricesUseTheShippedWeightsAndA49RechecksTheReleaseStack(GameTestHelper helper) {
        price(helper, Items.BREAD, 1, Mode.MEAL, 1200, 8, effect("speed", 1));
        price(helper, Items.APPLE, 1, Mode.MEAL, 600, 40, effect("regeneration", 2));
        price(helper, Items.GOLDEN_CARROT, 1, Mode.MEAL, 6000, 20, effect("night_vision", 1));
        price(helper, Items.GOLDEN_CARROT, 16, Mode.MEAL, 6000, 320, effect("night_vision", 1));
        price(helper, Items.APPLE, 1, Mode.MEAL, -1, 3200, effect("strength", 2));
        price(helper, Items.IRON_SWORD, 1, Mode.AURA, 12000, 200, effect("strength", 1));
        price(helper, Items.IRON_SWORD, 1, Mode.AURA, -1, 800, effect("strength", 1));
        price(helper, Items.IRON_BOOTS, 1, Mode.AURA, 12000, 800, effect("speed", 2), effect("jump_boost", 2));
        price(helper, Items.SHIELD, 1, Mode.AURA, -1, 4800, effect("resistance", 2));
        price(helper, Items.STICK, 1, Mode.AURA, 1200, 12, effect("slow_falling", 1));
        price(helper, Items.STICK, 1, Mode.AURA, 1200, 8, effect("slowness", 1));
        helper.assertValueEqual(ItemGrantPricing.itemEffectsPrice(new double[] {6}, new int[] {1}, 20, 1, 600, 4),
                2L, "Fractional quote uses the existing overwrite ceiling");

        var protectedMeal = new ItemStack(Items.APPLE);
        protectedMeal.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), AUTHOR));
        var permanentPrice = ItemGrantService.prepare(protectedMeal, Mode.MEAL, List.of(effect("regeneration", 2)), 600, FULL);
        helper.assertTrue(permanentPrice.cost() == 3200 && permanentPrice.plan().apply(protectedMeal, AUTHOR)
                        && protectedMeal.get(ItemGrantComponents.MEAL.get()).paidPerItem() == 3200
                        && ItemProperties.meal(protectedMeal).orElseThrow().ticks() == 600,
                "A never-consumed meal failed to pay the permanent quote without changing its actual duration");

        var item = new ItemStack(Items.STICK);
        var ready = ItemGrantService.prepare(item, Mode.MEAL, List.of(effect("speed", 1)), 1200, FULL);
        item.setCount(2);
        helper.assertTrue(!ready.plan().apply(item, AUTHOR) && !item.has(DataComponents.FOOD), "A stale release modified its target");
        item.setCount(1);
        StandProofGameTests.withItemTag(StandProof.ITEMS, Items.STICK, () -> {
            refuse(helper, item, Mode.MEAL, 1200, FULL, Result.SPECIAL, effect("speed", 1));
            helper.assertTrue(!ready.plan().apply(item, AUTHOR) && !item.has(DataComponents.FOOD),
                    "A49 did not prevent applying a prepared effect to a now-protected item");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b38b39BothGrantComponentsRoundTripAndAuraIdentitiesStayUnique(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        var aura = write(helper, Items.STICK, Mode.AURA, 40, effect("speed", 1));
        var other = write(helper, Items.STICK, Mode.AURA, 40, effect("speed", 1));
        var meal = write(helper, Items.GOLDEN_APPLE, Mode.MEAL, -1, effect("night_vision", 1));
        helper.assertTrue(!ItemStack.isSameItemSameComponents(aura, other), "Independent aura grants could merge");
        for (ItemStack original : List.of(aura, meal)) {
            var name = original.getItem().toString();
            var tag = ItemStack.CODEC.encodeStart(ops, original).getOrThrow();
            var saved = ItemStack.CODEC.parse(ops, tag).getOrThrow();
            // Compare encoded effect values because FoodProperties compares suppliers by identity.
            var expected = withSortedCures(tag);
            helper.assertValueEqual(withSortedCures(ItemStack.CODEC.encodeStart(ops, saved).getOrThrow()), expected,
                    "Canonical save round-trip for " + name);
            var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
            try {
                ItemStack.STREAM_CODEC.encode(wire, original);
                var synced = ItemStack.STREAM_CODEC.decode(wire);
                helper.assertValueEqual(withSortedCures(ItemStack.CODEC.encodeStart(ops, synced).getOrThrow()), expected,
                        "Canonical packet round-trip for " + name);
            } finally {
                wire.release();
            }
        }
        helper.succeed();
    }

    private static Tag withSortedCures(Tag encoded) {
        Tag copy = encoded.copy();
        sortCureLists(copy);
        return copy;
    }

    private static void sortCureLists(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            // NeoForge encodes cure sets as lists. Preserve every value and all other list ordering.
            if (compound.get("neoforge:cures") instanceof ListTag cures && cures.getElementType() == Tag.TAG_STRING) {
                var sorted = new ListTag();
                cures.stream().map(Tag::getAsString).sorted().map(StringTag::valueOf).forEach(sorted::add);
                compound.put("neoforge:cures", sorted);
            }
            for (String key : compound.getAllKeys()) {
                sortCureLists(compound.get(key));
            }
        } else if (tag instanceof ListTag list) {
            for (Tag entry : list) {
                sortCureLists(entry);
            }
        }
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39MealRemovalAfterSaveRestoresPrototypeOverrideAndExplicitAbsence(GameTestHelper helper) {
        var ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        var inherited = new ItemStack(Items.GOLDEN_APPLE);
        var override = new ItemStack(Items.GOLDEN_APPLE);
        override.set(DataComponents.FOOD, new FoodProperties.Builder().nutrition(1).fast().usingConvertsTo(Items.BOWL)
                .effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 75), 0.5F).build());
        var removed = new ItemStack(Items.GOLDEN_APPLE);
        removed.remove(DataComponents.FOOD);

        for (ItemStack original : List.of(inherited, override, removed)) {
            var originalData = ItemStack.CODEC.encodeStart(ops, original).getOrThrow();
            boolean expectedInherited = original.getComponentsPatch().get(DataComponents.FOOD) == null;
            apply(helper, original, Mode.MEAL, 1200, effect("night_vision", 1));
            apply(helper, original, Mode.MEAL, 600, effect("fire_resistance", 1));
            var mealData = ItemStack.CODEC.encodeStart(ops, original).getOrThrow();
            var loaded = ItemStack.CODEC.parse(ops, mealData).getOrThrow();
            helper.assertValueEqual(loaded.get(ItemGrantComponents.MEAL.get()).originalFoodInherited(),
                    expectedInherited, "Inherited food flag after loading a rewritten meal");
            apply(helper, loaded, Mode.MEAL, 0);
            helper.assertValueEqual(ItemStack.CODEC.encodeStart(ops, loaded).getOrThrow(), originalData,
                    "Exact FOOD patch after removing the loaded meal");
            if (expectedInherited) {
                helper.assertTrue(loaded.get(DataComponents.FOOD) == loaded.getPrototype().get(DataComponents.FOOD)
                                && loaded.getComponentsPatch().isEmpty(),
                        "The loaded golden apple did not recover its native prototype and empty patch");
                var legacy = ((CompoundTag) mealData).copy();
                legacy.getCompound("components").getCompound("rotp_twoh:item_meal").remove("original_food_inherited");
                var legacyMeal = ItemStack.CODEC.parse(ops, legacy).getOrThrow().get(ItemGrantComponents.MEAL.get());
                helper.assertTrue(legacyMeal != null && !legacyMeal.originalFoodInherited(),
                        "A legacy meal without the inherited flag did not decode as false");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39PotionMealRewriteAndRemovalRestoreTheOriginalContents(GameTestHelper helper) {
        var ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        var inherited = new ItemStack(Items.POTION);
        var override = new ItemStack(Items.SPLASH_POTION);
        var custom = new PotionContents(Optional.of(Potions.SWIFTNESS), Optional.of(0x123456),
                List.of(new MobEffectInstance(MobEffects.NIGHT_VISION, 50)));
        override.set(DataComponents.POTION_CONTENTS, custom);
        var removed = new ItemStack(Items.LINGERING_POTION);
        removed.remove(DataComponents.POTION_CONTENTS);
        for (var stack : List.of(inherited, override, removed)) {
            var originalData = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
            var before = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            apply(helper, stack, Mode.MEAL, 600, effect("regeneration", 1));
            apply(helper, stack, Mode.MEAL, 700, effect("fire_resistance", 1));
            var after = stack.get(DataComponents.POTION_CONTENTS);
            helper.assertTrue(after.potion().equals(before.potion()) && after.customColor().equals(before.customColor())
                            && after.customEffects().size() == before.customEffects().size() + 1
                            && after.customEffects().subList(0, before.customEffects().size()).equals(before.customEffects())
                            && after.customEffects().getLast().getEffect().equals(MobEffects.FIRE_RESISTANCE),
                    "A potion rewrite must retain every original component field and replace the former grant");
            var saved = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
            var loaded = ItemStack.CODEC.parse(ops, saved).getOrThrow();
            apply(helper, loaded, Mode.MEAL, 0);
            helper.assertValueEqual(ItemStack.CODEC.encodeStart(ops, loaded).getOrThrow(), originalData,
                    "Removing a persisted potion meal must restore the exact original patch");
        }
        apply(helper, override, Mode.AURA, -1, effect("speed", 1));
        helper.assertTrue(ItemProperties.meal(override).isEmpty() && ItemProperties.aura(override).isPresent()
                        && custom.equals(override.get(DataComponents.POTION_CONTENTS)),
                "Switching to aura must restore the original potion contents");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemGrants")
    public static void b39LegacyPotionMealStillDrinksAndRewritesToNativeContents(GameTestHelper helper) {
        var potion = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        var legacyFood = new FoodProperties.Builder().alwaysEdible()
                .effect(() -> new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 600), 1.0F).build();
        potion.set(DataComponents.FOOD, legacyFood);
        potion.set(ItemGrantComponents.MEAL.get(), new ItemGrantComponents.Meal(
                List.of(effect("fire_resistance", 1)), 600, 1, Optional.empty(), true));
        var ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        var saved = ItemStack.CODEC.encodeStart(ops, potion).getOrThrow();
        var loaded = ItemStack.CODEC.parse(ops, saved).getOrThrow();
        var player = player(helper);
        eat(helper, player, loaded.copy());
        helper.assertTrue(player.hasEffect(MobEffects.MOVEMENT_SPEED) && player.hasEffect(MobEffects.FIRE_RESISTANCE),
                "A potion meal saved in the old format lost its original drink effects");
        apply(helper, loaded, Mode.MEAL, 800, effect("regeneration", 1));
        var contents = loaded.get(DataComponents.POTION_CONTENTS);
        helper.assertTrue(!loaded.has(DataComponents.FOOD) && contents.customEffects().size() == 1
                        && contents.customEffects().getFirst().getEffect().equals(MobEffects.REGENERATION),
                "Rewriting a legacy drink must restore its original FOOD and move the new effects to native contents");
        helper.succeed();
    }

    private static Effect effect(String path, int level) {
        return new Effect(ResourceLocation.withDefaultNamespace(path), level);
    }

    private static void withEffectTag(TagKey<MobEffect> tag, Holder<MobEffect> effect, Runnable test) {
        var registry = BuiltInRegistries.MOB_EFFECT;
        Map<TagKey<MobEffect>, List<Holder<MobEffect>>> original = new IdentityHashMap<>();
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(tag, List.of());
        var binding = new IdentityHashMap<>(original);
        var members = new ArrayList<>(original.get(tag));
        members.add(effect);
        binding.put(tag, members);
        try {
            registry.bindTags(binding);
            test.run();
        } finally {
            registry.bindTags(original);
        }
    }

    private static TwohMockPlayer player(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void eat(GameTestHelper helper, TwohMockPlayer player, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItem(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND);
        helper.assertTrue(player.isUsingItem(), "The vanilla meal did not start");
        int ticks = stack.getUseDuration(player);
        for (int tick = 0; tick < ticks && player.isUsingItem(); tick++) {
            player.doTick();
        }
        helper.assertTrue(!player.isUsingItem(), "The vanilla meal did not finish");
    }

    private static void throwAndHit(GameTestHelper helper, ItemStack stack, LivingEntity target) {
        var player = player(helper);
        helper.assertTrue(!stack.has(DataComponents.FOOD), "A thrown potion meal must never create a FOOD component");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItem(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND);
        var projectiles = helper.getLevel().getEntitiesOfClass(ThrownPotion.class, player.getBoundingBox().inflate(3),
                potion -> potion.getOwner() == player);
        helper.assertTrue(projectiles.size() == 1 && !player.isUsingItem() && player.getMainHandItem().isEmpty(),
                "The vanilla use action must consume the potion and launch it immediately");
        var projectile = projectiles.getFirst();
        projectile.setPos(target.getX(), target.getY(), target.getZ());
        projectile.hitTargetOrDeflectSelf(new EntityHitResult(target));
        helper.assertTrue(projectile.isRemoved(), "A vanilla potion projectile must break on its impact target");
    }

    private static ItemStack write(GameTestHelper helper, Item item, Mode mode, int ticks, Effect... effects) {
        var stack = new ItemStack(item);
        apply(helper, stack, mode, ticks, effects);
        return stack;
    }

    private static void apply(GameTestHelper helper, ItemStack stack, Mode mode, int ticks, Effect... effects) {
        var edit = ItemGrantService.prepare(stack, mode, List.of(effects), ticks, FULL);
        boolean priced = effects.length == 0 ? edit.cost() == 0 : edit.cost() >= 1;
        helper.assertTrue(edit.result() == Result.OK && priced && edit.plan().apply(stack, AUTHOR),
                "Could not apply an ordinary grant: " + edit.result() + " for " + edit.cost());
    }

    private static void refuse(GameTestHelper helper, ItemStack stack, Mode mode, int ticks, Settings settings,
            Result result, Effect... effects) {
        var edit = ItemGrantService.prepare(stack, mode, List.of(effects), ticks, settings);
        helper.assertTrue(edit.result() == result && edit.cost() == 0 && edit.plan() == null,
                "An invalid grant was accepted or priced: " + List.of(effects));
    }

    private static void price(GameTestHelper helper, Item item, int count, Mode mode, int ticks, long expected,
            Effect... effects) {
        var edit = ItemGrantService.prepare(new ItemStack(item, count), mode, List.of(effects), ticks, FULL);
        helper.assertTrue(edit.result() == Result.OK && edit.cost() == expected, "Unexpected quote for " + List.of(effects)
                + " on " + item + ": " + edit);
    }
}
