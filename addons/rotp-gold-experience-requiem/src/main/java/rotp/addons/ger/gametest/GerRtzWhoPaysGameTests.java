package rotp.addons.ger.gametest;

import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.assertHolds;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.assertLies;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.barrel;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.carry;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.click;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.clickOnTop;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.lying;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.stored;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.RimSequence;

/** A friend goes back, while the user and a stranger outside the square keep what they got. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzWhoPaysGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100;

    private GerRtzWhoPaysGameTests() {}

    /** The stranger mines as many stones as the user places. The friend gives the user three more and makes planks. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_who_pays")
    public static void whoGoesBackPaysOnlyForWhatCameOutOfTheirHands(GameTestHelper helper) {
        play(helper, "rtz/who-pays", false);
    }

    /**
     * The same with the spirit's sword in the stranger's bag. With Mandom about, Anubis saves a copy of the bag with everybody
     * near his sword, and it is not that copy that pays.
     */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_who_pays_sword")
    public static void whoGoesBackPaysOutOfTheirBagBesideTheSpiritsSword(GameTestHelper helper) {
        play(helper, "rtz/who-pays-sword", true);
    }

    private static void play(GameTestHelper helper, String id, boolean besideTheSword) {
        new RimSequence(helper, id, 7) {
            private static final String SEND_THE_SPIRIT_BACK = "anubis send_back";
            private List<BlockPos> stones;
            private Client friend;
            private Client stranger;

            /** One world has one spirit, and another scene may have found it. */
            private void sendTheSpiritBack() {
                MinecraftServer server = scene.level.getServer();
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), SEND_THE_SPIRIT_BACK);
            }

            @Override
            boolean ready() {
                return !besideTheSword || friend.player().saveWithoutId(new CompoundTag())
                        .getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).contains("rotp_anubis:saved_along");
            }

            @Override
            void prepare() {
                friend = scene.listedClient(rim.userStands());
                stranger = scene.listedClient(rim.strangerStands());
                barrel(scene, rim.inside());
                barrel(scene, rim.outside());
                stones = Stream.iterate(rim.inside().above(2), BlockPos::above).limit(4).toList();
                stones.forEach(stone -> scene.onClose(
                        () -> scene.level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState())));
                stones.subList(0, 2).forEach(
                        stone -> scene.level.setBlockAndUpdate(stone, Blocks.COBBLESTONE.defaultBlockState()));
                bag().setItem(0, new ItemStack(Items.COBBLESTONE, 2));
                bag().setItem(9, new ItemStack(Items.COBBLESTONE, 3));
                bag().setItem(10, new ItemStack(Items.OAK_LOG));
                friend.player().getInventory().setItem(9, new ItemStack(Items.COBBLESTONE, 3));
                stranger.player().getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
                if (besideTheSword) {
                    sendTheSpiritBack();
                    scene.onClose(this::sendTheSpiritBack);
                    stranger.player().getInventory().setItem(20, GerStandProofGameTests.antiqueSword(scene, "the spirit's", true));
                }
            }

            @Override
            void play(int step) {
                switch (step) {
                    case 1 -> carry(scene, owner.user(), rim.inside(), Items.COBBLESTONE, Items.OAK_LOG);
                    case 2 -> carry(scene, stranger.player(), rim.inside(), Items.COBBLESTONE);
                    case 3 -> carry(scene, friend.player(), rim.inside(), Items.COBBLESTONE, Items.OAK_LOG);
                    case 4 -> {
                        carry(scene, owner.user(), rim.inside(), Items.COBBLESTONE);
                        click(friend.player(), 44, ClickType.PICKUP);
                        click(friend.player(), 1, ClickType.PICKUP);
                        click(friend.player(), 0, ClickType.QUICK_MOVE);
                        scene.premise(bag().countItem(Items.COBBLESTONE) == 5
                                        && friend.player().getInventory().countItem(Items.OAK_PLANKS) == 4,
                                "the user has five stones, and the friend has made planks");
                    }
                    case 5 -> {
                        clickOnTop(owner.user(), stones.get(1));
                        clickOnTop(owner.user(), stones.get(2));
                        carry(scene, friend.player(), rim.outside(), Items.OAK_PLANKS);
                        scene.premise(standing().equals(List.of(true, true, true, true)), "the user built with two stones");
                    }
                    case 6 -> {
                        stones.subList(0, 2).forEach(stranger.player().gameMode::destroyBlock);
                        List<ItemEntity> mined = lying(scene, Items.COBBLESTONE);
                        scene.owned.addAll(mined);
                        mined.forEach(item -> {
                            item.setNoGravity(true);
                            item.setDeltaMovement(Vec3.ZERO);
                        });
                    }
                    case 7 -> {
                        lying(scene, Items.COBBLESTONE).forEach(item -> {
                            item.setNoPickUpDelay();
                            item.playerTouch(stranger.player());
                        });
                        scene.premise(stranger.player().getInventory().countItem(Items.COBBLESTONE) == 5
                                        && standing().equals(List.of(false, false, true, true)),
                                "the stranger mined the two stones of the area");
                    }
                }
            }

            @Override
            void look() {
                helper.assertTrue(standing().equals(List.of(false, false, true, true)),
                        scene.id + ": the stones stand like this after the zero: " + standing());
                assertHolds(scene, "the stranger", scene.bodyOf(stranger).getInventory(),
                        Map.of(Items.COBBLESTONE, 5, Items.OAK_LOG, 0, Items.OAK_PLANKS, 0));
                assertHolds(scene, "the friend", scene.bodyOf(friend).getInventory(),
                        Map.of(Items.COBBLESTONE, 0, Items.OAK_LOG, 0, Items.OAK_PLANKS, 0));
                assertHolds(scene, "the user", bag(), Map.of(Items.COBBLESTONE, 3, Items.OAK_LOG, 0, Items.OAK_PLANKS, 0));
                assertHolds(scene, "the barrel inside", stored(scene, rim.inside()),
                        Map.of(Items.COBBLESTONE, 0, Items.OAK_LOG, 0, Items.OAK_PLANKS, 0));
                assertHolds(scene, "the barrel outside", stored(scene, rim.outside()),
                        Map.of(Items.COBBLESTONE, 0, Items.OAK_LOG, 0, Items.OAK_PLANKS, 4));
                assertLies(scene, Map.of(Items.COBBLESTONE, 0, Items.OAK_LOG, 0, Items.OAK_PLANKS, 0));
            }

            private List<Boolean> standing() {
                return stones.stream().map(stone -> scene.level.getBlockState(stone).is(Blocks.COBBLESTONE)).toList();
            }
        }.start();
    }

    /**
     * The user wears two pairs of tools. The friend's pickaxe and the user's shovel go to the stranger.
     * The two players also lend each other a tool directly. Both loans end up in the user's bag.
     */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_who_lent")
    public static void whoLentAToolPaysForItAndForNoOther(GameTestHelper helper) {
        new RimSequence(helper, "rtz/who-lent", 8) {
            private static final int OWN_DAMAGE = 5;
            private List<BlockPos> glass;
            private Client friend;
            private Client stranger;
            private ItemEntity shears;
            private ItemEntity hoe;

            @Override
            void prepare() {
                friend = scene.listedClient(rim.userStands());
                stranger = scene.listedClient(rim.strangerStands());
                barrel(scene, rim.inside());
                glass = Stream.iterate(rim.inside().above(2), BlockPos::above).limit(4).toList();
                glass.forEach(place -> scene.onClose(
                        () -> scene.level.setBlockAndUpdate(place, Blocks.AIR.defaultBlockState())));
                glass.forEach(place -> scene.level.setBlockAndUpdate(place, Blocks.GLASS.defaultBlockState()));
                bag().setItem(0, worn(Items.IRON_PICKAXE, OWN_DAMAGE));
                bag().setItem(1, worn(Items.IRON_SHOVEL, OWN_DAMAGE));
                bag().setItem(2, worn(Items.IRON_HOE, OWN_DAMAGE));
                friend.player().getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
                friend.player().getInventory().setItem(1, new ItemStack(Items.IRON_SHOVEL));
                friend.player().getInventory().setItem(2, new ItemStack(Items.SHEARS));
            }

            @Override
            void play(int step) {
                switch (step) {
                    case 1 -> {
                        use(Items.IRON_PICKAXE, OWN_DAMAGE, glass.get(0));
                        carry(scene, friend.player(), rim.inside(), Items.IRON_PICKAXE, Items.IRON_SHOVEL);
                    }
                    case 2 -> carry(scene, owner.user(), rim.inside(), Items.IRON_PICKAXE, Items.IRON_SHOVEL);
                    case 3 -> {
                        use(Items.IRON_PICKAXE, 0, glass.get(1));
                        use(Items.IRON_SHOVEL, 0, glass.get(2));
                    }
                    case 4 -> use(Items.IRON_SHOVEL, OWN_DAMAGE, glass.get(3));
                    case 5 -> {
                        putIn(Items.IRON_PICKAXE, 1);
                        putIn(Items.IRON_SHOVEL, OWN_DAMAGE + 1);
                    }
                    case 6 -> {
                        carry(scene, stranger.player(), rim.inside(), Items.IRON_PICKAXE, Items.IRON_SHOVEL);
                        Inventory outside = stranger.player().getInventory();
                        scene.premise(damages(outside, Items.IRON_PICKAXE).equals(List.of(1))
                                        && damages(outside, Items.IRON_SHOVEL).equals(List.of(OWN_DAMAGE + 1)),
                                "the stranger has the friend's pickaxe and the user's shovel");
                    }
                    case 7 -> {
                        shears = drop(friend.player(), Items.SHEARS);
                        hoe = drop(owner.user(), Items.IRON_HOE);
                    }
                    case 8 -> {
                        shears.setNoPickUpDelay();
                        hoe.setNoPickUpDelay();
                        shears.playerTouch(owner.user());
                        hoe.playerTouch(friend.player());
                        Inventory other = friend.player().getInventory();
                        scene.premise(shears.isRemoved() && hoe.isRemoved()
                                        && bag().countItem(Items.SHEARS) == 1 && bag().countItem(Items.IRON_HOE) == 0
                                        && other.countItem(Items.SHEARS) == 0 && other.countItem(Items.IRON_HOE) == 1,
                                "the user borrowed the shears and the friend borrowed the hoe");
                    }
                }
            }

            @Override
            void look() {
                helper.assertTrue(scene.bodyOf(friend) != friend.player() && scene.bodyOf(stranger) == stranger.player(),
                        "Only the friend should have gone back");
                assertDamages("the stranger", scene.bodyOf(stranger).getInventory(), Map.of(
                        Items.IRON_PICKAXE, List.of(1), Items.IRON_SHOVEL, List.of(OWN_DAMAGE + 1),
                        Items.SHEARS, List.of(), Items.IRON_HOE, List.of()));
                assertDamages("the user", bag(), Map.of(
                        Items.IRON_PICKAXE, List.of(OWN_DAMAGE + 1), Items.IRON_SHOVEL, List.of(1),
                        Items.SHEARS, List.of(0), Items.IRON_HOE, List.of(OWN_DAMAGE)));
                Map<Item, List<Integer>> none = Map.of(Items.IRON_PICKAXE, List.of(), Items.IRON_SHOVEL, List.of(),
                        Items.SHEARS, List.of(), Items.IRON_HOE, List.of());
                assertDamages("the friend", scene.bodyOf(friend).getInventory(), none);
                assertDamages("the barrel", stored(scene, rim.inside()), none);
                assertLies(scene, Map.of(Items.IRON_PICKAXE, 0, Items.IRON_SHOVEL, 0, Items.SHEARS, 0, Items.IRON_HOE, 0));
            }

            private ItemEntity drop(ServerPlayer lender, Item tool) {
                lender.getInventory().selected = 2;
                scene.premise(lender.getMainHandItem().is(tool) && lender.drop(true), "the lender dropped " + tool);
                List<ItemEntity> drops = lying(scene, tool);
                scene.owned.addAll(drops);
                scene.premise(drops.size() == 1, "one " + tool + " lies between the players");
                ItemEntity drop = drops.getFirst();
                drop.setNoGravity(true);
                drop.setDeltaMovement(Vec3.ZERO);
                return drop;
            }

            private ItemStack worn(Item tool, int damage) {
                ItemStack stack = new ItemStack(tool);
                stack.setDamageValue(damage);
                return stack;
            }

            private void use(Item tool, int damage, BlockPos block) {
                bag().selected = inTheHotbar(tool, damage);
                owner.user().gameMode.destroyBlock(block);
                scene.premise(bag().getSelected().getDamageValue() == damage + 1, "the user wore " + tool);
            }

            private void putIn(Item tool, int damage) {
                click(owner.user(), InventoryMenu.USE_ROW_SLOT_START + inTheHotbar(tool, damage), ClickType.QUICK_MOVE);
                carry(scene, owner.user(), rim.inside(), tool);
            }

            private int inTheHotbar(Item tool, int damage) {
                int slot = IntStream.range(0, Inventory.getSelectionSize())
                        .filter(one -> bag().getItem(one).is(tool) && bag().getItem(one).getDamageValue() == damage)
                        .findFirst().orElse(-1);
                scene.premise(slot >= 0, "the user has " + tool + " with a damage of " + damage + " in the hotbar");
                return slot;
            }

            private void assertDamages(String who, Container holder, Map<Item, List<Integer>> damages) {
                damages.forEach((tool, each) -> helper.assertTrue(damages(holder, tool).equals(each), scene.id + ": "
                        + who + " has " + tool + " with the damages " + damages(holder, tool)
                        + " after the zero, expected " + each));
            }

            private List<Integer> damages(Container holder, Item tool) {
                return IntStream.range(0, holder.getContainerSize()).mapToObj(holder::getItem)
                        .filter(stack -> stack.is(tool)).map(ItemStack::getDamageValue).sorted().toList();
            }
        }.start();
    }
}
