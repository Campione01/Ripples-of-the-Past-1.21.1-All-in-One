package rotp.addons.stickyfingers.state;

import static rotp.addons.stickyfingers.state.StickyFingersNullificationGameTests.QUIET;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stickyfingers.StickyFingersAddon;
import rotp.addons.stickyfingers.block.StickyFingersZipperBlock;
import rotp.addons.stickyfingers.state.StickyFingersNullificationGameTests.Hider;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(StickyFingersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StickyFingersDisablerLandingGameTests {
    private static final short KEY = 81;

    private StickyFingersDisablerLandingGameTests() {}

    @GameTest(template = "empty", batch = "sticky_disabler_lava", timeoutTicks = 40)
    public static void disablerLetsBothTheHiderAndTheZipperOccupantOutClearOfLava(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cell = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(cell);
        BlockPos centre = new BlockPos(chunk.getMiddleBlockX(), cell.getY() + 12, chunk.getMiddleBlockZ());
        BlockPos hostCell = centre.west(2);
        BlockPos wall = centre.east(2);
        ZipperLeaseData previousLeases = ZipperLeaseData.get(level);
        ZipperLeaseData leases = new ZipperLeaseData();
        Map<BlockPos, BlockState> previous = new LinkedHashMap<>();
        Hider hider = new Hider(level, new GameProfile(UUID.randomUUID(), "StickyLanding"));
        Mob host = EntityType.COW.create(level);
        Mob inside = EntityType.PIG.create(level);
        Mob caster = EntityType.ZOMBIE.create(level);
        try {
            // A closed zipper leaves a history entry. Keep this one in the fixture.
            level.getDataStorage().set(ZipperLeaseData.FILE_NAME, leases);
            for (BlockPos pos : List.of(hostCell, hostCell.south(), hostCell.west(), wall, wall.north(), wall.south())) {
                previous.put(pos.below(), level.getBlockState(pos.below()));
                previous.put(pos, level.getBlockState(pos));
                level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), QUIET);
            }
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), QUIET);
            Vec3 eyes = Vec3.atCenterOf(wall.north(3));
            hider.moveTo(eyes.x, eyes.y - hider.getEyeHeight(), eyes.z, 0.0F, 0.0F);
            level.addNewPlayer(hider);
            GameType own = hider.gameMode.getGameModeForPlayer();
            StandPower power = PowerClass.STAND.attachGet(hider);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(StickyFingersAddon.STICKY_FINGERS.get()))
                            .status() == StandPowerTransitions.Status.APPLIED, "Could not grant Sticky Fingers");
            power.skipProgression();
            power.setResolveLevel(power.getMaxResolveLevel());
            helper.assertTrue(StickyFingersAddon.STICKY_FINGERS.get().summon(hider, power), "Could not summon Sticky Fingers");
            var stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            power.setStamina(power.getMaxStamina());
            press(helper, hider, StickyFingersAddon.ZIPPER_NAME);
            AbilityInput.keyRelease(KEY, hider);
            hider.setShiftKeyDown(true);
            press(helper, hider, StickyFingersAddon.ZIPPER_NAME);
            AbilityInput.keyRelease(KEY, hider);
            hider.setShiftKeyDown(false);
            BlockState open = level.getBlockState(wall);
            helper.assertTrue(ZipperInGround.isOpenZipper(open) && open.getValue(StickyFingersZipperBlock.THROUGH)
                            && open.getValue(StickyFingersZipperBlock.FACING) == Direction.NORTH,
                    "The zipper must open towards the north and through the wall");
            inside.setPos(Vec3.atBottomCenterOf(wall));
            Vec3 at = Vec3.atBottomCenterOf(hostCell);
            host.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            caster.setPos(Vec3.atBottomCenterOf(centre.north(3)));
            for (Mob mob : List.of(inside, host, caster)) {
                mob.setNoAi(true);
                helper.assertTrue(level.addFreshEntity(mob), "Could not add " + mob.getType());
            }
            hider.moveTo(at.x, at.y, at.z - 2, 0.0F, 0.0F);
            stand.setPos(hider.position().add(0, 0, 1));
            LivingComponentAction.getComponent(hider).entityAim.setTarget(new ActionTarget(host));
            press(helper, hider, StickyFingersAddon.HIDE_IN_MOB_NAME);
            LivingComponentAction actions = LivingComponentAction.getComponent(stand);
            for (int tick = 0; tick < 60 && actions.getAction() != null; tick++) {
                actions.tick();
            }
            AbilityInput.keyRelease(KEY, hider);
            hider.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).updatePosition();
            helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == host
                            && hider.position().equals(host.position()) && hider.gameMode.getGameModeForPlayer() == GameType.SPECTATOR
                            && own != GameType.SPECTATOR && Direction.fromYRot(host.getYRot()) == Direction.SOUTH,
                    "The charge did not hide the user in the cow");
            helper.assertTrue(level.setBlock(hostCell.south(), Blocks.LAVA.defaultBlockState(), QUIET)
                            && level.setBlock(wall.north(), Blocks.LAVA.defaultBlockState(), QUIET),
                    "Both preferred exits must contain lava");
            float health = inside.getHealth();
            StandNullificationEvent.post(caster, caster.position(), 16.0D,
                    ResourceLocation.fromNamespaceAndPath("geraddon", "disabler"));
            helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == null && !hider.noPhysics
                            && hider.gameMode.getGameModeForPlayer() == own && hider.hurtSources.isEmpty()
                            && hider.blockPosition().equals(hostCell.west()) && level.noCollision(hider)
                            && level.getBlockState(hider.blockPosition().below()).is(Blocks.STONE)
                            && !hider.getBoundingBox().intersects(host.getBoundingBox())
                            && !level.containsAnyLiquid(hider.getBoundingBox()) && !hider.isOnFire(),
                    "The hidden user did not come out unharmed on the floor west of the cow at " + hider.position());
            helper.assertTrue(leases.getAt(wall) == null && level.getBlockState(wall).is(Blocks.STONE)
                            && inside.position().equals(Vec3.atBottomCenterOf(wall.south())) && level.noCollision(inside)
                            && level.getBlockState(inside.blockPosition().below()).is(Blocks.STONE)
                            && !level.containsAnyLiquid(inside.getBoundingBox()) && !inside.isOnFire()
                            && inside.getHealth() == health,
                    "The zipper did not close with its occupant unharmed on the south floor at " + inside.position());
        }
        finally {
            try {
                AbilityInput.keyRelease(KEY, hider);
                LivingComponentPossession.setPossessionTarget(hider, null, null);
                if (leases.getAt(wall) != null) {
                    leases.closeLease(level, leases.getAt(wall), ZipperCloseReason.ABILITY_LOST);
                }
                StandPower power = StandPower.get(hider);
                if (power != null && power.isSummoned()) {
                    power.getPowerType().forceUnsummon(hider, power);
                }
                EventHooks.firePlayerLoggedOut(hider);
                level.removePlayerImmediately(hider, Entity.RemovalReason.DISCARDED);
                host.discard();
                inside.discard();
                caster.discard();
                previous.forEach((pos, state) -> level.setBlock(pos, state, QUIET));
            }
            finally {
                level.getDataStorage().set(ZipperLeaseData.FILE_NAME, previousLeases);
            }
        }
        helper.succeed();
    }

    private static void press(GameTestHelper helper, Hider hider, String name) {
        StandPower power = StandPower.get(hider);
        AvailableAbilities moves = new AvailableAbilities();
        moves.update(power, power.getMoveset());
        var input = moves.getContextVariationContainer(name);
        helper.assertTrue(input != null && input.ability == power.getAbility(name)
                        && AbilityInput.withConditionCheck(input, hider, InputMethod.HOLD),
                "The slot did not offer " + name);
        BufferingState pressed = BufferingState.clickCanBuffer();
        AbilityInput.keyPress(KEY, input.ability, hider, null, InputMethod.HOLD, 0, pressed, input.ability.abilityId);
        helper.assertTrue(pressed.isActionSuccess, "The press did not start " + name);
    }
}
