package rotp.addons.mandom.state;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.powersystem.PowerClass;

/**
 * What a rewind gives back exists once, at the edges of its reach: after a first rewind gave it back, when a chest
 * minecart made after the point goes, when a placed one left the reach, and for what came through a portal or only
 * stood in the loom's preview. A holder far away is no partner of a near one's change, a chest paired before the point
 * stays paired, and a mob that keeps an item it picked up still drops it. Tick labels are local to the scene, as in
 * MandomRewindRulesGameTests.
 */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomTransferEdgeGameTests {
    private MandomTransferEdgeGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_transfer_settlement")
    public static void unrelatedTransfersDoNotScanEachOthersLinks(GameTestHelper helper) {
        MandomTransferHistory history = new MandomTransferHistory();
        int pairs = 128;
        // Count holder lookups, independent of machine speed and server load.
        int[] probes = {0};
        class Holder extends BlockPos {
            Holder(int x, int z) {
                super(x, 64, z);
            }

            @Override
            public int hashCode() {
                probes[0]++;
                return super.hashCode();
            }
        }
        for (int tick = 0; tick <= 1; tick++) {
            for (int i = 0; i < pairs; i++) {
                CompoundTag item = new CompoundTag();
                item.putString("id", "rotp_mandom:test_stack_" + i);
                CompoundTag saved = new CompoundTag();
                saved.put("Item", item);
                if (tick == 1) history.removed(new Holder(i, 0));
                history.observe(new Holder(i, tick), saved, false);
                if (tick == 1 && i % 2 == 0) {
                    history.link(tick, new Holder(i, 1), new Holder(i, 0));
                }
            }
            probes[0] = 0;
            history.finish(tick);
        }
        helper.assertTrue(probes[0] < 48 * pairs,
                "Settlement rescanned unrelated transfers: " + probes[0] + " lookups for " + pairs + " pairs");
        var retained = history.retained(0, holder -> ((BlockPos) holder).getZ() != 1);
        helper.assertTrue(retained.size() == 2 * pairs, "A known or inferred transfer was lost");
        helper.succeed();
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_second_rewind", timeoutTicks = 240)
    public static void aSecondRewindDoesNotGiveBackWhatTheFirstGaveBack(GameTestHelper helper) {
        start(helper, Case.SECOND_REWIND);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_new_cart", timeoutTicks = 240)
    public static void aChestMinecartMadeAfterThePointDoesNotSpillWhatGoesBack(GameTestHelper helper) {
        start(helper, Case.NEW_CART);
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_placed_cart", timeoutTicks = 240)
    public static void aPlacedChestMinecartOutOfReachIsNotGivenBackAsAnItem(GameTestHelper helper) {
        start(helper, Case.PLACED_CART);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_portal_arrival", timeoutTicks = 240)
    public static void anEntityFromAnotherDimensionIsNotTakenForANewOne(GameTestHelper helper) {
        start(helper, Case.ARRIVAL);
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_far_lookalike", timeoutTicks = 240)
    public static void aFarHolderChangingTheSameItemDoesNotHoldANearOneBack(GameTestHelper helper) {
        start(helper, Case.FAR_LOOKALIKE);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_paired_chest", timeoutTicks = 240)
    public static void aChestPairedBeforeThePointStaysPairedWhenItsContentsGoBack(GameTestHelper helper) {
        start(helper, Case.PAIRED_CHEST);
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_picked_sword", timeoutTicks = 240)
    public static void aZombieThatKeepsAPickedUpSwordStillDropsIt(GameTestHelper helper) {
        start(helper, Case.PICKED_SWORD);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_loom_preview")
    public static void theLoomsPreviewIsNotAnInput(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomLoom"));
        BlockPos loom = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(loom, Blocks.LOOM.defaultBlockState());
        LoomMenu menu = new LoomMenu(1, player.getInventory(), ContainerLevelAccess.create(level, loom));
        player.containerMenu = menu;
        menu.getBannerSlot().set(new ItemStack(Items.WHITE_BANNER));
        menu.getDyeSlot().set(new ItemStack(Items.RED_DYE));
        helper.assertTrue(menu.clickMenuButton(player, 0) && menu.getResultSlot().hasItem(),
                "setup: the loom shows no preview");
        CompoundTag sample = new CompoundTag();
        MandomMenu.capture(player, sample,
                List.of(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY), ItemStack.EMPTY);
        // The loom was closed after the sample, so what it held goes back to the inventory.
        player.containerMenu = player.inventoryMenu;
        MandomMenu.giveBack(player, MandomMenu.restore(player, sample, List.of(), ItemStack.EMPTY, false));
        int banners = player.getInventory().countItem(Items.WHITE_BANNER);
        int dye = player.getInventory().countItem(Items.RED_DYE);
        player.discard();
        helper.assertTrue(banners == 1 && dye == 1,
                "A rewind turned the loom's preview into a banner: banners " + banners + ", dye " + dye);
        helper.succeed();
    }

    private enum Case { SECOND_REWIND, NEW_CART, PLACED_CART, ARRIVAL, FAR_LOOKALIKE, PAIRED_CHEST, PICKED_SWORD }

    private static void start(GameTestHelper helper, Case which) {
        if (helper.getLevel().getGameTime() % 20L != 0) {
            helper.runAfterDelay(1, () -> start(helper, which));
            return;
        }
        Scene scene = new Scene(helper, which);
        scene.at(80, scene::prepare);
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final long origin;
        private final Case which;
        private final BlockPos target;
        private final BlockPos far;
        private final MandomRewindRulesGameTests.HeldChunks chunks;
        private MandomRewindRulesGameTests.HeldChunks netherChunks;
        private FakePlayer user;
        private FakePlayer other;
        private FakePlayer distant;
        private UUID carrier;

        private Scene(GameTestHelper helper, Case which) {
            this.helper = helper;
            this.which = which;
            level = helper.getLevel();
            origin = level.getGameTime() - 80;
            target = helper.absolutePos(new BlockPos(3, 2, 1));
            far = target.east(208);
            chunks = new MandomRewindRulesGameTests.HeldChunks(level);
        }

        private void at(int tick, Runnable action) {
            long delay = origin + tick - level.getGameTime();
            if (delay > 0) {
                helper.runAfterDelay(delay, () -> at(tick, action));
                return;
            }
            try {
                helper.assertTrue(delay == 0, "setup: missed tick " + tick);
                action.run();
            }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        private FakePlayer bystander(Vec3 at, String name) {
            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            player.setNoGravity(true);
            player.setInvulnerable(true);
            player.setPos(at);
            level.addNewPlayer(player);
            return player;
        }

        private FakePlayer caster(Vec3 at, String name) {
            FakePlayer player = bystander(at, name);
            PowerClass.STAND.attachGet(player).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(player), "setup: missing Mandom on " + name);
            return player;
        }

        private void prepare() {
            MandomRewindService.clear(level.getServer());
            user = caster(helper.absoluteVec(new Vec3(1.5, 2, 1.5)), "MandomEdgeFirst");
            switch (which) {
                case SECOND_REWIND -> {
                    other = caster(helper.absoluteVec(new Vec3(1.5, 2, 3.5)), "MandomEdgeSecond");
                    user.getInventory().setItem(0, new ItemStack(Items.GOLD_BLOCK));
                    level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
                    chunks.hold(Vec3.atBottomCenterOf(far));
                    at(108, this::placeGold);
                }
                case NEW_CART -> {
                    user.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
                    at(150, this::fillNewCart);
                }
                case PLACED_CART -> {
                    user.getInventory().setItem(0, new ItemStack(Items.CHEST_MINECART));
                    level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(target, Blocks.RAIL.defaultBlockState());
                    chunks.hold(Vec3.atBottomCenterOf(far));
                    at(150, this::placeCart);
                }
                case ARRIVAL -> {
                    ServerLevel nether = level.getServer().getLevel(Level.NETHER);
                    helper.assertTrue(nether != null, "setup: the server has no Nether");
                    netherChunks = new MandomRewindRulesGameTests.HeldChunks(nether);
                    netherChunks.hold(new Vec3(8.5, 200, 8.5));
                    at(150, this::arrive);
                }
                case FAR_LOOKALIKE -> {
                    other = bystander(helper.absoluteVec(new Vec3(1.5, 2, 3.5)), "MandomEdgeEater");
                    other.getInventory().setItem(0, new ItemStack(Items.BREAD));
                    other.getFoodData().setFoodLevel(10);
                    chunks.hold(Vec3.atBottomCenterOf(far));
                    distant = bystander(Vec3.atBottomCenterOf(far), "MandomEdgeBaker");
                    at(150, this::eatAndBake);
                }
                case PAIRED_CHEST -> {
                    level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState()
                            .setValue(ChestBlock.FACING, Direction.NORTH));
                    ((Container) level.getBlockEntity(target)).setItem(0, new ItemStack(Items.DIAMOND));
                    at(100, this::pairChest);
                }
                case PICKED_SWORD -> {
                    Zombie zombie = EntityType.ZOMBIE.create(level);
                    helper.assertTrue(zombie != null, "setup: could not create a zombie");
                    zombie.setNoAi(true);
                    zombie.setNoGravity(true);
                    zombie.setInvulnerable(true);
                    zombie.setPersistenceRequired();
                    zombie.setPos(helper.absoluteVec(new Vec3(3.5, 2, 1.5)));
                    helper.assertTrue(level.addFreshEntity(zombie), "setup: the zombie is not there");
                    carrier = zombie.getUUID();
                    other = bystander(helper.absoluteVec(new Vec3(5.5, 2, 1.5)), "MandomEdgeOwner");
                    other.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
                    chunks.hold(Vec3.atBottomCenterOf(far));
                    at(150, this::dropSword);
                }
            }
        }

        private void useOn(BlockPos pos) {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
            user.gameMode.useItemOn(user, level, user.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }

        private void rewind(FakePlayer player) {
            var result = MandomRewindService.rewind(level, player, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "rewind failed: " + result);
        }

        private void placeGold() {
            useOn(target.below());
            helper.assertTrue(level.getBlockState(target).is(Blocks.GOLD_BLOCK), "setup: the gold block was not placed");
            at(210, () -> {
                rewind(user);
                helper.assertTrue(level.getBlockState(target).isAir() && count(user, Items.GOLD_BLOCK) == 1,
                        "setup: the first rewind did not give the gold block back");
                // Out of the second user's reach, with what the first rewind gave back.
                user.setPos(Vec3.atBottomCenterOf(far));
                at(230, () -> {
                    rewind(other);
                    int held = count(user, Items.GOLD_BLOCK);
                    int placed = level.getBlockState(target).is(Blocks.GOLD_BLOCK) ? 1 : 0;
                    int loose = onGround(Items.GOLD_BLOCK);
                    helper.assertTrue(held + placed + loose == 1,
                            "A second rewind gave back the gold block the first had already given back: held "
                                    + held + ", placed " + placed + ", loose " + loose);
                    finish();
                });
            });
        }

        private void fillNewCart() {
            MinecartChest cart = new MinecartChest(level, target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
            cart.setNoGravity(true);
            cart.setInvulnerable(true);
            helper.assertTrue(level.addFreshEntity(cart), "setup: cart missing");
            carrier = cart.getUUID();
            user.containerMenu = ChestMenu.threeRows(1, user.getInventory(), cart);
            user.containerMenu.clicked(0, 0, ClickType.SWAP, user);
            user.closeContainer();
            helper.assertTrue(count(user, Items.DIAMOND) == 0 && cart.countItem(Items.DIAMOND) == 1,
                    "setup: the diamond is not in the new cart");
            at(230, () -> {
                rewind(user);
                int held = count(user, Items.DIAMOND);
                int stored = level.getEntity(carrier) instanceof Container live ? live.countItem(Items.DIAMOND) : 0;
                int loose = onGround(Items.DIAMOND);
                helper.assertTrue(held + stored + loose == 1 && loose == 0,
                        "Removing a chest minecart made after the point spilled what went back to its owner: held "
                                + held + ", stored " + stored + ", loose " + loose);
                finish();
            });
        }

        private void placeCart() {
            useOn(target);
            List<MinecartChest> carts = level.getEntitiesOfClass(MinecartChest.class, new AABB(target).inflate(2.0));
            helper.assertTrue(carts.size() == 1 && count(user, Items.CHEST_MINECART) == 0,
                    "setup: the chest minecart was not placed from the item");
            MinecartChest cart = carts.get(0);
            carrier = cart.getUUID();
            // A powered rail takes it out of the rewind's reach.
            cart.setNoGravity(true);
            cart.setPos(Vec3.atBottomCenterOf(far));
            at(230, () -> {
                rewind(user);
                int items = count(user, Items.CHEST_MINECART);
                int vehicles = level.getEntity(carrier) != null ? 1 : 0;
                helper.assertTrue(items + vehicles == 1 && vehicles == 1,
                        "A chest minecart that left the reach came back as an item too: items " + items
                                + ", minecarts " + vehicles);
                finish();
            });
        }

        private void arrive() {
            ServerLevel nether = level.getServer().getLevel(Level.NETHER);
            Cow cow = EntityType.COW.create(nether);
            helper.assertTrue(cow != null, "setup: could not create a cow");
            cow.moveTo(8.5, 200, 8.5, 0.0F, 0.0F);
            cow.setNoGravity(true);
            cow.setInvulnerable(true);
            helper.assertTrue(nether.addFreshEntity(cow), "setup: the cow is not in the Nether");
            Entity arrived = cow.changeDimension(new DimensionTransition(level,
                    helper.absoluteVec(new Vec3(3.5, 2, 1.5)), Vec3.ZERO, 0.0F, 0.0F, DimensionTransition.DO_NOTHING));
            helper.assertTrue(arrived != null && arrived.level() == level, "setup: the cow did not come through");
            carrier = arrived.getUUID();
            at(230, () -> {
                rewind(user);
                Entity cowNow = level.getEntity(carrier);
                helper.assertTrue(cowNow != null && !cowNow.isRemoved(),
                        "A cow that came through a portal after the point was removed as a new one");
                finish();
            });
        }

        // One near player eats a bread in the tick a player out of reach gets one by no hook: equal and opposite, but
        // no transfer.
        private void eatAndBake() {
            ItemStack bread = other.getInventory().getItem(0);
            other.eat(level, bread, bread.get(DataComponents.FOOD));
            distant.getInventory().add(new ItemStack(Items.BREAD));
            helper.assertTrue(count(other, Items.BREAD) == 0 && other.getFoodData().getFoodLevel() > 10
                    && count(distant, Items.BREAD) == 1, "setup: the bread was not eaten here and made there");
            at(230, () -> {
                rewind(user);
                int kept = count(other, Items.BREAD);
                int food = other.getFoodData().getFoodLevel();
                helper.assertTrue(kept == 1 && food == 10,
                        "A bread made out of reach in the tick a near player ate one kept his inventory out of the "
                                + "rewind: bread " + kept + ", food " + food);
                finish();
            });
        }

        private void pairChest() {
            BlockPos east = target.east();
            level.setBlockAndUpdate(east, Blocks.CHEST.defaultBlockState()
                    .setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.RIGHT));
            helper.assertTrue(level.getBlockState(target).getValue(ChestBlock.TYPE) == ChestType.LEFT,
                    "setup: the chests did not pair");
            at(150, () -> {
                // filled through no block write: only its contents change
                ((Container) level.getBlockEntity(target)).setItem(1, new ItemStack(Items.EMERALD));
                at(230, () -> {
                    rewind(user);
                    BlockState first = level.getBlockState(target);
                    BlockState second = level.getBlockState(east);
                    helper.assertTrue(first.is(Blocks.CHEST) && first.getValue(ChestBlock.TYPE) == ChestType.LEFT
                                    && second.is(Blocks.CHEST) && second.getValue(ChestBlock.TYPE) == ChestType.RIGHT,
                            "The rewind took back the emerald and gave the chest its state from before the pairing: "
                                    + first + " beside " + second);
                    Container chest = (Container) level.getBlockEntity(target);
                    helper.assertTrue(chest.countItem(Items.DIAMOND) == 1 && chest.countItem(Items.EMERALD) == 0,
                            "The chest's contents did not go back: diamonds " + chest.countItem(Items.DIAMOND)
                                    + ", emeralds " + chest.countItem(Items.EMERALD));
                    finish();
                });
            });
        }

        // The zombie picks up the sword a player threw, the way Mob.pickUpItem does, and the player leaves the reach.
        private void dropSword() {
            ItemEntity drop = other.drop(other.getInventory().removeItem(0, 1), false, true);
            helper.assertTrue(drop != null && drop.isAddedToLevel(), "setup: the sword was not thrown");
            Mob zombie = (Mob) level.getEntity(carrier);
            ItemStack taken = zombie.equipItemIfPossible(drop.getItem().copy());
            helper.assertTrue(!taken.isEmpty(), "setup: the zombie did not take the sword");
            zombie.take(drop, taken.getCount());
            drop.getItem().shrink(taken.getCount());
            if (drop.getItem().isEmpty()) {
                drop.discard();
            }
            helper.assertTrue(handDropChance(zombie) > 1.0F, "setup: the sword the zombie picked up is no sure drop");
            other.setPos(Vec3.atBottomCenterOf(far));
            at(230, () -> {
                rewind(user);
                Entity live = level.getEntity(carrier);
                helper.assertTrue(live instanceof Mob mob && mob.getMainHandItem().is(Items.IRON_SWORD),
                        "setup: the zombie lost the sword a player out of reach gave it");
                float chance = handDropChance((Mob) live);
                helper.assertTrue(chance > 1.0F,
                        "The zombie keeps the sword it picked up, but the rewind took away its sure drop: chance " + chance);
                finish();
            });
        }

        private static float handDropChance(Mob mob) {
            return mob.saveWithoutId(new CompoundTag()).getList("HandDropChances", Tag.TAG_FLOAT).getFloat(0);
        }

        private static int count(FakePlayer player, Item item) {
            return player.getInventory().countItem(item);
        }

        private int onGround(Item item) {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(target).inflate(8.0),
                            drop -> drop.getItem().is(item))
                    .stream().mapToInt(drop -> drop.getItem().getCount()).sum();
        }

        private void finish() {
            close();
            helper.succeed();
        }

        private void close() {
            if (user != null) user.discard();
            if (other != null) other.discard();
            if (distant != null) distant.discard();
            Entity live = carrier != null ? level.getEntity(carrier) : null;
            if (live != null) live.discard();
            chunks.release();
            if (netherChunks != null) netherChunks.release();
            MandomRewindService.clear(level.getServer());
        }
    }
}
