package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.StandProofGameTests;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphItemAbilityGameTests {
    private MorphItemAbilityGameTests() {}

    @GameTest(template = "empty", batch = "m4CowMilk")
    public static void morphCowUsesTheNativeMilkCures(GameTestHelper helper) {
        var cow = MorphAbilityFixtures.morph(helper, EntityType.COW);
        cow.addEffect(new MobEffectInstance(MobEffects.POISON, 80));
        var retained = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80);
        retained.getCures().remove(EffectCures.MILK);
        cow.addEffect(retained);
        helper.assertTrue(MorphAbilityService.cast(cow, 0), "M4 cow could not clear curable effects");
        helper.assertTrue(!cow.hasEffect(MobEffects.POISON), "M4 cow left a milk-curable effect active");
        helper.assertTrue(cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "M4 cow removed a non-milk cure");
        helper.assertValueEqual(MorphAbilityService.snapshot(cow).primary().remainingTicks(), 600,
                "M4 cow cooldown");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4ChickenEgg")
    public static void morphChickenLaysOneEggAndProtectsSealedItems(GameTestHelper helper) {
        var chicken = MorphAbilityFixtures.morph(helper, EntityType.CHICKEN);
        var level = helper.getLevel();
        var area = new AABB(chicken.position(), chicken.position()).inflate(3);
        helper.assertTrue(MorphAbilityService.cast(chicken, 0), "M4 chicken could not lay an egg");
        var eggs = level.getEntitiesOfClass(ItemEntity.class, area, entity -> entity.getItem().is(Items.EGG));
        try {
            helper.assertTrue(eggs.size() == 1 && eggs.getFirst().getItem().getCount() == 1,
                    "M4 chicken did not lay exactly one egg");
            helper.assertValueEqual(MorphAbilityService.snapshot(chicken).primary().remainingTicks(), 1200,
                    "M4 egg cooldown");
            StandProofGameTests.withProtectedItem(protectedItem -> {
                var fields = new JsonObject();
                fields.addProperty("item", BuiltInRegistries.ITEM.getKey(protectedItem).toString());
                var ability = new MorphAbilitySpec(MorphAbilitySpec.Type.LAY_ITEM, 0, 1200, fields);
                var context = new MorphAbilityContext(chicken, MorphAbilityService.activeForm(chicken), ability, false);
                helper.assertTrue(!MorphItemAbilities.layItem(context, ability),
                        "M4 item output created a Stand-proof item");
            });
        } finally {
            eggs.forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4MooshroomSaturation")
    public static void morphMooshroomSaturatesWithNativeFoodData(GameTestHelper helper) {
        var mooshroom = MorphAbilityFixtures.morph(helper, EntityType.MOOSHROOM);
        var food = mooshroom.getFoodData();
        food.setFoodLevel(7);
        food.setSaturation(1.5F);
        helper.assertTrue(MorphAbilityService.cast(mooshroom, 0), "M4 mooshroom could not feed itself");
        helper.assertValueEqual(food.getFoodLevel(), 13, "M4 mooshroom food level");
        helper.assertTrue(Math.abs(food.getSaturationLevel() - 8.7F) < 0.0001F,
                "M4 mooshroom did not apply the native saturation modifier");
        helper.assertValueEqual(MorphAbilityService.snapshot(mooshroom).primary().remainingTicks(), 300,
                "M4 mooshroom cooldown");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4SheepGrazing")
    public static void morphSheepGrazesAndHealsOnGrass(GameTestHelper helper) {
        assertGrazing(helper, true);
    }

    @GameTest(template = "empty", batch = "m4SheepGrazingWithoutGriefing")
    public static void morphSheepGrazesWithoutTerrainDamageWhenGriefingIsDisabled(GameTestHelper helper) {
        assertGrazing(helper, false);
    }

    @GameTest(template = "empty", batch = "m4SnifferDigging")
    public static void morphSnifferDigUsesNativeSeedLootOnTaggedGround(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos floor = testFloor(helper);
        var previous = level.getBlockState(floor);
        var sniffer = MorphAbilityFixtures.morph(helper, EntityType.SNIFFER);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        standOn(sniffer, floor);
        try {
            helper.assertTrue(!MorphAbilityService.cast(sniffer, 0), "M4 sniffer dug on stone");
            helper.assertValueEqual(MorphAbilityService.snapshot(sniffer).primary().remainingTicks(), 0,
                    "M4 refused dig cooldown");
            level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState());
            helper.assertTrue(MorphAbilityService.cast(sniffer, 0), "M4 sniffer could not dig on native dirt");
            var drops = nearbyDrops(sniffer);
            helper.assertValueEqual(drops.size(), 1, "M4 sniffer loot count");
            var stack = drops.getFirst().getItem();
            helper.assertTrue(stack.getCount() == 1 && (stack.is(Items.TORCHFLOWER_SEEDS) || stack.is(Items.PITCHER_POD)),
                    "M4 sniffer loot was neither native seed");
            helper.assertTrue(level.getBlockState(floor).is(Blocks.DIRT), "M4 sniffer damaged the digging block");
            helper.assertValueEqual(MorphAbilityService.snapshot(sniffer).primary().remainingTicks(), 9600,
                    "M4 sniffer cooldown");
        } finally {
            nearbyDrops(sniffer).forEach(ItemEntity::discard);
            level.setBlockAndUpdate(floor, previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4SnifferStandProofLoot")
    public static void morphSnifferCannotCreateStandProofLoot(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos floor = testFloor(helper);
        var previous = level.getBlockState(floor);
        var sniffer = MorphAbilityFixtures.morph(helper, EntityType.SNIFFER);
        level.setBlockAndUpdate(floor, Blocks.GRASS_BLOCK.defaultBlockState());
        standOn(sniffer, floor);
        try {
            withProtectedSeeds(() -> {
                helper.assertTrue(!MorphAbilityService.cast(sniffer, 0), "M4 sniffer created Stand-proof loot");
                helper.assertTrue(nearbyDrops(sniffer).isEmpty(), "M4 sniffer spawned a protected loot item");
                helper.assertValueEqual(MorphAbilityService.snapshot(sniffer).primary().remainingTicks(), 0,
                        "M4 refused protected loot cooldown");
            });
            helper.assertTrue(MorphAbilityService.cast(sniffer, 0), "M4 sniffer could not dig after restoring seed tags");
        } finally {
            nearbyDrops(sniffer).forEach(ItemEntity::discard);
            level.setBlockAndUpdate(floor, previous);
        }
        helper.succeed();
    }

    private static void assertGrazing(GameTestHelper helper, boolean griefing) {
        var level = helper.getLevel();
        BlockPos floor = testFloor(helper);
        var previous = level.getBlockState(floor);
        var sheep = MorphAbilityFixtures.morph(helper, EntityType.SHEEP);
        var gamerule = level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean originalGriefing = gamerule.get();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        standOn(sheep, floor);
        sheep.setHealth(2.0F);
        try {
            gamerule.set(griefing, level.getServer());
            helper.assertTrue(!MorphAbilityService.cast(sheep, 0), "M4 sheep grazed on stone");
            helper.assertValueEqual(sheep.getHealth(), 2.0F, "M4 sheep health on stone");
            helper.assertValueEqual(MorphAbilityService.snapshot(sheep).primary().remainingTicks(), 0,
                    "M4 refused graze cooldown");
            level.setBlockAndUpdate(floor, Blocks.GRASS_BLOCK.defaultBlockState());
            helper.assertTrue(MorphAbilityService.cast(sheep, 0), "M4 sheep could not graze on grass");
            helper.assertValueEqual(sheep.getHealth(), 4.0F, "M4 sheep health after grazing");
            helper.assertTrue(level.getBlockState(floor).is(griefing ? Blocks.DIRT : Blocks.GRASS_BLOCK),
                    "M4 sheep pasture did not respect mobGriefing");
            helper.assertValueEqual(MorphAbilityService.snapshot(sheep).primary().remainingTicks(), 20,
                    "M4 sheep cooldown");
        } finally {
            gamerule.set(originalGriefing, level.getServer());
            level.setBlockAndUpdate(floor, previous);
        }
        helper.succeed();
    }

    private static BlockPos testFloor(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(1, 10, 1));
    }

    private static void standOn(ServerPlayer player, BlockPos floor) {
        player.setPos(Vec3.atBottomCenterOf(floor.above()));
        player.setOnGround(true);
    }

    private static List<ItemEntity> nearbyDrops(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(player.position(), player.position()).inflate(2));
    }

    private static void withProtectedSeeds(Runnable test) {
        var registry = BuiltInRegistries.ITEM;
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(StandProof.ITEMS, List.of());
        var modified = new IdentityHashMap<>(original);
        var protectedItems = new ArrayList<>(original.get(StandProof.ITEMS));
        for (Item seed : List.of(Items.TORCHFLOWER_SEEDS, Items.PITCHER_POD)) {
            var holder = registry.getHolder(registry.getKey(seed)).orElseThrow();
            if (!protectedItems.contains(holder)) {
                protectedItems.add(holder);
            }
        }
        modified.put(StandProof.ITEMS, protectedItems);
        try {
            registry.bindTags(modified);
            test.run();
        } finally {
            registry.bindTags(original);
        }
    }
}
