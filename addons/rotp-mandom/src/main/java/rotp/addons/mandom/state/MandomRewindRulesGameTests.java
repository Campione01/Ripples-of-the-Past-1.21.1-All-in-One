package rotp.addons.mandom.state;

import java.lang.reflect.Field;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * R772 MIH-FRAME and rules G1-G3: while the level's time runs m = 4 times faster the world goes back 6 / m seconds
 * and the Mandom user 6 seconds of his own time; a time stop begun after the world's point ends and the entity it
 * froze is put back and released; an older stop goes on and its frozen entity stays where it froze; the day time
 * stays where the acceleration has it. Entity positions encode the game time they were sampled at.
 */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomRewindRulesGameTests {
    private static final float WORLD_RATE = 4.0F;
    private static final double STEP = 0.02D;
    private static final int REWIND_AT = 140;
    private static volatile ServerLevel acceleratedLevel;
    /** Exempt from Mandom's rewinds, and from no other. */
    private static volatile Cow exemptStopper;
    private static boolean rateRegistered;
    private static int nextStopId = -7_720_000;

    private MandomRewindRulesGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_personal_rate_change", timeoutTicks = 200)
    public static void aRateChangeBeforeCaptureDoesNotRetimeThePreviousInterval(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MandomRewindService.clear(level.getServer());
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomClock"));
        Vec3 start = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        long first = level.getGameTime();
        try {
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(start);
            level.addNewPlayer(user);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(user), "setup: the user has no Mandom");
        }
        catch (RuntimeException | Error failure) {
            user.discard();
            MandomRewindService.clear(level.getServer());
            throw failure;
        }
        helper.runAfterDelay(20, () -> user.setPos(start.add(1, 0, 0)));
        helper.runAfterDelay(REWIND_AT, () -> {
            try {
                helper.assertTrue(level.getGameTime() == first + REWIND_AT
                                && MandomRewindService.ownTimeRate(user) == 1.0D,
                        "setup: expected normal time on tick 140");
                // Seed only this journal. Registering a time provider would affect later batches.
                Object journal = ((MandomJournalHolder) level).rotpMandom$journal();
                Field entities = journal.getClass().getDeclaredField("entities");
                entities.setAccessible(true);
                Object timeline = ((Map<?, ?>) entities.get(journal)).get(user.getUUID());
                Field rate = timeline.getClass().getDeclaredField("ownRate");
                rate.setAccessible(true);
                rate.setDouble(timeline, 0.5D);
                user.setPos(start.add(2, 0, 0));
                var result = MandomRewindService.rewind(level, user, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                // At 139.5 personal ticks the last sample before the cutoff is tick 19, just before the move.
                helper.assertTrue(user.position().distanceToSqr(start) < 1.0E-8D,
                        "The new rate was applied before capture: expected tick 19, got " + user.position());
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError("setup: could not set the last recorded rate", exception);
            }
            finally {
                user.discard();
                MandomRewindService.clear(level.getServer());
            }
            helper.succeed();
        });
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_rewind_rules", timeoutTicks = 240)
    public static void duringAnAccelerationTheWorldGoesBackSixSecondsOverMTheUserSixOfHisOwnAndLaterStopsEnd(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        if (level.getGameTime() % 20L != 0L) {
            helper.runAfterDelay(1, () ->
                    duringAnAccelerationTheWorldGoesBackSixSecondsOverMTheUserSixOfHisOwnAndLaterStopsEnd(helper));
            return;
        }
        registerRate();
        Scene scene = new Scene(helper, level.getGameTime());
        try {
            scene.setUp();
            scene.step();
        }
        catch (RuntimeException | Error exception) {
            scene.close();
            throw exception;
        }
    }

    // Tick labels are local to the scene, aligned to the service's actual 20-tick sample grid.
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_placement_cutoff", timeoutTicks = 240)
    public static void placementBetweenSampleAndCutoffConservesOneBlock(GameTestHelper helper) {
        startConservation(helper, Transfer.PLACE);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_open_chest", timeoutTicks = 240)
    public static void depositThroughAnOlderOpenChestConservesOneItem(GameTestHelper helper) {
        startConservation(helper, Transfer.CHEST);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_cart_chest", timeoutTicks = 240)
    public static void chestMinecartDepositConservesOneItem(GameTestHelper helper) {
        startConservation(helper, Transfer.CART);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_donkey_chest", timeoutTicks = 240)
    public static void donkeyChestDepositConservesOneItem(GameTestHelper helper) {
        startConservation(helper, Transfer.DONKEY);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_hopper_pickup", timeoutTicks = 240)
    public static void hopperPickupConservesOneLooseItem(GameTestHelper helper) {
        startConservation(helper, Transfer.HOPPER);
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_separate_casts", timeoutTicks = 240)
    public static void firstCastPreservesDistantMandomBlockHistory(GameTestHelper helper) {
        startConservation(helper, Transfer.DISTANT);
    }

    private enum Transfer { PLACE, CHEST, CART, DONKEY, HOPPER, DISTANT }

    private static void startConservation(GameTestHelper helper, Transfer transfer) {
        if (helper.getLevel().getGameTime() % 20L != 0) {
            helper.runAfterDelay(1, () -> startConservation(helper, transfer));
            return;
        }
        Conservation scene = new Conservation(helper, transfer);
        scene.at(80, scene::prepare);
    }

    private static final class Conservation {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final long origin;
        private final Transfer transfer;
        private final BlockPos target;
        private final HeldChunks chunks;
        private final Item item;
        private FakePlayer user;
        private FakePlayer other;
        private BlockPos distant;
        private Entity carrier;
        private ItemEntity loose;

        private Conservation(GameTestHelper helper, Transfer transfer) {
            this.helper = helper;
            this.transfer = transfer;
            level = helper.getLevel();
            origin = level.getGameTime() - 80;
            target = helper.absolutePos(new BlockPos(3, 2, 1));
            chunks = new HeldChunks(level);
            item = transfer == Transfer.PLACE ? Items.GOLD_BLOCK : Items.DIAMOND;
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

        private FakePlayer caster(Vec3 at, String name) {
            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            player.setNoGravity(true);
            player.setInvulnerable(true);
            player.setPos(at);
            level.addNewPlayer(player);
            PowerClass.STAND.attachGet(player).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(player), "setup: missing Mandom on " + name);
            return player;
        }

        private void prepare() {
            MandomRewindService.clear(level.getServer());
            user = caster(helper.absoluteVec(new Vec3(1.5, 2, 1.5)), "MandomFirst");
            if (transfer != Transfer.HOPPER && transfer != Transfer.DISTANT) {
                user.getInventory().setItem(0, new ItemStack(item));
            }
            switch (transfer) {
                case PLACE -> level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
                case CHEST -> {
                    level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
                    at(90, () -> {
                        // Run the real right-click event. FakePlayer.openMenu does not install a menu.
                        useOn(target);
                        user.containerMenu = ChestMenu.threeRows(1, user.getInventory(), container());
                    });
                }
                case CART -> {
                    carrier = new MinecartChest(level, target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
                    addCarrier();
                }
                case DONKEY -> {
                    Donkey donkey = EntityType.DONKEY.create(level);
                    donkey.setNoAi(true);
                    donkey.setPos(Vec3.atBottomCenterOf(target));
                    helper.assertTrue(donkey.getSlot(499).set(new ItemStack(Items.CHEST)), "setup: donkey chest");
                    carrier = donkey;
                    addCarrier();
                }
                case HOPPER -> {
                    level.setBlockAndUpdate(target, Blocks.HOPPER.defaultBlockState());
                    Vec3 point = Vec3.atCenterOf(target.above(3));
                    loose = new ItemEntity(level, point.x, point.y, point.z, new ItemStack(item));
                    loose.setNoGravity(true);
                    loose.setDeltaMovement(Vec3.ZERO);
                    loose.setNeverPickUp();
                    helper.assertTrue(level.addFreshEntity(loose), "setup: loose item missing");
                }
                case DISTANT -> {
                    distant = target.east(208);
                    Vec3 there = Vec3.atBottomCenterOf(distant.west(2));
                    chunks.hold(there);
                    chunks.hold(Vec3.atCenterOf(distant));
                    other = caster(there, "MandomSecond");
                    level.setBlockAndUpdate(distant, Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
                }
            }
            at(transfer == Transfer.PLACE ? 108 : 150, this::move);
        }

        private void addCarrier() {
            carrier.setNoGravity(true);
            carrier.setInvulnerable(true);
            helper.assertTrue(level.addFreshEntity(carrier), "setup: carrier missing");
        }

        private void useOn(BlockPos pos) {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
            user.gameMode.useItemOn(user, level, user.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }

        private Container container() {
            if (carrier == null) {
                return (Container) level.getBlockEntity(target);
            }
            Entity live = level.getEntity(carrier.getUUID());
            return live instanceof Donkey donkey ? donkey.getInventory() : (Container) live;
        }

        private void move() {
            switch (transfer) {
                case PLACE -> useOn(target.below());
                case CHEST, CART, DONKEY -> {
                    if (transfer == Transfer.CART) {
                        user.containerMenu = ChestMenu.threeRows(1, user.getInventory(), container());
                    }
                    if (transfer == Transfer.DONKEY) {
                        Donkey donkey = (Donkey) carrier;
                        user.containerMenu = new HorseInventoryMenu(1, user.getInventory(), container(), donkey,
                                donkey.getInventoryColumns());
                    }
                    // Swap hotbar slot zero into the first cargo slot. The horse's first two slots are equipment.
                    user.containerMenu.clicked(transfer == Transfer.DONKEY ? 2 : 0, 0, ClickType.SWAP, user);
                    user.closeContainer();
                }
                case HOPPER -> loose.setNoGravity(false);
                case DISTANT -> {
                    level.setBlockAndUpdate(target, Blocks.GOLD_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(distant, Blocks.GOLD_BLOCK.defaultBlockState());
                }
            }
            at(230, this::firstCast);
        }

        private void rewind(FakePlayer player) {
            var result = MandomRewindService.rewind(level, player, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "rewind failed: " + result);
        }

        private void firstCast() {
            if (transfer == Transfer.DISTANT) {
                helper.assertTrue(level.getBlockState(target).is(Blocks.GOLD_BLOCK)
                        && level.getBlockState(distant).is(Blocks.GOLD_BLOCK), "setup: both changes must exist");
                rewind(user);
                helper.assertTrue(level.getBlockState(target).is(Blocks.STONE)
                        && level.getBlockState(distant).is(Blocks.GOLD_BLOCK), "first cast did not stay local");
                // Advance the second cutoff past the consumed world sample, with both changes still in range in time.
                at(250, () -> {
                    rewind(other);
                    helper.assertTrue(level.getBlockState(distant).is(Blocks.STONE),
                            "Second Mandom cast left the distant block as " + level.getBlockState(distant));
                    finish();
                });
                return;
            }
            helper.assertTrue(user.getInventory().countItem(item) == 0 && stored() == 1 && onGround() == 0,
                    "setup: expected the only item at its destination before " + transfer);
            rewind(user);
            int inventory = user.getInventory().countItem(item);
            int destination = stored();
            int dropped = onGround();
            helper.assertTrue(inventory + destination + dropped == 1,
                    transfer + " expected 1 total, inventory=" + inventory + ", destination=" + destination
                            + ", loose=" + dropped);
            if (transfer == Transfer.CHEST || transfer == Transfer.CART) {
                // An untracked carrier keeps its cargo (the total still holds), so only the split tells it apart.
                helper.assertTrue(inventory == 1 && destination == 0,
                        transfer + " must give the deposited item back to the caster, inventory=" + inventory
                                + ", destination=" + destination);
            }
            finish();
        }

        private int stored() {
            if (transfer == Transfer.PLACE) {
                return level.getBlockState(target).is(Blocks.GOLD_BLOCK) ? 1 : 0;
            }
            return container().countItem(item);
        }

        private int onGround() {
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
            if (carrier != null) carrier.discard();
            if (loose != null && level.getEntity(loose.getUUID()) instanceof ItemEntity restored) restored.discard();
            if (distant != null) level.removeBlock(distant, false);
            chunks.release();
            MandomRewindService.clear(level.getServer());
        }
    }

    private static synchronized void registerRate() {
        if (!rateRegistered) {
            LevelTimeRates.register(
                    MandomAddon.id("gametest_world_rate"),
                    (level, channel) -> channel == LevelTimeRates.Channel.TIME
                                    && level == acceleratedLevel
                            ? WORLD_RATE
                            : LevelTimeRates.NO_RATE);
            TimeImmunities.register(
                    MandomAddon.id("gametest_exempt_stopper"),
                    (entity, question, point, rewinder) -> entity == exemptStopper
                            && question == TimeImmunities.Question.EXEMPT_FROM_REWIND
                            && rewinder.source().equals(MandomAddon.id("time_rewind")));
            rateRegistered = true;
        }
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final long t0;
        private final TimeStopState state;
        private final int oldStop = nextStopId--;
        private final int newStop = nextStopId--;
        private final int exemptStop = nextStopId--;
        private final HeldChunks chunks;
        private FakePlayer user;
        private Cow world;
        private Cow heldByOld;
        private Cow frozenByNew;
        private Cow heldByExempt;
        private Vec3 userBase;
        private Vec3 worldBase;
        private Vec3 oldBase;
        private Vec3 newBase;

        private Scene(GameTestHelper helper, long t0) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.t0 = t0;
            this.state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            this.chunks = new HeldChunks(level);
        }

        private void setUp() {
            MandomRewindService.clear(level.getServer());
            acceleratedLevel = level;
            userBase = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
            user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomRewindRules"));
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(userBase);
            level.addNewPlayer(user);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(user), "setup: the user has no Mandom");
            worldBase = userBase.add(2.0D, 0.0D, 0.0D);
            oldBase = userBase.add(-32.0D, 0.0D, 0.0D);
            newBase = userBase.add(32.0D, 0.0D, 0.0D);
            world = cow(worldBase);
            heldByOld = cow(oldBase);
            frozenByNew = cow(newBase);
            Vec3 exemptBase = userBase.add(0.0D, 0.0D, -32.0D);
            heldByExempt = cow(exemptBase);
            exemptStopper = cow(exemptBase.add(0.0D, 2.0D, 0.0D));
        }

        private Cow cow(Vec3 pos) {
            chunks.hold(pos);
            helper.assertTrue(level.hasChunkAt(BlockPos.containing(pos)),
                    "setup: the chunk at " + pos + " is not loaded");
            Cow cow = EntityType.COW.create(level);
            helper.assertTrue(cow != null, "setup: could not create a cow");
            cow.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
            cow.setNoGravity(true);
            cow.setInvulnerable(true);
            cow.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0D);
            helper.assertTrue(level.addFreshEntity(cow), "setup: could not add a cow");
            return cow;
        }

        private void step() {
            long dt = level.getGameTime() - t0;
            user.setPos(userBase.add(0.0D, 0.0D, dt * STEP));
            world.setPos(worldBase.add(dt * STEP, 0.0D, 0.0D));
            if (dt == REWIND_AT - 20) {
                level.setDayTime(level.getDayTime() + 1000L);
            }
            if (dt >= REWIND_AT) {
                try {
                    rewindAndVerify(dt);
                }
                finally {
                    close();
                }
                return;
            }
            helper.runAfterDelay(1, () -> {
                try {
                    step();
                }
                catch (RuntimeException | Error exception) {
                    close();
                    throw exception;
                }
            });
        }

        private void rewindAndVerify(long dt) {
            helper.assertTrue(dt == REWIND_AT, "The scene missed its rewind tick: " + dt);
            // The world's point is 6 / 4 s = 30 ticks back. The old stop is a held one begun 60 ticks ago, before
            // the point, whose elapsed ticks are its opening's 35 short of that; the new one began 10 ticks ago.
            Vec3 heldAt = oldBase.add(0.0D, 0.0D, 2.0D);
            heldByOld.setPos(heldAt);
            frozenByNew.setPos(newBase.add(0.0D, 0.0D, 2.0D));
            Vec3 leftAt = heldByExempt.position().add(0.0D, 0.0D, 2.0D);
            heldByExempt.setPos(leftAt);
            putStop(oldStop, heldByOld, -1, 60, 60 - TimeStopAbility.TIME_STOP_OPENING_SETTLE_TICKS,
                    "mandom_rules_old");
            putStop(newStop, frozenByNew, -1, 10, 10, "mandom_rules_new");
            putStop(exemptStop, heldByExempt, exemptStopper.getId(), 10, 10, "mandom_rules_exempt");
            helper.assertTrue(state.shouldFreeze(heldByOld) && state.shouldFreeze(frozenByNew)
                            && !state.shouldFreeze(user) && !state.shouldFreeze(world),
                    "setup: the stops do not freeze just their cows");
            long dayTime = level.getDayTime();

            MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);

            double userBack = dt - (user.getZ() - userBase.z) / STEP;
            helper.assertTrue(Math.abs(userBack - 120.0D) < 1.0E-3D,
                    "The user did not go back 6 s of his own time (120 ticks at rate 1): " + userBack);
            double worldBack = dt - (world.getX() - worldBase.x) / STEP;
            helper.assertTrue(worldBack >= 30.0D - 1.0E-3D && worldBack <= 35.0D + 1.0E-3D,
                    "The world did not go back 6 / m s (30 ticks, sampled every 5): " + worldBack);
            helper.assertTrue(!heldByOld.isRemoved() && heldByOld.position().distanceToSqr(heldAt) < 1.0E-8D
                            && state.shouldFreeze(heldByOld) && state.getInstance(oldStop).isPresent(),
                    "An older stop did not go on with its frozen cow where it froze: " + heldByOld.position()
                            + ", removed " + heldByOld.isRemoved() + ", stop kept "
                            + state.getInstance(oldStop).isPresent() + ", frozen " + state.shouldFreeze(heldByOld));
            helper.assertTrue(state.getInstance(newStop).isEmpty(),
                    "A stop begun after the rewind's point did not end");
            helper.assertTrue(frozenByNew.position().distanceToSqr(newBase) < 1.0E-8D
                            && !state.shouldFreeze(frozenByNew) && !frozenByNew.isNoAi(),
                    "The cow of the ended stop was not put back and released: " + frozenByNew.position()
                            + ", NoAI " + frozenByNew.isNoAi());
            helper.assertTrue(state.getInstance(exemptStop).isPresent() && state.shouldFreeze(heldByExempt)
                            && heldByExempt.position().distanceToSqr(leftAt) < 1.0E-8D,
                    "The new stop of somebody exempt did not go on with its frozen cow where it froze: "
                            + heldByExempt.position() + ", stop kept " + state.getInstance(exemptStop).isPresent());
            helper.assertTrue(level.getDayTime() == dayTime,
                    "The rewind set the day time back during the acceleration: " + dayTime + " -> "
                            + level.getDayTime());
            helper.succeed();
        }

        // A stop starts with no elapsed ticks and a user-less one ends on its next tick, so each is put in place for
        // this tick's rewind with the start the core records at a commit and the elapsed ticks it would have by now.
        @SuppressWarnings("unchecked")
        private void putStop(int id, Cow cow, int stopper, int begunTicksAgo, int ticksPassed, String route) {
            ChunkPos center = new ChunkPos(cow.blockPosition());
            helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(id, 400, 400, center, 1, stopper, route)),
                    "setup: could not stop time");
            long started = level.getGameTime() - begunTicksAgo;
            try {
                Field instances = TimeStopState.class.getDeclaredField("instances");
                instances.setAccessible(true);
                ((Map<Integer, TimeStopState.Instance>) instances.get(state)).put(id, new TimeStopState.Instance(
                        id, 400, 400, center, 1, stopper, route, Optional.empty(), Optional.empty(), -1, -1,
                        false, false, 0.0F, ticksPassed));
                Field startTimes = TimeStopState.class.getDeclaredField("timeStopStartTimes");
                startTimes.setAccessible(true);
                ((Map<Integer, Long>) startTimes.get(state)).put(id, started);
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError("setup: could not set a stop's start and elapsed ticks", exception);
            }
            Optional<TimeStopState.Instance> put = state.getInstance(id);
            helper.assertTrue(put.map(TimeStopState.Instance::ticksPassed).orElse(-1) == ticksPassed
                            && put.map(state::getStartGameTime).orElse(Long.MIN_VALUE) == started,
                    "setup: the stop's start and elapsed ticks were not set");
        }

        private void close() {
            acceleratedLevel = null;
            state.removeInstance(oldStop);
            state.removeInstance(newStop);
            state.removeInstance(exemptStop);
            for (var entity : new net.minecraft.world.entity.Entity[] {user, world, heldByOld, frozenByNew,
                    heldByExempt, exemptStopper}) {
                if (entity != null) {
                    entity.discard();
                }
            }
            exemptStopper = null;
            MandomRewindService.clear(level.getServer());
            chunks.release();
        }
    }

    /**
     * The cows of the stops stand two chunks from the template's, which the framework does not hold and which may
     * still be loading when the test starts. The fixture holds each at the loaded level its own ticket gives, and the
     * game test server does not pace its ticks, so it waits in real time while the server thread runs chunk tasks.
     */
    static final class HeldChunks {
        // Distance 0 is the full-chunk level 33: loaded, as the border of the template's chunk was, not ticking.
        private static final int TICKET_DISTANCE = 0;
        private static final TicketType<UUID> TICKET =
                TicketType.create("rotp_mandom_gametest", Comparator.<UUID>naturalOrder());
        private static final long WAIT_NANOS = 30_000_000_000L;
        private static final long PAUSE_NANOS = 1_000_000L;
        private final ServerLevel level;
        private final UUID id = UUID.randomUUID();
        private final Set<ChunkPos> held = new LinkedHashSet<>();

        HeldChunks(ServerLevel level) {
            this.level = level;
        }

        void hold(Vec3 position) {
            BlockPos block = BlockPos.containing(position);
            ChunkPos chunk = new ChunkPos(block);
            ServerChunkCache cache = level.getChunkSource();
            if (held.add(chunk)) {
                cache.addRegionTicket(TICKET, chunk, TICKET_DISTANCE, id);
                level.getChunk(chunk.x, chunk.z);
            }
            long start = System.nanoTime();
            while (!level.hasChunkAt(block)) {
                long waited = System.nanoTime() - start;
                if (waited > WAIT_NANOS) {
                    throw new GameTestAssertException("setup: the held chunk " + chunk + " is not loaded after "
                            + waited / 1_000_000L + " ms");
                }
                if (!cache.pollTask()) {
                    LockSupport.parkNanos(PAUSE_NANOS);
                }
            }
        }

        void release() {
            for (ChunkPos chunk : held) {
                level.getChunkSource().removeRegionTicket(TICKET, chunk, TICKET_DISTANCE, id);
            }
            held.clear();
        }
    }
}
