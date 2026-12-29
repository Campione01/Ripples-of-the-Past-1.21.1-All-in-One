package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.PUNCH_MOVE;
import static rotp.addons.oasis.OasisAddon.SPIT_MOVE;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

/** A creature that wears it strikes and spits. It softens no ground and takes nobody under. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureGameTests {
    private static final Set<String> ALLOWED = Set.of("oasis_barrage", "oasis_heavy_punch", "oasis_punch", "oasis_stone_spit");
    private static final short KEY = 78;

    private CreatureGameTests() {}

    @GameTest(template = "empty", batch = "oasis_creature", timeoutTicks = 200)
    public static void aCreatureStrikesAndSpitsButSoftensNothing(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Zombie[] zombie = new Zombie[1];
        Cow[] cow = new Cow[1];
        s.at(0, () -> {
            zombie[0] = s.mob(EntityType.ZOMBIE, -3, 3);
            StandPower power = PowerClass.STAND.attachGet(zombie[0]);
            s.check(StandPowerTransitions.insert(power, new StandInstance(OasisAddon.OASIS.get())).applied(), "It does not take the Stand");
            power.setResolveLevel(power.getMaxResolveLevel());
            power.setStamina(power.getMaxStamina());
            OasisAddon.OASIS.get().summon(zombie[0], power);
            cow[0] = s.mob(EntityType.COW, 0, 3);
        });
        // As a goal of a creature that fights does.
        for (int i = 1; i < 30; i++) {
            s.at(i, () -> zombie[0].getLookControl().setLookAt(cow[0], 180, 90));
        }
        s.at(4, () -> {
            StandPower power = StandPower.get(zombie[0]);
            s.check(OasisAddon.controller(zombie[0]) != null && zombie[0].getArmorValue() > 2, "It does not wear the suit");
            Set<String> may = new TreeSet<>();
            for (String move : List.of(PUNCH_MOVE, OasisAddon.BARRAGE_MOVE, OasisAddon.HEAVY_MOVE, OasisAddon.SHOCK_MOVE,
                    OasisAddon.SOFTEN_GROUND, OasisAddon.GRAB_MOVE, SPIT_MOVE, OasisAddon.SPIKES_MOVE, OasisAddon.LISTEN_MOVE,
                    OasisAddon.DRAG_MOVE)) {
                if (power.getAbility(move).checkConditions(power).isPositive()) {
                    may.add(move);
                }
            }
            s.check(may.equals(ALLOWED), () -> "It may use " + may);
            press(s, zombie[0], SPIT_MOVE);
        });
        s.at(14, () -> {
            s.check(cow[0].getHealth() < cow[0].getMaxHealth(), "Its stones hit nothing");
            cow[0].setHealth(cow[0].getMaxHealth());
            cow[0].moveTo(zombie[0].getX() + 2, zombie[0].getY(), zombie[0].getZ());
        });
        s.at(18, () -> {
            // The AI of the creatures' add-on tells the core whom it aims at, for the creature and for its Stand.
            LivingComponentAction.getComponent(zombie[0]).entityAim.setTarget(new ActionTarget(cow[0]));
            LivingComponentAction.getComponent(OasisAddon.controller(zombie[0])).entityAim.setTarget(new ActionTarget(cow[0]));
            press(s, zombie[0], PUNCH_MOVE);
        });
        s.at(30, () -> {
            s.check(cow[0].getHealth() < cow[0].getMaxHealth(), "Its fist hit nothing");
            helper.succeed();
        });
    }

    private static void press(OasisScene s, Zombie zombie, String name) {
        Ability ability = StandPower.get(zombie).getAbility(name);
        BufferingState result = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, ability, zombie, null, InputMethod.CLICK, 0, result, ability.getAbilityId());
        AbilityInput.keyRelease(KEY, zombie);
        s.check(result.isActionSuccess, "The creature's press did not start " + name);
    }
}
