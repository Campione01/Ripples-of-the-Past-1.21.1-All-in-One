package rotp.addons.d4c;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.entity.D4CMinionEntity;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CMinionLandingGameTests {
    private D4CMinionLandingGameTests() {}

    @GameTest(template = "empty", batch = "d4cMinionLanding", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void summonedMinionStandsOnTheBridgeAboveLava(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, D4CMinionLandingGameTests::summonAtBridge);
    }

    private static void summonAtBridge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Map<BlockPos, BlockState> before = new HashMap<>();
        try (D4CGameTestScene scene = new D4CGameTestScene(helper, "d4c-bridge", false, new Vec3(0, 12, 0))) {
            BlockPos start = scene.owner.blockPosition();
            BlockPos lava = start.south(2);
            BlockPos bridge = lava.above(2);
            for (BlockPos pos : List.of(start.below(), lava.below(), lava, bridge.west(), bridge, bridge.east())) {
                before.put(pos, level.getBlockState(pos));
                level.setBlockAndUpdate(pos, (pos.equals(lava) ? Blocks.LAVA : Blocks.STONE).defaultBlockState());
            }
            var summon = scene.pressAndHold("summon_player_minion", (short) 265);
            helper.assertTrue(summon != null, scene.fixtureFailure);
            LivingComponentAction actions = LivingComponentAction.getComponent(scene.stand);
            for (int tick = 0; tick < 30 && !summon.isOver(); tick++) {
                actions.tick();
            }
            var minions = scene.around(D4CMinionEntity.class).stream()
                    .filter(minion -> minion.isOwnedBy(scene.owner.getUUID())).toList();
            scene.spawned.addAll(minions);
            helper.assertTrue(minions.size() == 1, "Expected one summoned minion");
            D4CMinionEntity minion = minions.getFirst();
            helper.assertTrue(minion.position().equals(Vec3.atBottomCenterOf(bridge.above())) && level.noCollision(minion),
                    "The minion missed the bridge at " + minion.position());
            minion.setNoAi(true);
            level.tickNonPassenger(minion);
            helper.assertTrue(minion.isAlive() && minion.getHealth() == minion.getMaxHealth()
                    && !minion.isOnFire() && !minion.isInLava() && minion.blockPosition().equals(bridge.above()),
                    "The minion did not stay unharmed on the bridge");
        }
        finally {
            before.forEach(level::setBlockAndUpdate);
        }
        helper.succeed();
    }
}
