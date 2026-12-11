package rotp.addons.kingcrimson.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.api.time.TimeFlowFields;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonTimeEraseFallCapGameTests {
    private static final double FAST_FALL = -0.30D;
    private static final double SLOW_FALL = -0.10D;

    private KingCrimsonTimeEraseFallCapGameTests() {}

    @GameTest(template = "empty", batch = "rotp_kingcrimson_time_flow_erase_fall_cap")
    public static void timeFlowEraseFallCapUsesVanillaUnits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "kc-fall-cap");
        ServerPlayer user = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Vec3 start = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        user.moveTo(start.x, start.y, start.z, 0.0F, 0.0F);

        helper.assertTrue(EntityTimeRates.rate(Channel.MOTION, user) == 1.0F,
                "Fixture: the baseline player has a motion rate other than 1");
        double vanillaCapped = applyTimeErase(helper, user, FAST_FALL, 1.0F);
        double vanillaUncapped = applyTimeErase(helper, user, SLOW_FALL, 1.0F);
        helper.assertTrue(vanillaCapped == -0.15D, "Unexpected vanilla-unit fall cap: " + vanillaCapped);
        helper.assertTrue(vanillaUncapped == SLOW_FALL, "The baseline changed a fall above the cap");

        for (float rate : new float[] { 4.0F, 0.25F }) {
            UUID field = TimeFlowFields.add(level.getServer(),
                    new TimeFlowFields.Field(KingCrimsonAddon.id("gametest_time_erase_fall_cap"),
                            TimeFlowFields.Scope.area(level.dimension(), user.chunkPosition(), 0),
                            rate, entity -> entity == user));
            try {
                helper.assertTrue(EntityTimeRates.rate(Channel.MOTION, user) == rate,
                        "Fixture: the player did not receive motion rate " + rate);
                double capped = applyTimeErase(helper, user, FAST_FALL, rate);
                double uncapped = applyTimeErase(helper, user, SLOW_FALL, rate);
                helper.assertTrue(capped == vanillaCapped,
                        "Rate " + rate + " capped normal-speed Y at " + capped + ", expected " + vanillaCapped);
                helper.assertTrue(uncapped == vanillaUncapped,
                        "Rate " + rate + " changed normal-speed Y to " + uncapped + ", expected " + vanillaUncapped);
            }
            finally {
                TimeFlowFields.remove(level.getServer(), field);
            }
        }
        helper.succeed();
    }

    private static double applyTimeErase(GameTestHelper helper, ServerPlayer user, double vanillaY, float rate) {
        Vec3 before = new Vec3(0.375D, vanillaY * rate, -0.625D);
        user.setDeltaMovement(before);
        user.fallDistance = 7.0F;
        KingCrimsonAddon.TIME_ERASE.get().applyEffectTick(user, 0);
        Vec3 after = user.getDeltaMovement();
        helper.assertTrue(after.x == before.x && after.z == before.z,
                "Rate " + rate + " changed horizontal velocity from " + before + " to " + after);
        helper.assertTrue(user.fallDistance == 0.0F, "Rate " + rate + " did not reset fall distance");
        return after.y / rate;
    }
}
