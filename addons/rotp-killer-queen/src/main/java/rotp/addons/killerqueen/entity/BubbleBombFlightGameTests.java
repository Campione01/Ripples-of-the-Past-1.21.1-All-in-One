package rotp.addons.killerqueen.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenChunkTickets;
import rotp.addons.killerqueen.KillerQueenConfig;
import rotp.addons.killerqueen.KillerQueenGameTests;
import rotp.addons.killerqueen.state.KillerQueenStateService;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(KillerQueenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BubbleBombFlightGameTests {
    private static final Vec3 FAST_MOTION = new Vec3(4.0D, 0.0D, 0.0D);
    private static final Vec3 FLUID_MOTION = new Vec3(2.0D, 0.0D, 0.0D);
    private static final double POSITION_TOLERANCE_SQUARED = 1.0E-6D;

    private BubbleBombFlightGameTests() {}

    @GameTest(template = "empty", batch = "kqBubblePathDrops", timeoutTicks = 20)
    public static void bubbleBreaksStoneAndDirtInOneFlightStepAndDropsItems(GameTestHelper helper) {
        Flight fixture = new Flight(helper, "kq-bubble-drops");
        fixture.setPathBreaking(true);
        BlockPos stone = fixture.place(1, Blocks.STONE);
        BlockPos dirt = fixture.place(2, Blocks.DIRT);
        fixture.launch(FAST_MOTION);
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(fixture.level.getBlockState(stone).isAir(), "The first flight step left stone intact");
            helper.assertTrue(fixture.level.getBlockState(dirt).isAir(), "The first flight step left dirt intact");
            fixture.assertDrop(stone, Items.COBBLESTONE);
            fixture.assertDrop(dirt, Items.DIRT);
            fixture.assertInFlight(1, FAST_MOTION);
        });
        helper.runAfterDelay(2, () -> {
            fixture.assertInFlight(2, FAST_MOTION);
            fixture.succeed();
        });
    }

    @GameTest(template = "empty", batch = "kqBubblePathObsidian", timeoutTicks = 20)
    public static void bubbleBreaksStoneBeforeDetonatingOnceAtObsidian(GameTestHelper helper) {
        Flight fixture = new Flight(helper, "kq-bubble-hard");
        fixture.setPathBreaking(true);
        BlockPos stone = fixture.place(1, Blocks.STONE);
        BlockPos obsidian = fixture.place(2, Blocks.OBSIDIAN);
        BlockPos dirtBehind = fixture.place(3, Blocks.DIRT);
        fixture.launch(FAST_MOTION);
        helper.runAfterDelay(1, () -> {
            fixture.assertBlockDetonation(obsidian, Blocks.OBSIDIAN);
            helper.assertTrue(fixture.level.getBlockState(stone).isAir(), "Stone before the obsidian was not broken");
            helper.assertTrue(fixture.level.getBlockState(dirtBehind).is(Blocks.DIRT),
                    "The bubble hit dirt beyond the obsidian");
            fixture.succeed();
        });
    }

    @GameTest(template = "empty", batch = "kqBubblePathProtection", timeoutTicks = 20)
    public static void bubbleHonorsBreakEventCancellationForItsOwner(GameTestHelper helper) {
        Flight fixture = new Flight(helper, "kq-bubble-prot");
        fixture.setPathBreaking(true);
        BlockPos protectedStone = fixture.place(2, Blocks.STONE);
        List<Player> attempts = new ArrayList<>();
        fixture.protection = event -> {
            if (event.getLevel() == fixture.level && event.getPos().equals(protectedStone)) {
                attempts.add(event.getPlayer());
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, BlockEvent.BreakEvent.class, fixture.protection);
        fixture.launch(FAST_MOTION);
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(attempts.equals(List.of(fixture.owner)),
                    "Expected one BreakEvent for the owning player, observed " + attempts);
            fixture.assertBlockDetonation(protectedStone, Blocks.STONE);
            fixture.succeed();
        });
    }

    @GameTest(template = "empty", batch = "kqBubblePathDisabled", timeoutTicks = 20)
    public static void bubbleDetonatesAtIntactStoneWhenPathBreakingIsDisabled(GameTestHelper helper) {
        Flight fixture = new Flight(helper, "kq-bubble-off");
        fixture.setPathBreaking(false);
        BlockPos stone = fixture.place(2, Blocks.STONE);
        fixture.launch(FAST_MOTION);
        helper.runAfterDelay(1, () -> {
            fixture.assertBlockDetonation(stone, Blocks.STONE);
            helper.assertTrue(fixture.pathBreaking != null, "The server did not expose bubbleBomb.pathBreaksBlocks");
            fixture.succeed();
        });
    }

    @GameTest(template = "empty", batch = "kqBubbleFluidFlight", timeoutTicks = 20)
    public static void bubbleCrossesWaterAndLavaAtConstantVelocityWithoutIgniting(GameTestHelper helper) {
        Flight fixture = new Flight(helper, "kq-bubble-fluid");
        fixture.place(0, Blocks.WATER);
        fixture.place(2, Blocks.LAVA);
        fixture.launch(FLUID_MOTION);
        helper.runAfterDelay(1, () -> {
            fixture.assertInFlight(1, FLUID_MOTION);
            helper.assertTrue(fixture.level.getFluidState(fixture.bubble.blockPosition()).is(FluidTags.LAVA),
                    "Fixture did not put the bubble in lava for its next world tick");
        });
        helper.runAfterDelay(2, () -> {
            fixture.assertInFlight(2, FLUID_MOTION);
            helper.assertTrue(!fixture.bubble.isOnFire() && fixture.bubble.getRemainingFireTicks() <= 0,
                    "The bubble ignited while flying through lava");
            fixture.succeed();
        });
    }

    private static final class Flight implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos origin;
        private final Vec3 start;
        private final Map<BlockPos, BlockState> originalBlocks = new HashMap<>();
        private final List<ItemEntity> originalItems;
        private final List<Explosion> blasts = new ArrayList<>();
        private final Consumer<ExplosionEvent.Start> explosionListener = this::recordExplosion;
        private Consumer<BlockEvent.BreakEvent> protection;
        private ModConfigSpec.BooleanValue pathBreaking;
        private boolean previousPathBreaking;
        private boolean closed;
        private ServerPlayer owner;
        private BubbleBombEntity bubble;

        private Flight(GameTestHelper helper, String ownerName) {
            this.helper = helper;
            level = helper.getLevel();
            origin = helper.absolutePos(new BlockPos(1, 8, 1));
            start = Vec3.atLowerCornerOf(origin).add(0.5D, 0.25D, 0.5D);
            BlockPos ownerPos = origin.north(6);
            helper.testInfo.addListener(this);
            new KillerQueenChunkTickets(helper).hold(Vec3.atCenterOf(ownerPos), start.add(FAST_MOTION.scale(2)));
            originalItems = pathItems();
            owner = KillerQueenGameTests.makeCompatibleMockPlayer(helper, ownerName, ownerPos);
            owner.setGameMode(GameType.SURVIVAL);
            owner.setInvulnerable(true);
            owner.setNoGravity(true);
            StandPower power = StandPower.get(owner);
            helper.assertTrue(power != null, "Fixture owner has no Stand power");
            power.setStand(KillerQueenAddon.KILLER_QUEEN.get());
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ExplosionEvent.Start.class, explosionListener);
        }

        private BlockPos place(int blocksEast, Block block) {
            BlockPos pos = origin.east(blocksEast);
            originalBlocks.put(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            return pos;
        }

        private void setPathBreaking(boolean enabled) {
            // Keep this test source buildable against the baseline that lacks this key.
            Object value = KillerQueenConfig.SPEC.getValues().get(List.of("bubbleBomb", "pathBreaksBlocks"));
            if (value instanceof ModConfigSpec.BooleanValue setting) {
                previousPathBreaking = setting.get();
                pathBreaking = setting;
                setting.set(enabled);
            }
        }

        private void launch(Vec3 motion) {
            bubble = new BubbleBombEntity(owner, null, level);
            bubble.setPos(start.x, start.y, start.z);
            bubble.setDeltaMovement(motion);
            helper.assertTrue(!bubble.isRemoved() && level.addFreshEntity(bubble), "Could not spawn the bubble");
            helper.assertTrue(bubble.getOwner() == owner && level.getEntity(owner.getUUID()) == owner,
                    "Fixture bubble does not have a live owner in the server level");
        }

        private void assertInFlight(int tick, Vec3 motion) {
            helper.assertTrue(!bubble.isRemoved() && level.getEntity(bubble.getUUID()) == bubble,
                    "The bubble was removed at flight tick " + tick);
            helper.assertTrue(blasts.isEmpty(), "The bubble exploded at flight tick " + tick);
            Vec3 expected = start.add(motion.scale(tick));
            helper.assertTrue(bubble.tickCount == tick && bubble.position().distanceToSqr(expected)
                            < POSITION_TOLERANCE_SQUARED && bubble.getDeltaMovement().equals(motion),
                    "Expected the bubble at " + expected + " with motion " + motion + " on tick " + tick
                            + ", observed " + bubble.position() + " with motion " + bubble.getDeltaMovement()
                            + " on tick " + bubble.tickCount);
        }

        private void assertBlockDetonation(BlockPos block, Block kind) {
            helper.assertTrue(bubble.tickCount == 1 && bubble.isRemoved() && blasts.size() == 1,
                    "Expected removal and one explosion on the first flight tick, observed " + bubble.tickCount
                            + " ticks, removed=" + bubble.isRemoved() + ", blasts=" + blasts.size());
            Explosion blast = blasts.getFirst();
            Vec3 face = new Vec3(block.getX(), start.y, start.z);
            helper.assertTrue(blast.center().distanceToSqr(face) < POSITION_TOLERANCE_SQUARED,
                    "Expected the explosion at the impacted face " + face + ", observed " + blast.center());
            helper.assertTrue(blast.radius() == 2.0F && blast.getBlockInteraction() == Explosion.BlockInteraction.KEEP,
                    "Expected the bubble's radius-two block impact explosion without terrain destruction");
            helper.assertTrue(level.getBlockState(block).is(kind), "The impacted " + kind + " was destroyed");
        }

        private void assertDrop(BlockPos pos, Item item) {
            AABB nearestBlock = new AABB(pos).inflate(0.25D);
            helper.assertTrue(pathItems().stream().anyMatch(drop -> !originalItems.contains(drop)
                            && nearestBlock.intersects(drop.getBoundingBox()) && drop.getItem().is(item)),
                    "Expected a real " + item + " item drop at " + pos);
        }

        private List<ItemEntity> pathItems() {
            AABB path = new AABB(origin).expandTowards(FAST_MOTION).inflate(1.0D, 2.0D, 1.0D);
            return level.getEntitiesOfClass(ItemEntity.class, path);
        }

        private void recordExplosion(ExplosionEvent.Start event) {
            if (bubble != null && event.getLevel() == level && event.getExplosion().getDirectSourceEntity() == bubble) {
                blasts.add(event.getExplosion());
            }
        }

        private void succeed() {
            cleanup();
            helper.succeed();
        }

        @Override
        public void testStructureLoaded(GameTestInfo info) {}

        @Override
        public void testPassed(GameTestInfo info, GameTestRunner runner) {
            cleanup();
        }

        @Override
        public void testFailed(GameTestInfo info, GameTestRunner runner) {
            cleanup();
        }

        @Override
        public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo newInfo, GameTestRunner runner) {
            cleanup();
        }

        private void cleanup() {
            if (closed) {
                return;
            }
            closed = true;
            NeoForge.EVENT_BUS.unregister(explosionListener);
            if (protection != null) {
                NeoForge.EVENT_BUS.unregister(protection);
            }
            if (pathBreaking != null) {
                pathBreaking.set(previousPathBreaking);
            }
            if (bubble != null) {
                bubble.discard();
                pathItems().stream().filter(drop -> !originalItems.contains(drop)).forEach(ItemEntity::discard);
            }
            originalBlocks.forEach(level::setBlockAndUpdate);
            if (owner != null) {
                KillerQueenStateService.clearAll(owner);
                owner.connection.disconnect(Component.literal("Killer Queen bubble flight GameTest complete"));
            }
        }
    }
}
