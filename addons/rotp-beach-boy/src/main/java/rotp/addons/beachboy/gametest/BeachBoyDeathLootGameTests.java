package rotp.addons.beachboy.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.entity.BeachBoyHookEntity;
import rotp.addons.beachboy.util.BeachBoyCasts;

@EventBusSubscriber(modid = BeachBoyAddon.MOD_ID)
@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyDeathLootGameTests {
    private static final ResourceLocation TEST_PART_ID = BeachBoyAddon.id("gametest_protected_part");
    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));

    private BeachBoyDeathLootGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items -> items.register(TEST_PART_ID, new Item(new Item.Properties().stacksTo(1))));
        }
    }

    @GameTest(template = "empty", batch = "beach_death_loot", timeoutTicks = 20)
    public static void hookedDeathLeavesProtectedLootOnTheGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Item part = BuiltInRegistries.ITEM.get(TEST_PART_ID);
        helper.assertTrue(part != Items.AIR, "The protected fixture item was not registered");
        var protectedStack = new ItemStack(part);
        protectedStack.set(DataComponents.CUSTOM_NAME, Component.literal("Protected fixture part"));
        var ordinaryStack = new ItemStack(Items.COPPER_INGOT, 7);
        Runnable restoreTags = bindTestTag(part);
        try {
            helper.assertTrue(protectedStack.is(STAND_PROOF) && !ordinaryStack.is(STAND_PROOF), "Fixture item tags are incorrect");
            var scene = new BeachBoyCreatureHookGameTests.Fixture(helper);
            AABB deathArea = scene.target.getBoundingBox().inflate(2.0);
            AABB releaseArea = scene.owner.getBoundingBox().inflate(2.0);
            AABB fixtureArea = deathArea.minmax(releaseArea);
            List<ItemEntity> originalDrops = level.getEntitiesOfClass(ItemEntity.class, fixtureArea);
            try {
                scene.target.setItemSlot(EquipmentSlot.MAINHAND, protectedStack.copy());
                scene.target.setItemSlot(EquipmentSlot.OFFHAND, ordinaryStack.copy());
                scene.target.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
                scene.target.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
                var hook = BeachBoyCasts.cast(scene.owner, scene.target);
                helper.assertTrue(hook != null && hook.getHookedEntity() == scene.target, "Fixture hook did not attach to the target");
                scene.target.hurt(scene.target.damageSources().genericKill(), Float.MAX_VALUE);
                helper.assertTrue(!scene.target.isAlive() && hook.isAlive(), "Fixture death did not leave an active hook");

                var protectedDrops = dropsOf(level, deathArea, part);
                helper.assertTrue(protectedDrops.size() == 1 && ItemStack.matches(protectedStack, protectedDrops.getFirst().getItem()),
                        "A hooked death did not leave the protected stack among normal drops");
                ItemEntity protectedDrop = protectedDrops.getFirst();
                helper.assertTrue(dropsOf(level, fixtureArea, Items.COPPER_INGOT).isEmpty(), "The ordinary stack bypassed the hook buffer");

                hook.setPos(scene.owner.getX(), scene.owner.getY(), scene.owner.getZ());
                hook.discard();
                var ordinaryDrops = dropsOf(level, releaseArea, Items.COPPER_INGOT);
                helper.assertTrue(ordinaryDrops.size() == 1 && ItemStack.matches(ordinaryStack, ordinaryDrops.getFirst().getItem()),
                        "The hook did not release the buffered ordinary stack intact");
                helper.assertTrue(dropsOf(level, fixtureArea, part).equals(List.of(protectedDrop)),
                        "The hook released another protected stack");

                var catcher = new BeachBoyHookEntity(level, scene.owner);
                try {
                    helper.assertTrue(level.addFreshEntity(catcher), "Fixture catching hook did not spawn");
                    helper.assertTrue(catcher.tryCarryItem(protectedDrop) && catcher.getHookedEntity() == protectedDrop,
                            "The hook could not catch the already-dropped protected stack");
                }
                finally {
                    catcher.discard();
                }
            }
            finally {
                scene.close();
                level.getEntitiesOfClass(ItemEntity.class, fixtureArea, drop -> !originalDrops.contains(drop)).forEach(ItemEntity::discard);
            }
        }
        finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    private static List<ItemEntity> dropsOf(ServerLevel level, AABB area, Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, area, drop -> drop.isAlive() && drop.getItem().is(item));
    }

    private static Runnable bindTestTag(Item item) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> replacement = new IdentityHashMap<>(original);
        var protectedItems = new ArrayList<>(original.getOrDefault(STAND_PROOF, List.of()));
        protectedItems.add(item.builtInRegistryHolder());
        replacement.put(STAND_PROOF, protectedItems);
        BuiltInRegistries.ITEM.bindTags(replacement);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }
}
