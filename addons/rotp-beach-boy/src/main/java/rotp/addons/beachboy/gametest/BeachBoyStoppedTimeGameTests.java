package rotp.addons.beachboy.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.entity.BeachBoyHookEntity;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;

/** Owner, 2026-12-31: neither the line nor a planted hook works by itself while a stop of time holds its user. */
@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyStoppedTimeGameTests {
    private BeachBoyStoppedTimeGameTests() {}

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, batch = "rotp_beach_boy_still", timeoutTicks = 40)
    public static void aFrozenUsersLineAndTrapRest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Zombie user = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        Pig hooked = helper.spawnWithNoFreeWill(EntityType.PIG, 4, 2, 1);
        Pig walker = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 5);
        BlockPos under = walker.blockPosition().below();
        BeachBoyHookEntity line = hookOf(level, user);
        line.embedIn(hooked, false);
        line.setLineThornsEnabled(true);
        BeachBoyHookEntity trap = hookOf(level, user);
        trap.plantTrap(null, under);
        FakePlayer striker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BeachBoyStill"));
        striker.setPos(hooked.position().add(1.0D, 0.0D, 0.0D));
        level.addNewPlayer(striker);
        walker.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
        striker.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
        GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, user.chunkPosition(), 3, 200);
        try {
            helper.assertTrue(line.getHookedEntity() == hooked && trap.isTrapArmed() && StoppedTime.holds(user)
                    && StoppedTime.movesIn(walker) && StoppedTime.movesIn(striker), "Fixture: the line, the trap or the stop");
            striker.attack(line);
            level.tickNonPassenger(walker);
            helper.assertTrue(hooked.getHealth() == hooked.getMaxHealth() && trap.isTrapArmed(),
                    "In stopped time a frozen user's line carried a blow (health " + hooked.getHealth() + ") or the trap sprang ("
                            + !trap.isTrapArmed() + ")");

            stop.release();
            striker.attack(line);
            level.tickNonPassenger(walker);
            helper.assertTrue(hooked.getHealth() < hooked.getMaxHealth() && !trap.isTrapArmed(),
                    "As time resumed the line carried no blow (health " + hooked.getHealth() + ") or the trap did not spring ("
                            + trap.isTrapArmed() + ")");
        }
        finally {
            stop.release();
            line.discard();
            trap.discard();
            walker.discard();
            hooked.discard();
            user.discard();
            level.removePlayerImmediately(striker, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    private static BeachBoyHookEntity hookOf(ServerLevel level, Zombie user) {
        BeachBoyHookEntity hook = new BeachBoyHookEntity(BeachBoyAddon.BEACH_BOY_HOOK.get(), level);
        hook.setOwner(user);
        hook.moveTo(user.getX(), user.getY(), user.getZ());
        level.addFreshEntity(hook);
        return hook;
    }
}
