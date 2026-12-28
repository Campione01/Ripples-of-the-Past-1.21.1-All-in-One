package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.object.SourceClasses;

/**
 * The taxonomy's source classes (owner 2026-11-25, design 0.6.1) on vanilla sources: each placed block, entity and
 * carried item lands in the classes the design names, several where it is several things, none where it is none.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScarySourceClassGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ScarySourceClassGameTests() {}

    @GameTest(template = "empty", batch = "scary_k_classes", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void sourcesLandInTheirClasses(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            List<BlockPos> placed = new ArrayList<>();
            List<Entity> spawned = new ArrayList<>();
            try {
                block(h, placed, Blocks.TNT, EnumSet.of(SourceClass.EXPLOSIVE));
                block(h, placed, Blocks.CHEST, EnumSet.of(SourceClass.CONTAINER));
                // a barrel is also the fisherman's job site
                block(h, placed, Blocks.BARREL, EnumSet.of(SourceClass.CONTAINER, SourceClass.WORKSTATION));
                // A sealed block answers no machine, as this barrel does when it is asked as stone, but it still holds things.
                Set<SourceClass> shut = SourceClasses.ofBlock(h.getLevel(), placed.getLast(), Blocks.STONE.defaultBlockState());
                h.assertTrue(shut.equals(EnumSet.of(SourceClass.CONTAINER)), "A barrel without an item handler is in " + shut);
                block(h, placed, Blocks.WHITE_BED, EnumSet.of(SourceClass.SLEEPABLE));
                block(h, placed, Blocks.LANTERN, EnumSet.of(SourceClass.LIGHT));
                // the coordinator's light rule: an unlit furnace is fire only (forge_spino's), a lamp that is off a light
                block(h, placed, Blocks.FURNACE, EnumSet.of(SourceClass.FIRE, SourceClass.CONTAINER));
                block(h, placed, Blocks.REPEATER, EnumSet.of(SourceClass.REDSTONE));
                block(h, placed, Blocks.REDSTONE_LAMP, EnumSet.of(SourceClass.REDSTONE, SourceClass.LIGHT));
                block(h, placed, Blocks.OAK_SAPLING, EnumSet.of(SourceClass.PLANT));
                block(h, placed, Blocks.CRAFTING_TABLE, EnumSet.of(SourceClass.WORKSTATION));
                block(h, placed, Blocks.ANVIL, EnumSet.of(SourceClass.WORKSTATION));
                block(h, placed, Blocks.WHITE_BANNER, EnumSet.of(SourceClass.DECORATION));
                block(h, placed, Blocks.STONE, EnumSet.noneOf(SourceClass.class));
                block(h, placed, Blocks.DISPENSER, EnumSet.of(SourceClass.REDSTONE, SourceClass.CONTAINER));
                // a chest by the common tag, though its items live with the player
                block(h, placed, Blocks.ENDER_CHEST, EnumSet.of(SourceClass.CONTAINER));
                block(h, placed, Blocks.CAMPFIRE, EnumSet.of(SourceClass.FIRE));
                block(h, placed, Blocks.TORCH, EnumSet.of(SourceClass.LIGHT));
                block(h, placed, Blocks.CANDLE, EnumSet.of(SourceClass.LIGHT));
                // an item handler without a block entity is no container
                block(h, placed, Blocks.COMPOSTER, EnumSet.of(SourceClass.WORKSTATION));
                block(h, placed, Blocks.OBSERVER, EnumSet.of(SourceClass.REDSTONE));
                block(h, placed, Blocks.OAK_SIGN, EnumSet.of(SourceClass.DECORATION));
                block(h, placed, Blocks.POPPY, EnumSet.of(SourceClass.PLANT));
                entity(h, spawned, EntityType.MINECART, EnumSet.of(SourceClass.VEHICLE));
                entity(h, spawned, EntityType.CHEST_MINECART, EnumSet.of(SourceClass.VEHICLE, SourceClass.CONTAINER));
                entity(h, spawned, EntityType.TNT_MINECART, EnumSet.of(SourceClass.VEHICLE, SourceClass.EXPLOSIVE));
                entity(h, spawned, EntityType.BOAT, EnumSet.of(SourceClass.VEHICLE));
                entity(h, spawned, EntityType.CHEST_BOAT, EnumSet.of(SourceClass.VEHICLE, SourceClass.CONTAINER));
                entity(h, spawned, EntityType.HOPPER_MINECART, EnumSet.of(SourceClass.VEHICLE, SourceClass.CONTAINER));
                entity(h, spawned, EntityType.ITEM_FRAME, EnumSet.of(SourceClass.DECORATION));
                entity(h, spawned, EntityType.ARMOR_STAND, EnumSet.of(SourceClass.MANNEQUIN));
                entity(h, spawned, EntityType.HORSE, EnumSet.of(SourceClass.MOUNT));
                entity(h, spawned, EntityType.PIG, EnumSet.of(SourceClass.MOUNT));
                entity(h, spawned, EntityType.COW, EnumSet.noneOf(SourceClass.class));
                item(h, Items.TNT, EnumSet.of(SourceClass.EXPLOSIVE));
                item(h, Items.CHEST, EnumSet.noneOf(SourceClass.class));
                ItemStack full = new ItemStack(Items.CHEST);
                full.set(DataComponents.CONTAINER,
                        ItemContainerContents.fromItems(
                                List.of(new ItemStack(Items.DIAMOND))));
                h.assertTrue(SourceClasses.ofItem(full).equals(EnumSet.of(SourceClass.CONTAINER)),
                        "A carried chest that holds something is no container: " + SourceClasses.ofItem(full));
                item(h, Items.WHITE_BED, EnumSet.of(SourceClass.SLEEPABLE));
                item(h, Items.LANTERN, EnumSet.of(SourceClass.LIGHT));
                item(h, Items.REDSTONE_LAMP, EnumSet.of(SourceClass.REDSTONE, SourceClass.LIGHT));
                item(h, Items.FURNACE, EnumSet.of(SourceClass.FIRE));
                // another mod's lamp by its name and brightness; furnaces and campfires never, whatever their tags
                ResourceLocation lamp = ResourceLocation.fromNamespaceAndPath("mod", "brass_lamp");
                h.assertTrue(SourceClasses.light(lamp, Blocks.STONE, false, 15)
                                && SourceClasses.light(ResourceLocation.fromNamespaceAndPath("mod", "oil_lantern"), Blocks.STONE, false, 10)
                                && !SourceClasses.light(lamp, Blocks.STONE, false, 9)
                                && !SourceClasses.light(ResourceLocation.fromNamespaceAndPath("mod", "glowing_table"), Blocks.STONE, false, 15)
                                && !SourceClasses.light(ResourceLocation.withDefaultNamespace("daylight_detector"), Blocks.STONE, false, 15),
                        "Another mod's lamp is not read from its name and brightness, or a vanilla block is");
                h.assertTrue(SourceClasses.light(ResourceLocation.withDefaultNamespace("lantern"), Blocks.LANTERN, true, 15)
                                && !SourceClasses.light(ResourceLocation.withDefaultNamespace("furnace"), Blocks.FURNACE, true, 13)
                                && !SourceClasses.light(ResourceLocation.withDefaultNamespace("campfire"), Blocks.CAMPFIRE, true, 15)
                                && !SourceClasses.light(ResourceLocation.fromNamespaceAndPath("mod", "light_furnace"), Blocks.BLAST_FURNACE, false, 15),
                        "A furnace or campfire counts as a light");
                item(h, Items.TNT_MINECART, EnumSet.of(SourceClass.EXPLOSIVE));
                h.assertTrue(SourceClasses.seatName(ResourceLocation.fromNamespaceAndPath("mod", "oak_chair"))
                                && SourceClasses.seatName(ResourceLocation.fromNamespaceAndPath("mod", "velvet_sofa"))
                                && !SourceClasses.seatName(ResourceLocation.fromNamespaceAndPath("mod", "oak_table")),
                        "Another mod's seat is not read from its name");
                LOGGER.info("R773_SCARY_K_CLASSES_PASS");
            }
            finally {
                for (BlockPos pos : placed) h.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                for (Entity entity : spawned) entity.discard();
            }
            h.succeed();
        });
    }

    private static void block(GameTestHelper h, List<BlockPos> placed, Block block, Set<SourceClass> expected) {
        BlockPos pos = h.absolutePos(new BlockPos(placed.size() % 8 - 4, 2, placed.size() / 8 * 3 - 3));
        BlockState state = block.defaultBlockState();
        h.getLevel().setBlockAndUpdate(pos, state);
        placed.add(pos);
        Set<SourceClass> classes = SourceClasses.ofBlock(h.getLevel(), pos, h.getLevel().getBlockState(pos));
        h.assertTrue(classes.equals(expected), "The block " + block + " is in " + classes + ", not " + expected);
    }

    private static void entity(GameTestHelper h, List<Entity> spawned, EntityType<?> type, Set<SourceClass> expected) {
        Entity entity = type.create(h.getLevel());
        h.assertTrue(entity != null, "fixture: could not create " + type);
        spawned.add(entity);
        Set<SourceClass> classes = SourceClasses.ofEntity(entity);
        h.assertTrue(classes.equals(expected), "The entity " + type.getDescriptionId() + " is in " + classes + ", not "
                + expected);
    }

    private static void item(GameTestHelper h, Item item, Set<SourceClass> expected) {
        Set<SourceClass> classes = SourceClasses.ofItem(new ItemStack(item));
        h.assertTrue(classes.equals(expected), "The item " + item + " is in " + classes + ", not " + expected);
    }
}
