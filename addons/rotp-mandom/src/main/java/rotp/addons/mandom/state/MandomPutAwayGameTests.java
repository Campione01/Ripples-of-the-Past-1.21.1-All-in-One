package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Whatever a player puts away inside the six seconds, on a stand, in a frame, on a lectern, on an animal, in their Stand's
 * hands, or as a boat, is with them once after a rewind and nowhere else. A crafter that stood open keeps what lay in it.
 */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomPutAwayGameTests {
    /** What the player carries at the sample, by hotbar slot. */
    private static final List<Item> CARRIED = List.of(Items.IRON_HELMET, Items.CLOCK, Items.WRITABLE_BOOK, Items.SADDLE,
            Items.OAK_BOAT, Items.IRON_INGOT);

    private MandomPutAwayGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_put_away", timeoutTicks = 260)
    public static void whatIsPutAwayIsBackOnce(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.after(20, scene::furnish);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_after_the_sample", timeoutTicks = 260)
    public static void whatAPacketDoesRightAfterTheSampleIsUndone(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.after(20, scene::waitForTheSample);
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos lectern;
        private final BlockPos crafter;
        private final BlockPos frameWall;
        private final BlockPos shore;
        private final FakePlayer user;
        private final List<Entity> fixtures = new ArrayList<>();
        private ArmorStand stand;
        private ItemFrame frame;
        private Pig pig;
        private StandEntity holder;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            lectern = helper.absolutePos(new BlockPos(1, 2, 5));
            crafter = helper.absolutePos(new BlockPos(6, 2, 3));
            frameWall = helper.absolutePos(new BlockPos(6, 2, 5));
            shore = helper.absolutePos(new BlockPos(3, 1, 4));
            MandomRewindService.clear(level.getServer());
            user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomPutsAway"));
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
            level.addNewPlayer(user);
            fixtures.add(user);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            for (BlockPos floor : BlockPos.betweenClosed(shore.offset(-1, 0, -1), shore.offset(1, 0, 1))) {
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            }
        }

        void after(int ticks, Runnable action) {
            helper.runAfterDelay(ticks, () -> guard(action));
        }

        private void guard(Runnable action) {
            try {
                action.run();
            }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        private void furnish() {
            for (int slot = 0; slot < CARRIED.size(); slot++) {
                user.getInventory().setItem(slot, new ItemStack(CARRIED.get(slot)));
            }
            level.setBlockAndUpdate(lectern.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(lectern, Blocks.LECTERN.defaultBlockState());
            level.setBlockAndUpdate(frameWall, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(crafter, Blocks.CRAFTER.defaultBlockState());
            Container crafting = (Container) level.getBlockEntity(crafter);
            crafting.setItem(0, new ItemStack(Items.EMERALD));
            user.containerMenu = ((MenuProvider) crafting).createMenu(1, user.getInventory(), user);

            stand = new ArmorStand(level, 0, 0, 0);
            stand.setPos(helper.absoluteVec(new Vec3(3.5, 2, 1.5)));
            frame = new ItemFrame(level, frameWall.south(), Direction.SOUTH);
            pig = EntityType.PIG.create(level);
            pig.setNoAi(true);
            pig.setPersistenceRequired();
            pig.setPos(helper.absoluteVec(new Vec3(5.5, 2, 1.5)));
            for (Entity entity : List.of(stand, frame, pig)) {
                entity.setNoGravity(true);
                entity.setInvulnerable(true);
                fixtures.add(entity);
                helper.assertTrue(level.addFreshEntity(entity), "setup: missing " + entity);
            }
            after(70, this::putAway);
        }

        private void putAway() {
            user.closeContainer();
            select(Items.IRON_HELMET);
            stand.interactAt(user, new Vec3(0, 1.7, 0), InteractionHand.MAIN_HAND);
            select(Items.CLOCK);
            user.interactOn(frame, InteractionHand.MAIN_HAND);
            select(Items.WRITABLE_BOOK);
            useOn(lectern);
            select(Items.SADDLE);
            user.interactOn(pig, InteractionHand.MAIN_HAND);
            select(Items.OAK_BOAT);
            user.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.upFromBottomCenterOf(shore, 1.0));
            user.gameMode.useItem(user, level, user.getMainHandItem(), InteractionHand.MAIN_HAND);
            StandPower power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(MandomAddon.MANDOM.get().summon(user, power), "setup: Mandom does not come out");
            holder = power.getSummonedStandEntity();
            select(Items.IRON_INGOT);
            holder.setItemInHand(InteractionHand.MAIN_HAND, user.getMainHandItem().split(1));
            assertPutAway();
            after(80, this::everythingIsBack);
        }

        private void assertPutAway() {
            helper.assertTrue(now(stand).getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                            && now(frame).getItem().is(Items.CLOCK) && book().is(Items.WRITABLE_BOOK) && now(pig).isSaddled()
                            && boats().size() == 1 && now(holder).getMainHandItem().is(Items.IRON_INGOT)
                            && user.getInventory().isEmpty(),
                    "setup: not everything was put away: " + whereabouts());
        }

        private void everythingIsBack() {
            assertPutAway();
            rewind();
            helper.assertTrue(now(stand).getItemBySlot(EquipmentSlot.HEAD).isEmpty() && now(frame).getItem().isEmpty()
                            && book().isEmpty() && !now(pig).isSaddled() && boats().isEmpty()
                            && level.getEntity(holder.getUUID()) == null,
                    "What was put away stayed where it was put: " + whereabouts());
            for (Item item : CARRIED) {
                helper.assertTrue(user.getInventory().countItem(item) == 1 && lying(item) == 0,
                        item + " is not with its owner once: " + whereabouts());
            }
            int inCrafter = ((Container) level.getBlockEntity(crafter)).countItem(Items.EMERALD);
            helper.assertTrue(inCrafter == 1 && user.getInventory().countItem(Items.EMERALD) == 0 && lying(Items.EMERALD) == 0,
                    "What lay in the open crafter must stay in it alone: " + inCrafter + ", " + whereabouts());
            close();
            helper.succeed();
        }

        private String whereabouts() {
            List<String> bag = user.getInventory().items.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::toString).toList();
            List<String> ground = drops().stream().map(drop -> drop.getItem().toString()).toList();
            return "stand " + now(stand).getItemBySlot(EquipmentSlot.HEAD) + ", frame " + now(frame).getItem() + ", lectern "
                    + book() + ", pig saddled " + now(pig).isSaddled() + ", boats " + boats().size() + ", Mandom "
                    + level.getEntity(holder.getUUID()) + ", bag " + bag + ", ground " + ground;
        }

        /** Whoever has this UUID now: a rewind may put a new object in its place. */
        @SuppressWarnings("unchecked")
        private <T extends Entity> T now(T entity) {
            Entity live = level.getEntity(entity.getUUID());
            helper.assertTrue(live != null && live.getType() == entity.getType(), entity + " is gone");
            return (T) live;
        }

        // The level takes its sample at the end of a tick; what players send is carried out after that, in the same game time.
        private void waitForTheSample() {
            user.getInventory().setItem(0, new ItemStack(Items.GOLD_BLOCK));
            after(40, () -> {
                MinecraftServer server = level.getServer();
                long sampled = level.getGameTime();
                boolean[] placed = {false};
                server.tell(new TickTask(server.getTickCount() - 20, () -> guard(() -> {
                    useOn(shore);
                    placed[0] = level.getGameTime() == sampled && level.getBlockState(shore.above()).is(Blocks.GOLD_BLOCK)
                            && user.getInventory().isEmpty();
                })));
                after(MandomRollbackGate.REWIND_TICKS, () -> {
                    helper.assertTrue(placed[0], "setup: the block was not placed in the tick of the sample");
                    rewind();
                    int held = user.getInventory().countItem(Items.GOLD_BLOCK);
                    helper.assertTrue(level.getBlockState(shore.above()).isAir() && held == 1 && lying(Items.GOLD_BLOCK) == 0,
                            "A rewind to the tick before the block was placed left it there: "
                                    + level.getBlockState(shore.above()) + ", held " + held);
                    close();
                    helper.succeed();
                });
            });
        }

        private void select(Item item) {
            user.getInventory().selected = CARRIED.indexOf(item);
        }

        private void useOn(BlockPos pos) {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
            user.gameMode.useItemOn(user, level, user.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }

        private void rewind() {
            MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
        }

        private ItemStack book() {
            return level.getBlockEntity(lectern) instanceof LecternBlockEntity holder ? holder.getBook() : ItemStack.EMPTY;
        }

        private AABB around() {
            return new AABB(shore).inflate(8.0);
        }

        private List<Boat> boats() {
            return level.getEntitiesOfClass(Boat.class, around());
        }

        private List<ItemEntity> drops() {
            return level.getEntitiesOfClass(ItemEntity.class, around());
        }

        private int lying(Item item) {
            return drops().stream().filter(drop -> drop.getItem().is(item)).mapToInt(drop -> drop.getItem().getCount()).sum();
        }

        private void close() {
            if (holder != null) {
                holder.discard();
            }
            boats().forEach(Entity::discard);
            for (Entity fixture : fixtures) {
                Entity now = level.getEntity(fixture.getUUID());
                (now != null ? now : fixture).discard();
            }
            for (BlockPos holder : List.of(lectern, crafter, shore.above())) {
                level.removeBlockEntity(holder);
                level.setBlockAndUpdate(holder, Blocks.AIR.defaultBlockState());
            }
            drops().forEach(Entity::discard);
            MandomRewindService.clear(level.getServer());
        }
    }
}
