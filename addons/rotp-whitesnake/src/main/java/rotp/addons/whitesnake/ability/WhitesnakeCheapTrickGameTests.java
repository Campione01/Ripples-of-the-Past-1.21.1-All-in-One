package rotp.addons.whitesnake.ability;

import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.aimAt;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.assertDiscCheck;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.disconnect;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.faceWith;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.perform;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.player;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.summon;
import static rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.whenEntitiesTick;

import java.util.List;

import com.cheaptrick.addon.logic.CheapTrickBodies;
import com.cheaptrick.addon.logic.CheapTrickManager;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.ability.WhitesnakeStaminaGameTests.Recorder;
import rotp.addons.whitesnake.standdisc.CheapTrickDisc;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * The owner, R778: Whitesnake's Stand disc removal rids somebody of Cheap Trick, before it touches the Stand of their own.
 * Cheap Trick is there in the run with the optional modules; without it the same presses do what they always did.
 */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakeCheapTrickGameTests {
    private static final String TEMPLATES = "rotp_ws_memory";
    private static final String STAND_DISC = "whitesnake_remove_stand_disc";
    private static final ResourceLocation CHEAP_TRICK =
            ResourceLocation.fromNamespaceAndPath("cheaptrickaddon", "cheap_trick");

    private WhitesnakeCheapTrickGameTests() {}

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "ws_far_cheap_trick_first", timeoutTicks = 60)
    public static void cheapTrickGoesOntoTheDiscBeforeItsHostsOwnStand(GameTestHelper helper) {
        boolean present = present(helper);
        whenEntitiesTick(helper, () -> {
            Recorder helping = player(helper, "ws-trick");
            Recorder host = player(helper, "ws-trick-host");
            Scoreboard board = helper.getLevel().getScoreboard();
            PlayerTeam team = board.addPlayerTeam("ws-trick-" + helper.getTick());
            try {
                team.setAllowFriendlyFire(false);
                StandEntity stand = summon(helper, helping);
                StandPower power = StandPower.get(helping);
                StandPower own = StandPower.get(host);
                own.setStand(ModStands.STAR_PLATINUM.get());
                Ability ability = power.getAbility(STAND_DISC);
                helping.getInventory().clearContent();
                host.setPos(helping.position().add(0.0D, 0.0D, 3.0D));
                helper.assertTrue(!CheapTrickDisc.isAt(host) && !CheapTrickDisc.isBody(host), "It is where it is not");
                if (present) {
                    Trick.on(helper, host);
                    // a friend may be helped, though Whitesnake takes no friend's own Stand
                    board.addPlayerToTeam(helping.getScoreboardName(), team);
                    board.addPlayerToTeam(host.getScoreboardName(), team);
                    aimAt(helping, host);
                    assertDiscCheck(helper, ability, power, null, "a friend who carries Cheap Trick");
                    float stamina = power.getStamina();
                    perform(ability, stand, helping);
                    helper.assertTrue(!Trick.isOn(host) && !Trick.exists(helper) && own.getPowerType() == ModStands.STAR_PLATINUM.get(),
                            "Not Cheap Trick came off, or not it alone: " + Trick.isOn(host) + ", own " + own.getPowerType());
                    helper.assertTrue(host.isAlive() && host.getHealth() == host.getMaxHealth(), "It cost the host health");
                    helper.assertTrue(CHEAP_TRICK.equals(heldStand(helping)), "The disc in the hand is " + heldStand(helping));
                    helper.assertTrue(power.getStamina() == stamina - WhitesnakeRemoveStandDiscAbility.EXTRACTION_STAMINA_COST
                                    && power.getAbilityCooldown(STAND_DISC) == WhitesnakeRemoveStandDiscAbility.COOLDOWN_TICKS,
                            "It cost " + (stamina - power.getStamina()) + " stamina and " + power.getAbilityCooldown(STAND_DISC)
                                    + " ticks, any Stand 300 and 30");
                    power.resetAbilityCooldowns();
                    aimAt(helping, host);
                    assertDiscCheck(helper, ability, power, "jojo.message.action_condition.whitesnake_protected_disc",
                            "the friend's own Stand");
                    board.removePlayerFromTeam(helping.getScoreboardName(), team);
                    board.removePlayerFromTeam(host.getScoreboardName(), team);
                }
                helping.getInventory().clearContent();
                aimAt(helping, host);
                assertDiscCheck(helper, ability, power, null, "a host with nothing left but the Stand of their own");
                perform(ability, stand, helping);
                helper.assertTrue(!own.hasPower() && ModStands.STAR_PLATINUM.getId().equals(heldStand(helping)),
                        "The next press did not take the host's own Stand: " + own.getPowerType());
                helper.succeed();
            }
            finally {
                board.removePlayerTeam(team);
                if (present) {
                    Trick.on(helper, null);
                }
                disconnect(host);
                disconnect(helping);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "ws_far_cheap_trick_steered", timeoutTicks = 80)
    public static void aSteeredWhitesnakeTakesCheapTrickItselfOffABack(GameTestHelper helper) {
        boolean present = present(helper);
        Recorder user = player(helper, "ws-trick-steer");
        Recorder host = player(helper, "ws-trick-steer-host");
        StandEntity stand = summon(helper, user);
        user.getInventory().clearContent();
        // A disc in the hand is meant for a creature, never for Cheap Trick itself.
        StandInstance red = new StandInstance(ModStands.MAGICIANS_RED.get());
        user.setItemInHand(InteractionHand.MAIN_HAND, StandDiscItem.withStand(red));
        Runnable end = () -> {
            if (present) {
                Trick.on(helper, null);
            }
            disconnect(host);
            disconnect(user);
        };
        if (!present) {
            helper.assertTrue(!CheapTrickDisc.isAt(host) && !CheapTrickDisc.takeTo(host, user), "A disc came of nothing");
            end.run();
            helper.succeed();
            return;
        }
        Vec3 away = user.position().add(0.0D, 0.0D, -25.0D);
        Vec3 here = user.position();
        var sequence = helper.startSequence();
        // somebody else's back, then the user's own: they steer Whitesnake round behind themselves
        for (Recorder back : List.of(host, user)) {
            sequence.thenExecute(() -> {
                back.setPos(here);
                (back == host ? user : host).setPos(away);
                Trick.on(helper, back);
            }).thenIdle(3).thenExecute(orEnd(end, () -> {
                StandPower power = StandPower.get(user);
                power.setStamina(power.getMaxStamina());
                power.resetAbilityCooldowns();
                LivingEntity body = Trick.body(helper);
                helper.assertTrue(body != null && CheapTrickDisc.isBody(body) && CheapTrickDisc.isAt(body), "Fixture: no body");
                stand.setManuallyControlled(true);
                stand.setPos(back.position().subtract(back.getLookAngle().multiply(2.5D, 0.0D, 2.5D)));
                faceWith(stand, body);
                Ability ability = power.getAbility(STAND_DISC);
                LivingComponentAction.getAim(stand).setTarget(new ActionTarget(body));
                String whose = back == host ? "somebody else's back" : "the user's own back";
                assertDiscCheck(helper, ability, power, null, "Cheap Trick on " + whose);
                perform(ability, stand, user);
                helper.assertTrue(!Trick.isOn(back) && !Trick.exists(helper) && back.getHealth() == back.getMaxHealth(),
                        "It is still on " + whose + ", or cost health: " + back.getHealth());
                helper.assertTrue(ModStands.MAGICIANS_RED.getId().equals(heldStand(user)) && discs(user) == (back == host ? 1 : 2),
                        "Off " + whose + " the user holds " + heldStand(user) + " and has " + discs(user) + " discs of it");
            }));
        }
        sequence.thenExecute(end).thenSucceed();
    }

    private static Runnable orEnd(Runnable end, Runnable rows) {
        return () -> {
            try {
                rows.run();
            }
            catch (RuntimeException failure) {
                end.run();
                throw failure;
            }
        };
    }

    private static boolean present(GameTestHelper helper) {
        boolean present = ModList.get().isLoaded(CHEAP_TRICK.getNamespace());
        helper.assertTrue(present == Boolean.getBoolean("rotp.wsMemory.expectLoveTrain"),
                "The run with the optional modules lacks Cheap Trick, or the one without them has it");
        return present;
    }

    private static ResourceLocation heldStand(Recorder player) {
        StandInstance stand = StandDiscItem.getStandInstance(player.getMainHandItem());
        return stand != null ? stand.getStandId() : null;
    }

    private static int discs(Recorder player) {
        int discs = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            StandInstance on = StandDiscItem.getStandInstance(player.getInventory().getItem(slot));
            discs += on != null && CHEAP_TRICK.equals(on.getStandId()) ? 1 : 0;
        }
        return discs;
    }

    /** Named only when Cheap Trick is loaded. */
    private static final class Trick {
        static void on(GameTestHelper helper, LivingEntity host) {
            CheapTrickManager.assign(server(helper), host);
        }

        static boolean isOn(LivingEntity host) {
            return CheapTrickManager.isCarrier(host);
        }

        static boolean exists(GameTestHelper helper) {
            return com.cheaptrick.addon.data.CheapTrickData.get(server(helper)).exists();
        }

        static LivingEntity body(GameTestHelper helper) {
            return CheapTrickBodies.find(server(helper));
        }

        private static MinecraftServer server(GameTestHelper helper) {
            return helper.getLevel().getServer();
        }
    }
}
