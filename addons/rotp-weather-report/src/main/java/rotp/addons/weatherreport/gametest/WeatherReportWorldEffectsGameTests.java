package rotp.addons.weatherreport.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.weatherreport.WeatherReportAddon;
import rotp.addons.weatherreport.network.WeatherChoice;
import rotp.addons.weatherreport.network.WeatherSelectionSessions;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder("rotp_wr_reach")
@PrefixGameTestTemplate(false)
public final class WeatherReportWorldEffectsGameTests {
    private static final String ABILITY = WeatherReportAddon.CHANGE_WEATHER_NAME;
    private static final short KEY = 47;
    private static final int TIMEOUT = 140;

    private WeatherReportWorldEffectsGameTests() {}

    @GameTest(template = "empty", batch = "wr_world_effect_alter_cancel", timeoutTicks = TIMEOUT)
    public static void changeWeatherListsAltersAndCancels(GameTestHelper helper) {
        new Fixture(helper, "alter_cancel").run(f -> {
            int cooldown = f.power.getAbilityCooldown(ABILITY);
            int rainTime = f.data.getRainTime();
            helper.assertTrue(cooldown > 0 && rainTime < f.castWeather.rainTime(),
                    "The normal cooldown and vanilla weather countdown must both be running");
            helper.assertTrue(!f.entry.alter(f.overwriter, 1.5) && f.data.isRaining() && !f.data.isThundering(),
                    "Fractional weather types must be refused without a weather write");
            helper.assertTrue(f.entry.alter(f.overwriter, WeatherChoice.THUNDER.networkId())
                            && f.data.isRaining() && f.data.isThundering() && f.data.getRainTime() == rainTime,
                    "Altering the cast must change real weather to thunder with its native time remaining");
            helper.assertTrue(WorldEffects.find(f.level, f.entry.key()).map(entry ->
                            entry.owner() == f.user && entry.magnitude().value() == WeatherChoice.THUNDER.networkId())
                            .orElse(false),
                    "Alter must retain the cast key and owner and publish the new weather type");
            helper.assertTrue(f.entry.cancel(f.overwriter) && WeatherState.capture(f.data).equals(f.naturalWeather),
                    "Cancelling the cast must resume the prior native weather and both independent timers");
            helper.assertTrue(f.entries().isEmpty() && !f.entry.cancel(f.overwriter)
                            && f.power.getAbilityCooldown(ABILITY) == cooldown,
                    "Cancellation must remove the cast without clearing the caster's cooldown");
        });
    }

    @GameTest(template = "empty", batch = "wr_world_effect_same_weather_command", timeoutTicks = TIMEOUT)
    public static void weatherCommandReplacesCastEvenWithIdenticalParameters(GameTestHelper helper) {
        new Fixture(helper, "same_weather_command").run(f -> {
            WeatherState before = WeatherState.capture(f.data);
            f.level.getServer().getCommands().performPrefixedCommand(
                    f.level.getServer().createCommandSourceStack().withSuppressedOutput(),
                    "weather rain " + before.rainTime() + "t");
            helper.assertTrue(WeatherState.capture(f.data).equals(before),
                    "The command must set exactly the same native weather values as the cast");
            helper.assertTrue(f.entries().isEmpty() && !f.entry.cancel(f.overwriter)
                            && !f.entry.alter(f.overwriter, WeatherChoice.THUNDER.networkId())
                            && WeatherState.capture(f.data).equals(before),
                    "A same-parameters weather command must retire the cast and keep its weather");
        });
    }

    private static final class Fixture {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerLevelData data;
        private final String id;
        private final WeatherState originalWeather;
        private final boolean originalWeatherCycle;
        private final float originalRainLevel;
        private final float originalThunderLevel;
        private ServerPlayer user;
        private Cow overwriter;
        private EmbeddedChannel channel;
        private StandPower power;
        private WorldEffects.Entry entry;
        private WeatherState naturalWeather;
        private WeatherState castWeather;
        private boolean pressed;
        private boolean closed;

        private Fixture(GameTestHelper helper, String id) {
            this.helper = helper;
            level = helper.getLevel();
            data = (ServerLevelData) level.getLevelData();
            this.id = id;
            originalWeather = WeatherState.capture(data);
            originalWeatherCycle = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
            originalRainLevel = level.getRainLevel(1.0F);
            originalThunderLevel = level.getThunderLevel(1.0F);
        }

        private void run(Consumer<Fixture> check) {
            try {
                setUp();
            }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
            helper.onEachTick(() -> {
                if (closed) {
                    return;
                }
                try {
                    helper.assertTrue(helper.getTick() < TIMEOUT - 5, "The Change Weather action did not open a selection");
                    if (!pressed) {
                        press();
                        return;
                    }
                    if (entry == null) {
                        WeatherSelectionSessions.currentSession(user).ifPresent(this::chooseRain);
                        return;
                    }
                    check.accept(this);
                    close();
                    LogUtils.getLogger().info("R773_WR_WORLD_EFFECT_PASS {} ", id);
                    helper.succeed();
                }
                catch (RuntimeException | Error failure) {
                    close();
                    throw failure;
                }
            });
        }

        private void setUp() {
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(true, level.getServer());
            level.setWeatherParameters(0, 12_000, false, false);
            data.setThunderTime(16_000);
            BlockPos template = helper.absolutePos(new BlockPos(0, 2, 0));
            ChunkPos chunk = new ChunkPos(template);
            BlockPos cell = new BlockPos(chunk.getMinBlockX() + 8, template.getY() + 2, chunk.getMinBlockZ() + 2);
            helper.assertTrue(level.isPositionEntityTicking(cell), "The caster's chunk must be entity-ticking");
            var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "wr-c8-" + id), false);
            user = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, user, cookie);
            user.setGameMode(GameType.SURVIVAL);
            user.setNoGravity(true);
            user.moveTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, 0.0F, 0.0F);
            overwriter = helper.spawn(EntityType.COW, 1, 2, 1);
            overwriter.setNoAi(true);

            power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(WeatherReportAddon.WEATHER_REPORT.get())).status()
                            == StandPowerTransitions.Status.APPLIED,
                    "Could not grant Weather Report to the caster");
            power.skipProgression();
            power.setResolveLevel(power.getMaxResolveLevel());
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(WeatherReportAddon.WEATHER_REPORT.get().summon(user, power)
                            && power.getSummonedStandEntity() != null, "Could not summon Weather Report");
            power.getSummonedStandEntity().summonLockTicks = 0;
            power.getSummonedStandEntity().gradualSummonWeaknessTicks = 0;
        }

        private void press() {
            var ability = power.getAbility(ABILITY);
            helper.assertTrue(ability != null, "Change Weather is missing from the Stand moveset");
            var check = power.updateAvailableMoves().getContextVariationContainer(ability);
            helper.assertTrue(check != null && AbilityInput.withConditionCheck(check, user, InputMethod.HOLD),
                    "The user cannot start Change Weather");
            var buffering = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, check.ability, user, null, InputMethod.HOLD, 0.0F, buffering, ability.getAbilityId());
            helper.assertTrue(buffering.isActionSuccess, "Change Weather did not start on the ability press");
            pressed = true;
        }

        private void chooseRain(WeatherSelectionSessions.SelectionSession session) {
            helper.assertTrue(entries().isEmpty(), "Preparing a selection must not publish a weather effect");
            naturalWeather = WeatherState.capture(data);
            helper.assertTrue(WeatherSelectionSessions.consumeAndApply(user, session.id(), WeatherChoice.RAIN.networkId())
                            && data.isRaining() && !data.isThundering(), "The real selection must start rain");
            castWeather = WeatherState.capture(data);
            List<WorldEffects.Entry> rows = entries();
            helper.assertTrue(rows.size() == 1, "C8_WR_CAST_LISTED: the authenticated Change Weather cast is missing");
            entry = rows.getFirst();
            helper.assertTrue(entry.owner() == user && entry.key().effectId().equals(session.id().toString())
                            && entry.type() == WorldEffects.Type.WEATHER && entry.canAlter() && entry.canCancel()
                            && entry.magnitude().equals(new WorldEffects.Magnitude(1, "weather"))
                            && entry.bounds().equals(new WorldEffects.Bounds(0, 2)),
                    "The cast row must expose the caster, session key and three discrete weather types");
        }

        private List<WorldEffects.Entry> entries() {
            return WorldEffects.list(level).stream()
                    .filter(row -> row.key().modId().equals(WeatherReportAddon.MOD_ID)).toList();
        }

        private void close() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                if (user != null && user.connection != null) {
                    AbilityInput.keyRelease(KEY, user);
                    if (power != null && power.isSummoned()) {
                        WeatherReportAddon.WEATHER_REPORT.get().forceUnsummon(user, power);
                    }
                    user.connection.disconnect(Component.literal("Weather Report world effects GameTest complete"));
                }
                if (overwriter != null) {
                    overwriter.discard();
                }
            }
            finally {
                level.setWeatherParameters(originalWeather.clearTime(), originalWeather.rainTime(),
                        originalWeather.raining(), originalWeather.thundering());
                data.setThunderTime(originalWeather.thunderTime());
                level.setRainLevel(originalRainLevel);
                level.setThunderLevel(originalThunderLevel);
                level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(originalWeatherCycle, level.getServer());
                if (channel != null) {
                    channel.finishAndReleaseAll();
                }
            }
        }
    }

    private record WeatherState(int clearTime, int rainTime, int thunderTime, boolean raining, boolean thundering) {
        private static WeatherState capture(ServerLevelData data) {
            return new WeatherState(data.getClearWeatherTime(), data.getRainTime(), data.getThunderTime(),
                    data.isRaining(), data.isThundering());
        }
    }
}
