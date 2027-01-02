package rotp.addons.whitesnake;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.whitesnake.blockentity.MeltHeartBlockEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MeltStopGameTests {
    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", batch = "ws_absent_melt_stop", timeoutTicks = 40)
    public static void anAbsentOwnersMeltWaitsForTimeToResume(GameTestHelper helper) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(1, 2, 1));
        var previous = level.getBlockState(at);
        var user = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
        var state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        try {
            var melt = WhitesnakeAddon.MELT_HEART_BLOCK.get().defaultBlockState();
            level.setBlockAndUpdate(at, melt);
            ((MeltHeartBlockEntity) level.getBlockEntity(at)).initialize(UUID.randomUUID());
            helper.assertTrue(state.tryPutInstance(TimeStopState.Instance.of(user.getId(), 40, 40,
                    user.chunkPosition(), 1, user, "melt_stop").withAbsolute(true))
                    && state.isTimeStopped(user) && !state.shouldFreeze(user), "The stopper cannot move");
            float before = user.getHealth();
            melt.entityInside(level, at, user);
            helper.assertTrue(!user.hasEffect(MobEffects.BLINDNESS) && user.getHealth() == before,
                    "An absent owner's melt reached the stopper");
            state.endAbsoluteStopForDepartingOwner(user);
            melt.entityInside(level, at, user);
            helper.assertTrue(user.hasEffect(MobEffects.BLINDNESS) && user.getHealth() < before,
                    "The melt did not resume with time");
        } finally {
            state.endAbsoluteStopForDepartingOwner(user);
            level.setBlockAndUpdate(at, previous);
            user.discard();
        }
        helper.succeed();
    }
}
