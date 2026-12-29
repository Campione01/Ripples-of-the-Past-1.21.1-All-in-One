package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.BARRAGE_MOVE;
import static rotp.addons.oasis.OasisAddon.HEAVY_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.PUNCH_MOVE;
import static rotp.addons.oasis.OasisAddon.SHOCK_MOVE;
import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.ability.OasisBarrageAbility;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.core.customobjects.entity_projectile.BlockShardEntity;
import rotp.core.init.ModGamerules;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;

/** The wearer's fists: how far, how hard, and what the soft ground adds to them. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlowGameTests {
    private static final float EAST = -90;
    private static final float HEALTH = 200;

    private BlowGameTests() {}

    private static Cow toughCow(OasisScene s, double dx, double dz) {
        Cow cow = s.mob(EntityType.COW, dx, dz);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
        cow.setHealth(HEALTH);
        return cow;
    }

    private static float lost(LivingEntity body) {
        return HEALTH - body.getHealth();
    }

    /** From his eyes to the cow's box: 3.3 blocks for the near one, 4.2 for the far one. */
    @GameTest(template = "empty", batch = "oasis_punch", timeoutTicks = 200)
    public static void theFistReachesFurtherAndHarderFromTheElbow(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Cow[] cow = new Cow[1];
        s.clientsFrom(1, 80);
        s.at(0, () -> {
            user.summon();
            user.look(EAST, 12);
            cow[0] = toughCow(s, 3.75, 0);
        });
        s.at(4, () -> user.press(PUNCH_MOVE, InputMethod.CLICK));
        s.at(16, () -> {
            s.check(Math.abs(lost(cow[0]) - 3.5F) < 0.01F, () -> "The fist took " + lost(cow[0]));
            cow[0].discard();
            cow[0] = toughCow(s, 4.65, 0);
        });
        s.at(18, () -> user.press(PUNCH_MOVE, InputMethod.CLICK));
        s.at(32, () -> {
            s.check(lost(cow[0]) == 0, () -> "The bare fist reaches 4.2 blocks and took " + lost(cow[0]));
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
            user.sneak(true);
        });
        s.at(38, () -> user.sneak(false));
        s.at(46, () -> {
            s.check(user.stand().strikesWithElbow(), () -> "No elbow at a depth of " + s.depthOf(user.player));
            user.look(EAST, 0);
            user.press(PUNCH_MOVE, InputMethod.CLICK);
        });
        s.at(60, () -> {
            s.check(Math.abs(lost(cow[0]) - 5.25F) < 0.01F, () -> "The elbow's fist took " + lost(cow[0]));
            user.checkFollowed("striking");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_barrage", timeoutTicks = 260)
    public static void theBarrageIsAsStrongAndAsDearAsDesigned(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Cow[] cow = new Cow[1];
        float[] stamina = new float[1];
        float[] before = new float[1];
        s.at(0, () -> {
            user.summon();
            user.look(EAST, 12);
            cow[0] = toughCow(s, 2.5, 0);
            cow[0].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        });
        s.at(4, () -> user.press(BARRAGE_MOVE, InputMethod.HOLD));
        s.at(14, () -> {
            stamina[0] = user.power().getStamina();
            before[0] = lost(cow[0]);
        });
        s.at(74, () -> {
            float aSecond = (lost(cow[0]) - before[0]) / 3;
            s.check(Math.abs(aSecond - 16.9F) < 1.5F, () -> "The barrage takes " + aSecond + " a second");
            float aTick = (stamina[0] - user.power().getStamina()) / 60;
            s.check(Math.abs(aTick - 6) < 0.1F, () -> "The barrage costs " + aTick + " a tick");
        });
        s.at(125, () -> {
            var action = LivingComponentAction.getCurEntityAction(user.stand());
            s.check(action == null || action.isOver(), "The barrage goes on after five seconds");
            user.letGo();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_elbow_glass", timeoutTicks = 360)
    public static void fromInsideHeBreaksNoGlassFromOutsideHeDoes(GameTestHelper helper) {
        breaksOnlyFromFirmGround(helper, Blocks.GLASS);
    }

    @GameTest(template = "empty", batch = "oasis_elbow_earth", timeoutTicks = 360)
    public static void fromInsideHeBreaksNoEarthFromOutsideHeDoes(GameTestHelper helper) {
        breaksOnlyFromFirmGround(helper, Blocks.DIRT);
    }

    private static void breaksOnlyFromFirmGround(GameTestHelper helper, Block ground) {
        OasisScene s = new OasisScene(helper, ground);
        Actor user = s.user;
        int[] whole = new int[1];
        s.clientsFrom(1, 225);
        s.at(0, () -> {
            user.summon();
            user.look(EAST, 60);
            whole[0] = blocksOf(s, ground);
        });
        s.at(4, () -> user.press(PUNCH_MOVE, InputMethod.CLICK));
        s.at(16, () -> {
            s.check(blocksOf(s, ground) == whole[0] - 1, () -> "On firm ground the fist broke " + (whole[0] - blocksOf(s, ground)));
            s.place(s.feet.offset(1, -1, 0), ground);
            s.check(blocksOf(s, ground) == whole[0], "It broke another block than the one he looked at");
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
            user.sneak(true);
        });
        // First in to the shins, half a block deep, then wholly.
        s.at(18, () -> user.sneak(false));
        s.at(26, () -> s.check(s.depthOf(user.player) > 0.3 && s.depthOf(user.player) < 0.7, () -> "He is " + s.depthOf(user.player) + " deep"));
        threeBlowsBreakNothing(s, 26, ground, whole, false);
        s.at(118, () -> {
            user.look(EAST, 0);
            user.sneak(true);
        });
        s.at(126, () -> user.sneak(false));
        threeBlowsBreakNothing(s, 132, ground, whole, true);
        s.at(224, helper::succeed);
    }

    /** Takes 91 ticks. */
    private static void threeBlowsBreakNothing(OasisScene s, int from, Block ground, int[] whole, boolean elbow) {
        Actor user = s.user;
        s.at(from, () -> {
            s.check(user.stand().isInOwnGround() && user.stand().strikesWithElbow() == elbow,
                    () -> "At a depth of " + s.depthOf(user.player) + " the elbow is " + user.stand().strikesWithElbow());
            s.check(StandEntityPunchAbility.getFreshPunchTarget(user.stand(), ActionTarget.EMPTY, false).getType() == TargetType.BLOCK,
                    "His fist meets no block in there");
            user.press(PUNCH_MOVE, InputMethod.CLICK);
        });
        s.at(from + 16, () -> {
            s.check(blocksOf(s, ground) == whole[0], () -> "The punch broke " + (whole[0] - blocksOf(s, ground)));
            user.press(BARRAGE_MOVE, InputMethod.HOLD);
        });
        s.at(from + 46, () -> {
            var action = LivingComponentAction.getCurEntityAction(user.stand());
            s.check(action != null && action.ability instanceof OasisBarrageAbility, "He does not strike");
            user.letGo();
            s.check(blocksOf(s, ground) == whole[0], () -> "The barrage broke " + (whole[0] - blocksOf(s, ground)));
        });
        s.at(from + 61, () -> user.press(HEAVY_MOVE, InputMethod.CLICK));
        s.at(from + 91, () -> {
            s.check(user.stand().isInOwnGround() && user.stand().strikesWithElbow() == elbow, "He has not stayed where he was");
            s.check(blocksOf(s, ground) == whole[0], () -> "The heavy punch broke " + (whole[0] - blocksOf(s, ground)));
            s.check(s.level.getEntitiesOfClass(BlockShardEntity.class, new AABB(s.feet).inflate(30)).isEmpty(), "Shards fly from whole blocks");
        });
    }

    /** Beside the struck block one is hurt and thrown as by the core's own heavy punch while no Stand may break blocks. */
    @GameTest(template = "empty", batch = "oasis_heavy_blast", timeoutTicks = 260)
    public static void fromInsideTheHeavyPunchsBlastStillHurtsAndThrows(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper, Blocks.GLASS);
        Actor user = s.user;
        Cow[] cow = new Cow[1];
        // First the core's blow, then his: what the blast took and how high it threw.
        float[] took = new float[2];
        double[] height = new double[2];
        int[] whole = new int[1];
        var mayBreak = s.level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
        boolean before = mayBreak.get();
        s.clientsFrom(1, 110);
        s.at(0, () -> {
            user.summon();
            // Here the cow does not sink: whoever is sunk near him melts as well.
            for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(1, -1, 1), s.feet.offset(2, -1, 2))) {
                s.place(pos.immutable(), Blocks.OBSIDIAN);
            }
            whole[0] = blocksOf(s, Blocks.GLASS);
        });
        s.at(2, () -> {
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
            user.sneak(true);
        });
        // In to the hips: his eyes are above the ground, and he strikes its surface.
        s.at(6, () -> user.sneak(false));
        s.at(16, () -> {
            s.check(user.stand().strikesWithElbow() && s.depthOf(user.player) < 1.5, () -> "He is " + s.depthOf(user.player) + " deep");
            cow[0] = toughCow(s, 1.2, 1.3);
            user.look(EAST, 40);
        });
        s.at(19, () -> {
            ActionTarget ground = StandEntityPunchAbility.getFreshPunchTarget(user.stand(), ActionTarget.EMPTY, false);
            s.check(before && ground.getType() == TargetType.BLOCK, "The scene did not come about");
            mayBreak.set(false, s.level.getServer());
            StandEntityHeavyPunchAbility.StandEntityHeavyPunch.hitBlockAsHeavyPunch(ground, s.level, user.stand(), true, null);
            mayBreak.set(true, s.level.getServer());
        });
        s.at(45, () -> {
            cow[0].discard();
            cow[0] = toughCow(s, 1.2, 1.3);
        });
        s.at(48, () -> user.press(HEAVY_MOVE, InputMethod.CLICK));
        for (int i = 20; i < 90; i++) {
            int blow = i < 45 ? 0 : 1;
            s.at(i, () -> {
                if (took[blow] == 0) {
                    took[blow] = lost(cow[0]);
                }
                height[blow] = Math.max(height[blow], cow[0].getY() - s.feet.getY());
            });
        }
        s.at(90, () -> {
            s.check(blocksOf(s, Blocks.GLASS) == whole[0], () -> "It broke " + (whole[0] - blocksOf(s, Blocks.GLASS)));
            s.check(took[0] > 0 && Math.abs(took[1] - took[0]) < 0.01F, () -> "It took " + took[1] + ", the core's " + took[0]);
            s.check(height[0] > 0.5 && Math.abs(height[1] - height[0]) < 0.1, () -> "It threw " + height[1] + " high, the core's " + height[0]);
            helper.succeed();
        });
    }

    private static int blocksOf(OasisScene s, Block block) {
        int found = 0;
        for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(-8, -OasisScene.DEEP, -8), s.feet.offset(8, 3, 8))) {
            if (s.level.getBlockState(pos).is(block)) {
                found++;
            }
        }
        return found;
    }

    @GameTest(template = "empty", batch = "oasis_heavy", timeoutTicks = 200)
    public static void theHeavyPunchThrows(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Cow[] cow = new Cow[1];
        double[] from = new double[1];
        s.at(0, () -> {
            user.summon();
            user.look(EAST, 12);
            cow[0] = toughCow(s, 2.5, 0);
            from[0] = cow[0].getX();
        });
        s.at(4, () -> user.press(HEAVY_MOVE, InputMethod.CLICK));
        s.at(17, () -> s.check(lost(cow[0]) == 0, "The heavy punch has no wind-up"));
        s.at(40, () -> {
            s.check(Math.abs(lost(cow[0]) - 14) < 0.5F, () -> "The heavy punch took " + lost(cow[0]));
            s.check(cow[0].getX() - from[0] > 1, () -> "It threw the cow " + (cow[0].getX() - from[0]) + " blocks");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_shock", timeoutTicks = 260)
    public static void theShockHurtsWhoStandsOnTheGround(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Cow[] cow = new Cow[3];
        float[] stamina = new float[1];
        s.at(0, () -> {
            user.summon();
            cow[0] = toughCow(s, 1.5, 0);
            cow[1] = toughCow(s, -4.5, 0);
            cow[2] = toughCow(s, 0, 3);
            cow[2].setNoGravity(true);
            cow[2].setPos(cow[2].getX(), cow[2].getY() + 2, cow[2].getZ());
        });
        s.at(4, () -> {
            stamina[0] = user.power().getStamina();
            user.press(SHOCK_MOVE, InputMethod.HOLD);
        });
        s.at(14, user::letGo);
        s.at(30, () -> {
            s.check(lost(cow[0]) == 0 && user.power().getStamina() == stamina[0]
                    && !user.power().isAbilityOnCooldown(SHOCK_MOVE), "Half a second of holding was enough, or was charged for");
            user.press(SHOCK_MOVE, InputMethod.HOLD);
        });
        double[] from = new double[1];
        s.at(48, () -> {
            s.check(lost(cow[0]) == 0, "It went off before a second was over");
            from[0] = cow[0].getX();
        });
        s.at(58, () -> {
            user.letGo();
            s.check(Math.abs(lost(cow[0]) - (14 - 7 * 1.5F / 6)) < 0.2F, () -> "The near cow lost " + lost(cow[0]));
            s.check(Math.abs(lost(cow[1]) - (14 - 7 * 4.5F / 6)) < 0.2F, () -> "The far cow lost " + lost(cow[1]));
            s.check(lost(cow[2]) == 0, "It hurt a cow in the air");
            s.check(Math.abs(cow[0].getX() - from[0]) < 0.05, "It threw the cow");
            s.check(user.power().isAbilityOnCooldown(SHOCK_MOVE), "No cooldown");
        });
        s.at(75, () -> s.check(s.depthOf(cow[0]) > OasisSpec.SINK_SHARE_OF_HEIGHT, () -> "The cow is only " + s.depthOf(cow[0]) + " deep"));
        s.at(135, () -> {
            s.check(s.isFree(cow[0]) && s.isFree(cow[1]) && s.depthOf(cow[0]) < 0.01, "The ground kept them after its three seconds");
            helper.succeed();
        });
    }
}
