package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.LightBeamEntity;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SunWeaknessGameTests {
    private static final int GUARD_TICKS = 6000;
    private static final int CADENCE_TICKS = 80;

    private SunWeaknessGameTests() {}

    // the ticks are only a ceiling for the real-time waits for the light engine (GameTestLight)
    @GameTest(template = "empty", batch = "sun_weakness_motion", skyAccess = true, timeoutTicks = 4000)
    public static void environmentalSunlightKeepsDamageAndBurnWithoutKnockback(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        // Let the real ServerPlayer's sixty-tick spawn immunity expire under sun protection.
        helper.runAfterDelay(63, () -> guarded(fixture, () -> {
            fixture.assertSunlight();
            fixture.guard();
            fixture.assertNoSunDamage("SUN_RESISTANCE");
            // The protection stays on while the light engine, on a thread of its own, catches up with each block change:
            // the vampire is exposed only on the tick the sky it stands under is the one the fixture states.
            fixture.level.setBlockAndUpdate(fixture.shade, Blocks.STONE.defaultBlockState());
            fixture.afterLight("the shade", () -> {
                helper.assertTrue(!fixture.level.canSeeSky(fixture.sunPos()), "Shade did not block the actual sun-check position");
                fixture.player.removeEffect(ModStatusEffects.SUN_RESISTANCE);
                fixture.assertNoSunDamage("Opaque shade");
                fixture.level.setBlockAndUpdate(fixture.shade, fixture.oldShade);
                fixture.guard();
                fixture.afterLight("the open sky", () -> {
                    fixture.assertSunlight();
                    fixture.player.removeEffect(ModStatusEffects.SUN_RESISTANCE);
                    fixture.player.move(MoverType.SELF, new Vec3(0, -0.01D, 0));
                    fixture.player.setDeltaMovement(Vec3.ZERO);
                    fixture.player.invulnerableTime = 0;
                    helper.assertTrue(fixture.player.onGround() && !fixture.player.getAbilities().invulnerable
                                    && fixture.player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 0.0D,
                            "Positive sunlight fixture is not grounded, vulnerable and resistance0");
                    float health = fixture.player.getHealth();
                    SunWeakness.tickSunBurn(fixture.player, fixture.level);
                    fixture.firstMotion = fixture.player.getDeltaMovement();
                    var burn = fixture.player.getEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
                    helper.assertTrue(health - fixture.player.getHealth() == SunWeakness.SUN_DAMAGE
                                    && fixture.hits.size() == 1 && burn != null
                                    && burn.getDuration() == 60 && burn.getAmplifier() == 0,
                            "Production sunlight did not apply one4-damage hit and the original60-tick burn");
                    float after = fixture.player.getHealth();
                    SunWeakness.tickSunBurn(fixture.player, fixture.level);
                    helper.assertTrue(fixture.player.getHealth() == after && fixture.hits.size() == 1
                                    && fixture.player.getEffect(ModStatusEffects.VAMPIRE_SUN_BURN).getDuration() == 60,
                            "Immediate repeat bypassed the unchanged invulnerability admission");
                    LogUtils.getLogger().info("R579 first sunlight: tick={}, damage={}, burn=60/0, motion={}, knockbacks={}, ground={}, sourceNoKnockback={}",
                            fixture.player.tickCount, health - after, fixture.firstMotion, fixture.knockbacks,
                            fixture.player.onGround(), DamageUtil.make(fixture.level, ModDamageTypes.ULTRAVIOLET)
                                    .is(DamageTypeTags.NO_KNOCKBACK));
                    fixture.measureCadence = true;
                    fixture.cadenceStartTick = helper.getTick();
                });
            });
        }));
        helper.onEachTick(() -> guarded(fixture, () -> {
            if (fixture.measureCadence && helper.getTick() - fixture.cadenceStartTick > CADENCE_TICKS) {
                helper.fail("Sunlight fixture did not complete its real periodic follow-ups: " + fixture.hits);
            }
            if (!fixture.measureCadence || fixture.hits.size() < 3) {
                return;
            }
            SunHit first = fixture.hits.get(0);
            SunHit second = fixture.hits.get(1);
            SunHit third = fixture.hits.get(2);
            // 1.16's pace: checked every tick, let through once the 20-tick damage cooldown is down to 10
            helper.assertTrue(fixture.hits.size() == 3 && second.tick() - first.tick() == 10
                            && third.tick() - second.tick() == 10
                            && fixture.hits.stream().allMatch(hit -> hit.damage() == SunWeakness.SUN_DAMAGE),
                    "Natural EventHandler sunlight cadence/damage changed: " + fixture.hits);
            var burn = fixture.player.getEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
            helper.assertTrue(burn != null && burn.getDuration() > 0,
                    "Natural sunlight follow-ups lost SUN_BURN");
            fixture.assertSourceBoundary();
            LogUtils.getLogger().info("R579 complete: hits={}, firstMotion={}, knockbacks={}, burnDuration={}, burnAmplifier={}",
                    fixture.hits, fixture.firstMotion, fixture.knockbacks, burn.getDuration(), burn.getAmplifier());
            helper.assertTrue(fixture.firstMotion.lengthSqr() < 1.0E-12D && fixture.knockbacks.isEmpty(),
                    "Environmental sunlight added knockback: motion=" + fixture.firstMotion + ", events=" + fixture.knockbacks);
            helper.assertTrue(DamageUtil.make(fixture.level, ModDamageTypes.ULTRAVIOLET).is(DamageTypeTags.NO_KNOCKBACK),
                    "Environmental sunlight must retain the donor no-knockback behavior");
            fixture.close();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", batch = "sun_weakness_local_light", skyAccess = true, timeoutTicks = 4000)
    public static void localSunlightBurnsAnExposedVampireAtNight(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        ServerLevel level = fixture.level;
        ServerPlayer vampire = fixture.player;
        // As in the natural sunlight test, first let the player's spawn protection expire.
        helper.runAfterDelay(63, () -> guarded(fixture, () -> {
            fixture.guard();
            level.setDayTime(18000L);
            level.updateSkyBrightness();
            level.setBlockAndUpdate(fixture.shade, Blocks.STONE.defaultBlockState());
            fixture.afterLight("the roof at night", () -> {
                Interplay.field(vampire, Vec3.atCenterOf(fixture.sunPos()), 2.0D, Element.LIGHT, 5);
                try {
                    helper.assertTrue(!level.canSeeSky(fixture.sunPos()) && !SunWeakness.isSunny(level, vampire),
                            "The local sun reached a sheltered vampire");
                }
                finally {
                    Interplay.clearField(vampire, Element.LIGHT);
                }
                level.setBlockAndUpdate(fixture.shade, fixture.oldShade);
                fixture.afterLight("the night sky", () -> {
                    try {
                        helper.assertTrue(!level.isDay() && !SunWeakness.isSunny(level) && level.canSeeSky(fixture.sunPos()),
                                "Expected nighttime and open sky");
                        Vec3 centre = Vec3.atCenterOf(fixture.sunPos());
                        Interplay.field(vampire, centre.add(5, 0, 0), 2.0D, Element.LIGHT, 5);
                        vampire.removeEffect(ModStatusEffects.SUN_RESISTANCE);
                        fixture.assertNoSunDamage("Outside the local sun at night");
                        Interplay.field(vampire, centre, 2.0D, Element.LIGHT, 5);
                        helper.assertTrue(SunWeakness.isSunny(level, vampire) && !SunWeakness.isSunny(level),
                                "The Sun must change only local exposure");
                        fixture.guard();
                        fixture.assertNoSunDamage("Sun resistance inside the local sun");
                        vampire.removeEffect(ModStatusEffects.SUN_RESISTANCE);
                        assertSunHit(helper, vampire, level, "Exposed vampire under local sunlight at night");
                    }
                    finally {
                        Interplay.clearField(vampire, Element.LIGHT);
                        fixture.close();
                        level.updateSkyBrightness();
                    }
                    helper.succeed();
                });
            });
        }));
    }

    @GameTest(template = "empty", batch = "sun_weakness_suppression", skyAccess = true, timeoutTicks = 4000)
    public static void sunlightSuppressionClearsBurnAndPreservesWeakness(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        helper.runAfterDelay(63, () -> guarded(fixture, () -> {
            fixture.guard();
            fixture.afterLight("sunlight suppression", () -> {
                fixture.assertSunlight();
                ServerPlayer vampire = fixture.player;
                vampire.removeEffect(ModStatusEffects.SUN_RESISTANCE);
                vampire.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300, 2));
                assertSunHit(helper, vampire, fixture.level, "Unsuppressed mock vampire");
                helper.assertTrue(fixture.hits.size() == 1, "The initial burn did not produce one sunlight hit");
                var ordinaryWeakness = vampire.getEffect(MobEffects.WEAKNESS);
                helper.assertTrue(ordinaryWeakness != null && ordinaryWeakness.getAmplifier() == 2,
                        "The independent potion Weakness was missing before suppression");
                int weaknessDuration = ordinaryWeakness.getDuration();

                helper.assertTrue(EntityWeaknesses.setSuppression(vampire, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL)
                                && CoreWeaknesses.FULL.equals(EntityWeaknesses.activeGrade(vampire, CoreWeaknesses.SUNLIGHT)),
                        "The vampire's sunlight weakness was not suppressed");
                helper.assertFalse(vampire.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                        "Applying sunlight suppression did not immediately clear the existing burn");
                var remainingWeakness = vampire.getEffect(MobEffects.WEAKNESS);
                helper.assertTrue(remainingWeakness != null && remainingWeakness.getAmplifier() == 2
                                && remainingWeakness.getDuration() == weaknessDuration,
                        "Applying sunlight suppression removed the independent potion Weakness");
                fixture.assertNoSunDamage("Persistent sunlight suppression");

                helper.assertTrue(EntityWeaknesses.clearSuppression(vampire, CoreWeaknesses.SUNLIGHT),
                        "Could not clear the sunlight suppression");
                assertSunHit(helper, vampire, fixture.level, "Vampire after clearing suppression");
                helper.assertTrue(fixture.hits.size() == 2, "Clearing suppression did not restore sunlight damage");
                fixture.close();
                helper.succeed();
            });
        }));
    }

    @GameTest(template = "empty", batch = "sun_weakness_mob_race", skyAccess = true, timeoutTicks = 4000)
    public static void nonPlayerVampireAndPillarManRespectSunDamageConfig(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        guarded(fixture, () -> {
            fixture.guard();
            fixture.afterLight("non-player sunlight", () -> {
                fixture.assertSunlight();
                assertMobSunlight(helper, fixture);
                fixture.close();
                helper.succeed();
            });
        });
    }

    // 1.16's pace (VampirismUtil.tickSunDamage on every living tick): 4 damage every 10 ticks, so 20 health lasts 2 s
    @GameTest(template = "empty", batch = "sun_weakness_burn_rate", skyAccess = true, timeoutTicks = 4000)
    public static void anUndeadMobBurnsToDeathInAboutTwoSecondsOfSun(GameTestHelper helper) {
        Fixture fixture = new Fixture(helper);
        guarded(fixture, () -> {
            fixture.guard();
            fixture.afterLight("the husk's sunlight", () -> {
                fixture.assertSunlight();
                ModConfigSpec.ConfigValue<Boolean> sunlight = JojoModConfig.COMMON_SPEC.getValues()
                        .get(List.of("Stand settings", "undeadMobsSunDamage"));
                boolean previous = sunlight.get();
                // undead with 20 health, and a husk does not catch fire in daylight to add to the sun's damage
                Husk husk = EntityType.HUSK.create(fixture.level);
                helper.assertTrue(husk != null, "Could not create the husk");
                husk.setNoAi(true);
                husk.setPersistenceRequired();
                husk.setPos(Vec3.atBottomCenterOf(fixture.floor.offset(2, 1, 0)));
                List<SunHit> hits = new ArrayList<>();
                Consumer<LivingDamageEvent.Post> listener = event -> {
                    if (event.getEntity() == husk && event.getSource().is(ModDamageTypes.ULTRAVIOLET)) {
                        hits.add(new SunHit(husk.tickCount, event.getNewDamage()));
                    }
                };
                Runnable restore = () -> {
                    NeoForge.EVENT_BUS.unregister(listener);
                    sunlight.set(previous);
                    husk.discard();
                    fixture.close();
                };
                try {
                    sunlight.set(true);
                    NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, listener);
                    helper.assertTrue(fixture.level.addFreshEntity(husk) && husk.getHealth() == 20.0F, "Could not add the husk at 20 health");
                    BlockPos sunCheck = BlockPos.containing(husk.getX(), Math.round(husk.getY(1.0D)), husk.getZ());
                    helper.assertTrue(fixture.level.canSeeSky(sunCheck) && husk.getLightLevelDependentMagicValue() > 0.5F,
                            "The husk's sun-check position is shaded");
                }
                catch (RuntimeException | Error failure) {
                    restore.run();
                    throw failure;
                }
                awaitSunDeath(helper, husk, hits, helper.getTick(), restore);
            });
        });
    }

    private static void awaitSunDeath(GameTestHelper helper, Husk husk, List<SunHit> hits, long start, Runnable restore) {
        try {
            if (!husk.isDeadOrDying()) {
                helper.assertTrue(helper.getTick() - start <= 100, "A husk in the sun was still alive after 5 s: " + hits);
                helper.runAfterDelay(1, () -> awaitSunDeath(helper, husk, hits, start, restore));
                return;
            }
            boolean paced = hits.size() == 5 && hits.stream().allMatch(hit -> hit.damage() == SunWeakness.SUN_DAMAGE);
            for (int i = 1; paced && i < hits.size(); i++) {
                paced = hits.get(i).tick() - hits.get(i - 1).tick() == 10;
            }
            helper.assertTrue(paced, "The sun did not burn 20 health in five hits of 4, 10 ticks apart (2 s): " + hits);
        }
        catch (RuntimeException | Error failure) {
            restore.run();
            throw failure;
        }
        restore.run();
        helper.succeed();
    }

    private static void assertMobSunlight(GameTestHelper helper, Fixture fixture) {
        ModConfigSpec.ConfigValue<Boolean> sunlight = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "undeadMobsSunDamage"));
        boolean previous = sunlight.get();
        List<Pig> pigs = new ArrayList<>();
        try {
            Pig ordinary = sunlitPig(helper, fixture, pigs, -2);
            Pig vampire = sunlitPig(helper, fixture, pigs, -1);
            Pig pillarMan = sunlitPig(helper, fixture, pigs, 1);
            setPigRace(helper, vampire, ModPlayerPowers.VAMPIRISM.get());
            setPigRace(helper, pillarMan, ModPlayerPowers.PILLAR_MAN.get());
            helper.assertFalse(JojoDefinitions.isUndeadOrVampiric(ordinary), "The ordinary pig is undead");

            sunlight.set(false);
            for (Pig target : List.of(vampire, pillarMan)) {
                assertNoMobSunHit(helper, target, fixture.level, "Non-player sunlight damage is disabled");
            }
            sunlight.set(true);
            assertNoMobSunHit(helper, ordinary, fixture.level, "Ordinary pig while non-player sunlight damage is enabled");
            assertSunHit(helper, vampire, fixture.level, "Vampire pig with non-player sunlight damage enabled");
            assertSunHit(helper, pillarMan, fixture.level, "Pillar Man pig with non-player sunlight damage enabled");
        }
        finally {
            sunlight.set(previous);
            pigs.forEach(Pig::discard);
        }
    }

    private static Pig sunlitPig(GameTestHelper helper, Fixture fixture, List<Pig> pigs, int xOffset) {
        Pig pig = EntityType.PIG.create(fixture.level);
        helper.assertTrue(pig != null, "Could not create the ordinary pig fixture");
        pigs.add(pig);
        pig.setNoAi(true);
        pig.setPos(Vec3.atBottomCenterOf(fixture.floor.offset(xOffset, 1, 0)));
        helper.assertTrue(fixture.level.addFreshEntity(pig), "Could not add the pig to the sunlit fixture");
        BlockPos sunCheck = BlockPos.containing(pig.getX(), Math.round(pig.getY(1.0D)), pig.getZ());
        helper.assertTrue(fixture.level.canSeeSky(sunCheck) && pig.getLightLevelDependentMagicValue() > 0.5F,
                "The pig's sun-check position is shaded");
        return pig;
    }

    private static void setPigRace(GameTestHelper helper, Pig pig, PlayerPowerType<?> race) {
        var power = PowerClass.PLAYER_POWER.attachGet(pig);
        power.setPowerType(race);
        helper.assertTrue(power.getPowerType() == race && JojoDefinitions.isUndeadOrVampiric(pig),
                "The non-player race did not become eligible for the undead/vampiric rule: " + race);
    }

    private static void assertSunHit(GameTestHelper helper, LivingEntity entity,
            ServerLevel level, String label) {
        entity.invulnerableTime = 0;
        float health = entity.getHealth();
        SunWeakness.tickSunBurn(entity, level);
        var burn = entity.getEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
        helper.assertTrue(health - entity.getHealth() == SunWeakness.SUN_DAMAGE && burn != null
                        && burn.getDuration() == 60 && burn.getAmplifier() == 0,
                label + " did not take 4 UV damage and gain the initial burn");
    }

    private static void assertNoMobSunHit(GameTestHelper helper, Pig pig, ServerLevel level, String label) {
        pig.invulnerableTime = 0;
        float health = pig.getHealth();
        SunWeakness.tickSunBurn(pig, level);
        helper.assertTrue(pig.getHealth() == health && !pig.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                label + " still damaged or burned the mob");
    }

    private static void guarded(Fixture fixture, Runnable action) {
        if (fixture.closed.get()) {
            return;
        }
        try {
            action.run();
        }
        catch (RuntimeException | Error failure) {
            fixture.close();
            throw failure;
        }
    }

    private record SunHit(int tick, float damage) {}
    private record Knockback(int tick, float strength, double x, double z) {}

    private static final class Fixture implements AutoCloseable, GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerLevelData levelData;
        private final long oldDayTime;
        private final int oldClearWeatherTime;
        private final int oldRainTime;
        private final int oldThunderTime;
        private final boolean oldRaining;
        private final boolean oldThundering;
        private final float oldRainLevel;
        private final float oldThunderLevel;
        private final BlockPos floor;
        private final BlockPos shade;
        private final Map<BlockPos, BlockState> oldFloor = new LinkedHashMap<>();
        private final BlockState oldShade;
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private final AtomicBoolean closed = new AtomicBoolean();
        private final List<SunHit> hits = new ArrayList<>();
        private final List<Knockback> knockbacks = new ArrayList<>();
        private final Consumer<LivingDamageEvent.Post> damageListener;
        private final Consumer<LivingKnockBackEvent> knockbackListener;
        private boolean measureCadence;
        private long cadenceStartTick;
        private Vec3 firstMotion = Vec3.ZERO;

        private Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            levelData = (ServerLevelData) level.getLevelData();
            oldDayTime = level.getDayTime();
            oldClearWeatherTime = levelData.getClearWeatherTime();
            oldRainTime = levelData.getRainTime();
            oldThunderTime = levelData.getThunderTime();
            oldRaining = levelData.isRaining();
            oldThundering = levelData.isThundering();
            oldRainLevel = level.getRainLevel(1.0F);
            oldThunderLevel = level.getThunderLevel(1.0F);
            BlockPos origin = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(origin);
            floor = new BlockPos(chunk.getMinBlockX() + 8, origin.getY() + 15, chunk.getMinBlockZ() + 8);
            shade = floor.above(5);
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    BlockPos pos = floor.offset(x, 0, z);
                    oldFloor.put(pos, level.getBlockState(pos));
                }
            }
            oldShade = level.getBlockState(shade);
            GameProfile profile = new GameProfile(UUID.randomUUID(), "SunWeaknessProbe");
            player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {
                @Override
                public void tick() {
                    super.tick();
                    // No real socket drives the second vanilla player-tick half in this fixture.
                    doTick();
                }
            };
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            player.connection = new SilentConnection(level, connection, player);
            damageListener = event -> {
                if (event.getEntity() == player && event.getSource().is(ModDamageTypes.ULTRAVIOLET)) {
                    hits.add(new SunHit(player.tickCount, event.getNewDamage()));
                }
            };
            knockbackListener = event -> {
                if (event.getEntity() == player) {
                    knockbacks.add(new Knockback(player.tickCount, event.getStrength(), event.getRatioX(), event.getRatioZ()));
                }
            };
            try {
                level.setDayTime(6000);
                level.setWeatherParameters(10000, 0, false, false);
                oldFloor.keySet().forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
                player.setPos(Vec3.atBottomCenterOf(floor.above()));
                player.setGameMode(GameType.SURVIVAL);
                player.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0D);
                PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.VAMPIRISM.get());
                player.addEffect(new MobEffectInstance(ModStatusEffects.SUN_RESISTANCE, 200));
                level.addNewPlayer(player);
                NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, damageListener);
                NeoForge.EVENT_BUS.addListener(LivingKnockBackEvent.class, knockbackListener);
                helper.testInfo.addListener(this);
                helper.assertTrue(JojoDefinitions.isUndeadOrVampiric(player) && !player.isCreative(),
                        "Registered Survival vampirism setup failed");
            }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        private void guard() {
            player.addEffect(new MobEffectInstance(ModStatusEffects.SUN_RESISTANCE, GUARD_TICKS));
        }

        private void afterLight(String what, Runnable then) {
            pollLight(new GameTestLight.Wait(level, new ChunkPos(floor)), what, then);
        }

        private void pollLight(GameTestLight.Wait light, String what, Runnable then) {
            if (!light.settled(helper, "the sky over the player after " + what)) {
                helper.runAfterDelay(1, () -> guarded(this, () -> pollLight(light, what, then)));
                return;
            }
            then.run();
        }

        private BlockPos sunPos() {
            return BlockPos.containing(player.getX(), Math.round(player.getY(1.0D)), player.getZ());
        }

        private void assertSunlight() {
            helper.assertTrue(SunWeakness.isSunny(level) && level.canSeeSky(sunPos())
                            && player.getLightLevelDependentMagicValue() > 0.5F,
                    "Sunlight fixture failed day/weather/sky/brightness eligibility");
        }

        private void assertNoSunDamage(String label) {
            player.invulnerableTime = 0;
            player.setDeltaMovement(Vec3.ZERO);
            float health = player.getHealth();
            int hitCount = hits.size();
            int knockbackCount = knockbacks.size();
            SunWeakness.tickSunBurn(player, level);
            helper.assertTrue(player.getHealth() == health && player.getDeltaMovement().lengthSqr() == 0.0D
                            && !player.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN)
                            && hits.size() == hitCount && knockbacks.size() == knockbackCount,
                    label + " failed the negative sunlight control");
        }

        private void assertSourceBoundary() {
            var sunlight = DamageUtil.make(level, ModDamageTypes.ULTRAVIOLET);
            ProbeBeam beam = new ProbeBeam(level);
            try {
                var attributed = beam.source(player);
                helper.assertTrue(sunlight.getEntity() == null && sunlight.getDirectEntity() == null
                                && sunlight.getSourcePosition() == null
                                && attributed.is(ModDamageTypes.ULTRAVIOLET_ENTITY)
                                && attributed.getEntity() == player && attributed.getDirectEntity() == beam
                                && !attributed.is(DamageTypeTags.NO_KNOCKBACK),
                        "Environmental and attributed beam UV boundaries were mixed");
                for (var tag : List.of(DamageTypeTags.BYPASSES_ARMOR, DamageTypeTags.BYPASSES_WOLF_ARMOR,
                        DamageTypeTags.BYPASSES_ENCHANTMENTS, DamageTypeTags.BYPASSES_EFFECTS)) {
                    helper.assertTrue(sunlight.is(tag) && attributed.is(tag), "Existing ultraviolet tag changed: " + tag.location());
                }
                helper.assertTrue(sunlight.getFoodExhaustion() == attributed.getFoodExhaustion()
                                && sunlight.type().scaling() == attributed.type().scaling(),
                        "Existing UV damage values changed");
            }
            finally {
                beam.discard();
            }
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            NeoForge.EVENT_BUS.unregister(damageListener);
            NeoForge.EVENT_BUS.unregister(knockbackListener);
            EventHooks.firePlayerLoggedOut(player);
            player.getAdvancements().stopListening();
            player.discard();
            channel.finishAndReleaseAll();
            oldFloor.forEach(level::setBlockAndUpdate);
            level.setBlockAndUpdate(shade, oldShade);
            level.setDayTime(oldDayTime);
            levelData.setClearWeatherTime(oldClearWeatherTime);
            levelData.setRainTime(oldRainTime);
            levelData.setThunderTime(oldThunderTime);
            levelData.setRaining(oldRaining);
            levelData.setThundering(oldThundering);
            level.setRainLevel(oldRainLevel);
            level.setThunderLevel(oldThunderLevel);
        }

        @Override
        public void testStructureLoaded(GameTestInfo test) {}

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }

        @Override
        public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }

    private static final class SilentConnection extends ServerGamePacketListenerImpl {
        private SilentConnection(ServerLevel level, Connection connection, ServerPlayer player) {
            super(level.getServer(), connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}
    }

    private static final class ProbeBeam extends LightBeamEntity {
        private ProbeBeam(Level level) {
            super(ModEntityTypes.AJA_STONE_BEAM.get(), level);
        }

        private net.minecraft.world.damagesource.DamageSource source(ServerPlayer owner) {
            return getDamageSource(owner);
        }
    }
}
