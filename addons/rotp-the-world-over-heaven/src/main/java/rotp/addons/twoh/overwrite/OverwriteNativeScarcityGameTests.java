package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Layer;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Snapshot;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Value;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteNativeScarcityGameTests {
    private OverwriteNativeScarcityGameTests() {}

    @GameTest(template = "empty")
    public static void o21NativeEntityScarcityUsesHealthBiomeSpawnsAndBosses(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var values = OverwriteNativeScarcity.entityValues(registries, OverwriteCost.DEFAULT, Map.of(),
                unused -> {});
        assertValue(helper, values, id(EntityType.COW), Math.sqrt(1.5), Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.ZOMBIE), Math.sqrt(2), Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.VILLAGER), 4 * Math.sqrt(2), Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.IRON_GOLEM), 4 * Math.sqrt(6), Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.WITHER), 400, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.WARDEN), 100 * Math.sqrt(26), Layer.INTRINSIC);
        helper.assertTrue(values.size() == BuiltInRegistries.ENTITY_TYPE.keySet().size(),
                "The entity map must cover every registered entity type");
        helper.assertTrue(values.equals(OverwriteNativeScarcity.entityValues(registries, OverwriteCost.DEFAULT,
                        Map.of(), unused -> {})), "Identical registry inputs changed the entity table");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o21NativeObjectMappingsRespectEntityOverrides(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var base = OverwriteNativeScarcity.entityValues(registries, OverwriteCost.DEFAULT,
                Map.of(id(EntityType.GLOW_ITEM_FRAME), 87.0, id(EntityType.WARDEN), 314.0), unused -> {});
        var byItem = new HashMap<ResourceLocation, Value>();
        addItem(byItem, Items.OAK_BOAT, 11);
        addItem(byItem, Items.OAK_CHEST_BOAT, 12);
        addItem(byItem, Items.MINECART, 13);
        addItem(byItem, Items.CHEST_MINECART, 14);
        addItem(byItem, Items.FURNACE_MINECART, 15);
        addItem(byItem, Items.HOPPER_MINECART, 16);
        addItem(byItem, Items.TNT_MINECART, 17);
        addItem(byItem, Items.COMMAND_BLOCK_MINECART, 18);
        addItem(byItem, Items.ARMOR_STAND, 19);
        addItem(byItem, Items.END_CRYSTAL, 20);
        addItem(byItem, Items.ITEM_FRAME, 21);
        addItem(byItem, Items.GLOW_ITEM_FRAME, 22);
        addItem(byItem, Items.TNT, 23);
        var values = OverwriteNativeScarcity.withItemMappings(base, new Snapshot(Map.of(), byItem));
        assertValue(helper, values, id(EntityType.BOAT), 11, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.CHEST_BOAT), 12, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.MINECART), 13, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.SPAWNER_MINECART), 13, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.CHEST_MINECART), 14, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.FURNACE_MINECART), 15, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.HOPPER_MINECART), 16, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.TNT_MINECART), 17, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.COMMAND_BLOCK_MINECART), 18, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.ARMOR_STAND), 19, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.END_CRYSTAL), 20, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.ITEM_FRAME), 21, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.TNT), 23, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.ARROW), 5, Layer.INTRINSIC);
        assertValue(helper, values, id(EntityType.GLOW_ITEM_FRAME), 87, Layer.OVERRIDE);
        assertValue(helper, values, id(EntityType.WARDEN), 314, Layer.OVERRIDE);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o21NativeEnchantmentScarcityUsesWeightTagsAndOverrides(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var sharpness = Enchantments.SHARPNESS.location();
        var mending = Enchantments.MENDING.location();
        var binding = Enchantments.BINDING_CURSE.location();
        var base = OverwriteNativeScarcity.enchantmentValues(registries, OverwriteCost.DEFAULT, Map.of(),
                unused -> {});
        assertValue(helper, base, sharpness, 1, Layer.INTRINSIC);
        assertValue(helper, base, mending, 15, Layer.INTRINSIC);
        assertValue(helper, base, binding, 15, Layer.INTRINSIC);
        var overridden = OverwriteNativeScarcity.enchantmentValues(registries, OverwriteCost.DEFAULT,
                Map.of(binding, 71.0), unused -> {});
        assertValue(helper, overridden, binding, 71, Layer.OVERRIDE);
        assertValue(helper, overridden, mending, 15, Layer.INTRINSIC);
        helper.assertTrue(base.equals(OverwriteNativeScarcity.enchantmentValues(registries, OverwriteCost.DEFAULT,
                        Map.of(), unused -> {})), "Identical registry inputs changed the enchantment table");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o21NativeScarcityReportsUnavailableRegistryInputs(GameTestHelper helper) {
        var skipped = new ArrayList<String>();
        var entities = OverwriteNativeScarcity.entityValues(RegistryAccess.EMPTY, OverwriteCost.DEFAULT,
                Map.of(id(EntityType.ZOMBIE), 9.0), reason -> skipped.add(reason.get()));
        assertValue(helper, entities, id(EntityType.ZOMBIE), 9, Layer.OVERRIDE);
        assertValue(helper, entities, id(EntityType.COW), 4 * Math.sqrt(1.5), Layer.INTRINSIC);
        assertValue(helper, entities, id(EntityType.ARROW), 5, Layer.INTRINSIC);
        var enchantments = OverwriteNativeScarcity.enchantmentValues(RegistryAccess.EMPTY,
                OverwriteCost.DEFAULT, Map.of(), reason -> skipped.add(reason.get()));
        helper.assertTrue(enchantments.isEmpty() && skipped.stream().anyMatch(line ->
                        line.contains("minecraft:biome registry unavailable"))
                        && skipped.stream().anyMatch(line ->
                        line.contains("minecraft:enchantment registry unavailable")),
                "An unavailable registry did not give a named skip diagnostic");
        helper.succeed();
    }

    private static void addItem(Map<ResourceLocation, Value> items, Item item, double amount) {
        items.put(BuiltInRegistries.ITEM.getKey(item), new Value(amount, Layer.OVERRIDE));
    }

    private static ResourceLocation id(EntityType<?> entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity);
    }

    private static void assertValue(GameTestHelper helper, Map<ResourceLocation, Value> values,
            ResourceLocation id, double amount, Layer layer) {
        var value = values.get(id);
        helper.assertTrue(value != null && value.layer() == layer && Math.abs(value.value() - amount) < 1e-9,
                id + " expected " + new Value(amount, layer) + " but found " + value);
    }
}
