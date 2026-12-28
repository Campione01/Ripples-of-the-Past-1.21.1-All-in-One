package rotp.addons.kingcrimson.gametest;

import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.PRESS_AT;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.close;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.drop;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.has;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.lying;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.onFire;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.open;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.player;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.theWorld;
import static rotp.addons.kingcrimson.gametest.KingCrimsonEpitaphWindowGameTests.window;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;

/**
 * What the window of a prediction keeps as copies of the core: things with something in them, those that cannot be saved
 * too, are as they were at the press, with what somebody else put in lying there; what a Stand holds goes back with its
 * user; and what is proof against Stands is no part of it.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphWindowCopyGameTests {
    /** Saved data that no rewind touches, as the register of the Corpse is. */
    private static final String KEPT = "rotp_kingcrimson_gametest_kept";

    private KingCrimsonEpitaphWindowCopyGameTests() {}

    private static void isPulledBack(KingCrimsonEpitaphFixture fixture, WindowJournal journal, ServerPlayer player, Vec3 press) {
        WindowJournal.Participant found = journal.of(player);
        fixture.rule(found != null && !found.isHole() && EpitaphPredictions.isForcedWalking(player)
                && player.position().distanceTo(press) < 1.0E-6D, player.getScoreboardName() + " is "
                        + (found == null ? "no participant" : found.isHole() ? "a hole (" + found.why() + ")" : "no hole") + ", "
                        + (EpitaphPredictions.isForcedWalking(player) ? "walked" : "not walked") + ", and "
                        + player.position().distanceTo(press) + " blocks from where they stood at the press");
    }

    // What the client sends when a player uses what they hold on the upper side of a block.
    private static void use(ServerPlayer player, BlockPos pos) {
        player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, onTop(pos), 1));
    }

    private static BlockHitResult onTop(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0.0D, 0.5D, 0.0D), Direction.UP, pos, false);
    }

    // The coordinator, 2026-12-23: a Corpse part handed over in the window stays with the second, and both are pulled back
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_epitaph_window_proof")
    public static void whatIsProofAgainstStandsStaysWithWhoeverHasItNow(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-proof", 4, 24, 12);
        window(fixture);
        ServerPlayer first = player(fixture, "kc-ep-proof-a", 12.5D, 2.5D);
        ServerPlayer second = player(fixture, "kc-ep-proof-b", 12.5D, 8.5D);
        Item part = KingCrimsonEpitaphStandProofGameTests.protectedItem;
        EpitaphSession[] running = new EpitaphSession[1];
        Vec3[] press = new Vec3[2];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            KingCrimsonEpitaphStandProofGameTests.bindTestTag(fixture);
            first.getInventory().setItem(0, new ItemStack(part));
            first.getInventory().setItem(1, new ItemStack(Items.DIAMOND));
            first.getInventory().selected = 0;
            second.getInventory().setItem(0, new ItemStack(Items.EMERALD));
            second.getInventory().setItem(1, new ItemStack(part));
            second.getInventory().selected = 0;
            press[0] = first.position();
            press[1] = second.position();
            fixture.foe(first);
            EpitaphSession session = EpitaphSessions.predict(fixture.user, List.of(first, second), first);
            helper.assertTrue(session != null && session.mode() == EpitaphMode.MULTI_WINDOW && session.window() != null,
                    "Setup: the press at two players opened no window");
            session.foreseeAll();
            running[0] = session;
        }));
        helper.runAfterDelay(PRESS_AT + 3, () -> fixture.guarded(() -> {
            first.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM,
                    BlockPos.ZERO, Direction.DOWN));
            List<ItemEntity> thrown = fixture.level.getEntitiesOfClass(ItemEntity.class, first.getBoundingBox().inflate(4.0D),
                    item -> item.getItem().is(part));
            helper.assertTrue(thrown.size() == 1, "Setup: " + thrown.size() + " parts lie there for the one that was thrown away");
            first.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
            drop(fixture, first, Items.DIAMOND);
            drop(fixture, second, Items.EMERALD);
            second.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
            second.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM,
                    BlockPos.ZERO, Direction.DOWN));
            first.absMoveTo(first.getX() + 2.0D, first.getY(), first.getZ());
            second.absMoveTo(second.getX() + 2.0D, second.getY(), second.getZ());
            thrown.getFirst().setPos(second.position());
            thrown.getFirst().setDeltaMovement(Vec3.ZERO);
            thrown.getFirst().setNoPickUpDelay();
            // What the register of the Corpse does while somebody who carries a part acts.
            HistoryPreservation.keepWorldData(KEPT);
            SavedData register = fixture.level.getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(Register::new, (tag, registries) -> new Register(), null), KEPT);
            for (ServerPlayer carrier : List.of(first, second)) {
                WindowJournal.bracket(carrier, () -> {
                    register.setDirty();
                }).run();
            }
        }));
        helper.runAfterDelay(PRESS_AT + 8, () -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            WindowJournal journal = session.window();
            helper.assertTrue(journal != null && has(second, part) == 1 && lying(fixture, part) == 1, "Setup: the window is closed, or the"
                    + " second player did not throw their own part away and take up what the first threw to them");
            close(fixture, session, first, second);
            fixture.rule(has(second, part) == 1 && has(first, part) == 0 && lying(fixture, part) == 1, "one part was handed over and one"
                    + " thrown away: after the pull-back the second player has " + has(second, part) + ", the first " + has(first, part)
                    + ", and " + lying(fixture, part) + " lie there");
            fixture.rule(has(first, Items.DIAMOND) == 1 && has(second, Items.EMERALD) == 1 && lying(fixture, Items.DIAMOND) == 0
                    && lying(fixture, Items.EMERALD) == 0, "each threw away a jewel of their own as well: after the pull-back they have "
                            + has(first, Items.DIAMOND) + " and " + has(second, Items.EMERALD) + ", and " + lying(fixture, Items.DIAMOND)
                            + " and " + lying(fixture, Items.EMERALD) + " lie there");
            isPulledBack(fixture, journal, first, press[0]);
            isPulledBack(fixture, journal, second, press[1]);
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("What is proof against Stands stays with whoever has it now");
        }));
    }

    private static final class Register extends SavedData {
        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            return tag;
        }
    }

    // What the packet of the key does: empty hands take from the Stand, full ones give to it.
    private static void handOver(ServerPlayer user, StandEntity stand) {
        StandItemInput.handlePacket(StandItemInput.Action.SWAP_USER_AND_STAND, stand, user);
    }

    // The coordinator, 2026-12-23: the inventory goes back, so what a Stand holds goes back with it. One Stand is out all the
    // while, one is called out in the window
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_epitaph_window_hands")
    public static void whatAStandHoldsGoesBackWithItsUser(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-hands", 4, 24, 12);
        window(fixture);
        ServerPlayer first = player(fixture, "kc-ep-hands-a", 12.5D, 2.5D);
        ServerPlayer second = player(fixture, "kc-ep-hands-b", 12.5D, 8.5D);
        StandEntity[] out = new StandEntity[2];
        EpitaphSession[] running = new EpitaphSession[1];
        Vec3[] press = new Vec3[2];
        helper.runAfterDelay(PRESS_AT - 3, () -> fixture.guarded(() -> {
            out[0] = theWorld(fixture, first);
            out[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
            first.getInventory().setItem(1, new ItemStack(Items.EMERALD));
            first.getInventory().selected = 0;
            theWorld(fixture, second);
            StandPower power = StandPower.get(second);
            power.getPowerType().forceUnsummon(second, power);
            second.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT));
            second.getInventory().selected = 0;
        }));
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            press[0] = first.position();
            press[1] = second.position();
            fixture.foe(first);
            EpitaphSession session = EpitaphSessions.predict(fixture.user, List.of(first, second), first);
            helper.assertTrue(session != null && session.mode() == EpitaphMode.MULTI_WINDOW && session.window() != null,
                    "Setup: the press at two players opened no window");
            session.foreseeAll();
            running[0] = session;
        }));
        helper.runAfterDelay(PRESS_AT + 3, () -> fixture.guarded(() -> {
            handOver(first, out[0]);
            first.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
            handOver(first, out[0]);
            StandPower power = StandPower.get(second);
            WindowJournal.bracket(second, () -> {
                power.getPowerType().summon(second, power);
            }).run();
            out[1] = power.getSummonedStandEntity();
            helper.assertTrue(out[1] != null, "Setup: the second player did not call their Stand out in the window");
            fixture.base.track(out[1]);
            handOver(second, out[1]);
            helper.assertTrue(has(first, Items.DIAMOND) == 1 && has(first, Items.EMERALD) == 0 && !out[0].isHolding(Items.DIAMOND)
                    && out[0].isHolding(Items.EMERALD) && has(second, Items.GOLD_INGOT) == 0 && out[1].isHolding(Items.GOLD_INGOT),
                    "Setup: the first Stand holds " + out[0].getMainHandItem() + " and " + out[0].getOffhandItem() + ", the second "
                            + out[1].getMainHandItem() + " and " + out[1].getOffhandItem());
        }));
        helper.runAfterDelay(PRESS_AT + 8, () -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            WindowJournal journal = session.window();
            helper.assertTrue(journal != null, "Setup: the window is closed already");
            close(fixture, session, first, second);
            fixture.rule(out[0].getMainHandItem().is(Items.DIAMOND) && out[0].getOffhandItem().isEmpty() && has(first, Items.DIAMOND) == 0
                    && has(first, Items.EMERALD) == 1 && lying(fixture, Items.DIAMOND) == 0 && lying(fixture, Items.EMERALD) == 0,
                    "at the press the Stand held a diamond and its user had an emerald, and they changed them: after the pull-back the"
                            + " Stand holds " + out[0].getMainHandItem() + " and " + out[0].getOffhandItem() + ", its user has "
                            + has(first, Items.DIAMOND) + " diamonds and " + has(first, Items.EMERALD) + " emeralds, and "
                            + lying(fixture, Items.DIAMOND) + " and " + lying(fixture, Items.EMERALD) + " lie there");
            fixture.rule(out[1].isRemoved() && has(second, Items.GOLD_INGOT) == 1 && lying(fixture, Items.GOLD_INGOT) == 0, "of the one"
                    + " piece of gold handed to a Stand that was called out in the window its user has " + has(second, Items.GOLD_INGOT)
                    + " after the pull-back, and " + lying(fixture, Items.GOLD_INGOT) + " lie there");
            isPulledBack(fixture, journal, first, press[0]);
            isPulledBack(fixture, journal, second, press[1]);
            // Nothing falls when the test is cleared away.
            out[0].setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("What a Stand holds goes back with its user");
        }));
    }

    /** Stands for another mod's container with a fault of its own. */
    private static final class FaultyChest extends ChestBlockEntity {
        private FaultyChest(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            throw new IllegalStateException("this chest cannot be written");
        }
    }

    // A campfire set, filled and burning in the window, with something of a player outside on it; and a chest broken that no
    // saved data brings back
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_epitaph_window_contents")
    public static void whatIsInABlockIsUndoneWithIt(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-cont", 4, 24, 10);
        window(fixture);
        ServerPlayer enemy = player(fixture, "kc-ep-cont-him", 12.5D, 2.5D);
        enemy.getInventory().setItem(0, new ItemStack(Items.BEEF, 3));
        enemy.getInventory().setItem(1, new ItemStack(Items.CAMPFIRE));
        enemy.getInventory().selected = 1;
        ServerPlayer third = fixture.other("kc-ep-cont-third", 12.5D, 6.5D);
        third.getInventory().setItem(0, new ItemStack(Items.POTATO));
        third.getInventory().selected = 0;
        BlockPos fire = fixture.absolute(11, 2, 4);
        BlockPos box = fixture.absolute(13, 2, 4);
        BlockState chest = Blocks.CHEST.defaultBlockState();
        fixture.base.onClose(() -> fixture.level.setBlockAndUpdate(box, Blocks.AIR.defaultBlockState()));
        EpitaphSession[] running = new EpitaphSession[1];
        Vec3[] press = new Vec3[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            press[0] = enemy.position();
            running[0] = open(fixture, enemy);
        }));
        helper.runAfterDelay(PRESS_AT + 3, () -> fixture.guarded(() -> {
            fixture.level.setBlockAndUpdate(box, chest);
            FaultyChest faulty = new FaultyChest(box, chest);
            faulty.setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
            fixture.level.setBlockEntity(faulty);
            WindowJournal.bracket(enemy, () -> {
                enemy.gameMode.destroyBlock(box);
            }).run();
            helper.assertTrue(fixture.level.getBlockState(box).isAir() && lying(fixture, Items.GOLD_INGOT) == 5, "Setup: the chest is "
                    + fixture.level.getBlockState(box) + " and " + lying(fixture, Items.GOLD_INGOT) + " gold lies about");
            use(enemy, fire.below());
            enemy.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(0));
            use(enemy, fire);
            third.gameMode.useItemOn(third, fixture.level, third.getMainHandItem(), InteractionHand.MAIN_HAND, onTop(fire));
            helper.assertTrue(onFire(fixture, fire, Items.BEEF) == 1 && onFire(fixture, fire, Items.POTATO) == 1
                    && has(enemy, Items.BEEF) == 2 && has(enemy, Items.CAMPFIRE) == 0 && has(third, Items.POTATO) == 0, "Setup: on "
                            + fixture.level.getBlockState(fire) + " lie " + onFire(fixture, fire, Items.BEEF) + " pieces of meat and "
                            + onFire(fixture, fire, Items.POTATO) + " potatoes");
        }));
        helper.runAfterDelay(PRESS_AT + 9, () -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            WindowJournal journal = session.window();
            helper.assertTrue(journal != null, "Setup: the window is closed already");
            close(fixture, session, enemy);
            fixture.rule(fixture.level.getBlockState(fire).isAir() && has(enemy, Items.CAMPFIRE) == 1 && has(enemy, Items.BEEF) == 3
                    && lying(fixture, Items.CAMPFIRE) == 0 && lying(fixture, Items.BEEF) == 0, "where the campfire was set there is "
                            + fixture.level.getBlockState(fire) + "; of 1 campfire and 3 pieces of meat the player has "
                            + has(enemy, Items.CAMPFIRE) + " and " + has(enemy, Items.BEEF) + ", and " + lying(fixture, Items.CAMPFIRE)
                            + " and " + lying(fixture, Items.BEEF) + " lie there");
            fixture.rule(has(third, Items.POTATO) + lying(fixture, Items.POTATO) == 1, "the potato that a player outside laid on it is there "
                    + (has(third, Items.POTATO) + lying(fixture, Items.POTATO)) + " times");
            int stored = fixture.level.getBlockEntity(box) instanceof Container again ? again.countItem(Items.GOLD_INGOT) : -1;
            fixture.rule(stored == 5 && has(enemy, Items.GOLD_INGOT) == 0 && lying(fixture, Items.GOLD_INGOT) == 0
                    && lying(fixture, Items.CHEST) == 0, "the chest that cannot be saved is " + fixture.level.getBlockState(box) + " with "
                            + stored + " of its 5 gold, the player has " + has(enemy, Items.GOLD_INGOT) + ", and "
                            + lying(fixture, Items.GOLD_INGOT) + " gold and " + lying(fixture, Items.CHEST) + " chests lie there");
            isPulledBack(fixture, journal, enemy, press[0]);
            // The game would save the chunk in a while, and note the chest as an error.
            if (fixture.level.getBlockEntity(box) instanceof Container again) {
                again.clearContent();
            }
            fixture.level.setBlockAndUpdate(box, Blocks.AIR.defaultBlockState());
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("What is in a block is undone with it");
        }));
    }

    // What drops its contents in the very moment it is struck: a frame, and a cart with a chest
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_epitaph_window_things")
    public static void whatAStruckThingHeldIsBackInIt(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-things", 4, 24, 10);
        window(fixture);
        ServerPlayer enemy = player(fixture, "kc-ep-things-him", 12.5D, 2.5D);
        enemy.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD));
        enemy.getInventory().selected = 0;
        ServerPlayer third = fixture.other("kc-ep-things-third", 12.5D, 6.5D);
        third.getInventory().setItem(0, new ItemStack(Items.EMERALD));
        third.getInventory().selected = 0;
        ItemFrame frame = new ItemFrame(fixture.level, fixture.absolute(11, 2, 4), Direction.UP);
        frame.setItem(new ItemStack(Items.DIAMOND));
        fixture.thing(frame);
        Vec3 stood = fixture.spot(13.5D, 2.0D, 4.5D);
        MinecartChest cart = new MinecartChest(fixture.level, stood.x, stood.y, stood.z);
        cart.setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
        fixture.thing(cart);
        EpitaphSession[] running = new EpitaphSession[1];
        Vec3[] press = new Vec3[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            press[0] = enemy.position();
            running[0] = open(fixture, enemy);
            helper.assertTrue(running[0].window().of(frame) == null && running[0].window().of(cart) == null,
                    "Setup: the frame or the cart takes part in the window");
        }));
        // The arm has swung back by then: the cart breaks at one blow.
        helper.runAfterDelay(PRESS_AT + 14, () -> fixture.guarded(() -> {
            enemy.connection.handleInteract(ServerboundInteractPacket.createAttackPacket(cart, false));
            enemy.connection.handleInteract(ServerboundInteractPacket.createAttackPacket(frame, false));
            helper.assertTrue(cart.isRemoved() && lying(fixture, Items.GOLD_INGOT) == 5 && frame.getItem().isEmpty()
                    && lying(fixture, Items.DIAMOND) == 1, "Setup: the cart is " + (cart.isRemoved() ? "broken" : "whole") + ", the frame holds "
                            + frame.getItem() + ", and " + lying(fixture, Items.GOLD_INGOT) + " gold and " + lying(fixture, Items.DIAMOND)
                            + " diamonds lie there");
            // The frame goes back, and what a player outside hung in it would be gone.
            third.interactOn(frame, InteractionHand.MAIN_HAND);
            fixture.rule(frame.getItem().isEmpty() && has(third, Items.EMERALD) == 1, "a player outside hung " + frame.getItem()
                    + " in a frame that goes back with the window");
        }));
        helper.runAfterDelay(PRESS_AT + 18, () -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            WindowJournal journal = session.window();
            helper.assertTrue(journal != null, "Setup: the window is closed already");
            close(fixture, session, enemy);
            List<ItemFrame> frames = fixture.level.getEntitiesOfClass(ItemFrame.class, new AABB(frame.blockPosition()).inflate(2.0D));
            fixture.rule(frames.size() == 1 && frames.getFirst().getItem().is(Items.DIAMOND) && lying(fixture, Items.DIAMOND) == 0
                    && lying(fixture, Items.ITEM_FRAME) == 0, "after the pull-back there hang " + frames.stream().map(ItemFrame::getItem)
                            .toList() + " in frames, and " + lying(fixture, Items.DIAMOND) + " diamonds lie there");
            Entity again = fixture.level.getEntity(cart.getUUID());
            int stored = again instanceof MinecartChest box ? box.countItem(Items.GOLD_INGOT) : -1;
            fixture.rule(stored == 5 && again.position().distanceTo(stood) < 0.1D && lying(fixture, Items.GOLD_INGOT) == 0
                    && lying(fixture, Items.CHEST_MINECART) == 0, "the cart that was broken is " + again + " with " + stored
                            + " of its 5 gold, and " + lying(fixture, Items.GOLD_INGOT) + " gold lies there");
            isPulledBack(fixture, journal, enemy, press[0]);
            // Nothing falls out when the test is cleared away.
            if (again instanceof MinecartChest box) {
                box.clearItemStacks();
                fixture.base.track(box);
            }
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("What a struck thing held is back in it");
        }));
    }
}
