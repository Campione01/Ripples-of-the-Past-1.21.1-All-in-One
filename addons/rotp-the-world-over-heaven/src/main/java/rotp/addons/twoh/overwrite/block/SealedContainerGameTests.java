package rotp.addons.twoh.overwrite.block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stat;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSwitch;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;
import rotp.core.subsystems.entity_useitem.ServerSideLivingClick;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class SealedContainerGameTests {
    private static final String BATCH = "twohSealedContainers";
    private static final BlockPos ABOVE = new BlockPos(2, 4, 2);
    private static final BlockPos MIDDLE = new BlockPos(2, 3, 2);
    private static final BlockPos BELOW = new BlockPos(2, 2, 2);
    private static final Map<BlockPos, IItemHandler> LODESTONE_STORES = new HashMap<>();

    private SealedContainerGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterCapabilitiesEvent event) {
        if (GameTestHooks.isGametestServer()) {
            event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) -> LODESTONE_STORES.get(pos),
                    Blocks.LODESTONE, Blocks.ANVIL, Blocks.CHIPPED_ANVIL);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHopperTakesNothingOutOfASealedContainer(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var store = scene.container(ABOVE, Blocks.BARREL, Items.COBBLESTONE, 8);
            var hopper = scene.container(MIDDLE, Blocks.HOPPER, Items.AIR, 0);
            scene.runHopper(MIDDLE, 1);
            helper.assertTrue(count(hopper) == 1, "The hopper must take from an open barrel");
            scene.seal(ABOVE);
            scene.runHopper(MIDDLE, 40);
            helper.assertTrue(count(hopper) == 1 && count(store) == 7, "A hopper took items out of a sealed barrel");
            scene.unseal(ABOVE);
            scene.runHopper(MIDDLE, 40);
            helper.assertTrue(count(hopper) > 1, "The barrel stayed closed to the hopper after the seal was gone");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHopperPutsNothingIntoASealedContainer(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            for (Block block : new Block[] {Blocks.BARREL, Blocks.FURNACE, Blocks.COMPOSTER}) {
                scene.set(BELOW, block);
                var hopper = scene.container(MIDDLE, Blocks.HOPPER, block == Blocks.FURNACE ? Items.RAW_IRON : Items.OAK_LEAVES, 32);
                scene.seal(BELOW);
                scene.runHopper(MIDDLE, 40);
                helper.assertTrue(count(hopper) == 32, "A hopper filled the sealed " + block);
                scene.unseal(BELOW);
                scene.runHopper(MIDDLE, 40);
                helper.assertTrue(count(hopper) < 32, "The hopper did not reach the open " + block);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSealedHopperNeitherTakesNorGives(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var above = scene.container(ABOVE, Blocks.BARREL, Items.COBBLESTONE, 8);
            var hopper = scene.container(MIDDLE, Blocks.HOPPER, Items.COBBLESTONE, 4);
            var below = scene.container(BELOW, Blocks.BARREL, Items.AIR, 0);
            scene.seal(MIDDLE);
            scene.runHopper(MIDDLE, 40);
            helper.assertTrue(count(above) == 8 && count(hopper) == 4 && count(below) == 0, "A sealed hopper moved items");
            scene.unseal(MIDDLE);
            scene.runHopper(MIDDLE, 1);
            helper.assertTrue(count(above) == 7 && count(below) == 1, "The open hopper did not run again");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSealClosesBothHalvesOfADoubleChest(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            BlockPos other = ABOVE.relative(ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT)));
            scene.set(ABOVE, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
            scene.set(other, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
            for (BlockPos half : List.of(ABOVE, other)) {
                ((Container) scene.entity(half)).setItem(0, new ItemStack(Items.COBBLESTONE, 8));
            }
            var write = scene.seal(other);
            helper.assertTrue(write.cells().size() == 2, "The seal of a double chest must cover both halves");
            for (BlockPos half : List.of(ABOVE, other)) {
                var hopper = scene.container(half.below(), Blocks.HOPPER, Items.AIR, 0);
                scene.runHopper(half.below(), 40);
                helper.assertTrue(count(hopper) == 0 && shut(scene.handler(half)),
                        "Automation reached into the sealed double chest at " + half);
                helper.assertTrue(!scene.opens(scene.guest, half), "A guest opened the sealed double chest at " + half);
                helper.assertTrue(scene.opens(scene.author, half), "The author could not open the own double chest at " + half);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHalfPlacedLaterIsClosedWithTheSealedChest(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            BlockPos other = ABOVE.relative(ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT)));
            scene.set(ABOVE, chest);
            scene.seal(ABOVE);
            scene.set(other, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
            scene.set(ABOVE, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
            var remembered = scene.cache(other);
            helper.assertTrue(shut(remembered.getCapability()) && !scene.opens(scene.guest, other),
                    "A second half opened the way into the sealed chest");
            scene.unseal(ABOVE);
            helper.assertTrue(open(remembered.getCapability()), "The second half stayed closed after the seal was gone");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aMachineForgetsTheHandlerItKnewBeforeTheSeal(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.set(ABOVE, Blocks.BARREL);
            var remembered = scene.cache(ABOVE);
            helper.assertTrue(open(remembered.getCapability()), "The open barrel has no item handler");
            scene.seal(ABOVE);
            helper.assertTrue(shut(remembered.getCapability()), "A pipe kept the handler of the sealed barrel");
            for (Direction side : Direction.values()) {
                helper.assertTrue(shut(helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK,
                        helper.absolutePos(ABOVE), side)), "The sealed barrel answered on its side " + side);
            }
            helper.assertTrue(open(BlockOverwrites.itemHandler(helper.getLevel(), helper.absolutePos(ABOVE),
                    scene.state(ABOVE), scene.entity(ABOVE), null)), "The seal hid the contents from this add-on itself");
            helper.assertTrue(shut(scene.handler(ABOVE)), "The add-on's own look left the seal open");
            scene.unseal(ABOVE);
            helper.assertTrue(open(remembered.getCapability()), "The pipe did not find the open barrel again");
        }
        helper.succeed();
    }

    // A pipe that finds no item handler at all looks for the container of the game itself, so a sealed store answers and is empty.
    @GameTest(template = "empty", batch = BATCH)
    public static void aSealedStoreAnswersAsAnEmptyOne(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            scene.set(MIDDLE, Blocks.BARREL);
            scene.seal(MIDDLE);
            var stack = new ItemStack(Items.COBBLESTONE, 8);
            helper.assertTrue(scene.handler(MIDDLE) instanceof IItemHandler sealed && sealed.getSlots() == 0
                    && sealed.insertItem(0, stack, false).getCount() == 8, "The sealed barrel answered with " + scene.handler(MIDDLE));
            var cart = helper.spawn(EntityType.CHEST_MINECART, MIDDLE);
            helper.assertTrue(HopperBlockEntity.getContainerAt(level, pos) instanceof Container sealed && sealed.getContainerSize() == 0,
                    "The sealed barrel's container of the game itself is " + HopperBlockEntity.getContainerAt(level, pos));
            cart.discard();
            scene.unseal(MIDDLE);
            helper.assertTrue(HopperBlockEntity.getContainerAt(level, pos) == scene.entity(MIDDLE), "The open barrel hid its container");

            scene.set(MIDDLE, Blocks.COMPOSTER);
            scene.seal(MIDDLE);
            var composter = (WorldlyContainerHolder) Blocks.COMPOSTER;
            helper.assertTrue(composter.getContainer(scene.state(MIDDLE), level, pos).getContainerSize() == 0,
                    "The sealed composter showed the container it hands to whoever asks the block");
            scene.unseal(MIDDLE);
            helper.assertTrue(composter.getContainer(scene.state(MIDDLE), level, pos).getContainerSize() == 1, "The open composter is no container");

            // A store of which only its container of the game itself is known: no item handler goes with this block entity here.
            scene.set(MIDDLE, Blocks.HOPPER);
            level.setBlockEntity(new BarrelBlockEntity(pos, scene.state(MIDDLE)) {
                @Override
                public boolean isValidBlockState(BlockState state) {
                    return true;
                }
            });
            helper.assertTrue(scene.handler(MIDDLE) == null, "Fixture: the store has an item handler");
            scene.seal(MIDDLE);
            helper.assertTrue(shut(scene.handler(MIDDLE)), "A pipe that finds no item handler takes the container of the sealed store");
            scene.unseal(MIDDLE);

            scene.set(MIDDLE, Blocks.CRAFTING_TABLE);
            scene.seal(MIDDLE);
            helper.assertTrue(scene.handler(MIDDLE) == null && level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null) == null
                    && HopperBlockEntity.getContainerAt(level, pos) == null, "Pipes would connect to a sealed crafting table");
        }
        helper.succeed();
    }

    // Create's funnels keep a handler themselves and ask again only when the block beside them changes.
    @GameTest(template = "empty", batch = BATCH)
    public static void everyMachineBesideASealIsToldOfTheChange(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            // A dropper that still believes in a signal that is gone notices it as soon as it is told of any change.
            var dropper = Blocks.DROPPER.defaultBlockState().setValue(DispenserBlock.TRIGGERED, true);
            scene.set(MIDDLE, Blocks.BARREL);
            scene.set(MIDDLE.east(), dropper);
            scene.set(MIDDLE.west(), Blocks.REDSTONE_LAMP.defaultBlockState().setValue(BlockStateProperties.LIT, true));
            scene.seal(MIDDLE);
            helper.assertTrue(!scene.state(MIDDLE.east()).getValue(DispenserBlock.TRIGGERED), "The machine was not told of the seal");
            helper.assertTrue(!helper.getLevel().getBlockTicks().hasScheduledTick(helper.absolutePos(MIDDLE.west()), Blocks.REDSTONE_LAMP),
                    "The seal reached a block that is no machine");
            scene.set(MIDDLE.east(), dropper);
            scene.unseal(MIDDLE);
            helper.assertTrue(!scene.state(MIDDLE.east()).getValue(DispenserBlock.TRIGGERED), "The machine was not told that the seal is gone");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSealedStoreLosesNothingWhenItIsDestroyed(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            scene.set(ABOVE, Blocks.BARREL);
            scene.set(MIDDLE, Blocks.BARREL);
            scene.seal(ABOVE);
            scene.seal(MIDDLE);
            // Some blocks drop what their own item handler gives them: before they go when they explode, else as they go.
            var blast = new Explosion(level, null, pos.getX(), pos.getY(), pos.getZ(), 1, false, Explosion.BlockInteraction.DESTROY);
            var found = new ArrayList<Object>();
            var state = scene.state(MIDDLE);
            state.onExplosionHit(level, pos, blast, (stack, at) -> {
                found.add(scene.handler(MIDDLE));
                found.add(scene.handler(ABOVE));
            });
            helper.assertTrue(found.size() == 2 && open(found.get(0)), "The exploding barrel found its own contents shut: " + found);
            helper.assertTrue(shut(found.get(1)), "The explosion opened the sealed barrel beside it");

            scene.set(MIDDLE, state);
            scene.seal(MIDDLE);
            var barrel = scene.entity(MIDDLE);
            level.getChunkAt(pos).setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
            helper.assertTrue(open(level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, barrel, null)),
                    "The barrel that is being removed found its own contents shut");
        }
        helper.succeed();
    }

    // Menus and clicks of many mods reach the contents through the item handler as well.
    @GameTest(template = "empty", batch = BATCH)
    public static void theAuthorsOwnHandFindsTheContents(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            scene.set(MIDDLE, Blocks.BARREL);
            scene.seal(MIDDLE);
            var machine = scene.cache(MIDDLE);
            var found = new ArrayList<Object>();
            var menu = new SimpleMenuProvider((id, inventory, player) -> {
                found.add(scene.handler(MIDDLE));
                machine.getCapability();
                return null;
            }, Component.empty());
            scene.author.openMenu(menu);
            scene.guest.openMenu(menu);
            helper.assertTrue(open(found.get(0)), "The author's own menu found the contents shut");
            helper.assertTrue(shut(found.get(1)), "A guest's menu found the contents");
            helper.assertTrue(shut(machine.getCapability()), "A machine kept what it learned while the author looked");
            helper.assertTrue(shut(scene.handler(MIDDLE)), "The author's look left the seal open");

            found.clear();
            Consumer<UseItemOnBlockEvent> click = event -> {
                if (event.getUsePhase() == UseItemOnBlockEvent.UsePhase.BLOCK) {
                    found.add(scene.handler(MIDDLE));
                    machine.getCapability();
                }
            };
            NeoForge.EVENT_BUS.addListener(UseItemOnBlockEvent.class, click);
            try {
                scene.opens(scene.author, MIDDLE);
                scene.opensThrough(scene.stand(scene.author), scene.author, MIDDLE);
            } finally {
                NeoForge.EVENT_BUS.unregister(click);
            }
            helper.assertTrue(found.size() >= 2 && found.stream().allMatch(SealedContainerGameTests::open),
                    "The author's own click, by hand or by Stand, found the contents shut: " + found);
            helper.assertTrue(shut(machine.getCapability()), "A machine kept what it learned while the author clicked");

            found.clear();
            // A barrel counts its opening after its menu is there, so this is asked in the block's own click and not in the menu.
            var opening = new ServerPlayer(level.getServer(), level, scene.author.getGameProfile(), ClientInformation.createDefault()) {
                @Override
                public void awardStat(Stat<?> stat, int amount) {
                    found.add(scene.handler(MIDDLE));
                }
            };
            TwohMockPlayer.connect(helper, opening);
            BlockPos pos = helper.absolutePos(MIDDLE);
            scene.state(MIDDLE).useWithoutItem(level, opening, new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
            opening.closeContainer();
            helper.assertTrue(found.size() == 1 && open(found.get(0)), "The author's own click without an item found the contents shut: " + found);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCellOfALargerStoreCannotBeSealedAlone(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var whole = new ItemStackHandler(4);
            scene.lodestone(MIDDLE, whole);
            helper.assertValueEqual(scene.quote(MIDDLE).code(), Code.OK, "A store that stands alone");
            scene.lodestone(ABOVE, whole);
            helper.assertValueEqual(scene.quote(MIDDLE).code(), Code.PART_OF_WHOLE, "One of two cells that open the same store");
            scene.lodestone(ABOVE, new ItemStackHandler(4));
            helper.assertValueEqual(scene.quote(MIDDLE).code(), Code.OK, "A store beside another one of its kind");
            scene.lodestone(MIDDLE, EmptyItemHandler.INSTANCE);
            scene.lodestone(ABOVE, EmptyItemHandler.INSTANCE);
            helper.assertValueEqual(scene.quote(MIDDLE).code(), Code.OK, "Two empty blocks that share the answer for nothing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void noNewCellJoinsASealedStore(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            var told = new ArrayList<Component>();
            var builder = new ServerPlayer(level.getServer(), level, scene.guest.getGameProfile(), ClientInformation.createDefault()) {
                @Override
                public void displayClientMessage(Component message, boolean overlay) {
                    told.add(message);
                }
            };
            TwohMockPlayer.connect(helper, builder);
            var whole = new ItemStackHandler(4);
            scene.lodestone(MIDDLE, whole);
            scene.seal(MIDDLE);
            var locked = Component.translatable("container.isLocked", Blocks.LODESTONE.getName());

            scene.set(BELOW.west(), Blocks.STONE);
            helper.assertTrue(!scene.places(builder, MIDDLE.west(), whole) && told.equals(List.of(locked)),
                    "Beside the sealed cell stands another one that opens the same store, and he was told " + told);
            scene.set(BELOW.north().west(), Blocks.STONE);
            helper.assertTrue(!scene.places(builder, MIDDLE.north().west(), whole) && told.equals(List.of(locked, locked)),
                    "A cell that does not touch the sealed one opens the same store, and he was told " + told);
            helper.assertTrue(scene.places(builder, MIDDLE.west(), new ItemStackHandler(4)) && told.size() == 2,
                    "A store of its own may not stand beside a sealed one: " + told);
            helper.assertTrue(shut(scene.handler(MIDDLE)) && !scene.opens(scene.guest, MIDDLE), "The seal went away with the refused cells");
            scene.unseal(MIDDLE);
            helper.assertTrue(scene.places(builder, MIDDLE.north().west(), whole), "Without the seal the store may grow again");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anAnvilKeepsItsSealWhenItWears(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            scene.set(MIDDLE, Blocks.ANVIL);
            var seal = scene.seal(MIDDLE);
            for (var worn = AnvilBlock.damage(scene.state(MIDDLE)); worn != null; worn = AnvilBlock.damage(worn)) {
                level.setBlock(pos, worn, Block.UPDATE_CLIENTS);
                helper.assertTrue(!scene.opens(scene.guest, MIDDLE) && scene.opens(scene.author, MIDDLE), "The seal did not stay on the " + worn);
                helper.assertTrue(BlockOverwrites.restorable(scene.author, pos).stream().anyMatch(kept -> kept.id().equals(seal.id())),
                        "The author no longer finds the own seal on the " + worn);
            }
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(pos, Blocks.ANVIL.defaultBlockState(), Block.UPDATE_CLIENTS);
            helper.assertTrue(scene.opens(scene.guest, MIDDLE), "The seal went over to another anvil in the same place");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void copperKeepsItsSealInEveryForm(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            // The game itself has no store of copper, so its record is written directly.
            scene.set(MIDDLE, Blocks.COPPER_BLOCK);
            var seal = scene.written(MIDDLE);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            for (Item tool : new Item[] {Items.HONEYCOMB, Items.IRON_AXE}) {
                var before = scene.state(MIDDLE).getBlock();
                var stack = new ItemStack(tool);
                scene.guest.setItemInHand(InteractionHand.MAIN_HAND, stack);
                scene.guest.gameMode.useItemOn(scene.guest, level, stack, InteractionHand.MAIN_HAND, hit);
                helper.assertTrue(!scene.state(MIDDLE).is(before), "Fixture: a " + tool + " did not change " + before);
                scene.assertSealed(seal, MIDDLE);
            }
            for (Block form : new Block[] {Blocks.EXPOSED_COPPER, Blocks.WEATHERED_COPPER, Blocks.OXIDIZED_COPPER, Blocks.WAXED_OXIDIZED_COPPER,
                    Blocks.OXIDIZED_COPPER, Blocks.WEATHERED_COPPER, Blocks.WAXED_WEATHERED_COPPER, Blocks.COPPER_BLOCK}) {
                level.setBlock(pos, form.defaultBlockState(), Block.UPDATE_ALL);
                scene.assertSealed(seal, MIDDLE);
            }
            level.setBlock(pos, Blocks.CUT_COPPER.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(BlockPropertyData.get(level).resolve(seal.id()) == null, "The seal went over to a block of another kind");
        }
        helper.succeed();
    }

    // What a machine learns while the block changes under the seal must not stay with it.
    @GameTest(template = "empty", batch = BATCH)
    public static void aMachineLearnsNothingWhileASealedBlockChangesItsForm(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            scene.lodestone(MIDDLE, new ItemStackHandler(4));
            scene.set(MIDDLE, Blocks.ANVIL);
            scene.seal(MIDDLE);
            var machine = scene.cache(MIDDLE);
            Consumer<BlockEvent.NeighborNotifyEvent> asked = event -> machine.getCapability();
            NeoForge.EVENT_BUS.addListener(BlockEvent.NeighborNotifyEvent.class, asked);
            try {
                level.setBlock(pos, Blocks.CHIPPED_ANVIL.defaultBlockState(), Block.UPDATE_ALL);
            } finally {
                NeoForge.EVENT_BUS.unregister(asked);
            }
            helper.assertTrue(shut(machine.getCapability()), "A machine kept what it learned while the sealed anvil wore");
        }
        helper.succeed();
    }

    // Only a store can be shut to a machine: a sealed table is to a dropper what an open one is.
    @GameTest(template = "empty", batch = BATCH)
    public static void aSealedTableStopsNoMachineBesideIt(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            for (Block table : new Block[] {Blocks.CRAFTING_TABLE, Blocks.ANVIL, Blocks.ENCHANTING_TABLE, Blocks.LECTERN, Blocks.ENDER_CHEST}) {
                scene.set(ABOVE, Blocks.AIR);
                scene.set(BELOW, table);
                scene.seal(BELOW);
                for (var machine : new BlockState[] {Blocks.DROPPER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN),
                        Blocks.CRAFTER.defaultBlockState().setValue(BlockStateProperties.ORIENTATION, FrontAndTop.DOWN_NORTH)}) {
                    var store = scene.container(MIDDLE, machine, Items.OAK_LOG, 3);
                    int thrown = scene.thrown(() -> machine.tick(level, pos, RandomSource.create(1)));
                    helper.assertTrue(thrown == 1 && count(store) == 2, "Before the sealed " + table + " a machine held its items back: " + machine);
                }
                var hopper = scene.container(MIDDLE, Blocks.HOPPER, Items.COBBLESTONE, 4);
                var cart = helper.spawn(EntityType.CHEST_MINECART, BELOW);
                scene.runHopper(MIDDLE, 1);
                helper.assertTrue(count(cart) == 1, "The sealed " + table + " kept a hopper from the cart in its cell");
                scene.unseal(BELOW);
                scene.set(BELOW, Blocks.AIR);

                scene.set(ABOVE, table);
                scene.seal(ABOVE);
                hopper.clearContent();
                cart.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(ABOVE)));
                scene.runHopper(MIDDLE, 10);
                helper.assertTrue(count(hopper) == 1 && count(cart) == 0, "Under the sealed " + table + " the hopper took nothing");
                cart.discard();
                scene.unseal(ABOVE);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSealHidesATankAsWell(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            // The only tank of the game itself has no menu, so its record is written directly.
            scene.set(MIDDLE, Blocks.WATER_CAULDRON);
            helper.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null) != null, "Fixture: no open tank");
            scene.written(MIDDLE);
            var tank = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null);
            helper.assertTrue(tank != null && tank.getTankCapacity(0) == 0
                    && tank.drain(1000, IFluidHandler.FluidAction.SIMULATE).isEmpty(), "A pipe reached into the sealed tank: " + tank);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSealedDispenserStaysShutUnderRedstone(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            for (Block block : new Block[] {Blocks.DROPPER, Blocks.DISPENSER, Blocks.CRAFTER}) {
                var store = scene.container(MIDDLE, block, Items.OAK_LOG, 3);
                scene.seal(MIDDLE);
                scene.state(MIDDLE).tick(helper.getLevel(), helper.absolutePos(MIDDLE), RandomSource.create(1));
                helper.assertTrue(count(store) == 3, "Redstone emptied the sealed " + block);
                scene.unseal(MIDDLE);
                scene.state(MIDDLE).tick(helper.getLevel(), helper.absolutePos(MIDDLE), RandomSource.create(1));
                helper.assertTrue(count(store) < 3, "The open " + block + " did not work");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aDropperKeepsItsItemsBeforeASealedContainer(GameTestHelper helper) {
        keepsItsItems(helper, Blocks.DROPPER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCrafterKeepsItsItemsBeforeASealedContainer(GameTestHelper helper) {
        keepsItsItems(helper, Blocks.CRAFTER.defaultBlockState().setValue(BlockStateProperties.ORIENTATION, FrontAndTop.DOWN_NORTH));
    }

    private static void keepsItsItems(GameTestHelper helper, BlockState machine) {
        try (var scene = new Scene(helper)) {
            var below = scene.container(BELOW, Blocks.BARREL, Items.AIR, 0);
            var store = scene.container(MIDDLE, machine, Items.OAK_LOG, 3);
            scene.seal(BELOW);
            int thrown = scene.thrown(() -> machine.tick(helper.getLevel(), helper.absolutePos(MIDDLE), RandomSource.create(1)));
            helper.assertTrue(thrown == 0 && count(store) == 3 && count(below) == 0,
                    "Before the sealed barrel " + thrown + " stacks were thrown into the world and " + count(store) + " of 3 items stayed");
            scene.unseal(BELOW);
            machine.tick(helper.getLevel(), helper.absolutePos(MIDDLE), RandomSource.create(1));
            helper.assertTrue(count(store) == 2 && count(below) > 0, "The open barrel got nothing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aDispenserStillThrowsBesideASealedContainer(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var below = scene.container(BELOW, Blocks.BARREL, Items.AIR, 0);
            var machine = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN);
            var store = scene.container(MIDDLE, machine, Items.COBBLESTONE, 3);
            scene.seal(BELOW);
            int thrown = scene.thrown(() -> machine.tick(helper.getLevel(), helper.absolutePos(MIDDLE), RandomSource.create(1)));
            helper.assertTrue(count(store) == 2 && count(below) == 0 && thrown == 1,
                    "A dispenser never fills containers, so a sealed one before it changes nothing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCartInTheCellOfASealedBlockIsNoWayRound(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            for (BlockPos sealed : List.of(ABOVE, BELOW)) {
                scene.set(ABOVE, Blocks.AIR);
                scene.set(BELOW, Blocks.AIR);
                scene.set(sealed, Blocks.BARREL);
                scene.seal(sealed);
                var hopper = scene.container(MIDDLE, Blocks.HOPPER, Items.COBBLESTONE, 4);
                var cart = helper.spawn(EntityType.CHEST_MINECART, sealed);
                cart.setItem(0, new ItemStack(Items.COBBLESTONE, 4));
                scene.runHopper(MIDDLE, 40);
                helper.assertTrue(count(hopper) == 4 && count(cart) == 4,
                        "Behind the sealed barrel at " + sealed + " the hopper found a cart, which an open barrel hides");
                cart.clearContent();
                cart.discard();
                scene.unseal(sealed);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void everyHopperBesideASealIsToldOfTheChange(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            int[] woken = {0};
            scene.set(MIDDLE, Blocks.BARREL);
            for (BlockPos pos : List.of(ABOVE, BELOW, MIDDLE.east())) {
                scene.set(pos, Blocks.HOPPER);
                helper.getLevel().setBlockEntity(new HopperBlockEntity(helper.absolutePos(pos), scene.state(pos)) {
                    @Override
                    public void setCooldown(int ticks) {
                        super.setCooldown(ticks);
                        woken[0]++;
                    }
                });
            }
            var slow = (HopperBlockEntity) scene.entity(ABOVE);
            slow.setCooldown(100);
            woken[0] = 0;
            scene.seal(MIDDLE);
            helper.assertTrue(woken[0] == 2 && slow.isOnCustomCooldown(),
                    "Of three hoppers, one of them with a pause of its own, " + woken[0] + " were told of the seal");
            scene.unseal(MIDDLE);
            helper.assertTrue(woken[0] == 4, "The hoppers were not told that the seal is gone");
            scene.seal(BELOW);
            helper.assertTrue(woken[0] == 5, "A sealed hopper was not told of its own seal");
        }
        helper.succeed();
    }

    // The next three let the level tick the hopper: a mod that puts waiting hoppers to sleep shows only there.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aHopperUnderASealWaitsAndGoesOn(GameTestHelper helper) {
        var scene = new Scene(helper).untilTheEnd();
        var store = scene.container(ABOVE, Blocks.BARREL, Items.COBBLESTONE, 8);
        var hopper = scene.container(MIDDLE, Blocks.HOPPER, Items.AIR, 0);
        scene.seal(ABOVE);
        helper.startSequence()
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(count(hopper) == 0 && count(store) == 8, "The hopper emptied the sealed barrel");
                    scene.unseal(ABOVE);
                })
                .thenExecuteAfter(40, () -> helper.assertTrue(count(hopper) > 0, "The hopper never went on after the seal was gone"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aHopperThatKnewTheContainerStopsAndGoesOn(GameTestHelper helper) {
        var scene = new Scene(helper).untilTheEnd();
        var store = scene.full(BELOW);
        var hopper = scene.container(MIDDLE, Blocks.HOPPER, Items.COBBLESTONE, 8);
        helper.startSequence()
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(count(hopper) == 8, "Fixture: the barrel was not full");
                    scene.seal(BELOW);
                    store.clearContent();
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(count(hopper) == 8 && count(store) == 0, "The hopper filled the sealed barrel it knew");
                    scene.unseal(BELOW);
                })
                .thenExecuteAfter(40, () -> helper.assertTrue(count(store) > 0, "The hopper never went on after the seal was gone"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aSealedHopperGoesOnWhenItIsOpenAgain(GameTestHelper helper) {
        var scene = new Scene(helper).untilTheEnd();
        var store = scene.full(BELOW);
        var hopper = scene.container(MIDDLE, Blocks.HOPPER, Items.COBBLESTONE, 8);
        helper.startSequence()
                .thenExecuteAfter(40, () -> {
                    scene.seal(MIDDLE);
                    store.clearContent();
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(count(hopper) == 8 && count(store) == 0, "The sealed hopper gave items out");
                    scene.unseal(MIDDLE);
                })
                .thenExecuteAfter(40, () -> helper.assertTrue(count(store) > 0, "The hopper never went on after its seal was gone"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aFarmerLeavesASealedComposterAlone(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(MIDDLE);
            var farmer = EntityType.VILLAGER.create(level);
            scene.set(MIDDLE, Blocks.COMPOSTER);
            scene.seal(MIDDLE);
            var seeds = new ItemStack(Items.PUMPKIN_PIE, 4);
            ComposterBlock.insertItem(farmer, scene.state(MIDDLE), level, seeds, pos);
            helper.assertTrue(seeds.getCount() == 4 && scene.state(MIDDLE).getValue(ComposterBlock.LEVEL) == 0,
                    "A farmer filled the sealed composter");
            scene.set(MIDDLE, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 8));
            ComposterBlock.extractProduce(farmer, scene.state(MIDDLE), level, pos);
            helper.assertTrue(scene.state(MIDDLE).getValue(ComposterBlock.LEVEL) == 8, "A farmer emptied the sealed composter");
            ComposterBlock.extractProduce(scene.author, scene.state(MIDDLE), level, pos);
            helper.assertTrue(scene.state(MIDDLE).getValue(ComposterBlock.LEVEL) == 0, "The author could not empty the own composter");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void everyBlockWithAMenuCanBeSealed(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            for (Block block : new Block[] {Blocks.CRAFTING_TABLE, Blocks.ANVIL, Blocks.ENCHANTING_TABLE, Blocks.BARREL,
                    Blocks.ENDER_CHEST}) {
                scene.set(MIDDLE, block);
                helper.assertTrue(scene.opens(scene.guest, MIDDLE), "The open " + block + " has no menu");
                scene.seal(MIDDLE);
                helper.assertTrue(!scene.opens(scene.guest, MIDDLE), "A guest opened the sealed " + block);
                helper.assertTrue(scene.opens(scene.author, MIDDLE), "The author could not open the own " + block);
                scene.unseal(MIDDLE);
            }
            scene.set(MIDDLE, Blocks.STONE);
            helper.assertValueEqual(scene.quote(MIDDLE).code(), Code.WRONG_TARGET, "A block that opens nothing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSealedMenuCannotBeOpenedFromAfarNorTakenByAStrike(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            BlockPos pos = helper.absolutePos(MIDDLE);
            scene.set(MIDDLE, Blocks.LECTERN);
            scene.seal(MIDDLE);
            var menu = (MenuProvider) scene.entity(MIDDLE);
            helper.assertTrue(scene.guest.openMenu(menu).isEmpty(), "A guest opened the sealed menu without a click");
            helper.assertTrue(scene.author.openMenu(menu).isPresent(), "The author could not open the own menu without a click");
            scene.author.closeContainer();
            var strike = CommonHooks.onLeftClickBlock(scene.guest, pos, Direction.UP,
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
            helper.assertTrue(strike.getUseBlock() == TriState.FALSE && !strike.isCanceled(),
                    "A strike must reach the block for breaking, but not its contents");
            helper.assertTrue(CommonHooks.onLeftClickBlock(scene.author, pos, Direction.UP,
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK).getUseBlock() != TriState.FALSE,
                    "The author's own strike was refused");
            helper.assertTrue(!NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(helper.getLevel(), pos,
                    scene.state(MIDDLE), scene.guest)).isCanceled(), "The seal must not protect the block from breaking");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aMachineInTheAuthorsNameIsNotTheAuthor(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.set(MIDDLE, Blocks.BARREL);
            scene.seal(MIDDLE);
            var machine = new FakePlayer(helper.getLevel(), scene.author.getGameProfile());
            helper.assertTrue(scene.click(machine, MIDDLE) == TriState.FALSE, "A machine in the author's name used the sealed barrel");
            helper.assertTrue(scene.click(scene.author, MIDDLE) != TriState.FALSE, "The author's own click was refused");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theAuthorsStandOpensTheSealedContainerAndNoOtherDoes(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.set(MIDDLE, Blocks.BARREL);
            scene.seal(MIDDLE);
            helper.assertTrue(scene.opensThrough(scene.stand(scene.author), scene.author, MIDDLE),
                    "The author's own Stand could not open the sealed barrel");
            var foreign = scene.stand(scene.guest);
            helper.assertTrue(!scene.opensThrough(foreign, scene.guest, MIDDLE), "A guest's Stand opened the sealed barrel");
            var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, MIDDLE.north());
            helper.assertTrue(scene.click(ServerPlayerLivingWrapper.create(villager, null), MIDDLE) == TriState.FALSE,
                    "A creature posing as a player used the sealed barrel");
            scene.unseal(MIDDLE);
            helper.assertTrue(scene.opensThrough(foreign, scene.guest, MIDDLE), "Fixture: a Stand cannot open the open barrel");

            scene.set(MIDDLE, Blocks.LECTERN);
            var menu = (MenuProvider) scene.entity(MIDDLE);
            helper.assertTrue(ServerPlayerLivingWrapper.create(foreign, scene.guest).openMenu(menu).isPresent(),
                    "Fixture: the open lectern has no menu");
            scene.guest.closeContainer();
            scene.seal(MIDDLE);
            ServerPlayerLivingWrapper.create(foreign, scene.guest).openMenu(menu);
            helper.assertTrue(scene.guest.containerMenu == scene.guest.inventoryMenu,
                    "A guest's Stand opened the sealed menu without a click");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theSealClosesEveryMenuOfItsBlockAtAnyDistance(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.set(MIDDLE, Blocks.BARREL);
            var author = scene.online("sealer");
            var guest = scene.online("looker");
            var far = scene.online("faraway");
            far.setPos(far.position().add(0, 40, 0));
            var menu = (MenuProvider) scene.entity(MIDDLE);
            for (var player : List.of(author, guest, far)) {
                helper.assertTrue(player.openMenu(menu).isPresent(), "The open barrel did not open");
            }
            scene.sealBy(author, MIDDLE);
            helper.assertTrue(guest.containerMenu == guest.inventoryMenu, "The guest kept the menu of the sealed barrel");
            helper.assertTrue(author.containerMenu != author.inventoryMenu, "The author's own menu was closed");
            helper.assertTrue(far.containerMenu == far.inventoryMenu, "A guest far away kept the menu of the sealed barrel");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theSealClosesAMenuHeldOpenThroughARemoteBody(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var other = scene.doubleChest(ABOVE);
            scene.set(BELOW, Blocks.LECTERN);
            var guest = scene.online("remote");
            guest.setPos(guest.position().add(0, 40, 0));
            var body = helper.spawnWithNoFreeWill(EntityType.VILLAGER, MIDDLE.north());

            var chest = scene.state(ABOVE).getMenuProvider(helper.getLevel(), helper.absolutePos(ABOVE));
            helper.assertTrue(ServerPlayerLivingWrapper.create(body, guest).openMenu(chest).isPresent(), "Fixture: the chest did not open");
            scene.seal(other);
            helper.assertTrue(guest.containerMenu == guest.inventoryMenu, "The menu of the sealed double chest stayed open");

            // A lectern's menu does not name its block, so only the distance tells, and here only the body is near.
            var lectern = (MenuProvider) scene.entity(BELOW);
            helper.assertTrue(ServerPlayerLivingWrapper.create(body, guest).openMenu(lectern).isPresent(), "Fixture: the lectern did not open");
            scene.seal(BELOW);
            helper.assertTrue(guest.containerMenu == guest.inventoryMenu, "The menu of the sealed lectern stayed open");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theSealLeavesTheMenusOfOtherBlocksOpen(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.set(MIDDLE, Blocks.BARREL);
            scene.set(BELOW, Blocks.BARREL);
            scene.doubleChest(ABOVE);
            scene.set(MIDDLE.east(), Blocks.LECTERN);
            var single = scene.online("single");
            var twin = scene.online("double");
            var reader = scene.online("reader");
            var far = scene.online("faraway");
            helper.assertTrue(single.openMenu((MenuProvider) scene.entity(BELOW)).isPresent()
                    && twin.openMenu(scene.state(ABOVE).getMenuProvider(helper.getLevel(), helper.absolutePos(ABOVE))).isPresent()
                    && reader.openMenu((MenuProvider) scene.entity(MIDDLE.east())).isPresent()
                    && far.openMenu((MenuProvider) scene.entity(MIDDLE.east())).isPresent(), "Fixture: a menu did not open");
            far.setPos(far.position().add(0, 40, 0));
            scene.seal(MIDDLE);
            helper.assertTrue(single.containerMenu != single.inventoryMenu, "The seal closed the menu of another barrel");
            helper.assertTrue(twin.containerMenu != twin.inventoryMenu, "The seal closed the menu of a double chest next to it");
            helper.assertTrue(reader.containerMenu == reader.inventoryMenu, "A menu that names no block stayed open within reach");
            helper.assertTrue(far.containerMenu != far.inventoryMenu, "A menu that names no block was closed out of reach");
        }
        helper.succeed();
    }

    // Villagers, carts and horses carry their goods themselves, so the block they stand beside has nothing to do with them.
    @GameTest(template = "empty", batch = BATCH)
    public static void theSealLeavesTheMenusOfCreaturesAndCartsOpen(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.set(MIDDLE, Blocks.BARREL);
            var buyer = scene.online("buyer");
            var rider = scene.online("rider");
            var loader = scene.online("loader");
            var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, MIDDLE.north());
            var cart = helper.spawn(EntityType.CHEST_MINECART, BELOW);
            var horse = helper.spawnWithNoFreeWill(EntityType.HORSE, MIDDLE.north());
            helper.assertTrue(buyer.openMenu(new SimpleMenuProvider((id, inventory, player) -> new MerchantMenu(id, inventory, villager),
                    Component.empty())).isPresent() && loader.openMenu(cart).isPresent(), "Fixture: a menu did not open");
            rider.openHorseInventory(horse, new SimpleContainer(1));
            scene.seal(MIDDLE);
            helper.assertTrue(buyer.containerMenu != buyer.inventoryMenu, "The seal broke off a trade beside it");
            helper.assertTrue(loader.containerMenu != loader.inventoryMenu, "The seal closed the cart beside it");
            helper.assertTrue(rider.containerMenu != rider.inventoryMenu, "The seal closed the horse's bags beside it");
            cart.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theSealOfAnEnderChestClosesThatChestAlone(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.set(MIDDLE, Blocks.ENDER_CHEST);
            scene.set(BELOW, Blocks.ENDER_CHEST);
            var here = scene.online("here");
            var there = scene.online("there");
            scene.leavesOpen(here, MIDDLE);
            scene.leavesOpen(there, BELOW);
            scene.seal(MIDDLE);
            helper.assertTrue(here.containerMenu == here.inventoryMenu, "The guest kept the menu of the sealed ender chest");
            helper.assertTrue(there.containerMenu != there.inventoryMenu, "The seal closed another ender chest");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohSealedContainersRewind", timeoutTicks = 100)
    public static void aPipeAsksAgainAfterTheWorldWentBack(GameTestHelper helper) {
        var scene = new Scene(helper).untilTheEnd();
        scene.set(ABOVE, Blocks.BARREL);
        scene.set(BELOW, Blocks.BARREL);
        scene.seal(BELOW);
        var sealedLater = scene.cache(ABOVE);
        var openedLater = scene.cache(BELOW);
        var opened = WorldHistory.openWholeWorld(helper.getLevel().getServer(),
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_seal_rewind"), null));
        helper.assertTrue(opened.opened(), "Fixture: no world history: " + opened.refusal());
        var history = opened.session();
        scene.closing.add(history::close);
        var rewind = new RewindTransaction[1];
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(history.state() == HistorySession.State.OPEN, "Fixture: the world has no mark");
                    scene.seal(ABOVE);
                    scene.unseal(BELOW);
                    helper.assertTrue(shut(sealedLater.getCapability()) && open(openedLater.getCapability()),
                            "Fixture: the pipes did not follow the seals");
                    WorldHistory.runAtSafePoint(helper.getLevel().getServer(), () -> {
                        rewind[0] = history.prepareRewind(RewindRequest.EVERYTHING);
                        rewind[0].run();
                    });
                })
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(rewind[0] != null && rewind[0].committed(), "Fixture: the world did not go back");
                    helper.assertTrue(open(scene.handler(ABOVE)) && shut(scene.handler(BELOW)), "The seals did not go back");
                    helper.assertTrue(open(sealedLater.getCapability()), "The pipe stayed shut out of a barrel that has no seal any more");
                    helper.assertTrue(shut(openedLater.getCapability()), "The pipe reached into a barrel that is sealed again");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twohSealedContainersSwitch")
    public static void aPipeAsksAgainWhenTheSealsAreSwitched(GameTestHelper helper) {
        boolean enabled = TwohConfig.enabled();
        boolean enforcing = TwohConfig.disabledKeepsEnforcing();
        var server = helper.getLevel().getServer();
        try (var scene = new Scene(helper)) {
            scene.set(MIDDLE, Blocks.BARREL);
            var guest = scene.online("switched");
            scene.seal(MIDDLE);
            var remembered = scene.cache(MIDDLE);
            helper.assertTrue(shut(remembered.getCapability()), "Fixture: the sealed barrel answered");
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            TwohConfig.DISABLED_KEEPS_ENFORCING.set(false);
            TwohSwitch.refresh(server);
            helper.assertTrue(open(remembered.getCapability()), "The pipe stayed shut out after the add-on was switched off");
            helper.assertTrue(guest.openMenu((MenuProvider) scene.entity(MIDDLE)).isPresent(), "Fixture: the barrel did not open");
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            TwohSwitch.refresh(server);
            helper.assertTrue(shut(remembered.getCapability()), "The pipe kept its handler after the add-on was switched on");
            helper.assertTrue(guest.containerMenu == guest.inventoryMenu, "The guest kept the menu of a barrel that is sealed again");
        } finally {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(enabled);
            TwohConfig.DISABLED_KEEPS_ENFORCING.set(enforcing);
            TwohSwitch.refresh(server);
        }
        helper.succeed();
    }

    private static int count(Container container) {
        int items = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            items += container.getItem(slot).getCount();
        }
        return items;
    }

    private static boolean open(Object handler) {
        return handler instanceof IItemHandler items && items.getSlots() > 0;
    }

    private static boolean shut(Object handler) {
        return handler instanceof IItemHandler items && items.getSlots() == 0;
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer author;
        private final ServerPlayer guest;
        private final List<UUID> seals = new ArrayList<>();
        private final List<ServerPlayer> online = new ArrayList<>();
        private final List<BlockPos> placed = new ArrayList<>();
        private final List<Runnable> closing = new ArrayList<>();

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            author = new TwohMockPlayer(helper);
            guest = new TwohMockPlayer(helper);
        }

        private BlockState state(BlockPos pos) {
            return level.getBlockState(helper.absolutePos(pos));
        }

        private BlockEntity entity(BlockPos pos) {
            return level.getBlockEntity(helper.absolutePos(pos));
        }

        private void set(BlockPos pos, Block block) {
            set(pos, block.defaultBlockState());
        }

        private void set(BlockPos pos, BlockState state) {
            // Dropped contents would lie in reach of the hoppers.
            if (entity(pos) instanceof Container old) {
                old.clearContent();
            }
            // No neighbour updates: a chest half keeps the shape the test gives it.
            level.setBlock(helper.absolutePos(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            placed.add(pos);
        }

        private Container container(BlockPos pos, Block block, Item item, int amount) {
            return container(pos, block.defaultBlockState(), item, amount);
        }

        private Container container(BlockPos pos, BlockState state, Item item, int amount) {
            set(pos, Blocks.AIR);
            set(pos, state);
            var container = (Container) entity(pos);
            if (amount > 0) {
                container.setItem(0, new ItemStack(item, amount));
            }
            return container;
        }

        private Container full(BlockPos pos) {
            var container = container(pos, Blocks.BARREL, Items.AIR, 0);
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                container.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            return container;
        }

        /** Places a double chest and returns its other half. */
        private BlockPos doubleChest(BlockPos pos) {
            var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT)));
            set(pos, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
            set(other, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
            return other;
        }

        /** A lodestone that is a store, as another mod's block may be: no container of the game, only an item handler. */
        private void lodestone(BlockPos pos, IItemHandler store) {
            BlockPos at = helper.absolutePos(pos);
            LODESTONE_STORES.put(at, store);
            closing.add(() -> LODESTONE_STORES.remove(at));
            set(pos, Blocks.LODESTONE);
        }

        /** Puts one of two lodestones down as the packet does, and says whether it stands. This one opens the given store. */
        private boolean places(ServerPlayer player, BlockPos pos, IItemHandler store) {
            BlockPos at = helper.absolutePos(pos);
            LODESTONE_STORES.put(at, store);
            closing.add(() -> LODESTONE_STORES.remove(at));
            placed.add(pos);
            var hand = new ItemStack(Items.LODESTONE, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, hand);
            player.gameMode.useItemOn(player, level, hand, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
            boolean stands = state(pos).is(Blocks.LODESTONE);
            helper.assertValueEqual(player.getMainHandItem().getCount(), stands ? 1 : 2, "Lodestones left in the hand");
            return stands;
        }

        /** Writes the record of a seal on a block that the page itself would refuse. */
        private BlockPropertyData.Write written(BlockPos pos) {
            var seal = new BlockPropertyData.Write(UUID.randomUUID(), author.getUUID(),
                    TheWorldOverHeavenAddon.id("block_lock"), BlockPropertyData.Property.SEAL, 0,
                    List.of(new BlockPropertyData.Cell(helper.absolutePos(pos), state(pos).getBlock())), 0);
            BlockPropertyData.get(level).write(seal);
            seals.add(seal.id());
            return seal;
        }

        private void assertSealed(BlockPropertyData.Write seal, BlockPos pos) {
            var kept = BlockPropertyData.get(level).at(BlockPropertyData.Property.SEAL, helper.absolutePos(pos), state(pos).getBlock());
            helper.assertTrue(kept != null && kept.id().equals(seal.id()) && kept.author().equals(seal.author())
                    && kept.souls() == seal.souls() && kept.cells().size() == 1, "The seal did not go over to " + state(pos) + ": " + kept);
        }

        /** How many stacks the action throws into the world. */
        private int thrown(Runnable action) {
            var items = new ArrayList<ItemEntity>();
            Consumer<EntityJoinLevelEvent> listener = event -> {
                if (event.getEntity() instanceof ItemEntity item) {
                    items.add(item);
                }
            };
            NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, listener);
            try {
                action.run();
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
            items.forEach(ItemEntity::discard);
            return items.size();
        }

        private void runHopper(BlockPos pos, int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                HopperBlockEntity.pushItemsTick(level, helper.absolutePos(pos), state(pos), (HopperBlockEntity) entity(pos));
            }
        }

        private Object handler(BlockPos pos) {
            return level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(pos), null);
        }

        private BlockCapabilityCache<?, ?> cache(BlockPos pos) {
            return BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level, helper.absolutePos(pos), Direction.DOWN);
        }

        private BlockOverwrites.Quote quote(BlockPos pos) {
            return quote(author, pos);
        }

        private BlockOverwrites.Quote quote(ServerPlayer by, BlockPos pos) {
            var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("block_lock"));
            var limits = TwohCorpseLimits.forParts(definition.id(), Set.of(TwohCorpseLimits.part("ears")));
            return BlockOverwrites.quoteAt(by, new BlockOverwrites.Target(level.dimension(), helper.absolutePos(pos),
                    state(pos).getBlock()), definition, "single", 512, 1, limits);
        }

        private BlockPropertyData.Write seal(BlockPos pos) {
            return sealBy(author, pos);
        }

        private BlockPropertyData.Write sealBy(ServerPlayer by, BlockPos pos) {
            var quote = quote(by, pos);
            helper.assertValueEqual(quote.code(), Code.OK, "Quote of a seal on " + state(pos));
            var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("block_lock"));
            helper.assertTrue(BlockOverwrites.applyAt(by, quote.plan(),
                    TwohCorpseLimits.forParts(definition.id(), Set.of(TwohCorpseLimits.part("ears")))), "The seal was not written");
            var id = BlockOverwrites.restorable(by, helper.absolutePos(pos)).getFirst().id();
            seals.add(id);
            return BlockPropertyData.get(level).resolve(id);
        }

        private void unseal(BlockPos pos) {
            var id = BlockOverwrites.restorable(author, helper.absolutePos(pos)).getFirst().id();
            helper.assertTrue(BlockOverwrites.restore(author, helper.absolutePos(pos), id), "The author could not lift the seal");
        }

        /** Clicks the block as the packet does, and says whether a menu opened. */
        private boolean opens(ServerPlayer player, BlockPos pos) {
            BlockPos at = helper.absolutePos(pos);
            player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
            boolean opened = player.containerMenu != player.inventoryMenu;
            player.closeContainer();
            return opened;
        }

        private void leavesOpen(ServerPlayer player, BlockPos pos) {
            BlockPos at = helper.absolutePos(pos);
            player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
            helper.assertTrue(player.containerMenu != player.inventoryMenu, "Fixture: " + state(pos) + " did not open");
        }

        /** Clicks the block with a body that is not the player's own, and says whether the player got a menu. */
        private boolean opensThrough(LivingEntity body, ServerPlayer player, BlockPos pos) {
            BlockPos at = helper.absolutePos(pos);
            ServerSideLivingClick.rightClick(body, player,
                    new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false), InteractionHand.MAIN_HAND);
            boolean opened = player.containerMenu != player.inventoryMenu;
            player.closeContainer();
            return opened;
        }

        private StandEntity stand(ServerPlayer holder) {
            var type = ModStands.STAR_PLATINUM.get();
            var power = PowerClass.STAND.attachGet(holder);
            power.setStand(type);
            helper.assertTrue(type.summon(holder, power), "Fixture: no Stand");
            var stand = power.getSummonedStandEntity();
            stand.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(MIDDLE.north())));
            return stand;
        }

        private TriState click(Player player, BlockPos pos) {
            BlockPos at = helper.absolutePos(pos);
            return CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, at,
                    new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false)).getUseBlock();
        }

        private ServerPlayer online(String name) {
            var uuid = UUID.randomUUID();
            var profile = new GameProfile(uuid, name + uuid.toString().substring(0, 6));
            var information = ClientInformation.createDefault();
            var player = new ServerPlayer(level.getServer(), level, profile, information);
            var transport = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(transport);
            NetworkRegistry.configureMockConnection(transport);
            level.getServer().getPlayerList().placeNewPlayer(transport, player,
                    new CommonListenerCookie(profile, 0, information, false, ConnectionType.NEOFORGE));
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(MIDDLE.north(2))));
            online.add(player);
            return player;
        }

        /** For tests that last longer than their method. */
        private Scene untilTheEnd() {
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
                @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
                @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
            });
            return this;
        }

        @Override
        public void close() {
            closing.forEach(Runnable::run);
            seals.forEach(id -> BlockOverwrites.revoke(level, id));
            List.copyOf(placed).forEach(pos -> set(pos, Blocks.AIR));
            online.forEach(level.getServer().getPlayerList()::remove);
        }
    }
}
