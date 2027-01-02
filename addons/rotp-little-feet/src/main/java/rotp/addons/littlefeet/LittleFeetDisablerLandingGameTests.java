package rotp.addons.littlefeet;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.littlefeet.scale.LittleFeetScaleService;
import rotp.addons.littlefeet.scale.LittleFeetScaleTypes;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(LittleFeetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LittleFeetDisablerLandingGameTests {
    private LittleFeetDisablerLandingGameTests() {}

    @GameTest(template = "empty", batch = "little_feet_disabler_lava", timeoutTicks = 40)
    public static void disablerRestoresTheUserClearOfTheLavaUnderALowRoof(GameTestHelper helper) {
        restoreUser(helper, false);
    }

    @GameTest(template = "empty", batch = "little_feet_disabler_jump", timeoutTicks = 40)
    public static void disablerKeepsTheJumpingUserInTheAirBesideALedge(GameTestHelper helper) {
        restoreUser(helper, true);
    }

    private static void restoreUser(GameTestHelper helper, boolean jumping) {
        ServerLevel level = helper.getLevel();
        BlockPos cell = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(cell);
        BlockPos cavity = new BlockPos(chunk.getMiddleBlockX(), cell.getY() + 12, chunk.getMiddleBlockZ());
        Vec3 start = Vec3.atBottomCenterOf(cavity.west());
        ServerPlayer user = LittleFeetGameTests.placedServerPlayer(helper, "lf-landing");
        StandPower power = StandPower.get(user);
        Zombie caster = EntityType.ZOMBIE.create(level);
        Map<BlockPos, BlockState> previous = new LinkedHashMap<>();
        try {
            for (BlockPos pos : BlockPos.betweenClosed(cavity.west().below(), cavity.east().above(2))) {
                previous.put(pos.immutable(), level.getBlockState(pos));
                level.setBlockAndUpdate(pos, (pos.getY() < cavity.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState());
            }
            if (jumping) {
                level.setBlockAndUpdate(cavity.below(), Blocks.AIR.defaultBlockState());
            }
            else {
                level.setBlockAndUpdate(cavity.above(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(cavity.east(), Blocks.LAVA.defaultBlockState());
            }
            caster.setPos(Vec3.atBottomCenterOf(cavity.north(3)));
            helper.assertTrue(level.addFreshEntity(caster), "Could not add the caster");
            user.teleportTo(start.x, start.y, start.z);
            var fullSize = user.getDimensions(user.getPose());
            power.setStand(LittleFeetAddon.LITTLE_FEET.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(LittleFeetAddon.LITTLE_FEET.get().summon(user, power), "Could not summon Little Feet");
            StandEntity stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            Ability shrink = power.getAbility(LittleFeetAddon.INSTANT_SELF_SHRINK_NAME);
            helper.assertTrue(AbilityInput.withConditionCheck(shrink, user), "The self-shrink key was unavailable");
            BufferingState pressed = BufferingState.clickOnly();
            AbilityInput.keyPress((short) 73, shrink, user, null, InputMethod.CLICK, 0, pressed, shrink.abilityId);
            AbilityInput.keyRelease((short) 73, user);
            LivingComponentAction actions = LivingComponentAction.getComponent(stand);
            for (int tick = 0; tick < 20 && actions.getAction() != null; tick++) {
                actions.tick();
            }
            var scale = LittleFeetScaleTypes.scale().getScaleData(user);
            scale.tick();
            user.refreshDimensions();
            Vec3 at = Vec3.atBottomCenterOf(cavity);
            if (jumping) {
                user.setOnGround(true);
                user.jumpFromGround();
                user.setOnGround(false);
                user.setPos(at);
            }
            else {
                user.teleportTo(at.x, at.y, at.z);
            }
            var east = fullSize.makeBoundingBox(Vec3.atBottomCenterOf(cavity.east()));
            helper.assertTrue(pressed.isActionSuccess && user.getBbHeight() < 1 && level.noCollision(user),
                    "The user did not shrink or is trapped");
            if (jumping) {
                helper.assertTrue(!user.onGround() && user.getDeltaMovement().y > 0
                                && level.noCollision(user, fullSize.makeBoundingBox(at).move(0, -0.01D, 0))
                                && level.noCollision(user, east) && !level.noBlockCollision(user, east.move(0, -0.01D, 0)),
                        "The jump needs open air beside a ledge");
            }
            else {
                helper.assertTrue(!level.noCollision(user, fullSize.makeBoundingBox(at))
                                && level.noCollision(user, east) && level.containsAnyLiquid(east),
                        "The small user must fit under the roof with the first grown exit in lava");
            }
            float health = user.getHealth();
            StandNullificationEvent.post(caster, caster.position(), 16.0D,
                    ResourceLocation.fromNamespaceAndPath("geraddon", "disabler"));
            helper.assertTrue(scale.getTargetScale() == 1.0F && user.getBbHeight() == fullSize.height()
                            && user.getBbWidth() == fullSize.width(),
                    "The Disabler did not restore the user's full size");
            helper.assertTrue(level.noCollision(user) && !level.containsAnyLiquid(user.getBoundingBox())
                            && user.getHealth() == health && !user.isOnFire() && !user.isInWall(),
                    "The grown user was hurt or stuck at " + user.position());
            if (jumping) {
                helper.assertTrue(user.position().distanceToSqr(at) < 1.0E-8D,
                        "The Disabler pulled the jumper onto a ledge at " + user.position());
            }
            else {
                helper.assertTrue(user.position().distanceToSqr(start) < 1.0E-8D
                                && level.getBlockState(user.blockPosition().below()).is(Blocks.STONE),
                        "The grown user should stand on the west floor, landed at " + user.position());
            }
        }
        finally {
            LittleFeetScaleService.clearEntity(user);
            if (power.getSummonedStandEntity() != null) {
                power.getSummonedStandEntity().discard();
            }
            user.connection.disconnect(Component.empty());
            caster.discard();
            previous.forEach(level::setBlockAndUpdate);
        }
        helper.succeed();
    }
}
