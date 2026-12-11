package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NeverConsumedUseGameTests {
    private NeverConsumedUseGameTests() {}

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b46FoodAndDrinkStayWithoutAContainerAndTakeTheirCooldown(GameTestHelper helper) {
        var cooldowns = new ArrayList<ClientboundCooldownPacket>();
        var player = player(helper, cooldowns);
        var stew = granted(Items.MUSHROOM_STEW, player);
        player.getFoodData().setFoodLevel(10);
        assertSameHand(helper, player, finishUse(helper, player, stew), "Protected stew");
        helper.assertTrue(player.getFoodData().getFoodLevel() > 10, "Protected stew never fed the player");
        helper.assertTrue(!player.getInventory().contains(Items.BOWL.getDefaultInstance()), "Protected stew returned a bowl");
        assertCooldown(helper, cooldowns, Items.MUSHROOM_STEW, 20);

        var swiftness = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        grant(swiftness, player);
        assertSameHand(helper, player, finishUse(helper, player, swiftness), "Protected potion");
        helper.assertTrue(player.hasEffect(MobEffects.MOVEMENT_SPEED), "The original potion effect did not apply");
        helper.assertTrue(!player.getInventory().contains(Items.GLASS_BOTTLE.getDefaultInstance()),
                "Protected potion returned an empty bottle");
        assertCooldown(helper, cooldowns, Items.POTION, Potions.SWIFTNESS.value().getEffects().getFirst().getDuration());

        player.getCooldowns().removeCooldown(Items.POTION);
        finishUse(helper, player, new ItemStack(Items.POTION));
        helper.assertTrue(player.getMainHandItem().is(Items.GLASS_BOTTLE), "An ordinary potion failed to return its bottle");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b46InstantAndInfiniteEffectsUseTheirOwnCooldownRules(GameTestHelper helper) {
        var cooldowns = new ArrayList<ClientboundCooldownPacket>();
        var player = player(helper, cooldowns);
        player.setHealth(8);
        player.getFoodData().setFoodLevel(10);
        var instant = PotionContents.createItemStack(Items.POTION, Potions.HEALING);
        grant(instant, player);
        assertSameHand(helper, player, finishUse(helper, player, instant), "Protected instant potion");
        helper.assertTrue(player.getHealth() > 8, "The instant potion did not heal");
        assertCooldown(helper, cooldowns, Items.POTION, 600);

        var meal = granted(Items.STICK, player);
        meal.set(DataComponents.FOOD, new FoodProperties.Builder().alwaysEdible()
                .effect(() -> new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION), 1).build());
        assertSameHand(helper, player, finishUse(helper, player, meal), "Protected infinite meal");
        helper.assertTrue(player.getEffect(MobEffects.NIGHT_VISION) != null
                        && player.getEffect(MobEffects.NIGHT_VISION).isInfiniteDuration(),
                "The infinite meal effect did not apply");
        assertCooldown(helper, cooldowns, Items.STICK, 20);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b48ProtectedVanillaMealAppliesSelectedEffectsAndTheirLongestCooldown(GameTestHelper helper) {
        var cooldowns = new ArrayList<ClientboundCooldownPacket>();
        var player = player(helper, cooldowns);
        var apple = granted(Items.APPLE, player);
        apple.set(DataComponents.FOOD, new FoodProperties.Builder().nutrition(4).alwaysEdible()
                .effect(() -> new MobEffectInstance(MobEffects.REGENERATION, 600, 1), 1)
                .effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 900), 1)
                .effect(() -> new MobEffectInstance(MobEffects.DAMAGE_BOOST, 1800), 0).build());
        assertSameHand(helper, player, finishUse(helper, player, apple), "Protected meal");
        helper.assertTrue(player.hasEffect(MobEffects.REGENERATION) && player.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && !player.hasEffect(MobEffects.DAMAGE_BOOST),
                "The protected meal did not preserve vanilla effect selection");
        assertCooldown(helper, cooldowns, Items.APPLE, 900);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b46TaggedThrowsKeepTheirStackAndLaunchWithoutAGrant(GameTestHelper helper) {
        var cooldowns = new ArrayList<ClientboundCooldownPacket>();
        var player = player(helper, cooldowns);
        try {
            for (Item item : List.of(Items.SNOWBALL, Items.ENDER_PEARL, Items.SPLASH_POTION, Items.LINGERING_POTION,
                    Items.WIND_CHARGE)) {
                ItemStack held = item == Items.SPLASH_POTION
                        ? PotionContents.createItemStack(item, Potions.HEALING) : new ItemStack(item);
                grant(held, player);
                ItemStack expected = held.copy();
                player.setItemInHand(InteractionHand.OFF_HAND, held);
                int previous = shots(player).size();
                helper.assertTrue(player.gameMode.useItem(player, helper.getLevel(), held, InteractionHand.OFF_HAND)
                                .consumesAction(), "Protected throwable did not use its normal entry point");
                helper.assertTrue(ItemStack.matches(expected, player.getOffhandItem()), "Throw consumed or changed its original stack");
                helper.assertTrue(shots(player).size() == previous + 1, "Protected throwable did not launch exactly once");
                helper.assertTrue(shots(player).stream().noneMatch(shot -> shot instanceof ThrowableItemProjectile payload
                                && NeverConsumed.isPresent(payload.getItem())),
                        "A thrown projectile carried a free copy of the grant");
                assertCooldown(helper, cooldowns, item, item == Items.SPLASH_POTION ? 600 : 20);
                var refused = player.gameMode.useItem(player, helper.getLevel(), player.getOffhandItem(),
                        InteractionHand.OFF_HAND);
                helper.assertTrue(!refused.consumesAction() && shots(player).size() == previous + 1,
                        "The protected throwable launched again during cooldown");
            }
            player.getCooldowns().removeCooldown(Items.SNOWBALL);
            var ordinary = new ItemStack(Items.SNOWBALL);
            player.setItemInHand(InteractionHand.OFF_HAND, ordinary);
            player.gameMode.useItem(player, helper.getLevel(), ordinary, InteractionHand.OFF_HAND);
            helper.assertTrue(player.getOffhandItem().isEmpty(), "An ordinary snowball kept its count");

            player.getCooldowns().addCooldown(Items.WIND_CHARGE, 40);
            NeverConsumedUse.applyCooldown(player, Items.WIND_CHARGE, 20);
            assertCooldown(helper, cooldowns, Items.WIND_CHARGE, 40);
        } finally {
            shots(player).forEach(Projectile::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b46CoalRelightsAndOnlyVanillaFuelSlotsKeepTheirGrant(GameTestHelper helper) {
        var player = player(helper, new ArrayList<>());
        var furnace = furnace(helper, new BlockPos(1, 1, 1), Blocks.FURNACE);
        var coal = granted(Items.COAL, player);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON, 10));
        furnace.setItem(1, coal);
        ticks(helper, furnace, coal.getBurnTime(RecipeType.SMELTING) + 1);
        helper.assertTrue(furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT)
                        && furnace.getItem(2).is(Items.IRON_INGOT) && furnace.getItem(2).getCount() >= 8,
                "The furnace did not smelt through the first burn and then relight");
        helper.assertTrue(furnace.getItem(1) == coal && coal.getCount() == 1 && NeverConsumed.isPresent(coal),
                "One of two furnace ignitions consumed the original granted fuel");

        var blast = furnace(helper, new BlockPos(2, 1, 1), Blocks.BLAST_FURNACE);
        var coalForBlast = granted(Items.COAL, player);
        blast.setItem(0, new ItemStack(Items.RAW_IRON));
        blast.setItem(1, coalForBlast);
        ticks(helper, blast, 1);
        helper.assertTrue(blast.getItem(1) == coalForBlast && coalForBlast.getCount() == 1
                        && blast.getBlockState().getValue(AbstractFurnaceBlock.LIT),
                "The blast furnace failed to light with intact protected fuel");

        var smoker = furnace(helper, new BlockPos(3, 1, 1), Blocks.SMOKER);
        var coalForSmoker = granted(Items.COAL, player);
        smoker.setItem(0, new ItemStack(Items.PORKCHOP));
        smoker.setItem(1, coalForSmoker);
        ticks(helper, smoker, 1);
        helper.assertTrue(smoker.getItem(1) == coalForSmoker && coalForSmoker.getCount() == 1
                        && smoker.getBlockState().getValue(AbstractFurnaceBlock.LIT),
                "The smoker failed to light with intact protected fuel");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b47PlacingCraftingSmeltingAndTradingStillConsumeAndLeaveOrdinaryOutputs(GameTestHelper helper) {
        var player = player(helper, new ArrayList<>());
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(1, 0, 1));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());
        var planks = granted(Items.OAK_PLANKS, player);
        player.setItemInHand(InteractionHand.MAIN_HAND, planks);
        var hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false);
        helper.assertTrue(player.gameMode.useItemOn(player, level, planks, InteractionHand.MAIN_HAND, hit)
                        .consumesAction() && level.getBlockState(floor.above()).is(Blocks.OAK_PLANKS)
                        && player.getMainHandItem().isEmpty(),
                "Placing a granted block did not consume it normally");

        var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, floor));
        menu.getSlot(1).set(granted(Items.OAK_LOG, player));
        var crafted = menu.getSlot(0).getItem().copy();
        menu.getSlot(0).onTake(player, crafted);
        helper.assertTrue(crafted.is(Items.OAK_PLANKS) && !NeverConsumed.isPresent(crafted)
                        && menu.getSlot(1).getItem().isEmpty(), "Crafting preserved an ingredient or propagated its grant");

        var furnace = furnace(helper, new BlockPos(2, 1, 1), Blocks.FURNACE);
        furnace.setItem(0, granted(Items.RAW_IRON, player));
        furnace.setItem(1, new ItemStack(Items.COAL));
        ticks(helper, furnace, 200);
        helper.assertTrue(furnace.getItem(0).isEmpty() && furnace.getItem(2).is(Items.IRON_INGOT)
                        && !NeverConsumed.isPresent(furnace.getItem(2)), "Smelting protected the input slot or copied its grant");

        var trade = new MerchantOffer(new ItemCost(Items.COAL), new ItemStack(Items.EMERALD), 6, 1, 0);
        var offered = granted(Items.COAL, player);
        helper.assertTrue(trade.take(offered, ItemStack.EMPTY) && offered.isEmpty()
                        && !NeverConsumed.isPresent(trade.assemble()),
                "The trade kept the payment or copied its grant to the result");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b47DispensingConsumesTheTaggedThrowableWithoutCopyingItsGrant(GameTestHelper helper) {
        var player = player(helper, new ArrayList<>());
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.UP));
        var dispenser = (DispenserBlockEntity) level.getBlockEntity(pos);
        dispenser.setItem(0, granted(Items.SNOWBALL, player));
        var projectiles = new ArrayList<Snowball>();
        Consumer<EntityJoinLevelEvent> record = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof Snowball snowball
                    && snowball.getOwner() == null && snowball.position().distanceToSqr(Vec3.atCenterOf(pos)) < 4) {
                projectiles.add(snowball);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, record);
        level.scheduleTick(pos, Blocks.DISPENSER, 1);
        helper.runAfterDelay(2, () -> {
            try {
                helper.assertTrue(dispenser.getItem(0).isEmpty(), "B47 dispensing did not consume the throwable");
                helper.assertValueEqual(projectiles.size(), 1, "B47 did not spawn exactly one dispenser throwable");
                helper.assertTrue(!NeverConsumed.isPresent(projectiles.getFirst().getItem()),
                        "B47 dispenser projectile copied the grant");
                helper.succeed();
            } finally {
                NeoForge.EVENT_BUS.unregister(record);
                projectiles.forEach(Projectile::discard);
            }
        });
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b47RealVanillaStickFuelIsEligibleAndSurvivesIgnition(GameTestHelper helper) {
        var player = player(helper, new ArrayList<>());
        var stack = granted(Items.STICK, player);
        helper.assertValueEqual(stack.getBurnTime(RecipeType.SMELTING), 100, "B47 vanilla stick fuel ticks");
        helper.assertValueEqual(NeverConsumedUse.eligibility(new ItemStack(Items.STICK)), Code.OK, "B47 stick fuel eligibility");
        var furnace = furnace(helper, new BlockPos(1, 1, 1), Blocks.FURNACE);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        furnace.setItem(1, stack);
        ticks(helper, furnace, 1);
        helper.assertTrue(furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT)
                        && furnace.getItem(1) == stack && stack.getCount() == 1 && NeverConsumed.isPresent(stack),
                "B47 the furnace did not light with its original protected stick");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void b47QualificationSharesAllUsePointsAndRejectsSpecialStacks(GameTestHelper helper) {
        for (Item item : List.of(Items.BREAD, Items.POTION, Items.ARROW, Items.FIREWORK_ROCKET, Items.SNOWBALL,
                Items.ENDER_PEARL, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.WIND_CHARGE, Items.COAL)) {
            helper.assertValueEqual(NeverConsumedUse.eligibility(new ItemStack(item)), Code.OK,
                    "A normal eligible stack (" + item + ")");
        }
        var ironIngot = new ItemStack(Items.IRON_INGOT);
        helper.assertValueEqual(NeverConsumedUse.eligibility(ironIngot), Code.WRONG_TARGET, "No supported use point");
        helper.assertValueEqual(NeverConsumedUse.eligibility(new ItemStack(Items.SNOWBALL, 2)), Code.WRONG_TARGET,
                "Stack of two");
        for (Item item : List.of(Items.TOTEM_OF_UNDYING, Items.EXPERIENCE_BOTTLE, Items.ENDER_EYE, Items.EGG,
                Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.MILK_BUCKET, Items.POWDER_SNOW_BUCKET,
                Items.COD_BUCKET, Items.SALMON_BUCKET, Items.PUFFERFISH_BUCKET, Items.TROPICAL_FISH_BUCKET,
                Items.AXOLOTL_BUCKET, Items.TADPOLE_BUCKET, Items.ENCHANTED_BOOK)) {
            ItemStack otherwiseEdible = new ItemStack(item);
            otherwiseEdible.set(DataComponents.FOOD, new FoodProperties.Builder().alwaysEdible().build());
            helper.assertValueEqual(NeverConsumedUse.eligibility(otherwiseEdible), Code.SPECIAL, "Forbidden item (" + item + ")");
        }
        StandProofGameTests.withItemTag(StandProof.ITEMS, Items.SNOWBALL, () -> {
            helper.assertValueEqual(NeverConsumedUse.eligibility(new ItemStack(Items.SNOWBALL)), Code.SPECIAL,
                    "A49 did not refuse a tagged throwable");
            var player = player(helper, new ArrayList<>());
            var snowball = granted(Items.SNOWBALL, player);
            helper.assertTrue(!NeverConsumedUse.protectsThrow(snowball), "A49 allowed reusing an existing protected marker");
        });
        helper.succeed();
    }

    private static TwohMockPlayer player(GameTestHelper helper, List<ClientboundCooldownPacket> cooldowns) {
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCooldownPacket cooldown && cooldown.duration() > 0) {
                cooldowns.add(cooldown);
            }
        });
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static ItemStack granted(Item item, TwohMockPlayer player) {
        var stack = new ItemStack(item);
        grant(stack, player);
        return stack;
    }

    private static void grant(ItemStack stack, TwohMockPlayer player) {
        stack.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), player.getUUID()));
    }

    private static ItemStack finishUse(GameTestHelper helper, TwohMockPlayer player, ItemStack stack) {
        ItemStack original = stack.copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        int ticks = stack.getUseDuration(player);
        player.gameMode.useItem(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND);
        helper.assertTrue(player.isUsingItem() && ticks > 0, "Consumer did not start the normal use action");
        for (int tick = 0; tick < ticks && player.isUsingItem(); tick++) {
            player.doTick();
        }
        helper.assertTrue(!player.isUsingItem(), "The normal use action never finished");
        return original;
    }

    private static void assertSameHand(GameTestHelper helper, TwohMockPlayer player, ItemStack original, String name) {
        var now = player.getMainHandItem();
        helper.assertTrue(ItemStack.matches(original, now) && NeverConsumed.isPresent(now),
                name + " did not return the original item and its grant");
    }

    private static void assertCooldown(GameTestHelper helper, List<ClientboundCooldownPacket> cooldowns, Item item, int ticks) {
        int actual = cooldowns.stream().filter(packet -> packet.item() == item).mapToInt(ClientboundCooldownPacket::duration)
                .reduce((before, after) -> after).orElse(0);
        helper.assertValueEqual(actual, ticks, "Cooldown for " + item);
    }

    private static List<Projectile> shots(TwohMockPlayer player) {
        return player.serverLevel().getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(5),
                projectile -> projectile.getOwner() == player);
    }

    private static AbstractFurnaceBlockEntity furnace(GameTestHelper helper, BlockPos relative, Block block) {
        BlockPos pos = helper.absolutePos(relative);
        helper.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        return (AbstractFurnaceBlockEntity) helper.getLevel().getBlockEntity(pos);
    }

    private static void ticks(GameTestHelper helper, AbstractFurnaceBlockEntity furnace, int ticks) {
        var level = helper.getLevel();
        var pos = furnace.getBlockPos();
        for (int tick = 0; tick < ticks; tick++) {
            AbstractFurnaceBlockEntity.serverTick(level, pos, level.getBlockState(pos), furnace);
        }
    }
}
