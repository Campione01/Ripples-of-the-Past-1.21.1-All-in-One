package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomCaptureGameTests {
    // Tick 31 is between checkpoints. The GameTest runs after the level tick and before server Post.
    private static final int CUT = 31;
    private static final int CAST = CUT + 120;
    private static final int FAR = 352;

    private MandomCaptureGameTests() {}

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_distant_chest", timeoutTicks = 220)
    public static void aDistantChestKeepsAnOffCheckpointChange(GameTestHelper helper) {
        start(helper, Scene::distantChest);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_furnace_progress", timeoutTicks = 220)
    public static void aBurningFurnaceReturnsToItsExactProgress(GameTestHelper helper) {
        start(helper, Scene::furnace);
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_teleport_capture", timeoutTicks = 220)
    public static void anImmediateCastAfterTeleportRestoresBothSidesOfTheMargin(GameTestHelper helper) {
        start(helper, Scene::teleport);
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_chest_withdrawal", timeoutTicks = 220)
    public static void takingFromAChestAtTheCutoffCannotDuplicateTheStack(GameTestHelper helper) {
        start(helper, Scene::withdrawal);
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_inbound_cow", timeoutTicks = 220)
    public static void anInboundCowReturnsToItsExactDistantSample(GameTestHelper helper) {
        start(helper, Scene::inbound);
    }

    private static void start(GameTestHelper helper, Consumer<Scene> setup) {
        long remainder = helper.getLevel().getGameTime() % 20L;
        if (remainder != 0) {
            helper.runAfterDelay(20 - remainder, () -> start(helper, setup));
            return;
        }
        Scene scene = new Scene(helper);
        scene.at(0, () -> {
            MandomRewindService.clear(scene.level.getServer());
            scene.user = scene.player(scene.home, "MandomFirst", true);
            setup.accept(scene);
        });
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final long start;
        private final Vec3 home;
        private final MandomRewindRulesGameTests.HeldChunks chunks;
        private final List<Entity> actors = new ArrayList<>();
        private final List<BlockPos> blocks = new ArrayList<>();
        private FakePlayer user;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            start = level.getGameTime();
            home = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
            chunks = new MandomRewindRulesGameTests.HeldChunks(level);
        }

        private void at(int tick, Runnable action) {
            long delay = start + tick - level.getGameTime();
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

        private FakePlayer player(Vec3 position, String name, boolean caster) {
            chunks.hold(position);
            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            actors.add(player);
            player.setNoGravity(true);
            player.setInvulnerable(true);
            player.setPos(position);
            level.addNewPlayer(player);
            if (caster) {
                PowerClass.STAND.attachGet(player).setStand(MandomAddon.MANDOM.get());
                helper.assertTrue(MandomAddon.isMandomUser(player), "setup: missing Mandom on " + name);
            }
            return player;
        }

        private BlockPos place(Vec3 position, Block block) {
            chunks.hold(position);
            BlockPos pos = BlockPos.containing(position);
            helper.assertTrue(level.isEmptyBlock(pos), "setup: occupied block at " + pos);
            blocks.add(pos);
            helper.assertTrue(level.setBlockAndUpdate(pos, block.defaultBlockState()), "setup: could not place " + block);
            return pos;
        }

        private Container container(BlockPos pos) {
            return (Container) level.getBlockEntity(pos);
        }

        private void jump(FakePlayer player, Vec3 target) {
            chunks.hold(target);
            // FakePlayer's packet listener ignores teleport. Apply the position write from the real listener.
            player.absMoveTo(target.x, target.y, target.z, 0.0F, 0.0F);
            helper.assertTrue(player.position().equals(target), "setup: teleport missed " + target);
        }

        private void rewind(FakePlayer caster) {
            var result = MandomRewindService.rewind(level, caster, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "Rewind failed: " + result);
        }

        private void distantChest() {
            BlockPos pos = place(home.add(FAR, 0, 0), Blocks.CHEST);
            CountingChest chest = new CountingChest(pos);
            level.setBlockEntity(chest);
            at(CUT, () -> chest.setItem(0, new ItemStack(Items.DIAMOND, 3)));
            at(CUT + 1, () -> chest.setItem(0, ItemStack.EMPTY));
            at(41, () -> chest.saves = 0);
            at(101, () -> {
                int saves = chest.saves;
                jump(user, home.add(FAR - 2, 0, 0));
                at(CAST, () -> {
                    helper.assertTrue(container(pos) == chest && chest.isEmpty(), "setup: distant chest changed");
                    rewind(user);
                    helper.assertTrue(onlyStack(container(pos), 0, Items.DIAMOND, 3),
                            "The distant chest lost the diamonds present for just the cutoff tick");
                    helper.assertTrue(saves < 30, "Idle distant chest saved " + saves + " times in 60 ticks");
                    finish();
                });
            });
        }

        private void furnace() {
            BlockPos pos = place(home.add(2, 0, 0), Blocks.FURNACE);
            container(pos).setItem(0, new ItemStack(Items.RAW_IRON));
            container(pos).setItem(1, new ItemStack(Items.COAL));
            // Keep the furnace ticking in the template while only its counters signal the distant cut.
            at(21, () -> jump(user, home.add(FAR, 0, 0)));
            at(45, () -> jump(user, home));
            at(CUT, () -> {
                CompoundTag cut = furnaceData(pos);
                int cook = cut.getInt("CookTime");
                int burn = cut.getInt("BurnTime");
                helper.assertTrue(cook > 0 && burn > 120, "setup: furnace was not burning at the cutoff");
                at(CAST, () -> {
                    CompoundTag now = furnaceData(pos);
                    helper.assertTrue(now.getInt("CookTime") == cook + 120 && now.getInt("BurnTime") == burn - 120,
                            "setup: the furnace did not run for the full rewind interval");
                    rewind(user);
                    CompoundTag restored = furnaceData(pos);
                    helper.assertTrue(restored.getInt("CookTime") == cook && restored.getInt("BurnTime") == burn,
                            "Expected furnace progress " + cook + " and fuel " + burn + ", got "
                                    + restored.getInt("CookTime") + " and " + restored.getInt("BurnTime"));
                    finish();
                });
            });
        }

        private CompoundTag furnaceData(BlockPos pos) {
            return level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess());
        }

        private void teleport() {
            // Both users stay at home until they cast. Neither destination reaches home or the other destination.
            Runnable near = landing(user, 224, "Near");
            Runnable far = landing(player(home.add(0, 0, 2), "MandomSecond", true), -FAR, "Far");
            at(CAST, () -> {
                near.run();
                far.run();
                finish();
            });
        }

        private Runnable landing(FakePlayer caster, int distance, String name) {
            Vec3 from = caster.position();
            Vec3 to = from.add(distance, 0, 0);
            Vec3 atCut = to.add(0, 0, 2);
            FakePlayer local = player(to.add(0, 0, 3), "Mandom" + name, false);
            BlockPos chest = place(to.add(2, 0, 0), Blocks.CHEST);
            chunks.hold(atCut);
            // Change cargo and body on different ticks so a cargo refresh cannot hide a stale body.
            at(CUT - 1, () -> local.getInventory().setItem(1, new ItemStack(Items.EMERALD, 3)));
            at(CUT, () -> {
                caster.setHealth(17);
                caster.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT, 2));
                local.setPos(atCut);
                local.setHealth(13);
                container(chest).setItem(2, new ItemStack(Items.AMETHYST_SHARD, 4));
            });
            at(CUT + 1, () -> {
                caster.setHealth(9);
                caster.getInventory().setItem(0, ItemStack.EMPTY);
                local.setPos(to.add(0, 0, 3));
                local.setHealth(6);
                local.getInventory().setItem(1, ItemStack.EMPTY);
                container(chest).setItem(2, ItemStack.EMPTY);
            });
            return () -> {
                jump(caster, to);
                rewind(caster);
                helper.assertTrue(caster.position().equals(from) && caster.getHealth() == 17
                                && onlyStack(caster.getInventory(), 0, Items.GOLD_INGOT, 2),
                        name + " jump lost the caster's position, health or inventory");
                helper.assertTrue(level.getEntity(local.getUUID()) == local && local.position().equals(atCut)
                                && local.getHealth() == 13 && onlyStack(local.getInventory(), 1, Items.EMERALD, 3),
                        name + " destination missed the cutoff: " + local.position() + ", health " + local.getHealth()
                                + ", emeralds " + local.getInventory().countItem(Items.EMERALD));
                helper.assertTrue(onlyStack(container(chest), 2, Items.AMETHYST_SHARD, 4),
                        name + " destination missed the chest's cutoff contents");
            };
        }

        private void withdrawal() {
            BlockPos chest = place(home.add(2, 0, 0), Blocks.CHEST);
            container(chest).setItem(0, new ItemStack(Items.DIAMOND, 3));
            container(chest).setItem(1, new ItemStack(Items.EMERALD, 2));
            BlockPos other = place(home.add(2, 0, 3), Blocks.CHEST);
            container(other).setItem(0, new ItemStack(Items.GOLD_INGOT));
            FakePlayer courier = player(home.add(0, 0, 3), "MandomCourier", false);
            at(CUT, () -> {
                user.containerMenu = ChestMenu.threeRows(1, user.getInventory(), container(chest));
                user.containerMenu.clicked(0, 0, ClickType.SWAP, user);
            });
            at(CUT + 1, () -> {
                user.containerMenu.clicked(1, 1, ClickType.SWAP, user);
                user.closeContainer();
            });
            // No menu link for this withdrawal. The two changes have to be paired before the holder leaves.
            at(CAST - 1, () -> courier.getInventory().setItem(0, container(other).removeItem(0, 1)));
            at(CAST, () -> {
                jump(courier, home.add(FAR, 0, 0));
                helper.assertTrue(container(chest).isEmpty() && user.getInventory().countItem(Items.DIAMOND) == 3
                                && user.getInventory().countItem(Items.EMERALD) == 2
                                && container(other).isEmpty() && courier.getInventory().countItem(Items.GOLD_INGOT) == 1,
                        "setup: the stacks did not leave the chests");
                rewind(user);
                helper.assertTrue(onlyStack(user.getInventory(), 0, Items.DIAMOND, 3)
                                && onlyStack(container(chest), 1, Items.EMERALD, 2),
                        "Withdrawals on opposite sides of the cutoff did not split between inventory and chest");
                helper.assertTrue(container(other).isEmpty() && onlyStack(courier.getInventory(), 0, Items.GOLD_INGOT, 1),
                        "The chest gave back a stack that its holder took out of reach");
                helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(8),
                        drop -> drop.getItem().is(Items.GOLD_INGOT) || drop.getItem().is(Items.DIAMOND)
                                || drop.getItem().is(Items.EMERALD)).isEmpty(), "A withdrawn stack also dropped");
                finish();
            });
        }

        private void inbound() {
            Vec3 outside = home.add(FAR, 0, 0);
            Vec3 atCut = outside.add(0, 0, 1);
            Vec3 margin = home.add(280, 0, 0);
            Vec3 inside = home.add(159, 0, 0);
            chunks.hold(margin);
            chunks.hold(outside);
            chunks.hold(atCut);
            chunks.hold(inside);
            CountingCow cow = new CountingCow(level);
            actors.add(cow);
            cow.setNoAi(true);
            cow.setInvulnerable(true);
            cow.setNoGravity(true);
            cow.setPersistenceRequired();
            cow.setPos(outside);
            helper.assertTrue(level.addFreshEntity(cow), "setup: could not add the cow");
            at(CUT, () -> {
                cow.setPos(atCut);
                cow.setHealth(7);
                cow.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.APPLE));
            });
            at(CUT + 1, () -> {
                cow.setPos(outside);
                cow.setHealth(4);
                cow.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            });
            at(41, () -> cow.saves = 0);
            at(101, () -> {
                int saves = cow.saves;
                cow.saves = 0;
                cow.setPos(margin);
                at(131, () -> {
                    helper.assertTrue(cow.saves >= 30, "The 280-block boundary missed full samples: " + cow.saves);
                    cow.setPos(inside);
                });
                at(CAST, () -> {
                    helper.assertTrue(level.getEntity(cow.getUUID()) == cow && cow.position().equals(inside),
                            "setup: cow did not enter the rewind radius");
                    rewind(user);
                    helper.assertTrue(level.getEntity(cow.getUUID()) == cow && cow.position().equals(atCut)
                                    && cow.getHealth() == 7 && cow.getMainHandItem().is(Items.APPLE),
                            "Inbound cow missed its distant sample: " + cow.position() + ", health " + cow.getHealth()
                                    + ", hand " + cow.getMainHandItem());
                    helper.assertTrue(saves >= 3 && saves < 30, "Idle distant cow saved " + saves + " times in 60 ticks");
                    finish();
                });
            });
        }

        private static boolean onlyStack(Container holder, int slot, Item item, int count) {
            for (int i = 0; i < holder.getContainerSize(); i++) {
                ItemStack stack = holder.getItem(i);
                if (i == slot ? !stack.is(item) || stack.getCount() != count : !stack.isEmpty()) return false;
            }
            return true;
        }

        private void finish() {
            close();
            helper.succeed();
        }

        private void close() {
            for (Entity actor : actors) {
                if (actor instanceof FakePlayer player && player.containerMenu != player.inventoryMenu) {
                    player.closeContainer();
                }
                actor.discard();
            }
            for (BlockPos pos : blocks) {
                if (level.getBlockEntity(pos) instanceof Container holder) holder.clearContent();
                level.removeBlock(pos, false);
            }
            chunks.release();
            MandomRewindService.clear(level.getServer());
        }
    }

    private static final class CountingChest extends ChestBlockEntity {
        private int saves;

        private CountingChest(BlockPos pos) {
            super(pos, Blocks.CHEST.defaultBlockState());
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            saves++;
            super.saveAdditional(tag, registries);
        }
    }

    private static final class CountingCow extends Cow {
        private int saves;

        private CountingCow(ServerLevel level) {
            super(EntityType.COW, level);
        }

        @Override
        public CompoundTag saveWithoutId(CompoundTag tag) {
            saves++;
            return super.saveWithoutId(tag);
        }
    }
}
