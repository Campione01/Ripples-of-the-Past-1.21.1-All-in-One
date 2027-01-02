package rotp.addons.stonefree.ability;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stonefree.StoneFreeAddon;
import rotp.addons.stonefree.StoneFreeServices;
import rotp.addons.stonefree.entity.StoneFreeStandEntity;
import rotp.addons.stonefree.entity.StoneFreeStringEntity;
import rotp.core.gametest.GameTestClientLevel;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Strings that pull a player. 1.16 pulled on both sides and sent nothing: the player's own client moves them. What the server
 * sent instead came a tick late, with its own friction in it: a tenth slower in the air, half the first step off the ground.
 */
@GameTestHolder("rotp_sf_barrier_review")
@PrefixGameTestTemplate(false)
public final class StoneFreeOwnClientGameTests {
    private static final short KEY = 31;
    private static final int TICKS_AT_MOST = 40;

    private StoneFreeOwnClientGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review")
    public static void theUsersGrappleMovesAPlayerByTheirOwnClient(GameTestHelper helper) {
        // above the barriers around the plot, where a string would catch at once
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 8, 1)));
        BlockPos anchor = BlockPos.containing(at.add(0, 12, 0));
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "StringClimber", at, packet -> {});
        try {
            helper.getLevel().setBlockAndUpdate(anchor, Blocks.STONE.defaultBlockState());
            user.setXRot(-90);
            user.xRotO = -90;
            StoneFreeStandEntity stand = summon(helper, user);
            StoneFreeStringEntity string = throwString(helper, user, stand, StoneFreeAddon.USER_GRAPPLE_NAME,
                    InputEventType.PRESS_CLICK, StoneFreeStringEntity::isAttachedToBlock);

            Vec3 pull = Vec3.atCenterOf(anchor).subtract(user.position()).normalize().scale(StoneFreeStringEntity.GRAPPLE_PULL_SPEED);
            assertPull(helper, string, user, pull);
            string.setRemoved(Entity.RemovalReason.DISCARDED);
            helper.assertTrue(user.getDeltaMovement().equals(pull), "1.16 left the user's own pull on them when the string went; "
                    + "they move by " + user.getDeltaMovement());
        }
        finally {
            leave(user);
            helper.getLevel().setBlockAndUpdate(anchor, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review")
    public static void theStandsGrappleMovesACaughtPlayerByTheirOwnClient(GameTestHelper helper) {
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 8, 1)));
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "StringUser", at, packet -> {});
        ServerPlayer caught = GameTestPlayers.addServerPlayer(helper, "StringCatch", at.add(0, 12, 0), packet -> {});
        // wide enough for a string thrown from the Stand's hand
        caught.getAttribute(Attributes.SCALE).setBaseValue(4);
        caught.refreshDimensions();
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            user.setXRot(-90);
            user.xRotO = -90;
            StoneFreeStandEntity stand = summon(helper, user);
            stand.setXRot(-90);
            stand.xRotO = -90;
            StoneFreeStringEntity string = throwString(helper, user, stand, StoneFreeAddon.GRAPPLE_ENTITY_NAME,
                    InputEventType.PRESS_HOLD, thrown -> thrown.getEntityAttachedTo() == caught);

            Vec3 pull = stand.position().subtract(caught.position()).normalize()
                    .scale(StoneFreeStringEntity.STAND_GRAPPLE_PULL_SPEED);
            assertPull(helper, string, caught, pull);
            string.setRemoved(Entity.RemovalReason.DISCARDED);
            helper.assertTrue(caught.getDeltaMovement().equals(Vec3.ZERO),
                    "The string is gone and its catch flies on by " + caught.getDeltaMovement());
        }
        finally {
            server.setPvpAllowed(pvp);
            leave(user);
            caught.discard();
        }
        helper.succeed();
    }

    /** One tick of the string on the server and one on the client of the player it pulls. */
    private static void assertPull(GameTestHelper helper, StoneFreeStringEntity string, ServerPlayer pulled, Vec3 pull) {
        pulled.hurtMarked = false;
        pulled.setDeltaMovement(Vec3.ZERO);
        string.tick();
        helper.assertTrue(string.isAlive() && pulled.getDeltaMovement().distanceTo(pull) < 1.0E-6,
                "fixture: the string pulls by " + pulled.getDeltaMovement() + " on the server, not by " + pull);
        helper.assertTrue(!pulled.hurtMarked, "The server sends the pulled player their motion as well");
        pulled.setDeltaMovement(Vec3.ZERO);
        // without the Stand: on a client it asks the one who looks whether it is a target
        new GameTestClientLevel(helper.getLevel()).play(string::tick, string, pulled);
        helper.assertTrue(pulled.getDeltaMovement().distanceTo(pull) < 1.0E-6,
                "The string pulls the player by " + pulled.getDeltaMovement() + " on their client, not by " + pull);
    }

    private static StoneFreeStringEntity throwString(GameTestHelper helper, ServerPlayer user, StoneFreeStandEntity stand,
            String name, InputEventType event, Predicate<StoneFreeStringEntity> caught) {
        StandPower power = StandPower.get(user);
        power.recomputeAvailableMoves();
        GameTestClientPackets.press(user, KEY, power.getAbility(name), event);
        StoneFreeStringEntity string = null;
        for (int tick = 0; tick < TICKS_AT_MOST && (string == null || !caught.test(string)); tick++) {
            stand.tickCount++;
            LivingComponentAction.getComponent(stand).tick();
            LivingComponentAction.getComponent(user).tick();
            if (string == null) {
                string = helper.getLevel().getEntitiesOfClass(StoneFreeStringEntity.class, user.getBoundingBox().inflate(8),
                        thrown -> StoneFreeServices.userOf(thrown.getOwner()) == user).stream().findFirst().orElse(null);
            }
            else {
                string.tick();
            }
        }
        helper.assertTrue(string != null && caught.test(string), "fixture: " + name + " caught nothing: " + string);
        return string;
    }

    private static StoneFreeStandEntity summon(GameTestHelper helper, ServerPlayer user) {
        var power = PowerClass.STAND.attachGet(user);
        var type = StoneFreeAddon.STONE_FREE.get();
        power.setStand(type);
        power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
        power.skipProgression();
        power.setResolveLevel(4);
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(type.summon(user, power), "Could not summon Stone Free");
        StoneFreeStandEntity stand = StoneFreeServices.controller(user);
        stand.summonLockTicks = 0;
        return stand;
    }

    private static void leave(ServerPlayer user) {
        StoneFreeServices.discardUserGrapples(user);
        StandPower power = StandPower.get(user);
        if (power != null && power.isSummoned()) {
            power.getPowerType().forceUnsummon(user, power);
        }
        user.discard();
    }
}
