package rotp.addons.ger.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.core.JojoModConfig;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerTimeStopViewGameTests {
    private GerTimeStopViewGameTests() {}

    /**
     * The owner, R773: the holder of Requiem is held by a stop like anyone, with the still frame and no sight in it, at
     * every Resolve level; what he sees in a stop he sees through his Requiem, once he controls it.
     */
    @GameTest(template = "empty", batch = "ger_time_stop_view")
    public static void requiemHolderIsFrozenAndBlindInStoppedTimeAtEveryResolveLevel(GameTestHelper helper) {
        var allowView = JojoModConfig.getCommonConfigInstance(false).frozenPlayersCanSee;
        boolean previousAllowView = allowView.get();
        FakePlayer viewer = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ger-stop-view"));
        BlockPos pos = helper.absolutePos(new BlockPos(0, 2, 0));
        viewer.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        StandPower power = PowerClass.STAND.attachGet(viewer);
        TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        try {
            allowView.set(false);
            var stop = GameTestTimeStops.hold(helper, viewer.chunkPosition(), 1, 40);
            power.setStand(ModStands.GOLD_EXPERIENCE.get());
            int baseMaximum = power.getMaxResolveLevel();
            helper.assertTrue(baseMaximum > 0, "Gold Experience must have a positive Resolve cap");
            power.setResolveLevel(baseMaximum);
            helper.assertTrue(state.shouldFreezePlayerView(viewer),
                    "Base Gold Experience must see the frozen frame even at maximum Resolve");

            power.setStand(GoldExperienceRequiemAddon.GER_STAND.get());
            int maximum = power.getMaxResolveLevel();
            helper.assertTrue(maximum > 0, "Requiem must have a positive Resolve cap");
            for (int level = 0; level <= maximum; level++) {
                power.setResolveLevel(level);
                helper.assertTrue(power.getResolveLevel() == level,
                        "Fixture must test the requested Resolve level: " + level);
                helper.assertTrue(state.shouldFreezePlayerView(viewer),
                        "Requiem's holder must get the still frame at Resolve " + level);
                TimeStopState.Awareness awareness = state.canPlayerSeeAndMove(viewer);
                helper.assertTrue(!awareness.canSee() && !awareness.canMove(),
                        "Requiem's holder must neither see nor move in the stop at Resolve " + level + ": " + awareness);
            }
            stop.release();
        }
        finally {
            allowView.set(previousAllowView);
            power.setStand(null);
            viewer.discard();
        }
        helper.succeed();
    }
}
