package rotp.addons.rhcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.rhcp.entity.RhcpStandEntity;
import rotp.addons.rhcp.state.RhcpState;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(RhcpAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RhcpPassengerExitGameTests {
    private static final String CONDUCTOR = "rhcp_getting_into_the_mechanism";
    private static final String HEAVY = "rhcp_heavy_punch";

    private RhcpPassengerExitGameTests() {}

    @GameTest(template = "empty", batch = "rhcp_west_passenger", timeoutTicks = 40)
    public static void aWestwardExitFindsRoomForThePassenger(GameTestHelper helper) {
        withCarriedGolem(helper, 12, (user, golem) -> {
            BlockPos lamp = golem.blockPosition();
            float health = golem.getHealth();
            exit(helper, user);
            helper.assertTrue(!RhcpAddon.state(user).inConductor()
                            && RhcpService.activeStand(user).blockPosition().equals(lamp.west()),
                    "RHCP did not take the only exit west of the lamp");
            // RHCP fits one block west. The golem's shoulder would still be in the lamp there.
            assertReleased(helper, user, golem, lamp.west(2), health);
        });
        helper.succeed();
    }

    static void withCarriedGolem(GameTestHelper helper, int height, BiConsumer<ServerPlayer, IronGolem> release) {
        ServerLevel level = helper.getLevel();
        BlockPos cell = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(cell);
        BlockPos lamp = new BlockPos(chunk.getMiddleBlockX(), cell.getY() + height, chunk.getMiddleBlockZ());
        ServerPlayer user = RhcpGameTests.mockPlayer(helper, "rhcp-ride", new BlockPos(1, height, 1));
        Vec3 eyes = Vec3.atCenterOf(lamp.north(3));
        user.moveTo(eyes.x, eyes.y - user.getEyeHeight(), eyes.z, 0.0F, 0.0F);
        StandPower power = RhcpGameTests.summonRhcp(helper, user);
        RhcpStandEntity stand = RhcpService.activeStand(user);
        RhcpState state = RhcpAddon.state(user);
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        List<Map.Entry<BlockPos, BlockState>> placed = new ArrayList<>();
        try {
            stand.gradualSummonWeaknessTicks = 0;
            RhcpGameTests.placeFor(level, placed, lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
            click(helper, user, CONDUCTOR, CONDUCTOR);
            finish(helper, stand);
            helper.assertTrue(state.inConductor() && state.conductorPos().equals(lamp) && stand.isManuallyControlled(),
                    "The conductor key did not take control of RHCP in the lamp");

            for (BlockPos foot : List.of(lamp, lamp.north(), lamp.south(), lamp.east())) {
                for (int y = foot.equals(lamp) ? 1 : 0; y <= RhcpService.PASSENGER_SEARCH_RADIUS_BLOCKS; y++) {
                    RhcpGameTests.placeFor(level, placed, foot.above(y), Blocks.STONE.defaultBlockState());
                }
            }
            for (int x = 0; x <= RhcpService.PASSENGER_SEARCH_RADIUS_BLOCKS; x++) {
                RhcpGameTests.placeFor(level, placed, lamp.west(x).below(), Blocks.STONE.defaultBlockState());
            }
            exit(helper, user);
            helper.assertTrue(!state.inConductor() && stand.recentBlock().equals(lamp)
                            && stand.blockPosition().equals(lamp.west()) && stand.isManuallyControlled(),
                    "The first exit did not leave RHCP west of its recent conductor");
            golem.setNoAi(true);
            golem.setNoGravity(true);
            golem.setPos(Vec3.atBottomCenterOf(lamp.west(3)));
            helper.assertTrue(level.addFreshEntity(golem), "Could not add the target");
            state.setTargetId(golem.getId());
            stand.setStandCount(100);
            click(helper, user, HEAVY, HEAVY);
            click(helper, user, HEAVY, "rhcp_electrocute_target");
            finish(helper, stand);
            RhcpService.tickCarriedTarget(user, stand);
            helper.assertTrue(stand.lastHeavyDamage() > 0 && state.inConductor()
                            && state.carriedTargetId() == golem.getId() && golem.blockPosition().equals(lamp)
                            && golem.noPhysics && golem.hasEffect(ModStatusEffects.IMMOBILIZE)
                            && golem.hasEffect(ModStatusEffects.FULL_INVISIBILITY),
                    "Electrocute did not carry the struck golem back into the lamp");
            release.accept(user, golem);
        }
        finally {
            golem.discard();
            RhcpGameTests.restore(level, placed);
            RhcpGameTests.cleanup(user, power, "");
        }
    }

    static void assertReleased(GameTestHelper helper, ServerPlayer user, IronGolem golem, BlockPos expected, float health) {
        ServerLevel level = helper.getLevel();
        helper.assertTrue(RhcpAddon.state(user).carriedTargetId() < 0 && !golem.noPhysics,
                "The passenger was not released with its collision restored");
        helper.assertTrue(golem.position().equals(Vec3.atBottomCenterOf(expected))
                        && level.noCollision(golem) && !level.containsAnyLiquid(golem.getBoundingBox())
                        && level.getBlockState(expected.below()).is(Blocks.STONE),
                "The passenger is at " + golem.position() + ", expected a dry floor at " + expected);
        golem.tick();
        helper.assertTrue(golem.isAlive() && golem.getHealth() == health && !golem.isOnFire() && !golem.isInWall(),
                "The released passenger was hurt at " + golem.position());
    }

    private static void exit(GameTestHelper helper, ServerPlayer user) {
        RhcpStandEntity stand = RhcpService.activeStand(user);
        stand.setYRot(90.0F);
        stand.setYHeadRot(90.0F);
        click(helper, user, CONDUCTOR, "rhcp_exit");
        finish(helper, stand);
    }

    private static void click(GameTestHelper helper, ServerPlayer user, String slot, String expected) {
        StandPower power = StandPower.get(user);
        AvailableAbilities moves = new AvailableAbilities();
        moves.update(power, power.getMoveset());
        var input = moves.getContextVariationContainer(slot);
        helper.assertTrue(input != null && input.ability == power.getAbility(expected)
                        && AbilityInput.withConditionCheck(input, user, InputMethod.CLICK),
                "The slot " + slot + " did not offer " + expected);
        BufferingState pressed = BufferingState.clickOnly();
        short key = 77;
        AbilityInput.keyPress(key, input.ability, user, null, InputMethod.CLICK, 0, pressed,
                power.getAbility(slot).abilityId);
        AbilityInput.keyRelease(key, user);
        helper.assertTrue(pressed.isActionSuccess, "Could not press " + expected);
    }

    private static void finish(GameTestHelper helper, RhcpStandEntity stand) {
        LivingComponentAction actions = LivingComponentAction.getComponent(stand);
        for (int tick = 0; tick < 80 && actions.getAction() != null; tick++) {
            actions.tick();
        }
        helper.assertTrue(actions.getAction() == null, "The pressed action never finished");
    }
}
