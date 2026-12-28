package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.PowerClass;

/**
 * A place that another ability has written since the point of the rewind, and that stands by a rule of that ability: the
 * rewind leaves every block and creature of the write as they are now, and whoever has taken something out of its chest
 * keeps it. The undo of the write afterwards breaks up nothing the write had brought back.
 */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomHeldPlaceGameTests {
    private static final ResourceLocation SOURCE = MandomAddon.id("gametest_held_place");
    private static final int STORED = 9;
    private static final int TAKEN = 4;

    static {
        AreaHistory.hold(SOURCE, (write, rewinder) -> true);
    }

    private MandomHeldPlaceGameTests() {}

    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = "mandom_held_place", timeoutTicks = 600)
    public static void aPlaceThatStandsStaysAsItIsAndNothingOfItIsLost(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        helper.startSequence()
                .thenWaitUntil(scene::assertLoaded)
                .thenExecute(scene::noteAndChange)
                .thenExecuteAfter(MandomRollbackGate.REWIND_TICKS + 5, scene::writeBack)
                // Mandom looks at the world before the write of a tick is made, so it knows the chest one tick later
                .thenExecuteAfter(3, scene::takeSome)
                .thenExecuteAfter(4, scene::rewind)
                .thenExecuteAfter(1, scene::assertUndone)
                .thenSucceed();
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final MinecraftServer server;
        private final AreaShape place;
        private final BlockPos pillar;
        private final BlockPos later;
        private final BlockPos chest;
        private final BlockPos beside;
        private final UUID note = UUID.randomUUID();
        private final UUID write = UUID.randomUUID();
        private final List<UUID> entities = new ArrayList<>();
        private FakePlayer user;
        private FakePlayer taker;
        private UUID noted;
        private AreaWritten written;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            server = level.getServer();
            place = AreaShape.around(helper.absolutePos(new BlockPos(3, 3, 3)), 2);
            pillar = helper.absolutePos(new BlockPos(3, 2, 2));
            later = helper.absolutePos(new BlockPos(3, 2, 4));
            chest = helper.absolutePos(new BlockPos(4, 2, 3));
            beside = helper.absolutePos(new BlockPos(7, 2, 3));
            helper.testInfo.addListener(this);
        }

        private void assertLoaded() {
            helper.assertTrue(place.chunksWithEdge().stream().allMatch(chunk ->
                    level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null && level.areEntitiesLoaded(chunk.toLong())),
                    "setup: the place is not loaded");
        }

        private void noteAndChange() {
            MandomRewindService.clear(server);
            // a player: the Stand of any other user is noticed once a second only, and the history begins as late
            user = player("MandomHeldUser", 1.5D, 0.5D);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(user), "setup: the user has no Mandom");
            taker = player("MandomHeldTaker", 0.5D, 3.5D);

            set(pillar, Blocks.STONE);
            set(chest, Blocks.CHEST);
            stored().setItem(0, new ItemStack(Items.DIAMOND, STORED));
            Cow gone = cow(2.5D, 3.5D);
            noted = gone.getUUID();
            AreaRefusal refusal = AreaHistory.note(level, place, label(note));
            helper.assertTrue(refusal == AreaRefusal.NONE, "setup: the place was not noted: " + refusal);

            set(pillar, Blocks.AIR);
            set(later, Blocks.GOLD_BLOCK);
            stored().clearContent();
            set(chest, Blocks.AIR);
            gone.remove(Entity.RemovalReason.KILLED);
        }

        private void writeBack() {
            write(AreaHistory.planNote(server, note, AreaRules.NONE), write);
        }

        private void takeSome() {
            helper.assertTrue(written != null && written.written(), "setup: the place was not written back: " + written);
            assertAsWritten("setup: after the write", STORED, 0);
            taker.getInventory().add(stored().removeItem(0, TAKEN));
            set(beside, Blocks.GOLD_BLOCK);
        }

        private void rewind() {
            var result = MandomRewindService.rewind(level, user, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
            helper.assertTrue(level.getBlockState(beside).isAir(),
                    "A block of nobody's place did not go back: " + level.getBlockState(beside));
            assertAsWritten("After the rewind", STORED - TAKEN, TAKEN);
            write(AreaHistory.planUndo(server, write, AreaRules.NONE), UUID.randomUUID());
        }

        private void assertUndone() {
            helper.assertTrue(written != null && written.written(), "The write could not be undone: " + written);
            helper.assertTrue(level.getBlockState(pillar).is(Blocks.STONE) && level.getBlockState(later).is(Blocks.GOLD_BLOCK),
                    "The undo does not just give back what the write took: " + level.getBlockState(pillar) + ", "
                            + level.getBlockState(later));
        }

        private void write(AreaPlan plan, UUID id) {
            written = null;
            helper.assertTrue(WorldHistory.runAtSafePoint(server, () -> written = plan.write(label(id))),
                    "setup: no write is possible now");
        }

        private void assertAsWritten(String when, int inTheChest, int withTheTaker) {
            helper.assertTrue(level.getBlockState(pillar).is(Blocks.STONE) && level.getBlockState(later).isAir()
                            && level.getEntity(noted) != null,
                    when + " the place is not as the write has made it: " + level.getBlockState(pillar) + ", "
                            + level.getBlockState(later) + ", the cow " + level.getEntity(noted));
            int lying = level.getEntitiesOfClass(ItemEntity.class, place.bounds().inflate(8.0D),
                    drop -> drop.getItem().is(Items.DIAMOND)).stream().mapToInt(drop -> drop.getItem().getCount()).sum();
            helper.assertTrue(stored().countItem(Items.DIAMOND) == inTheChest
                            && taker.getInventory().countItem(Items.DIAMOND) == withTheTaker && lying == 0,
                    when + " of " + STORED + " diamonds " + stored().countItem(Items.DIAMOND) + " are in the chest, "
                            + taker.getInventory().countItem(Items.DIAMOND) + " with whoever took some, " + lying + " lie there");
        }

        private static AreaLabel label(UUID id) {
            return new AreaLabel(id, SOURCE, null, new CompoundTag());
        }

        private Container stored() {
            helper.assertTrue(level.getBlockEntity(chest) instanceof Container,
                    "There is no chest: " + level.getBlockState(chest));
            return (Container) level.getBlockEntity(chest);
        }

        private void set(BlockPos pos, Block block) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }

        private FakePlayer player(String name, double x, double z) {
            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            player.setNoGravity(true);
            player.setInvulnerable(true);
            player.setPos(helper.absoluteVec(new Vec3(x, 2.0D, z)));
            level.addNewPlayer(player);
            entities.add(player.getUUID());
            return player;
        }

        private Cow cow(double x, double z) {
            Cow cow = EntityType.COW.create(level);
            helper.assertTrue(cow != null, "setup: could not create a cow");
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.setPersistenceRequired();
            cow.setPos(helper.absoluteVec(new Vec3(x, 2.0D, z)));
            helper.assertTrue(level.addFreshEntity(cow), "setup: could not add a cow");
            entities.add(cow.getUUID());
            return cow;
        }

        private void close() {
            MandomRewindService.clear(server);
            AreaHistory.forgetNote(server, note);
            AreaHistory.forgetWrite(server, write);
            for (UUID id : entities) {
                Entity live = level.getEntity(id);
                if (live != null) {
                    live.discard();
                }
            }
            level.removeBlockEntity(chest);
            for (BlockPos pos : List.of(pillar, later, chest, beside)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        @Override
        public void testStructureLoaded(GameTestInfo test) {}

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
