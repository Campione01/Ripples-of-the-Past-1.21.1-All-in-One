package rotp.addons.scarymonsters.gametest;

import java.util.List;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.ScaryMonstersService.Made;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.network.ChooseDinosaurPayload;

/**
 * Phase N (design 0.6.3): an object dinosaur disguises as itself and ambushes. N1: a bed is two blocks, and a bed
 * dinosaur takes and gives back both (one half alone breaks the other, and a head half that breaks drops a bed).
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryPoseGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private ScaryPoseGameTests() {}

    @GameTest(template = "empty", batch = "scary_n_bed", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aBedGoesWholeAndComesBackWhole(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "NBed");
            BlockPos foot = BlockPos.containing(f.at(2.0D, 0.0D, 0.0D));
            BlockPos head = foot.relative(Direction.EAST);
            AABB around = new AABB(foot).inflate(6.0D);
            // a broken half drops its loot only where blocks drop
            var drops = f.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS);
            boolean dropped = drops.get();
            drops.set(true, f.level.getServer());
            try {
                // two beds: under Resolve 4's sleepable cap (a killed dinosaur counts until it is gone)
                rotp.core.powersystem.standpower.StandPower.get(f.owner).setResolveLevel(4);
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.OBJECT,
                                ScaryDinosaurType.MEDIUM, Body.GROUND, DinosaurKinds.id("maiasaura"))),
                        "fixture: maiasaura could not be chosen for medium objects");
                // the foot half: alone, the head would break and drop a bed beside the dinosaur
                placeBed(f, foot);
                ScaryMakeDinosaurGameTests.aim(f, Vec3.atCenterOf(foot).add(0.0D, -0.2D, 0.0D));
                Made taken = ScaryMonstersService.makeDinosaur(f.owner);
                h.assertTrue(taken == Made.OBJECT, "The bed was not taken: " + taken + " aiming at "
                        + ScaryMonstersService.aim(f.owner, 4.0D));
                h.assertTrue(f.level.getBlockState(foot).isAir() && f.level.getBlockState(head).isAir(),
                        "A bed half was left behind: " + f.level.getBlockState(foot) + " / " + f.level.getBlockState(head));
                h.assertTrue(beds(f, around) == 0, "Taking a bed dropped a bed");
                ScaryDinosaurEntity made = ScaryMakeDinosaurGameTests.onlyDinosaur(f);
                h.assertTrue(made.getKind().id().equals(DinosaurKinds.id("maiasaura")), "fixture: no maiasaura: " + made.getKind().id());
                // killed, it drops one bed, as a mined bed does (a bed's loot is its head's, and it took the foot)
                made.kill();
                h.assertTrue(made.isRemoved() || made.isDeadOrDying(), "fixture: the bed dinosaur did not die");
                h.assertTrue(beds(f, around) == 1, "A killed bed dinosaur did not drop one bed: " + beds(f, around));
                for (ItemEntity item : f.level.getEntitiesOfClass(ItemEntity.class, around)) item.discard();
                // the head half this time, laid nearest the owner: taken whole, and given back whole
                placeBed(f, head, Direction.WEST);
                ScaryMakeDinosaurGameTests.aim(f, Vec3.atCenterOf(foot).add(0.0D, -0.2D, 0.0D));
                h.assertTrue(ScaryMonstersService.aim(f.owner, 4.0D) instanceof rotp.addons.scarymonsters.skill.MakeTarget.Placed aimed
                                && aimed.state().getValue(BedBlock.PART) == BedPart.HEAD,
                        "fixture: the owner does not aim at the bed's head: " + ScaryMonstersService.aim(f.owner, 4.0D));
                Made byHead = ScaryMonstersService.makeDinosaur(f.owner);
                h.assertTrue(byHead == Made.OBJECT && f.level.getBlockState(foot).isAir()
                                && f.level.getBlockState(head).isAir() && beds(f, around) == 0,
                        "The bed was not taken whole by its head: " + byHead + ", beds " + beds(f, around));
                ScaryDinosaurEntity second = ScaryMakeDinosaurGameTests.onlyDinosaur(f);
                h.assertTrue(ScaryMonstersService.cureDinosaur(second) && second.isRemoved(), "The bed dinosaur did not turn back");
                List<BlockPos> halves = bedHalves(f, foot);
                h.assertTrue(halves.size() == 2 && beds(f, around) == 0,
                        "The bed did not come back whole, or dropped a bed: " + halves.size() + " halves");
                BlockState back = f.level.getBlockState(halves.getFirst());
                BlockPos other = halves.getFirst().relative(BedBlock.getConnectedDirection(back));
                h.assertTrue(f.level.getBlockState(other).is(Blocks.RED_BED)
                                && f.level.getBlockState(other).getValue(BedBlock.PART) != back.getValue(BedBlock.PART),
                        "The bed's halves came back apart");
                LOGGER.info("R773_SCARY_N_BED_PASS");
            }
            finally {
                for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-4, -2, -4), foot.offset(5, 2, 4))) {
                    if (f.level.getBlockState(pos).is(Blocks.RED_BED)) f.level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
                }
                for (ItemEntity item : f.level.getEntitiesOfClass(ItemEntity.class, around)) item.discard();
                drops.set(dropped, f.level.getServer());
                f.close();
            }
            h.succeed();
        });
    }

    static void placeBed(Fixture f, BlockPos foot) {
        placeBed(f, foot, Direction.EAST);
    }

    /** A red bed whose foot is here and whose head lies toward {@code facing}. */
    static void placeBed(Fixture f, BlockPos foot, Direction facing) {
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, facing)
                .setValue(BedBlock.PART, BedPart.FOOT);
        f.level.setBlock(foot, bed, QUIET);
        f.level.setBlock(foot.relative(facing), bed.setValue(BedBlock.PART, BedPart.HEAD), QUIET);
    }

    private static List<BlockPos> bedHalves(Fixture f, BlockPos near) {
        List<BlockPos> halves = new java.util.ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(near.offset(-4, -2, -4), near.offset(5, 2, 4))) {
            if (f.level.getBlockState(pos).is(Blocks.RED_BED)) halves.add(pos.immutable());
        }
        return halves;
    }

    private static int beds(Fixture f, AABB around) {
        int beds = 0;
        for (ItemEntity item : f.level.getEntitiesOfClass(ItemEntity.class, around)) {
            ItemStack stack = item.getItem();
            if (stack.is(Items.RED_BED)) beds += stack.getCount();
        }
        return beds;
    }
}
