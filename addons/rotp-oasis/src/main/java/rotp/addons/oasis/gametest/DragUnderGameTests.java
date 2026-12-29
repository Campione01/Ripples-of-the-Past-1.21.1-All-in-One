package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.DRAG_MOVE;
import static rotp.addons.oasis.OasisAddon.GRAB_MOVE;
import static rotp.addons.oasis.OasisAddon.HEAVY_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.PUNCH_MOVE;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.LivingComponentAction;

/** The finisher: what it does and when, what breaks it, and that both of them stand on the ground when it is over. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class DragUnderGameTests {
    private static final float EAST = -90;
    private static final int PRESS = 4;
    /** The press, a second of holding, and one tick until its first own one. */
    private static final int GOES_OFF = PRESS + OasisSpec.CHARGE_TICKS + 1;

    private DragUnderGameTests() {}

    private static Cow cow(OasisScene s, double dx, float health) {
        Cow cow = s.mob(EntityType.COW, dx, 0);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        cow.setHealth(health);
        return cow;
    }

    private static OasisScene pressed(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 12);
        });
        s.clientsFrom(1, 130);
        s.at(PRESS, () -> s.user.press(DRAG_MOVE, InputMethod.HOLD));
        s.at(GOES_OFF + 2, s.user::letGo);
        return s;
    }

    @GameTest(template = "empty", batch = "oasis_drag", timeoutTicks = 300)
    public static void draggedUnderBeatenAndDrivenOut(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        Cow[] cow = new Cow[1];
        double[] highest = new double[1];
        s.at(1, () -> cow[0] = cow(s, 2.5, 200));
        s.at(GOES_OFF + OasisSpec.DRAG_DIVED_TICK - 1, () -> {
            s.check(s.depthOf(s.user.player) > 0.8, () -> "He dived only " + s.depthOf(s.user.player));
            s.check(cow[0].getHealth() == 200 && Math.abs(s.depthOf(cow[0])) < 0.05, "It is dragged before he has dived");
        });
        // The hands of his clip are 1.3 to 1.7 above his feet and a good third of a block before him, ankles 0.15 above the feet.
        for (int i = OasisSpec.DRAG_DIVED_TICK + 1; i < OasisSpec.DRAG_UNDER_TICK; i++) {
            int tick = i;
            s.at(GOES_OFF + i, () -> {
                double above = cow[0].getY() - s.user.player.getY();
                double aside = cow[0].position().subtract(s.user.player.position()).horizontalDistance();
                s.check(above > 1 && above < 1.75 && Math.abs(aside - OasisSpec.DRAG_GRIP_ASIDE_BLOCKS) < 0.15,
                        () -> "At tick " + tick + " he hangs " + above + " below it and " + aside + " aside");
            });
        }
        s.at(GOES_OFF + OasisSpec.DRAG_UNDER_TICK + 1, () -> {
            s.check(s.depthOf(cow[0]) > 2.3, () -> "It is only " + s.depthOf(cow[0]) + " deep");
            s.check(cow[0].getHealth() <= 196 && cow[0].getHealth() >= 193, () -> "Going under took " + (200 - cow[0].getHealth()));
        });
        s.at(GOES_OFF + OasisSpec.DRAG_BEATEN_TICK + 2, () -> s.check(Math.abs(cow[0].getHealth() - 166) < 0.1F,
                () -> "Ten fists later it has lost " + (200 - cow[0].getHealth())));
        for (int i = 0; i < 30; i++) {
            s.at(GOES_OFF + OasisSpec.DRAG_DRIVEN_TICK + i, () -> highest[0] = Math.max(highest[0], -s.depthOf(cow[0])));
        }
        s.at(GOES_OFF + OasisSpec.DRAG_TICKS + 30, () -> {
            s.check(highest[0] > 4 && highest[0] < 6, () -> "It flew " + highest[0] + " blocks");
            s.check(Math.abs(cow[0].getHealth() - 146) < 0.1F, () -> "In all it took " + (200 - cow[0].getHealth()));
            s.check(s.isFree(cow[0]) && Math.abs(s.depthOf(cow[0])) < 0.05, "It does not stand on the ground again");
            s.check(s.isFree(s.user.player) && Math.abs(s.depthOf(s.user.player)) < 0.05, () -> "He is left at " + s.depthOf(s.user.player));
            s.check(!s.user.stand().isGroundSoft(), "The ground is still soft");
            helper.succeed();
        });
    }

    /** From its start to its end nothing of the finisher is missing, and both stand on the floor they stood on. */
    private static void goesThrough(OasisScene s, double floor) {
        Cow[] cow = new Cow[1];
        double[] highest = new double[1];
        double y = s.feet.getY() + floor;
        s.at(1, () -> {
            cow[0] = cow(s, 2.5, 200);
            cow[0].setPos(cow[0].getX(), y, cow[0].getZ());
        });
        for (int i = 0; i < 30; i++) {
            s.at(GOES_OFF + OasisSpec.DRAG_DRIVEN_TICK + i, () -> highest[0] = Math.max(highest[0], cow[0].getY() - y));
        }
        s.at(GOES_OFF + OasisSpec.DRAG_TICKS + 30, () -> {
            s.check(Math.abs(cow[0].getHealth() - 146) < 0.1F, () -> "In all it took " + (200 - cow[0].getHealth()));
            s.check(highest[0] > 4 && highest[0] < 6, () -> "It flew " + highest[0] + " blocks");
            s.check(s.isFree(cow[0]) && Math.abs(cow[0].getY() - y) < 0.05, () -> "It is left at " + (cow[0].getY() - y));
            s.check(s.isFree(s.user.player) && Math.abs(s.user.player.getY() - y) < 0.05, () -> "He is left at " + (s.user.player.getY() - y));
            s.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_drag_click", timeoutTicks = 300)
    public static void aClickDoesNotBreakItOff(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        s.at(GOES_OFF + 10, () -> s.user.tries(PUNCH_MOVE, InputMethod.CLICK));
        s.at(GOES_OFF + 30, () -> s.user.tries(HEAVY_MOVE, InputMethod.CLICK));
        goesThrough(s, 0);
    }

    @GameTest(template = "empty", batch = "oasis_drag_floor", timeoutTicks = 300)
    public static void throughAThinFloorItComesBackUp(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        s.slabFloor();
        s.at(0, () -> {
            s.user.put(0, OasisScene.SLAB_FLOOR, 0);
            s.user.look(EAST, 12);
        });
        goesThrough(s, OasisScene.SLAB_FLOOR);
    }

    @GameTest(template = "empty", batch = "oasis_drag_two", timeoutTicks = 300)
    public static void anotherWearersHandDoesNotTakeItFromHim(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        // Beside the cow and not behind it: the core's aim takes a player before a creature on the same line.
        Actor other = s.player(2.5, 1.6);
        other.takeStand();
        s.at(0, () -> {
            other.summon();
            other.look(180, 37);
        });
        s.at(GOES_OFF + 9, () -> other.press(GRAB_MOVE, InputMethod.HOLD));
        // Before the grab hurts for the first time.
        s.at(GOES_OFF + 14, () -> {
            s.check(LivingComponentAction.getCurEntityAction(other.stand()) != null, "The other hand missed it");
            other.letGo();
        });
        goesThrough(s, 0);
    }

    @GameTest(template = "empty", batch = "oasis_drag_player", timeoutTicks = 300)
    public static void aHardHitInTimeSavesAPlayer(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        Actor other = s.player(2.5, 0);
        s.at(GOES_OFF + 14, () -> {
            s.check(s.depthOf(other.player) > 0.7, () -> "He is only " + s.depthOf(other.player) + " deep");
            other.checkFollowed("dragged");
            s.user.player.hurt(s.user.player.damageSources().fellOutOfWorld(), 9);
        });
        s.at(GOES_OFF + 20, () -> {
            s.check(s.isFree(other.player) && Math.abs(s.depthOf(other.player)) < 0.05, "He was not let go");
            s.check(s.isFree(s.user.player) && Math.abs(s.depthOf(s.user.player)) < 0.05, "The wearer is left in the ground");
            s.check(other.player.getHealth() == other.player.getMaxHealth(), "It hurt him already");
        });
        s.at(GOES_OFF + 60, () -> {
            s.check(other.player.getHealth() == other.player.getMaxHealth(), "It went on without them");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_drag_dead", timeoutTicks = 300)
    public static void whatADeadOneLeavesLiesOnTheGround(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        Cow[] cow = new Cow[1];
        s.at(1, () -> cow[0] = cow(s, 2.5, 12));
        // Dead by the third fist, 28 ticks in. Ten ticks after that the wearer could pick its things up himself.
        s.at(GOES_OFF + 33, () -> {
            s.check(!cow[0].isAlive(), "It lives");
            List<ItemEntity> things = s.level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(Vec3.atCenterOf(s.feet), 14, 20, 14));
            things.forEach(s::remember);
            s.check(!things.isEmpty(), "It left nothing");
            s.check(things.stream().allMatch(thing -> thing.getY() > s.feet.getY() - 0.1), "Its things are in the ground");
        });
        s.at(GOES_OFF + 50, () -> {
            s.check(s.isFree(s.user.player) && Math.abs(s.depthOf(s.user.player)) < 0.05, "He stays in the ground");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_drag_nobody", timeoutTicks = 200)
    public static void aHandThatMeetsNobodyCostsNothing(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        float[] stamina = new float[1];
        s.at(1, () -> stamina[0] = s.user.power().getStamina());
        s.at(GOES_OFF + 5, () -> {
            s.check(s.user.power().getStamina() >= stamina[0], () -> "It cost " + (stamina[0] - s.user.power().getStamina()));
            s.check(!s.user.power().isAbilityOnCooldown(DRAG_MOVE), "It has a cooldown");
            s.check(s.isFree(s.user.player) && s.depthOf(s.user.player) == 0, "He dived for nobody");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_drag_boss", timeoutTicks = 300)
    public static void aBossIsBeatenWhereItStands(GameTestHelper helper) {
        OasisScene s = pressed(helper);
        Warden[] boss = new Warden[1];
        float[] before = new float[1];
        s.at(1, () -> {
            boss[0] = s.mob(EntityType.WARDEN, 2.5, 0);
            boss[0].setNoAi(true);
            before[0] = boss[0].getHealth();
        });
        s.at(GOES_OFF + OasisSpec.DRAG_TICKS + 5, () -> {
            s.check(Math.abs(before[0] - boss[0].getHealth() - 50) < 0.1F, () -> "The boss lost " + (before[0] - boss[0].getHealth()));
            s.check(Math.abs(s.depthOf(boss[0])) < 0.01 && s.isFree(s.user.player), "Somebody went under");
            helper.succeed();
        });
    }
}
