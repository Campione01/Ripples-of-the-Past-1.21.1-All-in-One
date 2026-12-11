package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.addons.twoh.overwrite.NeverConsumed;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NeverConsumedGradeGameTests {
    private NeverConsumedGradeGameTests() {}

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53NeverConsumedGradeKeepsItsChanceAcrossSaveAndSync(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var half = new NeverConsumed(UUID.randomUUID(), UUID.randomUUID(), 0.5);
        var granted = new ItemStack(Items.ARROW);
        granted.set(NeverConsumed.TYPE.get(), half);
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        var tag = (CompoundTag) ItemStack.CODEC.encodeStart(ops, granted).getOrThrow();
        var saved = ItemStack.CODEC.parse(ops, tag).getOrThrow();
        helper.assertValueEqual(saved.get(NeverConsumed.TYPE.get()), half, "Saved base grade");

        var component = tag.getCompound("components").getCompound("rotp_twoh:never_consumed");
        helper.assertTrue(component.getDouble("preserve_chance") == 0.5, "The half grade was absent from the save");
        component.remove("preserve_chance");
        var legacy = new NeverConsumed(half.id(), half.author());
        helper.assertTrue(legacy.preserveChance() == 1, "The legacy constructor must give the full grade");
        var oldSaved = ItemStack.CODEC.parse(ops, tag).getOrThrow();
        helper.assertValueEqual(oldSaved.get(NeverConsumed.TYPE.get()), legacy, "Saved grant without a chance");

        var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
        try {
            ItemStack.STREAM_CODEC.encode(wire, granted);
            var synced = ItemStack.STREAM_CODEC.decode(wire);
            helper.assertValueEqual(synced.get(NeverConsumed.TYPE.get()), half, "Synced base grade");
        } finally {
            wire.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53NeverConsumedBaseRollUsesOneSampleAndFullGradeNeedsNone(GameTestHelper helper) {
        UUID id = UUID.randomUUID();
        UUID author = UUID.randomUUID();
        var half = new NeverConsumed(id, author, 0.5);
        var full = new NeverConsumed(id, author, 1);
        var empty = new NeverConsumed(id, author, 0);
        RandomSource actual = RandomSource.create(53);
        RandomSource expected = RandomSource.create(53);
        int kept = 0;
        for (int use = 0; use < 16; use++) {
            boolean preserve = half.rollPreserve(actual);
            helper.assertTrue(preserve == (expected.nextDouble() < 0.5), "Wrong base grade result on use " + use);
            if (preserve) {
                kept++;
            }
        }
        helper.assertTrue(kept > 0 && kept < 16, "The seeded base grade must exercise both results");
        helper.assertTrue(full.rollPreserve(actual) && !empty.rollPreserve(actual)
                        && actual.nextLong() == expected.nextLong(),
                "Base grade must draw once per use and the certain outcomes must not advance RNG");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53FailedMealAndDrinkRollKeepVanillaResults(GameTestHelper helper) {
        var player = player(helper);
        var meal = losingGrant(Items.APPLE.getDefaultInstance(), player);
        meal.set(DataComponents.FOOD, new FoodProperties.Builder().alwaysEdible()
                .effect(() -> new MobEffectInstance(MobEffects.REGENERATION, 100), 1).build());
        finishUse(helper, player, meal);
        helper.assertTrue(player.getMainHandItem().isEmpty() && player.hasEffect(MobEffects.REGENERATION)
                        && !player.getCooldowns().isOnCooldown(Items.APPLE),
                "A failed food roll suppressed vanilla consumption/effects or charged a preservation cooldown");

        var drink = losingGrant(PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS), player);
        finishUse(helper, player, drink);
        helper.assertTrue(player.getMainHandItem().is(Items.GLASS_BOTTLE) && player.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && !player.getCooldowns().isOnCooldown(Items.POTION),
                "A failed drink roll did not return the vanilla bottle/effect without a protection cooldown");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53FailedThrowRollConsumesAndStripsProjectileGrant(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(helper);
        var snowball = losingGrant(Items.SNOWBALL.getDefaultInstance(), player);
        player.setItemInHand(InteractionHand.OFF_HAND, snowball);
        player.gameMode.useItem(player, level, snowball, InteractionHand.OFF_HAND);
        var shots = level.getEntitiesOfClass(Snowball.class, player.getBoundingBox().inflate(4),
                shot -> shot.getOwner() == player);
        try {
            helper.assertTrue(player.getOffhandItem().isEmpty() && shots.size() == 1
                            && !NeverConsumed.isPresent(shots.getFirst().getItem())
                            && !player.getCooldowns().isOnCooldown(Items.SNOWBALL),
                    "A failed throw roll restored the thrown stack, copied its grant, or added a cooldown");
        } finally {
            shots.forEach(Snowball::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53FailedAmmoRollConsumesWithVanillaPickup(GameTestHelper helper) {
        var player = player(helper);
        assertSpentArrow(helper, player, losingGrant(Items.ARROW.getDefaultInstance(), player));
        StandProofGameTests.withItemTag(StandProof.ITEMS, Items.ARROW, () -> {
            var protectedArrow = Items.ARROW.getDefaultInstance();
            protectedArrow.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), player.getUUID()));
            assertSpentArrow(helper, player, protectedArrow);
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53FailedFuelRollConsumesAtIgnition(GameTestHelper helper) {
        var player = player(helper);
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
        var furnace = (AbstractFurnaceBlockEntity) level.getBlockEntity(pos);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        furnace.setItem(1, losingGrant(Items.COAL.getDefaultInstance(), player));
        AbstractFurnaceBlockEntity.serverTick(level, pos, level.getBlockState(pos), furnace);
        helper.assertTrue(level.getBlockState(pos).getValue(AbstractFurnaceBlock.LIT) && furnace.getItem(1).isEmpty(),
                "A failed fuel roll interfered with vanilla ignition or preserved the fuel");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53DispensedArrowAndRocketConsumeWithoutCopyingGrant(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(helper);
        var arrowPos = helper.absolutePos(new BlockPos(1, 1, 1));
        var rocketPos = helper.absolutePos(new BlockPos(3, 1, 1));
        var arrow = Items.ARROW.getDefaultInstance();
        arrow.set(DataComponents.CUSTOM_NAME, Component.literal("Dispensed arrow"));
        var rocket = markedRocket("Dispensed rocket");
        var arrows = poweredDispenser(helper, arrowPos, fullGrant(arrow.copy(), player));
        var rockets = poweredDispenser(helper, rocketPos, fullGrant(rocket.copy(), player));
        helper.runAfterDelay(2, () -> {
            var shots = level.getEntitiesOfClass(AbstractArrow.class, new AABB(arrowPos).inflate(4),
                    shot -> shot.getOwner() == null);
            var launches = level.getEntitiesOfClass(FireworkRocketEntity.class, new AABB(rocketPos).inflate(4),
                    shot -> shot.getOwner() == null);
            try {
                helper.assertTrue(arrows.getItem(0).isEmpty() && rockets.getItem(0).isEmpty(),
                        "The dispenser retained normally consumed ammo or fireworks");
                helper.assertTrue(shots.size() == 1 && shots.getFirst().pickup == AbstractArrow.Pickup.ALLOWED
                                && ItemStack.matches(shots.getFirst().getPickupItemStackOrigin(), arrow),
                        "The dispensed arrow changed vanilla pickup, lost native components, or copied the grant");
                helper.assertTrue(launches.size() == 1 && ItemStack.matches(launches.getFirst().getItem(), rocket),
                        "The dispensed firework lost native components or copied the grant");
            } finally {
                shots.forEach(AbstractArrow::discard);
                launches.forEach(FireworkRocketEntity::discard);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohNeverConsumed")
    public static void a53DirectFireworkLaunchAndBoostConsumeWithoutCopyingGrant(GameTestHelper helper) {
        var player = player(helper);
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var stationary = markedRocket("Direct launch");
        var held = fullGrant(stationary.copy(), player);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit);
        checkDirectFirework(helper, player, stationary, result.consumesAction());

        var boost = markedRocket("Elytra boost");
        held = fullGrant(boost.copy(), player);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.startFallFlying();
        helper.assertTrue(player.isFallFlying(), "The elytra boost fixture did not enter fall flight");
        result = player.gameMode.useItem(player, level, held, InteractionHand.MAIN_HAND);
        checkDirectFirework(helper, player, boost, result.consumesAction());
        helper.succeed();
    }

    private static void checkDirectFirework(GameTestHelper helper, TwohMockPlayer player, ItemStack expected,
            boolean used) {
        var launches = helper.getLevel().getEntitiesOfClass(FireworkRocketEntity.class, player.getBoundingBox().inflate(8),
                rocket -> rocket.getOwner() == player);
        try {
            helper.assertTrue(used && player.getMainHandItem().isEmpty() && launches.size() == 1
                            && ItemStack.matches(launches.getFirst().getItem(), expected)
                            && !player.getCooldowns().isOnCooldown(Items.FIREWORK_ROCKET),
                    "Direct firework use changed normal consumption/cooldown or copied the grant");
        } finally {
            launches.forEach(FireworkRocketEntity::discard);
        }
    }

    private static DispenserBlockEntity poweredDispenser(GameTestHelper helper, BlockPos pos, ItemStack stack) {
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.UP));
        var dispenser = (DispenserBlockEntity) level.getBlockEntity(pos);
        dispenser.setItem(0, stack);
        level.scheduleTick(pos, Blocks.DISPENSER, 1);
        return dispenser;
    }

    private static ItemStack markedRocket(String name) {
        var rocket = Items.FIREWORK_ROCKET.getDefaultInstance();
        rocket.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        rocket.set(DataComponents.FIREWORKS, new Fireworks(2, List.of()));
        return rocket;
    }

    private static void assertSpentArrow(GameTestHelper helper, TwohMockPlayer player, ItemStack ammo) {
        var level = helper.getLevel();
        var bow = Items.BOW.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, bow);
        player.setItemInHand(InteractionHand.OFF_HAND, ammo);
        bow.getItem().releaseUsing(bow, level, player, bow.getUseDuration(player) - 20);
        var shots = level.getEntitiesOfClass(AbstractArrow.class, player.getBoundingBox().inflate(4),
                shot -> shot.getOwner() == player);
        try {
            helper.assertTrue(player.getOffhandItem().isEmpty() && shots.size() == 1
                            && shots.getFirst().pickup == AbstractArrow.Pickup.ALLOWED
                            && !NeverConsumed.isPresent(shots.getFirst().getPickupItem())
                            && !player.getCooldowns().isOnCooldown(Items.ARROW),
                    "The spent arrow was restored, marked CREATIVE_ONLY, given a grant, or given a cooldown");
        } finally {
            shots.forEach(AbstractArrow::discard);
        }
    }

    private static TwohMockPlayer player(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static ItemStack losingGrant(ItemStack stack, TwohMockPlayer player) {
        stack.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), player.getUUID(), 0));
        return stack;
    }

    private static ItemStack fullGrant(ItemStack stack, TwohMockPlayer player) {
        stack.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), player.getUUID()));
        return stack;
    }

    private static void finishUse(GameTestHelper helper, TwohMockPlayer player, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        int ticks = stack.getUseDuration(player);
        player.gameMode.useItem(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND);
        helper.assertTrue(ticks > 0 && player.isUsingItem(), "The normal use action did not start");
        for (int tick = 0; tick < ticks && player.isUsingItem(); tick++) {
            player.doTick();
        }
        helper.assertTrue(!player.isUsingItem(), "The normal use action did not finish");
    }
}
