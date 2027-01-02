package rotp.addons.madeinheaven.gametest;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.ability.TimeAuraAbility;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class TimeAuraLandingGameTests {
    private static final short AURA_KEY = 43;
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private TimeAuraLandingGameTests() {}

    @GameTest(template = "empty", templateNamespace = LightSpeedDashGameTests.NAMESPACE, batch = "mihAuraLanding")
    public static void heldAuraSkipsShallowLavaAndFindsTheOnlyDryStep(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos here = helper.absolutePos(BlockPos.ZERO);
        BlockPos center = new ChunkPos(here).getMiddleBlockPosition(here.getY() + 12);
        Vec3 start = Vec3.atBottomCenterOf(center.west(4));
        ServerPlayer user = MadeInHeavenTimeLagGameTests.player(helper, "mih-aura-lava",
                start.subtract(helper.absoluteVec(Vec3.ZERO)));
        Pig pig = EntityType.PIG.create(level);
        StandPower power = PowerClass.STAND.attachGet(user);
        Map<BlockPos, BlockState> previous = new LinkedHashMap<>();
        Runnable close = () -> {
            AbilityInput.keyRelease(AURA_KEY, user);
            StandEntity stand = power.getSummonedStandEntity();
            if (stand != null) {
                power.setSummonedStand(null);
                stand.discard();
            }
            pig.discard();
            level.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            previous.forEach((pos, state) -> level.setBlock(pos, state, UPDATE));
        };
        try {
            // All eight offsets are wet, whichever the aura tries first. Run both strikes before any fluid ticks.
            BlockState lava = Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL, 7);
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-4, -1, -2), center.offset(2, 3, 2))) {
                previous.put(pos.immutable(), level.getBlockState(pos));
                boolean wet = pos.getY() == center.getY() && pos.getX() >= center.getX() - 2 && !pos.equals(center);
                level.setBlock(pos, pos.getY() < center.getY() ? Blocks.STONE.defaultBlockState()
                        : wet ? lava : Blocks.AIR.defaultBlockState(), UPDATE);
            }
            // Let the new player's spawn protection expire before either strike.
            for (int tick = 0; tick <= 60; tick++) {
                user.tick();
            }
            pig.setNoAi(true);
            pig.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0D);
            pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40.0D);
            pig.setHealth(40.0F);
            pig.setPos(Vec3.atBottomCenterOf(center));
            helper.assertTrue(level.addFreshEntity(pig), "Setup: the target could not enter the level");
            power.setStand(MadeInHeavenAddon.MADE_IN_HEAVEN.get());
            power.skipProgression();
            helper.assertTrue(MadeInHeavenAddon.MADE_IN_HEAVEN.get().summon(user, power), "Setup: summon failed");
            StandEntity stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            power.setStamina(power.getMaxStamina());
            float health = user.getHealth();
            float targetHealth = pig.getHealth();
            var aura = power.getAbility(MadeInHeavenAddon.TIME_AURA_NAME);
            power._curAvailableMoves.update(power, power.getMoveset());
            var slot = power._curAvailableMoves.getContextVariationContainer(aura);
            helper.assertTrue(AbilityInput.withConditionCheck(slot, user, InputMethod.HOLD), "Time Aura was refused");
            BufferingState input = BufferingState.clickCanBuffer();
            AbilityInput.keyPress(AURA_KEY, slot.ability, user, null, InputMethod.HOLD, 0, input, aura.getAbilityId());
            helper.assertTrue(input.isActionSuccess, "Time Aura did not start");
            LivingComponentAction action = LivingComponentAction.getComponent(stand);
            action.tick();
            helper.assertTrue(pig.getHealth() < targetHealth && user.position().distanceToSqr(start) < 1.0E-6D
                            && user.getHealth() == health && !user.isOnFire() && !level.containsAnyLiquid(user.getBoundingBox()),
                    "With every offset in lava the aura must strike from its dry start, got " + user.position());

            BlockPos step = center.east(2);
            level.setBlock(step, Blocks.STONE.defaultBlockState(), UPDATE);
            helper.runAfterDelay(TimeAuraAbility.STRIKE_INTERVAL_TICKS + 1, () -> {
                try {
                    helper.assertTrue(user.position().distanceToSqr(Vec3.atBottomCenterOf(step.above())) < 1.0E-6D
                                    && user.getHealth() == health && !user.isOnFire()
                                    && !level.containsAnyLiquid(user.getBoundingBox())
                                    && level.noCollision(user, user.getBoundingBox()),
                            "The held aura missed the only raised dry step, got " + user.position());
                } finally {
                    close.run();
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
    }
}
