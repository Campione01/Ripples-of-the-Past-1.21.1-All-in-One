package com.cheaptrick.addon.logic;

import static com.cheaptrick.addon.logic.CheapTrickAnswersGameTests.stand;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.profile;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.api.CheapTricks;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.logic.CheapTrickGameTests.Scene;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.impl.stands.crazydiamond.CrazyDHealAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.DamageUtil;

/** Ways to be rid of it that hurt nobody. */
@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickRescueGameTests {
    static final short KEY = 31;

    private CheapTrickRescueGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_restored")
    public static void aHelpersCrazyDiamondThatRestoresTheHostSendsItHome(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer host = scene.player(profile("CTRestored"), 0);
            ServerPlayer healer = scene.player(profile("CTHealer"), 4);
            stand(host, ModStands.THE_WORLD.get());
            stand(healer, ModStands.CRAZY_DIAMOND.get());
            CheapTrickManager.assign(scene.server, host);
            Vec3 home = scene.data.home().at();
            host.setPos(scene.origin.add(6, 0, 0));
            scene.tick();

            restore(healer, host);
            freed(scene, host, home);
            helper.assertTrue(StandPower.get(host).getPowerType() == ModStands.THE_WORLD.get(), "The host lost their own Stand");
            scene.fly(20);
            helper.assertTrue(scene.data.loose() != null && scene.data.loose().goal() == null && scene.body().position().equals(home),
                    "It did not fly home: " + scene.data.loose());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_own_diamond")
    public static void onesOwnCrazyDiamondHasToBeSteeredBehindOnesBack(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer host = scene.player(profile("CTOwnDiamond"), 0);
            stand(host, ModStands.CRAZY_DIAMOND.get());
            CheapTrickManager.assign(scene.server, host);
            CheapTrickManager.protect(scene.server, host, 0);
            Vec3 home = scene.data.home().at();
            host.setPos(scene.origin.add(3, 0, 0));
            scene.tick();
            StandEntity diamond = StandPower.get(host).getSummonedStandEntity();
            diamond.setPos(host.position().add(0, 0, -2));
            diamond.lookAt(EntityAnchorArgument.Anchor.EYES, scene.body().getBoundingBox().getCenter());

            helper.assertTrue(!blow(diamond, scene.body()) && scene.data.isCarrier(host.getUUID()),
                    "A Stand at its user's side struck what is on their back");
            diamond.setManuallyControlled(true);
            helper.assertTrue(blow(diamond, scene.body()), "The steered Stand did not reach the body");
            ServerEvents.checkGaze(scene.server, host);
            freed(scene, host, home);

            // Loose, her blow hurts it like anybody's.
            scene.fly(2);
            CheapTrickEntity body = scene.body();
            blow(diamond, body);
            helper.assertTrue(body.getHealth() < CheapTrickEntity.MAX_HEALTH && scene.data.loose().health() == body.getHealth(),
                    "Her blow did not hurt the loose body");
        }
        helper.succeed();
    }

    private static boolean blow(StandEntity striker, CheapTrickEntity body) {
        return striker.hurtWithStandAttack(body, DamageUtil.make(striker.level(), ModDamageTypes.STAND_ATTACK, striker), 3);
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_disc_of_body")
    public static void itsDiscComesOffTheHostAndOffTheLooseBody(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer host = scene.player(profile("CTDiscHost"), 0);
            stand(host, ModStands.THE_WORLD.get());
            helper.assertTrue(CheapTricks.takeDisc(host).isEmpty(), "A disc came of nothing");
            for (boolean loose : new boolean[] {false, true}) {
                CheapTrickManager.assign(scene.server, host);
                scene.tick();
                CheapTrickEntity body = scene.body();
                helper.assertTrue(CheapTricks.host(scene.server) == host && CheapTricks.isCarriedBy(host)
                        && CheapTricks.isBody(body) && CheapTricks.hostOf(body) == host, "The questions are answered wrongly");
                if (loose) {
                    helper.assertTrue(CheapTricks.sendHome(host) && !CheapTricks.sendHome(host), "It is sent home once");
                }
                LivingEntity from = loose ? body : host;
                ItemStack disc = CheapTricks.takeDisc(from);
                helper.assertTrue(StandDiscItem.getStandInstance(disc).getStandType() == CheapTrickAddon.CHEAP_TRICK.get()
                        && StandDiscItem.isPutOut(disc) && !scene.data.exists() && CheapTricks.takeDisc(from).isEmpty(),
                        "The disc is not Cheap Trick's, or it is still there");
                helper.assertTrue(StandPower.get(host).getPowerType() == ModStands.THE_WORLD.get()
                        && host.getHealth() == host.getMaxHealth(), "The host lost their own Stand or was hurt");
                StandDiscItem.takePutOut(host, disc);
                scene.tick();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_no_witness")
    public static void whoIsNamedNoWitnessSeesNoBack(GameTestHelper helper) {
        var rule = CheapTrickAddon.id("gametest_no_witness");
        try (Scene scene = new Scene(helper)) {
            ServerPlayer host = scene.player(profile("CTUnseen"), 0);
            ServerPlayer friend = scene.player(profile("CTLooksAway"), -4);
            CheapTrickManager.assign(scene.server, host);
            CheapTrickManager.protect(scene.server, host, 0);
            friend.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            CheapTricks.noWitness(rule, (observer, carrier) -> observer == friend && carrier == host);
            ServerEvents.checkGaze(scene.server, host);
            helper.assertTrue(CheapTrickManager.isCarrier(host), "The look of somebody who is no witness counted");
            CheapTricks.noWitness(rule, (observer, carrier) -> false);
            ServerEvents.checkGaze(scene.server, host);
            helper.assertTrue(!host.isAlive(), "setup: the look does not count at all");
        }
        finally {
            CheapTricks.noWitness(rule, (observer, carrier) -> false);
        }
        helper.succeed();
    }

    private static void freed(Scene scene, ServerPlayer host, Vec3 home) {
        long now = CheapTrickManager.now(scene.server);
        scene.helper.assertTrue(!CheapTrickManager.isCarrier(host) && host.getHealth() == host.getMaxHealth()
                && scene.data.loose() != null && scene.data.loose().prey().equals(host.getUUID())
                && scene.data.loose().goal().at().equals(home) && scene.data.loose().calmUntil() == now + 100,
                "It was not sent home off an unhurt host: " + scene.data.loose() + ", health " + host.getHealth());
    }

    /** The healer aims at this one and presses the key of the restoring, which then does one tick. */
    private static void restore(ServerPlayer healer, LivingEntity target) {
        StandPower power = StandPower.get(healer);
        StandEntity diamond = power.getSummonedStandEntity();
        Ability heal = power.getAbility("heal");
        healer.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        LivingComponentAction.getComponent(healer).setUserAimFromClient(new ActionTarget(target));
        BufferingState pressed = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, heal, healer, null, InputMethod.HOLD, 0, pressed, heal.getAbilityId());
        if (!pressed.isActionSuccess || !(diamond.getCurStandAction() instanceof CrazyDHealAbility.HealingAction restoring)) {
            throw new IllegalStateException("setup: the restoring did not begin");
        }
        restoring.restoreTarget(restoring.getTaskTarget(healer.level()), diamond);
        AbilityInput.keyRelease(KEY, healer);
    }
}
