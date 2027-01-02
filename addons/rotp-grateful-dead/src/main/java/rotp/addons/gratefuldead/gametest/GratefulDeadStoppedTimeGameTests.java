package rotp.addons.gratefuldead.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.service.AgingService;
import rotp.addons.gratefuldead.state.LivingAgingState;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;

/**
 * Owner, 2026-12-31: the heat rests in stopped time, for whoever moves in it and for the frozen; whoever is old already
 * stays as old as they are and loses no health by it; a touch still ages.
 */
@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GratefulDeadStoppedTimeGameTests {
    private static final int AURA_TICKS = 300;

    private GratefulDeadStoppedTimeGameTests() {}

    @GameTest(template = "empty", batch = "gd_still_air")
    public static void theHeatAgesNobodyInStoppedTimeAndATouchDoes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        // At 15 blocks the aura visits a 3 by 3 set of chunks. Put the source just across this tick's chosen edge.
        int cell = Math.floorMod((int) level.getGameTime(), 9);
        int dx = cell % 3 - 1;
        int dz = cell / 3 - 1;
        Vec3 near = new Vec3(chunk.getMinBlockX() + (dx > 0 ? 1.5 : dx < 0 ? 14.5 : 8.5),
                helper.absolutePos(BlockPos.ZERO).getY() + 6.0,
                chunk.getMinBlockZ() + (dz > 0 ? 1.5 : dz < 0 ? 14.5 : 8.5));
        Cow owner = cow(helper, near.add(-3 * dx, 3, -3 * dz));
        Cow frozen = cow(helper, near);
        Cow mover = cow(helper, near.add(0, 6, 0));
        moves(owner);
        moves(mover);
        var stop = GameTestTimeStops.hold(helper, chunk, 3, 1000);
        try {
            helper.assertTrue(StoppedTime.movesIn(owner) && StoppedTime.movesIn(mover) && StoppedTime.holds(frozen),
                    "Fixture: the stop holds the wrong ones");
            AgingService.tickAura(owner, AURA_TICKS);
            helper.assertTrue(age(frozen) == 0.0F && age(mover) == 0.0F,
                    "The heat went on in stopped time: frozen " + age(frozen) + ", moving " + age(mover));
            AgingService.ageLiving(frozen, owner.getUUID(), 0L, AgingService.TOUCH_LIVING_DELTA, true);
            helper.assertTrue(age(frozen) > 0.0F, "A touch did not age in stopped time");

            stop.release();
            float touched = age(frozen);
            AgingService.tickAura(owner, AURA_TICKS);
            helper.assertTrue(age(frozen) > touched && age(mover) > 0.0F, "The heat did not come back as time resumed");
        }
        finally {
            stop.release();
            owner.discard();
            frozen.discard();
            mover.discard();
        }
        helper.succeed();
    }

    // two hundred ticks and more: old age takes health each two hundredth, and it fades with no owner near
    @GameTest(template = "empty", batch = "gd_still_age")
    public static void whoeverIsOldStaysSoInStoppedTimeAndLosesNoHealth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Cow old = cow(helper, helper.absolutePos(new BlockPos(0, 6, 0)).getCenter());
        Cow owner = cow(helper, helper.absolutePos(new BlockPos(0, 9, 0)).getCenter());
        moves(old);
        var stop = GameTestTimeStops.hold(helper, old.chunkPosition(), 3, 1000);
        try {
            helper.assertTrue(StoppedTime.movesIn(old), "Fixture: the old one does not move in the stop");
            AgingService.ageLiving(old, owner.getUUID(), 0L, 1.0F, true);
            for (int tick = 0; tick < LivingAgingState.AGING_DAMAGE_INTERVAL + 10; tick++) {
                level.tickNonPassenger(old);
            }
            helper.assertTrue(age(old) == 1.0F && old.getHealth() == old.getMaxHealth(),
                    "Old age went on in stopped time: " + age(old) + ", health " + old.getHealth());
            stop.release();
            for (int tick = 0; tick < 10; tick++) {
                level.tickNonPassenger(old);
            }
            helper.assertTrue(age(old) < 1.0F, "Old age did not fade as time resumed");
        }
        finally {
            stop.release();
            old.discard();
            owner.discard();
        }
        helper.succeed();
    }

    private static void moves(LivingEntity body) {
        body.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 1000));
    }

    private static float age(LivingEntity body) {
        return LivingAgingState.get(body).progress();
    }

    private static Cow cow(GameTestHelper helper, Vec3 at) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(at);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Fixture: a cow was not added");
        return cow;
    }
}
