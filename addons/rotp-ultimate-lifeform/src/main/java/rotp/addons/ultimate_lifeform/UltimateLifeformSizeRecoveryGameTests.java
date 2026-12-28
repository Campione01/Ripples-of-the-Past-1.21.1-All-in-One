package rotp.addons.ultimate_lifeform;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.config.UltimateLifeformConfig;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateLifeformSizeRecoveryGameTests {
    private UltimateLifeformSizeRecoveryGameTests() {}

    @GameTest(template = "empty")
    public static void sizeRecoveryTakesFullAndFinalStepsEveryFourTicks(GameTestHelper helper) {
        RecoveryUser user = new RecoveryUser(helper, "UlfSizeSteps", GameType.SURVIVAL, 0.993, 40);
        user.checkAfter(3, 0.993, 40);
        user.checkAfter(1, 0.998, 32);
        user.checkAfter(3, 0.998, 32);
        user.checkAfter(1, 1.0, 24);
        user.checkAfter(4, 1.0, 24);

        user.scale.setBaseValue(1.007);
        user.checkAfter(4, 1.002, 16);
        user.checkAfter(4, 1.0, 8);
        user.checkAfter(4, 1.0, 8);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sizeRecoveryNeedsTheWholeStepCostBeforeMoving(GameTestHelper helper) {
        RecoveryUser user = new RecoveryUser(helper, "UlfSizeCost", GameType.SURVIVAL, 0.5, 0);
        user.checkAfter(4, 0.5, 0);
        user.data.addEnergy(user, 7.5F);
        user.checkAfter(4, 0.5, 7.5F);
        user.data.addEnergy(user, 0.5F);
        user.checkAfter(4, 0.505, 0);
        user.checkAfter(4, 0.505, 0);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void creativeSizeRecoveryWorksAtZeroAndKeepsStoredEnergy(GameTestHelper helper) {
        RecoveryUser user = new RecoveryUser(helper, "UlfSizeCreative", GameType.CREATIVE, 1.5, 0);
        user.checkAfter(4, 1.495, 0);
        user.data.addEnergy(user, 16);
        user.checkAfter(4, 1.49, 16);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sizeRecoveryWaitsWithoutPayingUntilTheLockClears(GameTestHelper helper) {
        RecoveryUser user = new RecoveryUser(helper, "UlfSizeLock", GameType.SURVIVAL, 0.5, 16);
        user.locked = true;
        user.checkAfter(8, 0.5, 16);
        user.locked = false;
        user.checkAfter(4, 0.505, 8);
        user.locked = true;
        user.checkAfter(4, 0.505, 8);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sizeRecoveryUsesLiveRateAndCostIncludingZero(GameTestHelper helper) {
        RecoveryUser user = new RecoveryUser(helper, "UlfSizeConfig", GameType.SURVIVAL, 0.5, 5);
        var rate = UltimateLifeformConfig.SIZE_RECOVERY_RATE_PER_SECOND;
        var cost = UltimateLifeformConfig.SIZE_RECOVERY_ENERGY_PER_SECOND;
        double savedRate = rate.get();
        double savedCost = cost.get();
        try {
            rate.set(0.075D);
            cost.set(12.5D);
            user.checkAfter(4, 0.515, 2.5F);
            rate.set(0.0D);
            user.checkAfter(4, 0.515, 2.5F);
            rate.set(0.075D);
            cost.set(0.0D);
            user.data.setCommandEnergy(user, 0);
            user.checkAfter(4, 0.53, 0);
        }
        finally {
            rate.set(savedRate);
            cost.set(savedCost);
        }
        helper.succeed();
    }

    private static final class RecoveryUser extends FakePlayer {
        // Register once, retaining no player or level and affecting only this fixture.
        static {
            StandUserSize.registerContributor((user, context) -> {
                if (user instanceof RecoveryUser test && test.locked) {
                    context.lockScaleRecovery(UltimateLifeformAddon.id("size_recovery_test"));
                }
            });
        }

        private final GameTestHelper helper;
        private final PlayerPower power;
        private final UltimateLifeformData data;
        private final AttributeInstance scale;
        private boolean locked;

        RecoveryUser(GameTestHelper helper, String name, GameType mode, double size, float energy) {
            super(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.US_ASCII)), name));
            this.helper = helper;
            UltimateLifeformFixtures.claim(helper, this);
            setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
            setGameMode(mode);
            helper.assertTrue(helper.getLevel().addFreshEntity(this), "Could not add the recovery user");
            power = PowerClass.PLAYER_POWER.attachGet(this);
            helper.assertTrue(power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()),
                    "Could not grant Ultimate Lifeform");
            data = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
            // Armor prevents sunlight regeneration from masking a wrong charge.
            data.setArmorType(this, UltimateLifeformData.ArmorType.NORMAL);
            data.setCommandEnergy(this, energy);
            scale = getAttribute(Attributes.SCALE);
            scale.setBaseValue(size);
        }

        void checkAfter(int ticks, double expectedScale, float expectedEnergy) {
            for (int i = 0; i < ticks; i++) {
                tickCount++;
                power.tick();
            }
            double actualScale = scale.getBaseValue();
            boolean correctScale = expectedScale == 1.0 ? actualScale == 1.0
                    : Math.abs(actualScale - expectedScale) < 1.0E-6;
            helper.assertTrue(correctScale && data.getEnergy() == expectedEnergy,
                    "At tick " + tickCount + " expected scale " + expectedScale + " and energy " + expectedEnergy
                            + ", got scale " + actualScale + " and energy " + data.getEnergy());
        }
    }
}
