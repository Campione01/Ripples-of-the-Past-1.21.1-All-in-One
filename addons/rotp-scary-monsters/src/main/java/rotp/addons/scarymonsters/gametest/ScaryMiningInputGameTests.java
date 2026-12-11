package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryMiningInputGameTests {
    private ScaryMiningInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_t1_mining_input", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void dinosaurizedPickMinesTheAimedBlockFaster(GameTestHelper helper) {
        ScaryToolGameTests.run(helper, "Mining", f -> {
            var markedPick = new ItemStack(Items.IRON_PICKAXE);
            var plainPick = new ItemStack(Items.IRON_PICKAXE);
            ScaryToolGameTests.apply(f, markedPick);

            var plainMiner = f.player("T1PlainMiner", f.at(0, 0, 5));
            BlockHitResult markedHit = aimAtStone(f, f.owner, markedPick);
            BlockHitResult plainHit = aimAtStone(f, plainMiner, plainPick);
            List<Integer> markedCracks = observeCracks(plainMiner, f.owner, markedHit.getBlockPos());
            List<Integer> plainCracks = observeCracks(f.owner, plainMiner, plainHit.getBlockPos());

            sendAction(f.owner, markedHit, Action.START_DESTROY_BLOCK, 1);
            sendAction(plainMiner, plainHit, Action.START_DESTROY_BLOCK, 1);

            f.helper.runAfterDelay(4, () -> {
                // The server counts START as the first progress tick. Five ticks of stone mining give 6/10 or 8/10.
                f.helper.assertTrue(!plainCracks.isEmpty() && plainCracks.getLast() == 6
                                && !markedCracks.isEmpty() && markedCracks.getLast() == 8,
                        "Expected faster server mining cracks for the dinosaurized pick. Plain " + plainCracks
                                + ", dinosaurized " + markedCracks);
            });
            f.helper.runAfterDelay(6, () -> {
                sendAction(f.owner, markedHit, Action.STOP_DESTROY_BLOCK, 2);
                assertHarvested(f, markedHit.getBlockPos(), markedPick);
                f.helper.assertTrue(f.level.getBlockState(plainHit.getBlockPos()).is(Blocks.STONE),
                        "The plain pick's block disappeared before its STOP packet");
            });
            f.helper.runAfterDelay(8, () -> {
                sendAction(plainMiner, plainHit, Action.STOP_DESTROY_BLOCK, 2);
                assertHarvested(f, plainHit.getBlockPos(), plainPick);
                f.helper.succeed();
            });
        });
    }

    private static BlockHitResult aimAtStone(Fixture f, OnlinePlayer miner, ItemStack pick) {
        BlockPos feet = miner.blockPosition();
        BlockPos target = feet.offset(2, 1, 0);
        f.level.setBlockAndUpdate(feet.below(), Blocks.STONE.defaultBlockState());
        f.level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        miner.setItemInHand(InteractionHand.MAIN_HAND, pick);
        // Apply normal equipment changes for this server-only player and supply its grounded movement state.
        miner.doTick();
        miner.setOnGround(true);
        miner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target));
        BlockHitResult hit = (BlockHitResult) miner.pick(miner.blockInteractionRange(), 1.0F, false);
        f.helper.assertTrue(hit.getType() == HitResult.Type.BLOCK && target.equals(hit.getBlockPos()),
                "The mining ray did not select its stone at " + target);
        return hit;
    }

    private static List<Integer> observeCracks(OnlinePlayer observer, OnlinePlayer miner, BlockPos pos) {
        List<Integer> stages = new ArrayList<>();
        observer.observePackets(packet -> {
            if (packet instanceof ClientboundBlockDestructionPacket cracks && cracks.getId() == miner.getId()
                    && cracks.getPos().equals(pos)) {
                stages.add(cracks.getProgress());
            }
        });
        return stages;
    }

    private static void sendAction(OnlinePlayer miner, BlockHitResult hit, Action action, int sequence) {
        new ServerboundPlayerActionPacket(action, hit.getBlockPos(), hit.getDirection(), sequence).handle(miner.connection);
    }

    private static void assertHarvested(Fixture f, BlockPos pos, ItemStack pick) {
        f.helper.assertTrue(f.level.getBlockState(pos).isAir(), "Mining did not remove the stone at " + pos);
        f.helper.assertTrue(pick.getDamageValue() == 1, "Mining did not spend one pickaxe durability at " + pos);
        int cobblestone = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1),
                drop -> drop.getItem().is(Items.COBBLESTONE)).stream().mapToInt(drop -> drop.getItem().getCount()).sum();
        f.helper.assertTrue(cobblestone == 1, "Mining did not harvest one cobblestone at " + pos);
    }
}
