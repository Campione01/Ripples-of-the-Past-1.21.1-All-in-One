package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.StandProofGameTests;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.OverwritePosition.Status;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrossWorldStandProofGameTests {
    private CrossWorldStandProofGameTests() {}

    @GameTest(template = "empty", batch = "twohTraceStandProof", timeoutTicks = OverwriteTraceGameTests.SOURCE_TIMEOUT_TICKS)
    public static void a49CrossWorldPullProtectsCargoAtPlanAndApply(GameTestHelper helper) {
        OverwriteTraceGameTests.withReadyNether(helper, (nether, source) ->
                StandProofGameTests.withProtectedItem(item -> checkPull(helper, nether, source, item)));
    }

    private static void checkPull(GameTestHelper helper, ServerLevel nether, Vec3 source, Item item) {
        var author = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        author.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        author.setNoGravity(true);
        author.setYRot(-90);
        helper.getLevel().addNewPlayer(author);
        if (TwohCorpseLimits.restrictionsEnabled()) {
            OverwriteTraceGameTests.giveLegs(author);
        }
        for (int x = 0; x <= 5; x++) {
            helper.setBlock(new BlockPos(x, 1, 0), Blocks.STONE);
        }

        var carrier = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(4, 2, 0));
        var identity = carrier.getUUID();
        carrier.setNoGravity(true);
        var cargo = new ItemStack(item);
        var ordinaryCargo = new ItemStack(Items.STICK);
        try {
            carrier.setItemSlot(EquipmentSlot.MAINHAND, cargo.copy());
            helper.assertTrue(OverwriteMarks.contact(author, carrier), "A49 trace fixture must start from a local mark");
            helper.assertValueEqual(plan(author, carrier).status(), Status.OK, "A49 same-world pull remains available");

            var transition = new DimensionTransition(nether, source, Vec3.ZERO, 0, 0, DimensionTransition.PLACE_PORTAL_TICKET);
            var remote = (LivingEntity) carrier.changeDimension(transition);
            helper.assertTrue(remote != null && OverwriteMarks.resolveTrace(author, identity) == remote
                    && ItemStack.matches(remote.getMainHandItem(), cargo), "A49 remote trace must carry the original cargo");
            var remotePosition = remote.position();
            var early = plan(author, remote);
            helper.assertTrue(early.status() == Status.SPECIAL && early.plan() == null,
                    "A49_CROSS_WORLD_PLAN: placement must refuse a protected carrier");

            remote.setItemSlot(EquipmentSlot.MAINHAND, ordinaryCargo.copy());
            var accepted = plan(author, remote);
            helper.assertValueEqual(accepted.status(), Status.OK, "A49 ordinary remote trace must be summonable");
            remote.setItemSlot(EquipmentSlot.MAINHAND, cargo.copy());
            var late = OverwritePosition.apply(accepted.plan(), 0);
            helper.assertTrue(!late.changed() && late.targets().isEmpty() && nether.getEntity(identity) == remote
                    && remote.position().equals(remotePosition) && ItemStack.matches(remote.getMainHandItem(), cargo),
                    "A49_CROSS_WORLD_APPLY: a carrier that gained protected cargo must stay in its source world");

            remote.setItemSlot(EquipmentSlot.MAINHAND, ordinaryCargo.copy());
            var ordinary = OverwritePosition.apply(accepted.plan(), 0);
            helper.assertTrue(ordinary.changed() && ordinary.targets().getFirst() instanceof LivingEntity arrived
                    && arrived.level() == helper.getLevel() && arrived.getUUID().equals(identity)
                    && ItemStack.matches(arrived.getMainHandItem(), ordinaryCargo),
                    "A49 ordinary pull must still move the original target and its ordinary cargo");
        } finally {
            for (ServerLevel level : author.server.getAllLevels()) {
                var entity = level.getEntity(identity);
                if (entity != null) entity.discard();
            }
        }
    }

    private static OverwritePosition.Check plan(TwohMockPlayer author, LivingEntity target) {
        var operation = Objects.requireNonNull(OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("pos_pull")));
        return OverwritePosition.plan(author, operation, List.of(target), PositionInput.Default.INSTANCE);
    }
}
