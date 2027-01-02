package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.LIQUEFY_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.addons.oasis.ground.SoftBlocks;
import rotp.addons.oasis.item.LiquefiedItems;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandProofItems;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/** Liquefied things: that they are weak, that they are undone without a trace, and that none is won or lost by it. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class LiquefyGameTests {
    private static final float EAST = -90;
    /** A press, and the cooldown behind it. */
    private static final int NEXT_PRESS = 14;

    private LiquefyGameTests() {}

    private static ItemStack liquefied(Item item, int count) {
        ItemStack stack = new ItemStack(item, count);
        stack.set(OasisAddon.LIQUEFIED, Unit.INSTANCE);
        return stack;
    }

    private static int count(Container bag, Item item, boolean liquefied) {
        int found = 0;
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            ItemStack stack = bag.getItem(slot);
            if (stack.is(item) && LiquefiedItems.isLiquefied(stack) == liquefied) {
                found += stack.getCount();
            }
        }
        return found;
    }

    private static void holds(OasisScene s, Container bag, Item item, int plain, int liquefied, String when) {
        int[] now = { count(bag, item, false), count(bag, item, true) };
        s.check(now[0] == plain && now[1] == liquefied, () -> when + ": " + now[0] + " " + item + " and " + now[1]
                + " liquefied, not " + plain + " and " + liquefied);
    }

    private static int slotOf(Container bag, Predicate<ItemStack> which) {
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            if (which.test(bag.getItem(slot))) {
                return slot;
            }
        }
        return -1;
    }

    @GameTest(template = "empty", batch = "oasis_liquefy_five", timeoutTicks = 200)
    public static void fiveOfAStackMeltAndStackAgainOnceUndone(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Inventory bag = s.user.player.getInventory();
        s.at(0, () -> {
            s.user.summon();
            bag.setItem(0, new ItemStack(Items.DIRT, 12));
            bag.selected = 0;
        });
        s.at(4, () -> s.user.press(LIQUEFY_MOVE, InputMethod.CLICK));
        s.at(7, () -> {
            holds(s, bag, Items.DIRT, 7, 5, "After the press");
            s.check(bag.getItem(0).getCount() == 7 && !LiquefiedItems.isLiquefied(bag.getItem(0)), "The rest has not stayed in the hand");
            s.check(s.user.power().isAbilityOnCooldown(LIQUEFY_MOVE), "No cooldown");
            bag.selected = slotOf(bag, LiquefiedItems::isLiquefied);
        });
        s.at(4 + NEXT_PRESS, () -> s.user.press(LIQUEFY_MOVE, InputMethod.CLICK));
        s.at(7 + NEXT_PRESS, () -> {
            holds(s, bag, Items.DIRT, 12, 0, "Undone");
            ItemStack back = bag.removeItemNoUpdate(bag.selected);
            s.check(back.getComponentsPatch().isEmpty(), () -> "It has kept " + back.getComponentsPatch());
            bag.add(back);
            s.check(bag.getItem(0).getCount() == 12, () -> "It stacks no more: " + bag.getItem(0));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_liquefy_weapon", timeoutTicks = 200)
    public static void aLiquefiedSwordDoesHalfAndWearsFaster(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Inventory bag = s.user.player.getInventory();
        Cow[] cow = new Cow[1];
        float[] took = new float[2];
        Runnable strike = () -> {
            float before = cow[0].getHealth();
            s.user.player.attack(cow[0]);
            took[bag.getItem(0).getDamageValue() > 1 ? 1 : 0] = before - cow[0].getHealth();
        };
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 20);
            bag.selected = 0;
            bag.setItem(0, new ItemStack(Items.IRON_SWORD));
            cow[0] = s.mob(EntityType.COW, 1.8, 0);
            cow[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            cow[0].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            cow[0].setHealth(200);
        });
        s.at(25, () -> {
            strike.run();
            s.check(took[0] > 5 && bag.getItem(0).getDamageValue() == 1, () -> "The plain sword took " + took[0]
                    + " and is worn by " + bag.getItem(0).getDamageValue());
        });
        s.at(28, () -> s.user.press(LIQUEFY_MOVE, InputMethod.CLICK));
        s.at(55, () -> {
            s.check(LiquefiedItems.isLiquefied(bag.getItem(0)), "The sword was not liquefied");
            strike.run();
            s.check(Math.abs(took[1] - took[0] / 2) < 0.01F, () -> "Liquefied it took " + took[1] + ", whole " + took[0]);
            s.check(bag.getItem(0).getDamageValue() == 4, () -> "The second blow left it worn by " + bag.getItem(0).getDamageValue());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_liquefy_all", timeoutTicks = 200)
    public static void emptyHandsUndoEverything(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Inventory bag = s.user.player.getInventory();
        s.at(0, () -> {
            s.user.summon();
            bag.selected = 0;
            bag.setItem(3, liquefied(Items.DIRT, 5));
            bag.setItem(9, liquefied(Items.DIRT, 2));
            bag.setItem(12, liquefied(Items.COBBLESTONE, 3));
            bag.setItem(20, liquefied(Items.IRON_SWORD, 1));
            bag.setItem(38, liquefied(Items.IRON_CHESTPLATE, 1));
        });
        s.at(4, () -> s.user.press(LIQUEFY_MOVE, InputMethod.CLICK));
        s.at(4 + NEXT_PRESS, () -> {
            holds(s, bag, Items.DIRT, 7, 0, "Undone");
            holds(s, bag, Items.COBBLESTONE, 3, 0, "Undone");
            holds(s, bag, Items.IRON_SWORD, 1, 0, "Undone");
            holds(s, bag, Items.IRON_CHESTPLATE, 1, 0, "Undone");
            s.check(!s.user.tries(LIQUEFY_MOVE, InputMethod.CLICK), "With nothing left to undo it goes off all the same");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_liquefy_refused", timeoutTicks = 200)
    public static void whatIsProofIsRefusedWithoutAPrice(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Inventory bag = s.user.player.getInventory();
        Runnable[] unbind = new Runnable[1];
        s.at(0, () -> {
            s.user.summon();
            bag.selected = 0;
            bag.setItem(0, new ItemStack(Items.OBSIDIAN, 3));
        });
        s.at(4, () -> s.check(!s.user.tries(LIQUEFY_MOVE, InputMethod.CLICK), "Obsidian was not refused"));
        s.at(8, () -> {
            bag.setItem(0, new ItemStack(Items.ECHO_SHARD, 3));
            unbind[0] = bindTag(StandProofItems.TAG, Items.ECHO_SHARD);
            boolean goes = s.user.tries(LIQUEFY_MOVE, InputMethod.CLICK);
            unbind[0].run();
            s.check(!goes, "A thing proof against Stands was not refused");
        });
        s.at(11, () -> {
            holds(s, bag, Items.ECHO_SHARD, 3, 0, "Refused");
            s.check(!s.user.power().isAbilityOnCooldown(LIQUEFY_MOVE), "Refused, it has a cooldown all the same");
            s.check(s.user.tries(LIQUEFY_MOVE, InputMethod.CLICK), "Without the tag it is refused too: the scene proves nothing");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_liquefy_full", timeoutTicks = 200)
    public static void withoutRoomForTheFiveNothingIsTaken(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Zero zero = new Zero(s);
        ServerPlayer[] wearer = new ServerPlayer[1];
        Runnable refused = () -> {
            Inventory bag = wearer[0].getInventory();
            int before = count(bag, Items.DIRT, true);
            zero.said.clear();
            s.check(!pressed(wearer[0]), "It goes off without room for five");
            s.check(zero.said.equals(List.of("jojo.message.action_condition.oasis_no_room")), () -> "It says " + zero.said);
            holds(s, bag, Items.DIRT, 12, before, "Refused");
            s.check(drops(s).isEmpty() && !PowerClass.STAND.attachGet(wearer[0]).isAbilityOnCooldown(LIQUEFY_MOVE),
                    "Refused, something lies there or it cools down");
        };
        s.at(0, () -> {
            wearer[0] = zero.wearer(3, 0);
            Inventory bag = wearer[0].getInventory();
            for (int slot = 0; slot < bag.items.size(); slot++) {
                bag.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            bag.setItem(0, new ItemStack(Items.DIRT, 12));
        });
        s.at(4, refused);
        s.at(6, () -> wearer[0].getInventory().setItem(20, liquefied(Items.DIRT, 60)));
        s.at(8, refused);
        s.at(10, () -> {
            wearer[0].getInventory().setItem(20, liquefied(Items.DIRT, 59));
            s.check(pressed(wearer[0]), "With room for just five it is refused");
        });
        s.at(13, () -> {
            holds(s, wearer[0].getInventory(), Items.DIRT, 7, 64, "With room for just five");
            wearer[0].getInventory().setItem(0, new ItemStack(Items.SAND, 5));
        });
        s.at(10 + NEXT_PRESS, () -> s.check(pressed(wearer[0]), "A whole stack that stays in the hand is refused"));
        s.at(13 + NEXT_PRESS, () -> {
            holds(s, wearer[0].getInventory(), Items.SAND, 0, 5, "In the hand");
            helper.succeed();
        });
    }

    private static Runnable bindTag(TagKey<Item> tag, Item added) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        // One that no file defines has to be bound empty again, or it stays as it is.
        List<Holder<Item>> tagged = new ArrayList<>(original.computeIfAbsent(tag, undefined -> List.of()));
        tagged.add(added.builtInRegistryHolder());
        Map<TagKey<Item>, List<Holder<Item>>> changed = new IdentityHashMap<>(original);
        changed.put(tag, tagged);
        BuiltInRegistries.ITEM.bindTags(changed);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }

    private static List<ItemEntity> drops(OasisScene s) {
        return s.level.getEntitiesOfClass(ItemEntity.class, new AABB(s.feet).inflate(6), Entity::isAlive);
    }

    @GameTest(template = "empty", batch = "oasis_liquefy_block", timeoutTicks = 200)
    public static void laidItIsSoftGroundAndMinedItIsAnOrdinaryBlock(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Inventory bag = s.user.player.getInventory();
        BlockPos there = s.feet.offset(2, 0, 0);
        s.at(0, () -> {
            s.user.summon();
            bag.selected = 0;
            bag.setItem(0, liquefied(Items.DIRT, 2));
            s.place(there, Blocks.AIR);
            s.place(there.north(), Blocks.AIR);
        });
        s.at(4, () -> {
            for (BlockPos pos : List.of(there, there.north())) {
                s.user.player.gameMode.useItemOn(s.user.player, s.level, bag.getItem(0), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false));
                if (pos.equals(there)) {
                    bag.setItem(0, new ItemStack(Items.DIRT, 1));
                }
            }
        });
        s.at(6, () -> {
            s.check(s.level.getBlockState(there).is(Blocks.DIRT) && s.level.getBlockState(there.north()).is(Blocks.DIRT), "The blocks were not laid");
            s.check(SoftBlocks.isLaid(s.level, there), "The liquefied block is no soft ground");
            s.check(!SoftBlocks.isLaid(s.level, there.north()), "An ordinary block is soft ground");
            s.user.player.gameMode.destroyBlock(there);
        });
        s.at(8, () -> {
            List<ItemEntity> drops = drops(s);
            drops.forEach(s::remember);
            s.check(drops.size() == 1 && ItemStack.matches(drops.getFirst().getItem(), new ItemStack(Items.DIRT)),
                    () -> "Mined it gives " + drops.stream().map(ItemEntity::getItem).toList());
            s.check(!SoftBlocks.isLaid(s.level, there), "What is mined is still soft ground");
            helper.succeed();
        });
    }

    /** A hopper and a chest keep the two apart; what is made of a liquefied thing is as many as ever. */
    @GameTest(template = "empty", batch = "oasis_liquefy_hands_on", timeoutTicks = 200)
    public static void hopperChestBenchAndGrindstoneNeitherAddNorTake(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        BlockPos chestAt = s.feet.offset(3, 0, 0);
        s.at(0, () -> {
            s.place(chestAt, Blocks.CHEST);
            s.place(chestAt.above(), Blocks.HOPPER);
            ((Container) s.level.getBlockEntity(chestAt)).setItem(0, new ItemStack(Items.DIRT, 3));
            ((Container) s.level.getBlockEntity(chestAt.above())).setItem(0, liquefied(Items.DIRT, 5));
        });
        s.at(60, () -> {
            Container chest = (Container) s.level.getBlockEntity(chestAt);
            Container hopper = (Container) s.level.getBlockEntity(chestAt.above());
            holds(s, chest, Items.DIRT, 3, 5, "In the chest");
            s.check(hopper.isEmpty() && chest.getItem(0).getCount() == 3 && chest.getItem(1).getCount() == 5, "They were mixed");
            ItemStack loaded = ItemStack.parseOptional(s.level.registryAccess(), (net.minecraft.nbt.CompoundTag) chest.getItem(1).save(s.level.registryAccess()));
            s.check(ItemStack.matches(loaded, chest.getItem(1)), "Saved and loaded it is another");
            chest.clearContent();

            CraftingInput grid = CraftingInput.of(1, 1, List.of(liquefied(Items.OAK_LOG, 1)));
            ItemStack planks = s.level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, s.level).orElseThrow()
                    .value().assemble(grid, s.level.registryAccess());
            s.check(ItemStack.matches(planks, new ItemStack(Items.OAK_PLANKS, 4)), () -> "A liquefied log gives " + planks);

            ItemStack worn = liquefied(Items.IRON_SWORD, 1);
            worn.setDamageValue(100);
            GrindstoneMenu stone = new GrindstoneMenu(0, s.user.player.getInventory(), ContainerLevelAccess.create(s.level, s.feet));
            stone.getSlot(0).set(worn.copy());
            stone.getSlot(1).set(worn.copy());
            ItemStack ground = stone.getSlot(2).getItem();
            s.check(LiquefiedItems.isLiquefied(ground) && ground.getCount() == 1, () -> "Two liquefied swords are ground to " + ground);
            stone.getSlot(0).set(ItemStack.EMPTY);
            stone.getSlot(1).set(ItemStack.EMPTY);
            helper.succeed();
        });
    }

    // ---- a zero

    /** The wearer returns the world to zero, and stays with what they took out of a chest and have liquefied since. */
    @GameTest(template = "empty", batch = "oasis_liquefy_zero_own", timeoutTicks = 200)
    public static void aZeroLeavesTheWearersOwnThingsOnce(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Zero zero = new Zero(s);
        Inventory bag = s.user.player.getInventory();
        BlockPos chestAt = s.feet.offset(2, 0, 0);
        s.at(0, () -> {
            s.user.summon();
            s.place(chestAt, Blocks.CHEST);
            ((Container) s.level.getBlockEntity(chestAt)).setItem(0, new ItemStack(Items.DIRT, 8));
        });
        s.at(4, zero::mark);
        s.at(6, () -> {
            s.user.player.openMenu((MenuProvider) s.level.getBlockEntity(chestAt));
            s.user.player.containerMenu.clicked(0, 0, ClickType.QUICK_MOVE, s.user.player);
            s.user.player.closeContainer();
            bag.selected = slotOf(bag, stack -> stack.is(Items.DIRT));
            holds(s, bag, Items.DIRT, 8, 0, "Out of the chest");
        });
        s.at(9, () -> s.user.press(LIQUEFY_MOVE, InputMethod.CLICK));
        s.at(13, () -> {
            holds(s, bag, Items.DIRT, 3, 5, "Before the zero");
            zero.turnBack(s.user.player.getUUID());
        });
        s.at(16, () -> {
            zero.check();
            Container chest = (Container) s.level.getBlockEntity(chestAt);
            holds(s, bag, Items.DIRT, 3, 5, "After the zero");
            holds(s, chest, Items.DIRT, 0, 0, "In the chest after the zero");
            helper.succeed();
        });
    }

    /** Somebody goes back who has liquefied and passed on since: the other keeps it, and it is not there a second time. */
    @GameTest(template = "empty", batch = "oasis_liquefy_zero_given", timeoutTicks = 200)
    public static void aZeroDoesNotGiveBackWhatAnotherHas(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Zero zero = new Zero(s);
        Actor taker = s.player(-4, 0);
        Inventory got = taker.player.getInventory();
        ServerPlayer[] wearer = new ServerPlayer[1];
        s.at(0, () -> {
            wearer[0] = zero.wearer(3, 0);
            wearer[0].getInventory().setItem(0, new ItemStack(Items.DIRT, 8));
        });
        s.at(4, zero::mark);
        s.at(6, () -> press(s, wearer[0]));
        s.at(10, () -> {
            holds(s, wearer[0].getInventory(), Items.DIRT, 3, 5, "Liquefied");
            handOver(s, wearer[0], taker, LiquefiedItems::isLiquefied);
        });
        s.at(14, () -> {
            holds(s, got, Items.DIRT, 0, 5, "Taken by the other");
            zero.turnBack(taker.player.getUUID());
        });
        s.at(17, () -> {
            zero.check();
            holds(s, got, Items.DIRT, 0, 5, "The other after the zero");
            holds(s, zero.now(wearer[0]).getInventory(), Items.DIRT, 3, 0, "The wearer after the zero");
            helper.succeed();
        });
    }

    /** Liquefied before the mark, of two kinds, undone in one press after it, and one of them passed on. */
    @GameTest(template = "empty", batch = "oasis_liquefy_zero_undone", timeoutTicks = 200)
    public static void aZeroDoesNotGiveBackWhatWasUndoneAndGivenAway(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Zero zero = new Zero(s);
        Actor taker = s.player(-4, 0);
        Inventory got = taker.player.getInventory();
        ServerPlayer[] wearer = new ServerPlayer[1];
        s.at(0, () -> {
            wearer[0] = zero.wearer(3, 0);
            wearer[0].getInventory().setItem(3, liquefied(Items.DIRT, 5));
            wearer[0].getInventory().setItem(4, liquefied(Items.COBBLESTONE, 3));
        });
        s.at(4, zero::mark);
        s.at(6, () -> press(s, wearer[0]));
        for (int i = 7; i < 12; i++) {
            // What a connection of the game does once a tick.
            s.at(i, () -> wearer[0].doTick());
        }
        s.at(12, () -> {
            holds(s, wearer[0].getInventory(), Items.DIRT, 5, 0, "Undone");
            holds(s, wearer[0].getInventory(), Items.COBBLESTONE, 3, 0, "Undone");
            handOver(s, wearer[0], taker, stack -> stack.is(Items.DIRT));
        });
        s.at(16, () -> {
            holds(s, got, Items.DIRT, 5, 0, "Taken by the other");
            zero.turnBack(taker.player.getUUID());
        });
        s.at(19, () -> {
            zero.check();
            holds(s, got, Items.DIRT, 5, 0, "The other after the zero");
            holds(s, zero.now(wearer[0]).getInventory(), Items.DIRT, 0, 0, "The wearer after the zero");
            holds(s, zero.now(wearer[0]).getInventory(), Items.COBBLESTONE, 0, 3, "The wearer after the zero");
            helper.succeed();
        });
    }

    /** @return whether the press started the move */
    private static boolean pressed(ServerPlayer wearer) {
        Ability ability = PowerClass.STAND.attachGet(wearer).getAbility(LIQUEFY_MOVE);
        BufferingState result = BufferingState.clickOnly();
        AbilityInput.keyPress((short) 78, ability, wearer, null, InputMethod.CLICK, 0, result, ability.getAbilityId());
        AbilityInput.keyRelease((short) 78, wearer);
        return result.isActionSuccess;
    }

    private static void press(OasisScene s, ServerPlayer wearer) {
        s.check(pressed(wearer), "The press did not go off");
    }

    /** Thrown by the one, and picked up by the other in the next ticks. */
    private static void handOver(OasisScene s, ServerPlayer giver, Actor taker, Predicate<ItemStack> which) {
        giver.getInventory().selected = slotOf(giver.getInventory(), which);
        s.check(giver.drop(true), "Nothing was thrown");
        List<ItemEntity> thrown = drops(s);
        s.check(thrown.size() == 1, () -> thrown.size() + " things lie there");
        s.remember(thrown.getFirst());
        thrown.getFirst().setDeltaMovement(Vec3.ZERO);
        thrown.getFirst().setPos(taker.player.position());
        thrown.getFirst().setNoPickUpDelay();
    }

    /** A mark on the square of the scene and its zero, and players of the server's own list: only those go back. */
    private static final class Zero implements GameTestListener {
        private final OasisScene s;
        private final PlayerList list;
        private final List<UUID> online = new ArrayList<>();
        /** What stood above the hotbars of its players, by its key. */
        final List<String> said = new ArrayList<>();
        private WholeWorldSession session;
        private String outcome = "it never ran";

        Zero(OasisScene s) {
            this.s = s;
            list = s.level.getServer().getPlayerList();
            s.helper.testInfo.addListener(this);
        }

        /** Somebody with the suit on. */
        ServerPlayer wearer(double dx, double dz) {
            GameProfile profile = new GameProfile(UUID.randomUUID(), "OasisBack");
            ServerPlayer seed = new ServerPlayer(s.level.getServer(), s.level, profile, ClientInformation.createDefault());
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(transport);
            new ServerGamePacketListenerImpl(s.level.getServer(), transport, seed, CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundSystemChatPacket line && line.overlay()) {
                        said.add(line.content().getContents() instanceof TranslatableContents text ? text.getKey() : line.content().getString());
                    }
                }

                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    send(packet);
                }
            };
            s.level.addNewPlayer(seed);
            online.add(profile.getId());
            ServerPlayer player = list.respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
            player.connection.player = player;
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            Vec3 place = Vec3.atBottomCenterOf(s.feet).add(dx, 0, dz);
            player.teleportTo((ServerLevel) player.level(), place.x, place.y, place.z, 0, 0);
            StandPower power = PowerClass.STAND.attachGet(player);
            s.check(StandPowerTransitions.insert(power, new StandInstance(OasisAddon.OASIS.get())).applied(), "The Stand was not taken");
            power.setResolveLevel(power.getMaxResolveLevel());
            power.setStamina(power.getMaxStamina());
            OasisAddon.OASIS.get().onUserSummonCommand(player, power);
            s.check(OasisAddon.controller(player) != null, "The suit is not on");
            return player;
        }

        /** Whoever goes back is a new body afterwards. */
        ServerPlayer now(ServerPlayer then) {
            ServerPlayer now = list.getPlayer(then.getUUID());
            s.check(now != null && now != then, "The wearer did not go back");
            return now;
        }

        void mark() {
            var mark = WorldHistory.openWholeWorld(s.level.getServer(), WholeWorldRequest.of(OasisAddon.id("test_zero"), null,
                    new WholeWorldRequest.Square(s.level.dimension(), new ChunkPos(s.feet), 1)));
            s.check(mark.opened(), () -> "No mark: " + mark.refusal());
            session = mark.session();
        }

        void turnBack(UUID stays) {
            s.check(WorldHistory.runAtSafePoint(s.level.getServer(), () -> {
                var rewind = session.prepareRewind(RewindRequest.EVERYTHING.leaving(stays).withoutWhatOthersGot());
                outcome = !rewind.ready() ? "refused, " + rewind.refusal() : rewind.run() ? null : "it was taken back";
            }), "The zero was not taken");
        }

        void check() {
            s.check(outcome == null, () -> "The world did not go back: " + outcome);
        }

        private void close() {
            if (session != null) {
                session.close();
            }
            for (UUID uuid : online) {
                ServerPlayer player = list.getPlayer(uuid);
                if (player != null) {
                    list.remove(player);
                }
            }
        }

        @Override
        public void testStructureLoaded(GameTestInfo info) {}

        @Override
        public void testPassed(GameTestInfo info, GameTestRunner runner) {
            close();
        }

        @Override
        public void testFailed(GameTestInfo info, GameTestRunner runner) {
            close();
        }

        @Override
        public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
