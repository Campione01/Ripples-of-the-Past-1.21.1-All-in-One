package rotp.addons.twoh.overwrite.conversion.weaknesses;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.interop.MorphPowerInterop;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphSunInteropGameTests {
    private MorphSunInteropGameTests() {}

    @GameTest(template = "empty", batch = "a61SunInterop", timeoutTicks = 80)
    public static void zombieFormDoesNotDuplicateNativeSunlight(GameTestHelper helper) {
        var level = helper.getLevel();
        var weather = (ServerLevelData) level.getLevelData();
        long dayTime = level.getDayTime();
        int clearTime = weather.getClearWeatherTime();
        int rainTime = weather.getRainTime();
        int thunderTime = weather.getThunderTime();
        boolean raining = weather.isRaining();
        boolean thundering = weather.isThundering();
        float rain = level.getRainLevel(1.0F);
        float thunder = level.getThunderLevel(1.0F);

        var sunPos = helper.absolutePos(BlockPos.ZERO).above(18);
        var floor = sunPos.below();
        var previousFloor = level.getBlockState(floor);
        var vampire = new TwohMockPlayer(helper);
        var pillar = new TwohMockPlayer(helper);
        var ordinary = new TwohMockPlayer(helper);
        int[] hits = {0, 0, 0};
        java.util.function.Consumer<LivingDamageEvent.Post> countUltraviolet = event -> {
            if (event.getSource().is(ModDamageTypes.ULTRAVIOLET) && event.getNewDamage() > 0) {
                if (event.getEntity() == vampire) hits[0]++;
                else if (event.getEntity() == pillar) hits[1]++;
                else if (event.getEntity() == ordinary) hits[2]++;
            }
        };
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, countUltraviolet);
        try {
            level.setDayTime(6000);
            level.setWeatherParameters(10000, 0, false, false);
            level.setRainLevel(0.0F);
            level.setThunderLevel(0.0F);
            level.updateSkyBrightness();
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            // Mock players are not ticked by the level. Let vanilla spawn protection expire.
            for (int age = 0; age < 60; age++) {
                vampire.tick();
                pillar.tick();
            }
            PowerClass.PLAYER_POWER.attachGet(vampire).setPowerType(ModPlayerPowers.VAMPIRISM.get());
            PowerClass.PLAYER_POWER.attachGet(pillar).setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            var stone = PlayerPower.getPowerData(pillar, ModPlayerPowers.PILLAR_MAN).orElseThrow();
            helper.assertFalse(stone.isStoneFormEnabled(), "A61_PILLAR_FIXTURE_STARTED_PETRIFIED");
            for (ServerPlayer player : java.util.List.of(vampire, pillar, ordinary)) {
                player.setPos(sunPos.getX() + 0.5, sunPos.getY(), sunPos.getZ() + 0.5);
                player.setGameMode(GameType.SURVIVAL);
                player.setOnGround(true);
                helper.assertTrue(ConversionMorphs.apply(player, EntityType.ZOMBIE, false),
                        "A61_SUN_FORM_REFUSED for " + player.getGameProfile().getName());
                helper.assertTrue(SunWeakness.isSunny(level) && level.canSeeSky(BlockPos.containing(
                        player.getX(), player.getEyeY(), player.getZ())) && player.getLightLevelDependentMagicValue() > 0.5F,
                        "A61_SUN_FIXTURE_NOT_EXPOSED");
                player.clearFire();
            }
            helper.assertTrue(!MorphPowerInterop.permitsMorphSunBurn(vampire)
                    && !MorphPowerInterop.permitsMorphSunBurn(pillar) && MorphPowerInterop.permitsMorphSunBurn(ordinary),
                    "A61_SUN_INTEROP_OWNERSHIP_MISMATCH");

            float bodyBefore = pillar.getHealth();
            for (int period = 1; period <= 2; period++) {
                vampire.tickCount = period * 20;
                pillar.tickCount = period * 20;
                vampire.invulnerableTime = 0;
                settleOneTick(vampire);
                helper.assertTrue(hits[0] == period && vampire.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN)
                        && !vampire.isOnFire(), "A61_VAMPIRE_SUN_DUPLICATED_OR_NATIVE_MISSING: expected hits="
                        + period + ", actual hits=" + hits[0] + ", health=" + vampire.getHealth()
                        + ", onFire=" + vampire.isOnFire());

                pillar.invulnerableTime = 0;
                settleOneTick(pillar);
                helper.assertTrue(stone.isStoneFormEnabled() && hits[1] == 0 && pillar.getHealth() == bodyBefore
                        && !pillar.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN) && !pillar.isOnFire(),
                        "A61_STONE_FORM_DID_NOT_TAKE_PRECEDENCE");
            }

            settleOneTick(ordinary);
            helper.assertTrue(hits[2] == 0 && ordinary.isOnFire() && !ordinary.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                    "A61_ORDINARY_ZOMBIE_FORM_DID_NOT_IGNITE");
        } finally {
            NeoForge.EVENT_BUS.unregister(countUltraviolet);
            for (var player : java.util.List.of(vampire, pillar, ordinary)) {
                ConversionMorphs.clear(player);
            }
            level.setBlockAndUpdate(floor, previousFloor);
            level.setDayTime(dayTime);
            weather.setClearWeatherTime(clearTime);
            weather.setRainTime(rainTime);
            weather.setThunderTime(thunderTime);
            weather.setRaining(raining);
            weather.setThundering(thundering);
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
            level.updateSkyBrightness();
        }
        helper.succeed();
    }

    private static void settleOneTick(ServerPlayer player) {
        SunWeakness.tickSunBurn(player, player.serverLevel());
        // Use the same successful initialization for each shape's native daylight chance.
        for (long seed = 0; seed < 10000; seed++) {
            player.getRandom().setSeed(seed);
            if (player.getRandom().nextFloat() < 0.004F) {
                player.getRandom().setSeed(seed);
                MorphWeaknesses.tick(new PlayerTickEvent.Post(player));
                return;
            }
        }
        throw new IllegalStateException("A61_SUN_FIXTURE_COULD_NOT_SEED");
    }
}
