package rotp.addons.kingcrimson.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.subsystems.movement_input_sync.ClPlayerMovementInputPacket;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonTimeSkipMagmaGameTests {
    private KingCrimsonTimeSkipMagmaGameTests() {}

    @GameTest(template = "empty", batch = "kc_skip_magma")
    public static void magmaAtTheEdgeDoesNotTurnASkipIntoFlight(GameTestHelper helper) {
        var end = helper.getLevel().getServer().getLevel(Level.END);
        helper.assertTrue(end != null, "Setup: the End is missing");
        var tickets = new KingCrimsonChunkTickets(end);
        BlockPos floor = new BlockPos(280, 127, 8);
        Vec3 start = Vec3.atBottomCenterOf(floor.above());
        var fixture = new KingCrimsonEraseFixture(helper);
        try {
            for (int x = 0; x <= 32; x += 16) {
                tickets.force(start.add(x, 0, 0));
            }
            var old = end.getBlockState(floor);
            fixture.onClose(() -> end.setBlock(floor, old, 2));
            end.setBlock(floor, Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
            var user = fixture.playerOnHeldGround(end, "kc-magma", start, false);
            fixture.kingCrimson(user, 4);
            user.setOnGround(true);
            PlayerMovementInputData.handleServerboundPacket(
                    new ClPlayerMovementInputPacket(user.getId(), 0, 1, false, false, false), user);
            float health = user.getHealth();
            helper.assertTrue(fixture.press(user, "kingcrimson_timeskip", KingCrimsonEraseFixture.OTHER_KEY,
                            InputMethod.CLICK, false).isActionSuccess
                            && KingCrimsonEraseFixture.state(user).isSkipping(end.getGameTime()),
                    "Time Skip did not start from magma");
            helper.assertTrue(user.position().distanceToSqr(start) < 1.0E-6D && user.getHealth() == health,
                    "A grounded skip left the last block for the void at " + user.position());
        } finally {
            try {
                fixture.close();
            } finally {
                tickets.release();
            }
        }
        helper.succeed();
    }
}
