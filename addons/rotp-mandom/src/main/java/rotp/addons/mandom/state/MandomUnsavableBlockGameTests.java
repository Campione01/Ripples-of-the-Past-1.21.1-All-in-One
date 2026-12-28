package rotp.addons.mandom.state;

import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.slf4j.LoggerFactory;
import rotp.addons.mandom.MandomAddon;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.util.mod.LogOnce;

/**
 * A block entity whose own mod cannot write it goes back with everything around it all the same, by what can be seen of it
 * from outside. What passed between it and a person exists once, and the log names its type once. A block that another
 * rewind wrote in silence goes back too.
 */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomUnsavableBlockGameTests {
    private MandomUnsavableBlockGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_unsavable_chest", timeoutTicks = 320)
    public static void aChestThatCannotBeSavedGoesBackWithTheRest(GameTestHelper helper) {
        start(helper);
    }

    /** Stands for another mod's container with a fault of its own. */
    private static final class FaultyChest extends ChestBlockEntity {
        FaultyChest(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            throw new IllegalStateException("this chest cannot be written");
        }
    }

    private static void start(GameTestHelper helper) {
        if (helper.getLevel().getGameTime() % 20L != 0) {
            helper.runAfterDelay(1, () -> start(helper));
            return;
        }
        Scene scene = new Scene(helper);
        scene.after(20, scene::prepare);
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos chest;
        private final BlockPos other;
        private final BlockPos silent;
        private final Vec3 home;
        private final Warnings warnings = new Warnings();
        private FakePlayer user;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            chest = helper.absolutePos(new BlockPos(3, 2, 1));
            other = helper.absolutePos(new BlockPos(1, 2, 4));
            silent = other.above();
            home = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        }

        void after(int ticks, Runnable action) {
            helper.runAfterDelay(ticks, () -> {
                try {
                    action.run();
                }
                catch (RuntimeException | Error failure) {
                    close();
                    throw failure;
                }
            });
        }

        private void prepare() {
            MandomRewindService.clear(level.getServer());
            for (BlockPos floor : BlockPos.betweenClosed(chest.offset(-2, -1, -2), chest.offset(2, -1, 2))) {
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            }
            BlockState state = Blocks.CHEST.defaultBlockState();
            level.setBlockAndUpdate(chest, state);
            FaultyChest faulty = new FaultyChest(chest, state);
            faulty.setItem(0, new ItemStack(Items.DIAMOND));
            level.setBlockEntity(faulty);
            user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomUnsavable"));
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(home);
            level.addNewPlayer(user);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(user), "setup: the user has no Mandom");
            user.getInventory().setItem(0, new ItemStack(Items.EMERALD));
            after(70, this::change);
        }

        // Inside the six seconds. The emerald goes in by no way a hook sees, as in a container of another mod.
        private void change() {
            Container live = (Container) level.getBlockEntity(chest);
            live.setItem(1, user.getInventory().removeItem(0, 1));
            level.setBlockAndUpdate(other, Blocks.GOLD_BLOCK.defaultBlockState());
            helper.assertTrue(SilentBlocks.set(level, silent, Blocks.GOLD_BLOCK.defaultBlockState()),
                    "setup: the silent write changed nothing");
            user.setPos(home.add(0, 0, 3));
            after(80, this::rewind);
        }

        private void rewind() {
            var result = MandomRewindService.rewind(level, user, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS,
                    "One chest with a fault of its own refused the whole rewind: " + result);
            helper.assertTrue(level.getBlockState(other).isAir() && level.getBlockState(silent).isAir()
                            && user.position().distanceToSqr(home) < 1.0E-4D,
                    "The other blocks and the user did not go back: " + level.getBlockState(other) + ", "
                            + level.getBlockState(silent) + ", " + user.position());
            assertWhere(Items.DIAMOND, 0, 1);
            assertWhere(Items.EMERALD, 1, 0);
            List<String> named = warnings.naming("minecraft:chest");
            helper.assertTrue(named.size() == 1, "The log must name the block's type once: " + named);
            close();
            helper.succeed();
        }

        private void assertWhere(Item item, int withTheUser, int inTheChest) {
            int held = user.getInventory().countItem(item);
            int stored = level.getBlockEntity(chest) instanceof Container live ? live.countItem(item) : 0;
            int loose = onGround(item);
            helper.assertTrue(held == withTheUser && stored == inTheChest && loose == 0, item + " is not where it was, once: held "
                    + held + ", in the chest " + stored + ", loose " + loose);
        }

        private int onGround(Item item) {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(6.0), drop -> drop.getItem().is(item))
                    .stream().mapToInt(drop -> drop.getItem().getCount()).sum();
        }

        private void close() {
            warnings.close();
            if (user != null) {
                user.discard();
            }
            level.removeBlockEntity(chest);
            level.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
            level.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(6.0)).forEach(ItemEntity::discard);
            MandomRewindService.clear(level.getServer());
        }
    }

    /** What the core says of blocks it copies while this is open; what it said before may be said again. */
    private static final class Warnings {
        private final List<String> lines = Collections.synchronizedList(new ArrayList<>());
        private final Logger logger = (Logger) LogManager.getLogger(BlockCopies.class);
        private final AbstractAppender appender = new AbstractAppender("mandom-unsavable-" + UUID.randomUUID(), null, null, true,
                Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                lines.add(event.getMessage().getFormattedMessage());
            }
        };

        Warnings() {
            LogOnce.forget(LoggerFactory.getLogger(BlockCopies.class));
            appender.start();
            logger.addAppender(appender);
        }

        List<String> naming(String text) {
            synchronized (lines) {
                return lines.stream().filter(line -> line.contains(text)).toList();
            }
        }

        void close() {
            logger.removeAppender(appender);
            appender.stop();
        }
    }
}
