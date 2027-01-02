package rotp.addons.twoh.overwrite.conversion.interop;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.power.NativeGifts;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.abilities.HamonBreathAbility;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MorphPowerInteropGameTests {
    private static final String BATCH = "twohMorphPower";
    private static final int OUTSIDE_SPAWN_IMMUNITY = 65;
    private static final float HAMON_DAMAGE = 6.0F;
    private static final float EPSILON = 1.0E-3F;

    private MorphPowerInteropGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
    public static void morphUndeadHamonUsesC13AndPausesBreathing(GameTestHelper helper) {
        ServerPlayer player = player(helper, 2);
        var power = grant(player, ModPlayerPowers.HAMON.get());
        var hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow();
        var attacker = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 2);
        TwohTestIsolation.of(helper).allow(attacker);
        grant(attacker, ModPlayerPowers.HAMON.get());
        var attackerHamon = PlayerPower.getPowerData(attacker, ModPlayerPowers.HAMON).orElseThrow();
        attackerHamon.learnSkill(ModHamonSkills.HAMON_SPREAD.get());

        helper.runAfterDelay(OUTSIDE_SPAWN_IMMUNITY, () -> {
            helper.assertTrue(power.getAbility("hamon_breath") instanceof HamonBreathAbility, "Missing registered Hamon Breath");
            var breath = (HamonBreathAbility) power.getAbility("hamon_breath");
            var held = breath.initActionOnAbilityUse(helper.getLevel(), player, player, null);
            player.setAirSupply(player.getMaxAirSupply());
            hamon.setBreathStability(hamon.getMaxBreathStability());
            hamon.setEnergy(0.0F);
            helper.assertTrue(breath.checkConditions(power).isPositive()
                            && breath.checkHeldActionConditions(held, power).isPositive()
                            && hamon.tickHamonBreath(player) > 0.0F,
                    "Ordinary Hamon user did not start, hold, and generate energy from Hamon Breath");
            helper.assertFalse(JojoDefinitions.hasHamonWeakness(player), "Ordinary Hamon user already had the undead weakness");
            float ordinary = hitWithHamon(helper, player, attacker);

            zombieForm(helper, player);
            helper.assertTrue(JojoDefinitions.hasHamonWeakness(player) && JojoDefinitions.isAffectedByHamon(player),
                    "Undead morph did not acquire the native Hamon weakness");
            helper.assertTrue(!breath.checkConditions(power).isPositive() && !breath.checkHeldActionConditions(held, power).isPositive(),
                    "Undead morph let the Hamon breath start or continue");
            float energy = hamon.getEnergy();
            helper.assertTrue(hamon.tickHamonBreath(player) == 0.0F && hamon.getEnergy() == energy,
                    "Undead morph continued to generate its own Hamon energy");

            float unsuppressed = hitWithHamon(helper, player, attacker);
            near(helper, unsuppressed, ordinary * 5.0F, "Unsuppressed morph Hamon damage");
            helper.assertTrue(player.hasEffect(ModStatusEffects.HAMON_SPREAD), "External Hamon did not spread in the undead morph");
            suppress(helper, player, CoreWeaknesses.HAMON, CoreWeaknesses.HALF);
            near(helper, hitWithHamon(helper, player, attacker), unsuppressed * 0.5F, "HALF Hamon damage");
            helper.assertTrue(player.hasEffect(ModStatusEffects.HAMON_SPREAD), "HALF removed native Hamon Spread");

            suppress(helper, player, CoreWeaknesses.HAMON, CoreWeaknesses.FULL);
            helper.assertTrue(!JojoDefinitions.isAffectedByHamon(player) && !player.hasEffect(ModStatusEffects.HAMON_SPREAD),
                    "FULL Hamon suppression did not clear the vulnerability and spread");
            near(helper, hitWithHamon(helper, player, attacker), ordinary, "FULL Hamon damage");
            helper.assertTrue(!player.hasEffect(ModStatusEffects.HAMON_SPREAD) && !breath.checkConditions(power).isPositive(),
                    "FULL restored either the Hamon weakness or the undead user's breath");

            helper.assertTrue(ConversionMorphs.clear(player), "Could not clear the undead form");
            player.setHealth(player.getMaxHealth());
            helper.assertTrue(breath.checkConditions(power).isPositive()
                            && PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow() == hamon
                            && EntityWeaknesses.activeGrade(player, CoreWeaknesses.HAMON) == null,
                    "Clearing the morph did not restore the same Hamon power and make its suppression dormant");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, skyAccess = true, timeoutTicks = 120)
    public static void morphVampireSunlightUsesOneNativeRoute(GameTestHelper helper) {
        ServerPlayer vampire = protectedSunSubject(helper, 2);
        grant(vampire, ModPlayerPowers.VAMPIRISM.get());
        ServerPlayer human = protectedSunSubject(helper, 4);

        helper.runAfterDelay(OUTSIDE_SPAWN_IMMUNITY, () -> {
            inClearNoon(helper.getLevel(), () -> {
                zombieForm(helper, vampire);
                zombieForm(helper, human);
                expose(helper, vampire);
                expose(helper, human);
                helper.assertFalse(MorphPowerInterop.permitsMorphSunBurn(vampire),
                        "Native vampire sunlight allowed a second morph fire effect");
                assertNativeSunHit(helper, vampire);

                helper.assertTrue(MorphPowerInterop.permitsMorphSunBurn(human),
                        "A player with only the morph sunlight weakness lost the species fire route");
                assertNoSunHit(helper, human);
                suppress(helper, human, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL);
                helper.assertFalse(MorphPowerInterop.permitsMorphSunBurn(human),
                        "The shared SUNLIGHT grade did not suppress morph-only fire");
                assertNoSunHit(helper, human);

                suppress(helper, vampire, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL);
                helper.assertFalse(MorphPowerInterop.permitsMorphSunBurn(vampire),
                        "Suppressed vampire sunlight fell through to morph fire");
                assertNoSunHit(helper, vampire);
            });
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, skyAccess = true, timeoutTicks = 120)
    public static void morphPillarSunlightPetrifiesInsteadOfBurning(GameTestHelper helper) {
        ServerPlayer player = protectedSunSubject(helper, 2);
        var power = grant(player, ModPlayerPowers.PILLAR_MAN.get());
        var pillar = PlayerPower.getPowerData(player, ModPlayerPowers.PILLAR_MAN).orElseThrow();
        ServerPlayer unmorphed = protectedSunSubject(helper, 4);
        grant(unmorphed, ModPlayerPowers.PILLAR_MAN.get());

        helper.runAfterDelay(OUTSIDE_SPAWN_IMMUNITY, () -> {
            inClearNoon(helper.getLevel(), () -> {
                zombieForm(helper, player);
                assertNoSunHit(helper, player);
                helper.assertFalse(pillar.isStoneFormEnabled(), "Native sun resistance did not protect the morph from petrification");
                expose(helper, player);
                expose(helper, unmorphed);

                assertNativeSunHit(helper, unmorphed);
                helper.assertFalse(PlayerPower.getPowerData(unmorphed, ModPlayerPowers.PILLAR_MAN).orElseThrow().isStoneFormEnabled(),
                        "An unmorphed Pillar Man lost the pinned core's ordinary sunlight behavior");
                suppress(helper, player, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL);
                assertNoSunHit(helper, player);
                helper.assertFalse(pillar.isStoneFormEnabled(), "FULL SUNLIGHT still let the morph petrify");
                helper.assertTrue(EntityWeaknesses.clearSuppression(player, CoreWeaknesses.SUNLIGHT),
                        "Could not clear SUNLIGHT suppression");

                player.invulnerableTime = 0;
                float health = player.getHealth();
                SunWeakness.tickSunBurn(player, helper.getLevel());
                helper.assertTrue(pillar.isStoneFormEnabled() && player.getHealth() == health,
                        "Exposed Pillar Man morph did not petrify before UV damage");
                helper.assertTrue(!MorphPowerInterop.permitsMorphSunBurn(player) && !player.isOnFire()
                                && !player.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                        "Petrification overlapped with sunlight burning");
                pillar.tick(power);
                helper.assertTrue(player.hasEffect(ModStatusEffects.STUN) && NativeGifts.isFireProof(player)
                                && NativeGifts.resistanceLevel(player) == 4 && !player.hasEffect(MobEffects.FIRE_RESISTANCE),
                        "The native Pillar Man stone state did not protect its holder by nature");
                assertNoSunHit(helper, player);
            });
            helper.succeed();
        });
    }

    private static ServerPlayer player(GameTestHelper helper, int localX) {
        var player = new TwohMockPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(helper.absoluteVec(new Vec3(localX + 0.5, 16, 2.5)));
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    private static ServerPlayer protectedSunSubject(GameTestHelper helper, int localX) {
        var player = player(helper, localX);
        player.addEffect(new MobEffectInstance(ModStatusEffects.SUN_RESISTANCE, 200));
        return player;
    }

    private static PlayerPower grant(LivingEntity entity, PlayerPowerType<?> type) {
        var power = PowerClass.PLAYER_POWER.attachGet(entity);
        power.setPowerType(type);
        return power;
    }

    private static void zombieForm(GameTestHelper helper, ServerPlayer player) {
        helper.assertTrue(ConversionMorphs.apply(player, EntityType.ZOMBIE, false), "Could not apply a TWOH zombie form");
    }

    private static void suppress(GameTestHelper helper, LivingEntity entity, ResourceLocation id, ResourceLocation grade) {
        helper.assertTrue(EntityWeaknesses.setSuppression(entity, id, grade)
                        && grade.equals(EntityWeaknesses.activeGrade(entity, id)),
                "Could not activate C13 suppression " + id + " " + grade);
    }

    private static float hitWithHamon(GameTestHelper helper, ServerPlayer target, LivingEntity attacker) {
        target.setHealth(target.getMaxHealth());
        float health = target.getHealth();
        helper.assertTrue(HamonAbilityHelpers.hamonHurt(target, attacker, HAMON_DAMAGE), "Native external Hamon hit did not land");
        return health - target.getHealth();
    }

    private static void expose(GameTestHelper helper, ServerPlayer player) {
        player.removeEffect(ModStatusEffects.SUN_RESISTANCE);
        BlockPos eye = BlockPos.containing(player.getX(), Math.round(player.getY(1.0D)), player.getZ());
        helper.assertTrue(SunWeakness.isSunny(helper.getLevel()) && helper.getLevel().canSeeSky(eye)
                        && player.getLightLevelDependentMagicValue() > 0.5F,
                "Sunlight fixture did not reach native clear sky and brightness");
    }

    private static void assertNativeSunHit(GameTestHelper helper, ServerPlayer player) {
        player.invulnerableTime = 0;
        float health = player.getHealth();
        SunWeakness.tickSunBurn(player, helper.getLevel());
        near(helper, health - player.getHealth(), SunWeakness.SUN_DAMAGE, "Native sunlight hit");
        var burn = player.getEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
        helper.assertTrue(burn != null && burn.getDuration() == 60 && burn.getAmplifier() == 0 && !player.isOnFire(),
                "Expected exactly the native first sun burn effect");
    }

    private static void assertNoSunHit(GameTestHelper helper, ServerPlayer player) {
        player.invulnerableTime = 0;
        float health = player.getHealth();
        SunWeakness.tickSunBurn(player, helper.getLevel());
        helper.assertTrue(player.getHealth() == health && !player.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN) && !player.isOnFire(),
                "A protected or morph-only player received native UV damage or burn");
    }

    private static void inClearNoon(ServerLevel level, Runnable check) {
        long dayTime = level.getDayTime();
        float rain = level.getRainLevel(1.0F);
        float thunder = level.getThunderLevel(1.0F);
        try {
            level.setDayTime(6000);
            level.setRainLevel(0.0F);
            level.setThunderLevel(0.0F);
            level.updateSkyBrightness();
            check.run();
        } finally {
            level.setDayTime(dayTime);
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
            level.updateSkyBrightness();
        }
    }

    private static void near(GameTestHelper helper, float actual, float expected, String name) {
        helper.assertTrue(Math.abs(actual - expected) < EPSILON, name + " should be " + expected + ", got " + actual);
    }
}
