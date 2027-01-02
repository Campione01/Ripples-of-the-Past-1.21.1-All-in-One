package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.core.powersystem.ability.controls.InputMethod;

@GameTestHolder(OasisAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OasisSurfacingGameTests {
    private OasisSurfacingGameTests() {}

    @GameTest(template = "empty", batch = "oasis_nether_roof", timeoutTicks = 160)
    public static void hardeningUnderTheNetherRoofReturnsTheDiverToHisLastFreePlace(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        OasisScene s = new OasisScene(helper, Blocks.STONE, nether, 115);
        for (int x = -6; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = s.feet.getY(); y < 130; y++) {
                    boolean entrance = Math.abs(x) <= 1 && Math.abs(z) <= 1 && y < s.feet.getY() + 3;
                    s.place(s.feet.offset(x, y - s.feet.getY(), z), entrance || y >= 128 ? Blocks.AIR
                            : y >= 123 ? Blocks.BEDROCK : Blocks.NETHERRACK);
                }
            }
        }
        var user = s.user;
        Vec3 entrance = Vec3.atBottomCenterOf(s.feet);
        s.at(0, user::summon);
        s.clientsFrom(1, 42);
        s.at(2, () -> user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(6, () -> user.sneak(true));
        s.at(18, () -> {
            s.check(s.depthOf(user.player) > 1.9, () -> "The dive stopped at " + user.player.position());
            user.sneak(false);
            user.look(90, 0);
            user.forward = 1;
        });
        s.at(30, () -> user.forward = 0);
        s.at(35, () -> {
            user.checkFollowed("under the roof");
            s.check(user.stand().isInOwnGround() && s.depthOf(user.player) > 1.9
                    && user.player.getBlockX() <= s.feet.getX() - 2
                    && s.level.getBlockState(user.player.blockPosition().atY(127)).is(Blocks.BEDROCK),
                    () -> "The diver did not swim under the solid column at " + user.player.position());
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(42, () -> {
            s.check(s.isFree(user.player) && user.player.onGround() && user.player.position().distanceToSqr(entrance) < 1.0E-6,
                    () -> "The diver surfaced at " + user.player.position() + " instead of " + entrance);
            s.check(user.player.getHealth() == user.player.getMaxHealth(), "The diver was hurt while surfacing");
            helper.succeed();
        });
    }
}
