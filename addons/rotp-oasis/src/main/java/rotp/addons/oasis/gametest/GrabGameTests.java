package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.GRAB_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.addons.oasis.ground.Sunken;
import rotp.core.powersystem.ability.controls.InputMethod;

/** The hand that melts what it holds, on the ground and from inside it. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class GrabGameTests {
    private static final float EAST = -90;

    private GrabGameTests() {}

    @GameTest(template = "empty", batch = "oasis_grab", timeoutTicks = 260)
    public static void whatHeHoldsMeltsWhereItIs(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Zombie[] zombie = new Zombie[1];
        double[] from = new double[1];
        s.at(0, () -> {
            user.summon();
            user.look(EAST, 5);
            user.press(GRAB_MOVE, InputMethod.HOLD);
        });
        s.at(4, () -> {
            user.letGo();
            s.check(!user.power().isAbilityOnCooldown(GRAB_MOVE), "A hand that met nobody has a cooldown");
            zombie[0] = s.mob(EntityType.ZOMBIE, 2, 0);
            for (EquipmentSlot slot : new EquipmentSlot[] { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET }) {
                zombie[0].setItemSlot(slot, new ItemStack(switch (slot) {
                    case HEAD -> Items.DIAMOND_HELMET;
                    case CHEST -> Items.DIAMOND_CHESTPLATE;
                    case LEGS -> Items.DIAMOND_LEGGINGS;
                    default -> Items.DIAMOND_BOOTS;
                }));
            }
            from[0] = zombie[0].getX();
        });
        s.at(8, () -> user.press(GRAB_MOVE, InputMethod.HOLD));
        s.at(50, () -> {
            float lost = zombie[0].getMaxHealth() - zombie[0].getHealth();
            s.check(Math.abs(lost - 6) < 0.01F, () -> "Two seconds in his hand took " + lost + " through diamond armour");
            s.check(Math.abs(zombie[0].getX() - from[0]) < 0.01 && Math.abs(s.depthOf(zombie[0])) < 0.01,
                    () -> "It did not stay where he held it but is at " + zombie[0].position());
        });
        s.at(75, () -> {
            s.check(s.isFree(zombie[0]), "He holds it for longer than three seconds");
            s.check(user.power().isAbilityOnCooldown(GRAB_MOVE), "No cooldown");
            user.letGo();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_grab_wearer", timeoutTicks = 260)
    public static void aWearerWhoIsGrabbedLosesHisSoftGround(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Actor other = s.player(2.5, 0);
        other.takeStand();
        s.at(0, () -> {
            user.summon();
            other.summon();
            user.look(EAST, 0);
        });
        s.clientsFrom(1, 60);
        s.at(2, () -> other.press(SOFTEN_GROUND, InputMethod.CLICK));
        float[] stamina = new float[1];
        s.at(26, () -> {
            s.check(other.stand().isGroundSoft(), "His ground is not soft");
            user.press(GRAB_MOVE, InputMethod.HOLD);
        });
        s.at(29, () -> {
            s.check(Sunken.find(other.player) != null && Sunken.find(other.player).way() == Sunken.Way.HELD, "He is not held");
            s.check(!other.stand().isGroundSoft(), "He still pays for ground he cannot dive in");
            s.check(!other.power().isAbilityOnCooldown(SOFTEN_GROUND), "The cooldown alone would refuse him");
            stamina[0] = other.power().getStamina();
            s.check(!other.tries(SOFTEN_GROUND, InputMethod.CLICK), "Held, he may soften the ground");
        });
        s.at(32, () -> {
            s.check(Sunken.find(other.player) != null && Sunken.find(other.player).way() == Sunken.Way.HELD, "He softened himself free");
            s.check(!other.stand().isGroundSoft() && other.power().getStamina() >= stamina[0], "He paid for it");
            user.letGo();
        });
        s.at(45, () -> {
            s.check(s.isFree(other.player) && s.isFree(user.player), "Somebody is left in the ground");
            other.look(EAST, 0);
            other.forward = 1;
        });
        s.at(60, () -> {
            other.checkFollowed("let go");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_grab_under", timeoutTicks = 260)
    public static void fromInTheGroundHeTakesAPlayerUnder(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Actor other = s.player(2, 0);
        s.at(0, user::summon);
        s.clientsFrom(1, 110);
        s.at(2, () -> user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(4, () -> user.sneak(true));
        s.at(12, () -> user.sneak(false));
        s.at(24, () -> {
            s.check(Sunken.find(user.player).isInside() && s.depthOf(other.player) > 0.8, "The scene did not come about");
            user.look(EAST, 0);
            user.press(GRAB_MOVE, InputMethod.HOLD);
        });
        s.at(50, () -> {
            s.check(s.depthOf(other.player) > other.player.getBbHeight(), () -> "He is only " + s.depthOf(other.player) + " deep");
            other.checkFollowed("held");
            // One hit of four is enough to have him let go.
            user.player.invulnerableTime = 0;
            user.player.hurt(user.player.damageSources().mobAttack(s.mob(EntityType.ZOMBIE, -4, -4)), 12);
        });
        s.at(54, () -> {
            s.check(Sunken.find(other.player) == null || Sunken.find(other.player).way() != Sunken.Way.HELD, "He did not let go");
            s.check(other.player.getHealth() < other.player.getMaxHealth(), "Being held did not hurt");
        });
        s.at(100, () -> {
            s.check(s.depthOf(other.player) < 0.95, () -> "Let go, he is still " + s.depthOf(other.player) + " deep");
            helper.succeed();
        });
    }
}
