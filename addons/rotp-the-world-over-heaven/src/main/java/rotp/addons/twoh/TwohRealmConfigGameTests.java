package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.realm.RealmEvolution;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.addons.twoh.realm.RealmRadius;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.event.ModEventHooks;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmConfigGameTests {
    private static final String D4C = "rotp_d4c";
    private static final ResourceLocation ABSORBED = ResourceLocation.fromNamespaceAndPath(D4C, "absorbed_saint_corpse");
    private static final ResourceLocation HEART = ResourceLocation.fromNamespaceAndPath(D4C, "saint_corpse_heart");

    private TwohRealmConfigGameTests() {}

    @GameTest(template = "empty", batch = "twoh_c4_server_settings")
    public static void c4RealmSettingsReadRegisteredServerValues(GameTestHelper helper) {
        try (var settings = new ServerSettings(helper)) {
            settings.check("realmAllowPlayers", true, false, TwohRealm.Settings::allowPlayers);
            settings.check("realmMaxPulled", 64, 3, TwohRealm.Settings::maxPulled);
            settings.check("realmSeconds", 45, 57, TwohRealm.Settings::seconds);
            settings.check("realmCastSouls", 100, 37, TwohRealm.Settings::castSouls);
            settings.check("realmOvertimeBase", 1, 7, TwohRealm.Settings::overtimeBase);
            settings.check("realmOvertimeDoublingSeconds", 5, 3, TwohRealm.Settings::overtimeDoublingSeconds);
            settings.check("realmOvertimeMaxSeconds", 300, 19, TwohRealm.Settings::overtimeMaxSeconds);
            settings.check("realmHomeField", true, false, TwohRealm.Settings::homeField);
            settings.check("realmSoulRegenFactor", 3.0, 5.5, TwohRealm.Settings::soulRegenFactor);
            settings.check("realmCooldownFactor", 2, 4, TwohRealm.Settings::cooldownFactor);
            settings.check("realmRemoteSpeedFactor", 2.0, 2.5, TwohRealm.Settings::remoteSpeedFactor);
            settings.check("realmInfiniteStamina", true, false, TwohRealm.Settings::infiniteStamina);
            settings.check("realmUnboundRange", true, false, TwohRealm.Settings::unboundRange);
            settings.check("realmInstantStep", true, false, TwohRealm.Settings::instantStep);
            settings.check("realmSoulCostFactor", 0.1, 0.5, TwohRealm.Settings::soulCostFactor);
            settings.check("realmAuraArmorReduction", 0.35, 0.55, TwohRealm.Settings::auraReduction);
            settings.check("realmAuraArmorBlockStandDamage", true, false, TwohRealm.Settings::auraBlocksStandDamage);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_c4_pull_players_off", timeoutTicks = 80)
    public static void c4RealmPlayerPullDisabledKeepsClosestMob(GameTestHelper helper) throws IOException {
        assertNormalPull(helper, false);
    }

    @GameTest(template = "empty", batch = "twoh_c4_pull_players_on", timeoutTicks = 80)
    public static void c4RealmPlayerPullEnabledCompetesForCap(GameTestHelper helper) throws IOException {
        assertNormalPull(helper, true);
    }

    private static void assertNormalPull(GameTestHelper helper, boolean allowPlayers) throws IOException {
        try (var settings = new ServerSettings(helper)) {
            settings.set("realmAllowPlayers", allowPlayers);
            settings.set("realmMaxPulled", 1);
            settings.set("realmCastSouls", 37);
            settings.set("soulCostMultiplier", 1.0);
            var scene = new CastScene(helper);
            summonTwoh(helper, scene.caster);
            helper.assertTrue(RealmRadius.setPreference(scene.caster, 40), "C4_RADIUS_PREFERENCE_ACCEPTANCE");
            TwohSoulEnergy.set(scene.caster, 250);
            RealmArrivalFixtures.warmNextCast(scene.caster);
            helper.assertTrue(RealmService.toggle(scene.caster), "C4_NORMAL_CAST_START");
            helper.assertValueEqual(TwohSoulEnergy.get(scene.caster), 213L, "C4_CONFIGURED_CAST_DEBIT");

            // The cast captures its settings at the press. The config is restored before another test can read it.
            helper.runAfterDelay(RealmService.CAST_TICKS + 1, () -> {
                var session = TwohRealm.ownSessionId(scene.caster).orElseThrow();
                helper.assertTrue(scene.caster.level() == scene.heaven, "C4_NORMAL_CAST_DID_NOT_ENTER");
                helper.assertValueEqual(TwohRealm.geometry(scene.caster.server, session).orElseThrow().radius(),
                        40.0, "C4_RADIUS_PREFERENCE_IN_LIVE_CAST");
                helper.assertValueEqual(TwohRealm.isInSession(scene.guest, session), allowPlayers, "C4_PLAYER_PULL_SETTING");
                helper.assertTrue(allowPlayers || scene.guest.level() == helper.getLevel(), "C4_PLAYER_LEFT_SOURCE");
                helper.assertValueEqual(scene.near.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                        !allowPlayers, "C4_NEAREST_ELIGIBLE_TARGET");
                helper.assertTrue(helper.getLevel().getEntity(scene.far.getUUID()) == scene.far,
                        "C4_ONE_TARGET_CAP");
                helper.succeed();
            });
        }
    }

    @GameTest(template = "empty", batch = "twoh_c4_soul_price")
    public static void c4RealmSoulPriceChangesOverwriteAndTimeStop(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var caster = placePlayer(helper, 0.5);
        var target = placePlayer(helper, 2.5);
        NetworkRegistry.configureMockConnection(caster.connection.getConnection());
        NetworkRegistry.configureMockConnection(target.connection.getConnection());
        var server = helper.getLevel().getServer();
        boolean previousPvp = server.isPvpAllowed();
        try (var settings = new ServerSettings(helper)) {
            settings.set("soulCostMultiplier", 1.0);
            settings.set("timeStopOvertimeBase", 20);
            settings.set("realmSoulCostFactor", 0.1);
            server.setPvpAllowed(true);
            try {
                helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster, target), 45), "C4_PRICE_REALM_START");
                helper.assertTrue(TwohRealm.isInsideOwnRealm(caster, target), "C4_PRICE_REALM_TARGET");
                var power = summonTwoh(helper, caster);
                TwohSoulEnergy.set(caster, 2_000);
                var operation = TheWorldOverHeavenAddon.id("effect_hostile");
                var binding = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
                var order = new TwohOverwriteOrder(operation, TargetMode.CROSSHAIR, 1, "", "minecraft:blindness", false, null);
                var originalQuote = TwohOverwriteChecks.check(caster, binding, order);
                helper.assertValueEqual(originalQuote.code(), Code.OK, "C4_DEFAULT_OVERWRITE_QUOTE_AVAILABLE");
                // blindness 20 (decision 2) x player 4 x realm 0.1
                helper.assertValueEqual(originalQuote.cost(), 8L, "C4_DEFAULT_OVERWRITE_PRICE");

                settings.set("realmSoulCostFactor", 0.5);
                var updatedQuote = TwohOverwriteChecks.check(caster, binding, order);
                helper.assertValueEqual(updatedQuote.code(), Code.OK, "C4_UPDATED_OVERWRITE_QUOTE_AVAILABLE");
                helper.assertValueEqual(updatedQuote.cost(), 40L, "C4_UPDATED_OVERWRITE_PRICE");
                assertTimeStopPayment(helper, caster, power);
            } finally {
                try {
                    RealmService.back(caster);
                } finally {
                    server.setPvpAllowed(previousPvp);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_c4_corpse_regen")
    public static void c4RealmCorpseRegenUsesServerBaseAndUnlockGate(GameTestHelper helper) throws IOException {
        try (var settings = new ServerSettings(helper)) {
            helper.assertValueEqual(settings.<Double>entry("realmSoulRegenCorpseBase").getDefault(), 2.0,
                    "C4_CORPSE_REGEN_DEFAULT");
            settings.set("corpseUnlocks", true);
            settings.set("realmSoulRegenFactor", 4.0);
            settings.set("realmSoulRegenCorpseBase", 2.0);
            settings.set("soulPassiveIntervalSeconds", 120);
            settings.set("soulGainMultiplier", 1.0);

            TwohRealmGameTests.heavenLevel(helper.getLevel());
            var caster = placePlayer(helper, 0.5);
            giveTwoh(helper, caster);
            AttachmentType<Set<ResourceLocation>> absorbed = attachment(ABSORBED);
            helper.assertValueEqual(absorbed != null, ModList.get().isLoaded(D4C), "C4_D4C_ABSORBED_ATTACHMENT");
            int expectedParts = absorbed == null ? 11 : 1;
            if (absorbed != null) caster.setData(absorbed, Set.of(HEART));
            helper.assertValueEqual(RealmEvolution.absorbedParts(caster), expectedParts, "C4_REGEN_ABSORBED_PARTS");
            try {
                helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 45) && RealmHomeField.active(caster),
                        "C4_REGEN_REALM_START");
                assertRegen(helper, caster, absorbed == null ? 4129.4980 : 9.5137, "C4_CORPSE_REGEN_BASE_TWO");
                settings.set("realmSoulRegenCorpseBase", 1.0);
                assertPassiveSettlement(helper, caster);
                helper.assertValueEqual(RealmHomeField.soulRegenFactor(caster), 4.0, "C4_CORPSE_REGEN_BASE_ONE");

                if (absorbed != null) {
                    caster.removeData(absorbed);
                    helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 0, "C4_CORPSE_GATE_ENABLED");
                }
                settings.set("corpseUnlocks", false);
                settings.set("realmSoulRegenCorpseBase", 2.0);
                helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 11, "C4_CORPSE_GATE_DISABLED");
                assertRegen(helper, caster, 4129.4980, "C4_CLOSED_GATE_WHOLE_CORPSE_RATE");
            } finally {
                RealmService.back(caster);
            }
        }
        helper.succeed();
    }

    /** The factor as written here, to four places. */
    private static void assertRegen(GameTestHelper helper, ServerPlayer caster, double expected, String label) {
        double factor = RealmHomeField.soulRegenFactor(caster);
        helper.assertTrue(Math.abs(factor - expected) < 1.0E-4, label + ": " + factor + ", expected " + expected);
    }

    private static void assertTimeStopPayment(GameTestHelper helper, ServerPlayer caster, StandPower power) {
        var level = caster.serverLevel();
        var state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        var ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
        int duration = TimeStopLearning.getTimeStopTicks(power);
        var instance = TimeStopState.Instance.of(caster.getId(), duration, duration, caster.chunkPosition(), 1, caster,
                "the_world_time_stop");
        try {
            helper.assertTrue(ability != null && ability.isAbilityUnlocked(power)
                            && state.commitPreStart(ModEventHooks.onTimeStopPreStart(level, instance), ability, 0, 0, null),
                    "C4_TIME_STOP_START");
            long before = TwohSoulEnergy.get(caster);
            for (int tick = 0; tick < duration; tick++) state.tickLifecycle();
            helper.assertTrue(TwohTimeStop.runningProcessId(caster) >= 0, "C4_TIME_STOP_OVERTIME_START");
            helper.assertValueEqual(TwohSoulEnergy.get(caster), before - 10, "C4_UPDATED_TIME_STOP_OVERTIME_PRICE");
        } finally {
            state.removeInstance(caster.getId());
        }
    }

    private static void assertPassiveSettlement(GameTestHelper helper, ServerPlayer caster) {
        AttachmentType<Double> passive = attachment(TheWorldOverHeavenAddon.id("soul_passive_ticks"));
        helper.assertTrue(passive != null, "C4_SOUL_PASSIVE_ATTACHMENT");
        long before = TwohSoulEnergy.get(caster);
        caster.setData(passive, passiveInterval(caster) - 5.0);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(caster));
        helper.assertValueEqual(TwohSoulEnergy.get(caster), before, "C4_CORPSE_REGEN_SETTLEMENT_EARLY");
        caster.setData(passive, passiveInterval(caster) - 4.0);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(caster));
        helper.assertValueEqual(TwohSoulEnergy.get(caster), before + 1, "C4_CORPSE_REGEN_SETTLEMENT_ON_TIME");
    }

    private static long passiveInterval(ServerPlayer caster) {
        return TwohCorpsePower.of(caster).passiveSoulIntervalTicks(
                20L * TwohConfig.value(TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS));
    }

    @SuppressWarnings("unchecked")
    private static <T> AttachmentType<T> attachment(ResourceLocation id) {
        return (AttachmentType<T>) NeoForgeRegistries.ATTACHMENT_TYPES.get(id);
    }

    private static StandPower giveTwoh(GameTestHelper helper, ServerPlayer player) {
        var power = PowerClass.STAND.attachGet(player);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "C4_GRANT_TWOH");
        return power;
    }

    private static StandPower summonTwoh(GameTestHelper helper, ServerPlayer player) {
        var power = giveTwoh(helper, player);
        helper.assertTrue(power.getPowerType().summon(player, power), "C4_SUMMON_TWOH");
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static TwohMockPlayer placePlayer(GameTestHelper helper, double x) {
        var player = new TwohMockPlayer(helper);
        player.setPos(helper.absoluteVec(new Vec3(x, 6.0, 0.5)));
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        helper.assertTrue(helper.getLevel().getEntity(player.getUUID()) == player, "C4_TRACK_MOCK_PLAYER");
        return player;
    }

    private static final class CastScene implements GameTestListener {
        final ServerLevel source;
        final ServerLevel heaven;
        final TwohMockPlayer caster;
        final TwohMockPlayer guest;
        final Pig near;
        final Pig far;

        CastScene(GameTestHelper helper) throws IOException {
            source = helper.getLevel();
            heaven = TwohRealmGameTests.heavenLevel(source);
            helper.testInfo.addListener(this);
            caster = placePlayer(helper, 0.5);
            guest = placePlayer(helper, 2.5);
            near = spawnPig(helper, 4.5);
            far = spawnPig(helper, 7.5);
        }

        private static Pig spawnPig(GameTestHelper helper, double x) {
            var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(x, 6.0, 0.5));
            pig.setNoGravity(true);
            helper.assertTrue(helper.getLevel().getEntity(pig.getUUID()) == pig, "C4_TRACK_PIG");
            return pig;
        }

        private void cleanup() {
            if (caster != null && !RealmService.back(caster)) {
                NeoForge.EVENT_BUS.post(new PlayerLoggedOutEvent(caster));
            }
            discardPig(near);
            discardPig(far);
        }

        private void discardPig(Pig pig) {
            if (pig == null) return;
            for (var level : List.of(source, heaven)) {
                var current = level.getEntity(pig.getUUID());
                if (current != null) current.discard();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { cleanup(); }
    }

    private static final class ServerSettings implements AutoCloseable {
        private final GameTestHelper helper;
        private final List<Runnable> restore = new ArrayList<>();

        ServerSettings(GameTestHelper helper) {
            this.helper = helper;
            helper.assertTrue(TwohConfig.SERVER.isLoaded(), "C4_SERVER_CONFIG_NOT_LOADED");
        }

        <T> ModConfigSpec.ConfigValue<T> entry(String key) {
            ModConfigSpec.ConfigValue<T> value = TwohConfig.SERVER.getValues().get(List.of(key));
            helper.assertTrue(value != null, "C4_MISSING_SERVER_CONFIG " + key);
            return value;
        }

        <T> void set(String key, T changed) {
            ModConfigSpec.ConfigValue<T> value = entry(key);
            T previous = value.get();
            restore.add(() -> value.set(previous));
            value.set(changed);
        }

        <T> void check(String key, T standard, T changed, Function<TwohRealm.Settings, T> read) {
            helper.assertValueEqual(this.<T>entry(key).getDefault(), standard, "C4_CONFIG_DEFAULT " + key);
            set(key, standard);
            helper.assertValueEqual(read.apply(TwohRealm.settings()), standard, "C4_SETTINGS_DEFAULT " + key);
            set(key, changed);
            helper.assertValueEqual(read.apply(TwohRealm.settings()), changed, "C4_SETTINGS_OVERRIDE " + key);
            set(key, standard);
        }

        @Override
        public void close() {
            for (Runnable action : restore.reversed()) action.run();
        }
    }
}
