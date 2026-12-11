package rotp.addons.scarymonsters.gametest;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryPoseStorageGameTests {
    private ScaryPoseStorageGameTests() {}

    @GameTest(template = "empty", batch = "scary_n2_storage", timeoutTicks = 3600 + GameTestChunkTickets.WAIT_TICKS)
    public static void unloadingTheChunkKeepsTheDinosaurAndItsSourcePaired(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "N2Storage");
            var type = CreatureOrders.type(ScaryMonstersAddon.id("pose_as_source"));
            h.assertTrue(type != null, "The chunk reload test needs the pose-as-source order");
            ChunkPos chunk = new ChunkPos(BlockPos.containing(f.at(256, 0, 256)));
            BlockPos pos = chunk.getBlockAt(8, BlockPos.containing(f.origin).getY(), 8);
            var initial = new GameTestChunkTickets(h).cover(pos);
            initial.whenTicking(() -> {}, later -> {
                f.level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
                var state = f.level.getBlockState(pos);
                var snapshot = ObjectSources.captureBlock(f.level, pos, state);
                ObjectSources.removeBlock(f.level, pos, state);
                var dino = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
                dino.initialize(ScaryDinosaurType.MEDIUM, DinosaurKinds.get(false, DinosaurKinds.id("table_ankylo")), 1, 1);
                dino.setPos(Vec3.atBottomCenterOf(pos));
                dino.setOwnerUuid(f.owner.getUUID());
                dino.setObjectSource(ObjectSources.BLOCK, snapshot);
                h.assertTrue(f.level.addFreshEntity(dino), "Could not add the storage fixture dinosaur");
                CreatureOrders.issue(f.owner, dino, type, OrderParam.mode("on_order"));
                h.assertTrue(CreatureDisguise.isHeld(dino), "The dinosaur did not hold its source before unload");
                ((ChestBlockEntity) f.level.getBlockEntity(pos)).setItem(3, new ItemStack(Items.GOLD_INGOT, 7));
                later.runAfterDelay(6, initial::release);
                later.startSequence().thenWaitUntil(waitFor(later, () -> !f.level.areEntitiesLoaded(chunk.toLong())
                        && f.level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null, "source chunk to unload"))
                        .thenExecute(() -> new GameTestChunkTickets(later).cover(pos).whenTicking(() -> {}, loaded -> {
                    loaded.startSequence().thenWaitUntil(waitFor(loaded, () -> f.level.areEntitiesLoaded(chunk.toLong()),
                            "reloaded entity data")).thenExecute(() -> {
                        var restored = f.level.getEntity(dino.getUUID());
                        loaded.assertTrue(restored instanceof ScaryDinosaurEntity value && value != dino
                                        && CreatureDisguise.isHeld(value),
                                "The reloaded chunk lost its held dinosaur or its hiding state: " + restored);
                        var chest = (ChestBlockEntity) f.level.getBlockEntity(pos);
                        loaded.assertTrue(chest != null && chest.getItem(3).is(Items.GOLD_INGOT)
                                && chest.getItem(3).getCount() == 7, "The reloaded source lost its current inventory");
                        restored.discard();
                        loaded.assertTrue(f.level.destroyBlock(pos, false) && f.level.getBlockState(pos).isAir(),
                                "The source remained protected after deleting its dinosaur");
                        loaded.succeed();
                    });
                }));
            });
        });
    }

    private static Runnable waitFor(GameTestHelper helper, BooleanSupplier condition, String what) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        return () -> {
            if (condition.getAsBoolean()) return;
            if (System.nanoTime() >= deadline) helper.fail("Timed out waiting for " + what);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
            helper.assertTrue(false, "Waiting for " + what);
        };
    }
}
