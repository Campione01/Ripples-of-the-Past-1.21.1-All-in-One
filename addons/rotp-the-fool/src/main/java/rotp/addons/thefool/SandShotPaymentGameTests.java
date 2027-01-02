package rotp.addons.thefool;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thefool.FoolSandAbility.Move;
import rotp.addons.thefool.entity.SandBulletEntity;
import rotp.addons.thefool.sand.SandData;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;

@GameTestHolder(TheFoolAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SandShotPaymentGameTests {
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void firstShotNeedsAccessibleSandAndStamina(GameTestHelper helper) {
        shoot(helper, Move.SAND_BULLET, 44, false);
        shoot(helper, Move.SAND_BULLET_BARRAGE, 68, false);
        shoot(helper, Move.SAND_BULLET_BARRAGE, 92, true);
        helper.succeed();
    }

    private static void shoot(GameTestHelper helper, Move move, int height, boolean loseStamina) {
        class Owner extends FakePlayer {
            boolean restricted = true;
            int breaks;

            Owner() {
                super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SandShot"));
            }

            @Override
            public boolean blockActionRestricted(Level level, BlockPos pos, GameType mode) {
                return restricted;
            }
        }
        Owner player = new Owner();
        var scene = new TheFoolGameTests.Scene(helper, height, false, player);
        var cfg = TheFoolConfig.COMMON;
        int stock = cfg.costSummon.get();
        SandData.setReservoir(player, stock);
        BlockPos sand = player.blockPosition().east(2);
        scene.putBlock(sand.below(), Blocks.STONE);
        scene.putBlock(sand, Blocks.SAND);
        scene.listen(BlockEvent.BreakEvent.class, event -> {
            if (event.getPlayer() == player && event.getPos().equals(sand) && ++player.breaks == 1) {
                event.setCanceled(true);
            }
        });
        scene.listen(EntityJoinLevelEvent.class, event -> {
            if (event.getEntity() instanceof SandBulletEntity bullet && bullet.getOwner() == player) {
                scene.spawned.add(bullet);
            }
        });
        float before = scene.power.getStamina();
        scene.check(!AbilityInput.withConditionCheck(scene.resolve(move.id), player, InputMethod.CLICK),
                "Protected sand admitted a shot");
        player.restricted = false;
        scene.press(move.id);
        var stand = scene.power.getSummonedStandEntity();
        scene.check(stand != null && SandData.getReservoir(player) == 0 && player.breaks == 0
                && scene.level.getBlockState(sand).is(Blocks.SAND) && !scene.power.isAbilityOnCooldown(move.id),
                "The press should pay for the summon alone");
        tickToShot(scene);
        scene.check(scene.spawned.isEmpty() && stand.getCurStandAction() == null && !scene.power.isAbilityOnCooldown(move.id)
                && player.breaks == 1 && scene.level.getBlockState(sand).is(Blocks.SAND)
                && scene.power.getStamina() == before && SandData.getReservoir(player) == 0,
                "The canceled extraction charged the shot");
        scene.press(move.id);
        if (loseStamina) {
            scene.power.setStamina(0);
        }
        tickToShot(scene);
        if (loseStamina) {
            scene.check(scene.spawned.isEmpty() && stand.getCurStandAction() == null && !scene.power.isAbilityOnCooldown(move.id)
                    && player.breaks == 1 && scene.level.getBlockState(sand).is(Blocks.SAND)
                    && SandData.getReservoir(player) == 0, "A dry first shot tried to take sand or kept its cooldown");
        }
        else {
            scene.check(player.breaks == 2 && scene.spawned.size() == 1 && scene.level.isEmptyBlock(sand)
                    && scene.power.isAbilityOnCooldown(move.id)
                    && SandData.getReservoir(player) == cfg.unitsPerBlock.get() - cfg.costBullet.get(),
                    "The first shot did not spend its sand once and start cooldown");
            scene.near(before - move.stamina, scene.power.getStamina(), "First shot stamina");
        }
    }

    private static void tickToShot(TheFoolGameTests.Scene scene) {
        var stand = scene.power.getSummonedStandEntity();
        int ticks = stand.summonLockTicks + 2;
        for (int i = 0; i < ticks && stand.getCurStandAction() != null && scene.spawned.isEmpty(); i++) {
            scene.level.tickNonPassenger(stand);
        }
    }
}
