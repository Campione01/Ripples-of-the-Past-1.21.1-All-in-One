package rotp.addons.thefool;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thefool.sand.SandData;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheFoolAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TheFoolGlideGameTests {
    private static final short KEY = 31;
    private static final double HEIGHT = 3;

    private TheFoolGlideGameTests() {}

    /*
     * Only the client slowed the fall. The server's own went on at full speed in every tick, met the ground blocks below the
     * player and took them for landed, so the glide let go high above every hill.
     */
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID)
    public static void theGlideCarriesAPlayerDownToTheGround(GameTestHelper helper) {
        BlockPos floor = new BlockPos(2, 1, 2);
        helper.setBlock(floor, Blocks.STONE);
        Vec3 ground = Vec3.atBottomCenterOf(helper.absolutePos(floor.above()));
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "SandGlider", ground.add(0, HEIGHT, 0), packet -> {});
        var power = PowerClass.STAND.attachGet(user);
        var type = TheFoolAddon.STAND.get();
        try {
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Could not grant The Fool");
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            int sand = TheFoolConfig.COMMON.reservoirMax.get();
            SandData.setReservoir(user, sand);
            helper.assertTrue(type.summon(user, power), "Could not summon The Fool");
            SandData.setReservoir(user, sand);

            power.recomputeAvailableMoves();
            GameTestClientPackets.press(user, KEY, power.getAbility("sand_glide"), InputEventType.PRESS_CLICK);
            helper.assertTrue(SandData.isGliding(user), "The press in the air did not open the glide");
            double fall = TheFoolConfig.COMMON.glideFall(SandData.isGlideImproved(user));
            for (double height = HEIGHT - fall; height > 0; height -= fall) {
                user.connection.tick();
                helper.assertTrue(SandData.isGliding(user), "The glide let go " + (user.getY() - ground.y) + " blocks above the ground");
                clientMoves(user, ground.add(0, height, 0), false);
            }
            clientMoves(user, ground, true);
            user.connection.tick();
            helper.assertTrue(!SandData.isGliding(user), "The glide goes on on the ground");
        }
        finally {
            if (power.isSummoned()) type.forceUnsummon(user, power);
            user.discard();
            helper.setBlock(floor, Blocks.AIR);
        }
        helper.succeed();
    }

    private static void clientMoves(ServerPlayer user, Vec3 to, boolean onGround) {
        user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, onGround));
    }
}
