package rotp.addons.twoh.overwrite.worldeffects;

import static rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Action.ALTER;
import static rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Action.CANCEL;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Lock;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Quote;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Type;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

/** Optional addon fixtures use native starts and the providers installed by each addon. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldEffectProviderGameTests {
    private static final Class<?>[] PLAYER = {ServerPlayer.class};
    private static final Class<?>[] LIVING = {LivingEntity.class};
    private static final String KC = "rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService";
    private static final String MIH = "rotp.addons.madeinheaven.state.TimeAccelerationService";
    private static final String BTD = "rotp.addons.killerqueen.btd.BitesTheDustService";
    private static final String NEO = "rotp.addons.neo_stand.ability.BulletTimeService";
    private static final String CM = "rotp.addons.cmoon.field.GravityField";

    private WorldEffectProviderGameTests() {}

    @GameTest(template = "empty", batch = "twoh_c8_king_crimson")
    public static void c8KingCrimsonErase(GameTestHelper test) {
        var f = scenario(test, "rotp_kingcrimson", Type.TIME_ERASE);
        if (f == null) return;
        f.give("rotp_kingcrimson:kingcrimson", true);
        test.assertTrue(Boolean.TRUE.equals(call(KC, "beginTimeErase", PLAYER, f.owner)), "C8 KC: native erase did not start");
        f.verify(null);
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_c8_made_in_heaven")
    public static void c8MadeInHeavenAcceleration(GameTestHelper test) {
        var f = scenario(test, "rotp_mih", Type.TIME_ACCELERATION);
        if (f == null) return;
        f.give("rotp_mih:made_in_heaven", true);
        var daylight = f.level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        boolean previous = daylight.get();
        daylight.set(true, f.level.getServer());
        f.cleanup.add(() -> daylight.set(previous, f.level.getServer()));
        test.assertTrue(Boolean.TRUE.equals(call(MIH, "start", PLAYER, f.owner)), "C8 MiH: native acceleration did not start");
        f.verify(null);
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_c8_bites_the_dust", timeoutTicks = 130)
    public static void c8BitesTheDustAnchor(GameTestHelper test) {
        var f = scenario(test, "rotp_zkq", Type.REWIND_ANCHOR);
        if (f == null) return;
        var power = f.give("rotp_zkq:killer_queen", false);
        var host = test.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        f.cleanup.add(host::discard);
        test.assertTrue(Boolean.TRUE.equals(call(BTD, "markTime", PLAYER, f.owner)), "C8 BTD: native time mark failed");
        test.startSequence().thenExecuteAfter(2, () -> {
            power.setStamina(power.getMaxStamina());
            test.assertTrue(power.getPowerType().summon(f.owner, power)
                            && Boolean.TRUE.equals(call(BTD, "startLodge", new Class<?>[]{ServerPlayer.class, LivingEntity.class},
                                    f.owner, host)), "C8 BTD: native lodge did not start");
        }).thenWaitUntil(f::awaitRow).thenExecute(() -> f.verify(null)).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_c8_mandom", timeoutTicks = 290)
    public static void c8MandomRewindWindow(GameTestHelper test) {
        var f = scenario(test, "rotp_mandom", Type.REWIND_ANCHOR);
        if (f == null) return;
        f.give("rotp_mandom:mandom", false);
        test.startSequence().thenWaitUntil(f::awaitRow).thenExecute(() -> f.verify(null)).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_c8_neo_stand")
    public static void c8NeoStandBulletTime(GameTestHelper test) {
        var f = scenario(test, "neojojostand", Type.SLOW_FIELD);
        if (f == null) return;
        call(NEO, "activate", PLAYER, f.owner);
        f.verify(0.5);
        test.assertTrue(Boolean.FALSE.equals(call(NEO, "isActive", LIVING, f.owner)), "C8 Neo Stand: native field stayed active");
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_c8_cmoon")
    public static void c8CMoonGravityField(GameTestHelper test) {
        var f = scenario(test, "rotp_cm", Type.GRAVITY);
        if (f == null) return;
        f.give("rotp_cm:cmoon", true);
        call(CM, "toggle", LIVING, f.owner);
        f.verify(1.0);
        test.assertTrue(Boolean.FALSE.equals(call(CM, "isRunning", LIVING, f.owner)), "C8 C-Moon: native field stayed active");
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_c8_cmoon_reimagined")
    public static void c8CMoonReimaginedGravity(GameTestHelper test) {
        var f = scenario(test, "cmoon_rm", Type.GRAVITY);
        if (f == null) return;
        var stand = f.give("cmoon_rm:cmoon", true).getSummonedStandEntity();
        invoke(stand.getClass(), stand, "setGravityDirection", new Class<?>[]{Direction.class}, Direction.NORTH);
        f.verify(0.5);
        test.assertTrue(invoke(stand.getClass(), stand, "getGravityDirection", new Class<?>[0]) == Direction.DOWN,
                "C8 C-Moon Reimagined: native gravity stayed shifted");
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_c8_way_to_heaven", timeoutTicks = 85)
    public static void c8WayToHeavenRiteLift(GameTestHelper test) {
        var f = scenario(test, "rotp_waytoheaven", Type.GRAVITY);
        if (f == null) return;
        var power = f.give("rotp_cm:cmoon", true);
        var ability = power.getAbility("cmoon_heaven");
        test.assertTrue(ability != null, "C8 WtH: C-Moon rite extension not registered");
        short key = 1721;
        f.cleanup.add(() -> AbilityInput.keyRelease(key, f.owner));
        test.startSequence().thenExecuteAfter(2, () -> {
            test.assertTrue(AbilityInput.withConditionCheck(ability, f.owner), "C8 WtH: rite conditions refused");
            AbilityInput.keyPress(key, ability, f.owner, null, InputMethod.HOLD, 0,
                    BufferingState.clickOnly(), ability.getAbilityId());
        }).thenWaitUntil(f::awaitRow).thenExecute(() -> f.verify(2.0)).thenSucceed();
    }

    private static Scenario scenario(GameTestHelper test, String mod, Type type) {
        if (ModList.get().isLoaded(mod)) return new Scenario(test, mod, type);
        test.assertFalse(Boolean.getBoolean("rotp.twoh.requireWorldEffectProviders"), "Required C8 provider missing: " + mod);
        test.succeed();
        return null;
    }

    private static Object call(String className, String method, Class<?>[] signature, Object... arguments) {
        try {
            return invoke(Class.forName(className), null, method, signature, arguments);
        } catch (ClassNotFoundException failure) {
            throw new IllegalStateException("C8 fixture class missing: " + className, failure);
        }
    }

    private static Object invoke(Class<?> type, Object receiver, String method, Class<?>[] signature, Object... arguments) {
        try {
            return type.getMethod(method, signature).invoke(receiver, arguments);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("C8 fixture could not invoke " + type.getName() + "." + method, failure);
        }
    }

    private static final class Scenario implements GameTestListener {
        private final GameTestHelper test;
        private final ServerLevel level;
        private final String mod;
        private final Type type;
        private final TwohMockPlayer holder;
        private final ServerPlayer owner;
        private final EmbeddedChannel channel;
        private final List<Runnable> cleanup = new ArrayList<>();

        Scenario(GameTestHelper test, String mod, Type type) {
            this.test = test;
            this.level = test.getLevel();
            this.mod = mod;
            this.type = type;
            holder = WorldEffectOverwriteGameTests.holder(test);
            WorldEffectOverwriteGameTests.grantComplete(test, holder, 20);
            var id = UUID.randomUUID();
            var profile = new GameProfile(id, "c8" + id.toString().substring(0, 8));
            var cookie = CommonListenerCookie.createInitial(profile, false);
            owner = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            test.testInfo.addListener(this);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
            TwohTestIsolation.of(test).guard(owner);
            owner.setGameMode(GameType.SURVIVAL);
            owner.setPos(test.absoluteVec(new Vec3(1.5, 2, 1.5)));
            owner.setNoGravity(true);
        }

        StandPower give(String id, boolean summon) {
            var type = StandType.fromId(ResourceLocation.parse(id));
            test.assertTrue(type != null, "Actual Stand type is missing: " + id);
            var power = PowerClass.STAND.attachGet(owner);
            power.setStand(type);
            test.assertTrue(power.getPowerType() == type, "Could not grant " + id);
            power.setResolveLevel(4);
            power.setStamina(power.getMaxStamina());
            if (summon) test.assertTrue(type.summon(owner, power), "Could not summon " + id);
            return power;
        }

        private List<WorldEffects.Entry> rows(List<WorldEffects.Entry> entries) {
            return entries.stream().filter(entry -> mod.equals(entry.key().modId()) && entry.owner() == owner
                    && entry.type() == type).toList();
        }

        void awaitRow() {
            test.assertTrue(!rows(WorldEffectOverwrites.list(holder)).isEmpty(), "C8 active occurrence missing: " + mod);
        }

        void verify(Double magnitude) {
            var matches = rows(WorldEffectOverwrites.list(holder));
            if (matches.size() != 1) throw new GameTestAssertException("Expected one native C8 occurrence from " + mod);
            var row = matches.getFirst();
            var lock = new Lock(level.dimension(), row.key());
            test.assertTrue(WorldEffectOverwrites.find(holder, lock).isPresent()
                            && WorldEffectOverwrites.find(owner, lock).isEmpty()
                            && rows(WorldEffectOverwrites.list(owner)).isEmpty(),
                    "C8 list or find did not exclude the owner: " + mod);
            long balance = TwohSoulEnergy.get(holder);
            if (magnitude != null) {
                long cost = type.isTimeEffect() ? 100 : 50;
                test.assertTrue(WorldEffectOverwrites.quote(holder, lock, ALTER, magnitude).equals(new Quote(Code.OK, cost))
                                && WorldEffectOverwrites.apply(holder, lock, ALTER, magnitude, ALTER.id(), cost) == ResultCode.SUCCESS,
                        "C8 alteration failed for " + mod);
                test.assertTrue(WorldEffectOverwrites.find(holder, lock)
                                .filter(entry -> Math.abs(entry.magnitude().value() - magnitude) < 1.0E-6).isPresent()
                                && TwohSoulEnergy.get(holder) == balance - cost,
                        "C8 alteration did not update the native occurrence and charge once: " + mod);
                balance -= cost;
            }
            long cancel = type.isTimeEffect() ? 200 : 100;
            test.assertTrue(WorldEffectOverwrites.quote(holder, lock, CANCEL, 0).equals(new Quote(Code.OK, cancel))
                            && WorldEffectOverwrites.apply(holder, lock, CANCEL, 0, CANCEL.id(), cancel) == ResultCode.SUCCESS,
                    "C8 cancellation failed for " + mod);
            test.assertTrue(WorldEffects.find(level, row.key()).isEmpty() && TwohSoulEnergy.get(holder) == balance - cancel,
                    "C8 cancellation left an active occurrence or charged the wrong amount: " + mod);
        }

        private void close() {
            try {
                for (var row : rows(WorldEffects.list(level))) if (row.canCancel()) row.cancel(holder);
                cleanup.forEach(Runnable::run);
            } finally {
                StandSlots.unsummonAll(owner);
                level.getServer().getPlayerList().remove(owner);
                channel.finishAndReleaseAll();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
