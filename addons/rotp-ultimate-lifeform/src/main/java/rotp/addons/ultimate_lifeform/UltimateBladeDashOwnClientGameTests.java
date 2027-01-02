package rotp.addons.ultimate_lifeform;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;
import rotp.core.gametest.GameTestClientLevel;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;

/**
 * 1.16 UltimateLifeformBladeDash.perform leapt on both sides. A motion the server sends comes a tick late, after its own
 * tick of the player on the ground has taken almost half of it.
 */
@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateBladeDashOwnClientGameTests {
    private static final short KEY = 32_140;
    private static final int PRESS_TICK = 5;
    private static final int RELEASE_TICK = 20;
    private static final int CHECK_TICK = 25;

    private UltimateBladeDashOwnClientGameTests() {}

    @GameTest(template = "empty", batch = "ultimate_blade_dash_own_client", timeoutTicks = 40)
    public static void theBladeDashIsLeaptWholeByThePlayersOwnClient(GameTestHelper helper) {
        BlockPos ground = helper.absolutePos(new BlockPos(1, 83, 1));
        helper.getLevel().setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
        List<Vec3> sent = new ArrayList<>();
        ServerPlayer[] owner = {null};
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "BladeDashUser",
                Vec3.atBottomCenterOf(ground.above()), packet -> {
                    if (packet instanceof ClientboundSetEntityMotionPacket motion && owner[0] != null
                            && motion.getId() == owner[0].getId()) {
                        sent.add(new Vec3(motion.getXa(), motion.getYa(), motion.getZa()));
                    }
                });
        owner[0] = user;
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
        Runnable close = () -> {
            helper.getLevel().setBlockAndUpdate(ground, Blocks.AIR.defaultBlockState());
            power.setPowerType(null);
            user.discard();
        };
        EntityActionInstance[] dash = {null};
        // a player's own tick on the server runs after the level's, which sends the motions of the tick before
        for (int tick = 1; tick <= CHECK_TICK; tick++) {
            int now = tick;
            helper.runAfterDelay(tick, () -> guarded(close, () -> {
                if (now == 1) {
                    grant(helper, user, power);
                }
                if (now == PRESS_TICK) {
                    helper.assertTrue(user.onGround(), "Fixture: the player does not stand on the ground");
                    GameTestClientPackets.press(user, KEY, power.getAbility(UltimateLifeformSpec.BLADE_DASH_ATTACK.id),
                            InputEventType.PRESS_HOLD);
                    dash[0] = LivingComponentAction.getCurEntityAction(user);
                    helper.assertTrue(dash[0] != null, "Fixture: the Blade Dash was refused");
                }
                if (now == RELEASE_TICK) {
                    sent.clear();
                    GameTestClientPackets.release(user, KEY);
                    helper.assertTrue(dash[0].getPhase() == ActionPhase.PERFORM, "Fixture: the Blade Dash did not go off");
                }
                if (now == CHECK_TICK) {
                    check(helper, user, dash[0], sent, ground);
                    close.run();
                    helper.succeed();
                    return;
                }
                user.doTick();
            }));
        }
    }

    private static void grant(GameTestHelper helper, ServerPlayer user, PlayerPower power) {
        helper.assertTrue(power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()),
                "Fixture: could not grant Ultimate Lifeform");
        UltimateLifeformData data = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        data.setPreviousMode(user, PillarmanMode.LIGHT);
        data.setCommandEnergy(user, UltimateLifeformData.MAX_ENERGY);
        power.updateAvailableMoves();
    }

    private static void check(GameTestHelper helper, ServerPlayer user, EntityActionInstance dash, List<Vec3> sent,
            BlockPos ground) {
        helper.assertTrue(user.position().distanceTo(Vec3.atBottomCenterOf(ground.above())) > 1.0D,
                "Fixture: the server's own idea of the player did not leap");
        Vec3 leap = Vec3.directionFromRotation(-18.0F, user.getYRot())
                .scale(1.0D + user.getAttributeValue(Attributes.MOVEMENT_SPEED) * 20.0D)
                .multiply(1.0D, 0.05D, 1.0D);
        helper.assertTrue(sent.isEmpty(), "The server sends the dashing player " + sent + " in place of the leap " + leap);

        user.setDeltaMovement(Vec3.ZERO);
        new GameTestClientLevel(helper.getLevel()).play(dash::actionPerformStart, user);
        helper.assertTrue(user.getDeltaMovement().distanceTo(leap) < 1.0E-6D,
                "The player's own client leaps by " + user.getDeltaMovement() + ", not by " + leap);
    }

    private static void guarded(Runnable close, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
    }
}
