package rotp.addons.twoh.overwrite.worldeffects;

import static rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Action.ALTER;
import static rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Action.CANCEL;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Lock;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.Quote;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.event.ModEventHooks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldEffectOverwriteGameTests {
    private static final ResourceLocation CANCEL_ID = TheWorldOverHeavenAddon.id("world_effect_cancel");
    private static final ResourceLocation ALTER_ID = TheWorldOverHeavenAddon.id("world_effect_alter");
    private static final ResourceLocation COMPLETE = ResourceLocation.fromNamespaceAndPath(
            "rotp_d4c", "complete_saint_corpse");
    private static final PowerSkillUnlocks.Owner TEST_UNLOCKS =
            PowerSkillUnlocks.register(TheWorldOverHeavenAddon.id("world_effects_gametest"));
    private static final ChunkPos FAR_AWAY = new ChunkPos(51158, 51158);
    private static final long STARTING_SOULS = 5000;

    private WorldEffectOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twoh_world_effects", timeoutTicks = 100)
    public static void o58WorldEffectStopUsesNativeInterruptionAndFixedPrices(GameTestHelper helper) {
        var holder = holder(helper);
        grantComplete(helper, holder, 20);
        var owner = trackedPlayer(helper);
        var absolute = trackedPlayer(helper);
        var state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());

        try {
            helper.assertTrue(state.tryPutInstance(stop(absolute, 200).withAbsolute(true)),
                    "Fixture could not create an absolute stop");
            helper.assertTrue(WorldEffectOverwrites.list(holder).stream().noneMatch(entry -> entry.owner() == absolute),
                    "O58: absolute stops must be absent from the dimension effect list");
        } finally {
            state.endAbsoluteStopForDepartingOwner(absolute);
        }

        var ownerPower = PowerClass.STAND.attachGet(owner);
        var theWorld = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
        helper.assertTrue(StandPowerTransitions.insert(ownerPower, new StandInstance(theWorld)).applied(),
                "Fixture could not grant The World to the stopper");
        TEST_UNLOCKS.forceUnlock(ownerPower, TimeStopLearning.TIME_STOP);
        ownerPower.setResolveLevel(3);
        var ability = ownerPower.getAbility(TimeStopLearning.TIME_STOP);
        helper.assertTrue(ability != null && ability.isAbilityUnlocked(ownerPower), "Fixture time stop is locked");

        var removal = new AtomicReference<TimeStopLifecycleEvent.RemovalReason>();
        Consumer<TimeStopLifecycleEvent.Removed> listener = event -> {
            if (event.getLevel() == helper.getLevel() && event.getInstance().id() == owner.getId()) {
                removal.set(event.getReason());
            }
        };
        NeoForge.EVENT_BUS.addListener(TimeStopLifecycleEvent.Removed.class, listener);
        Runnable cleanup = () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            state.removeInstance(owner.getId());
        };
        try {
            helper.assertTrue(state.commitPreStart(ModEventHooks.onTimeStopPreStart(helper.getLevel(), stop(owner, 200)),
                    ability, 800, 100), "Fixture could not commit a charged ordinary stop");
            var row = WorldEffectOverwrites.list(holder).stream().filter(entry -> entry.owner() == owner)
                    .findFirst().orElseThrow(() -> new GameTestAssertException("O58: missing core time stop row"));
            helper.assertTrue(row.type() == WorldEffects.Type.TIME_STOP && row.canCancel() && row.canAlter()
                            && row.magnitude().equals(new WorldEffects.Magnitude(200, "ticks"))
                            && row.bounds().equals(new WorldEffects.Bounds(0, 400)),
                    "O58: ordinary stop row must carry current ticks and the native bounds");
            var lock = new Lock(holder.serverLevel().dimension(), row.key());
            var alter = WorldEffectOverwrites.quote(holder, lock, ALTER, 80);
            var cancel = WorldEffectOverwrites.quote(holder, lock, CANCEL, 0);
            helper.assertTrue(alter.equals(new Quote(Code.OK, 600)) && cancel.equals(new Quote(Code.OK, 1200)),
                    "O58: time effect flat prices are 600 to alter and 1200 to cancel");
            helper.assertTrue(WorldEffectOverwrites.chargeTicks(false, 80) == 40
                            && WorldEffectOverwrites.chargeTicks(true, 18) == 40
                            && WorldEffectOverwrites.chargeTicks(true, 80) == 80,
                    "O58: the dimension effect charge is 40 ticks and mixed charges preserve longer waits");
            helper.runAfterDelay(WorldEffectOverwrites.CHARGE_TICKS, () -> {
                try {
                    helper.assertTrue(state.getInstance(owner.getId()).filter(stop -> stop.ticksPassed() >= 10).isPresent(),
                            "Fixture ordinary stop did not survive until release");
                    helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, ALTER, 80, ALTER_ID, alter.cost())
                                    == ResultCode.SUCCESS && state.getInstance(owner.getId()).orElseThrow().ticksLeft() == 80
                                    && TwohSoulEnergy.get(holder) == STARTING_SOULS - 600,
                            "O58: altering the live stop must set native remaining ticks and charge 600 once");
                    ownerPower.setStamina(100);
                    helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, CANCEL, 0, CANCEL_ID, cancel.cost())
                                    == ResultCode.SUCCESS && state.getInstance(owner.getId()).isEmpty()
                                    && removal.get() == TimeStopLifecycleEvent.RemovalReason.INTERRUPTED
                                    && ownerPower.getAbilityCooldown(TimeStopLearning.TIME_STOP) > 0
                                    && ownerPower.getStamina() == 100 && TwohSoulEnergy.get(holder) == STARTING_SOULS - 1800,
                            "O58: cancellation must interrupt the same stop, keep cooldown, grant no refund and cost 1200");
                    helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, CANCEL, 0, CANCEL_ID, cancel.cost())
                                    == ResultCode.TARGET_LOST && TwohSoulEnergy.get(holder) == STARTING_SOULS - 1800,
                            "O58: an ended stop cannot be charged again");
                } finally {
                    cleanup.run();
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
    }

    @GameTest(template = "empty", batch = "twoh_world_effects")
    public static void o58WorldEffectRowsAndFlatNonTimePrices(GameTestHelper helper) {
        var holder = holder(helper);
        grantComplete(helper, holder, 20);
        var foreign = new TwohMockPlayer(helper);
        var active = new AtomicBoolean(true);
        var magnitude = new AtomicReference<>(2.0);
        var own = new WorldEffects.Effect("own", holder, WorldEffects.Type.WEATHER,
                Component.literal("Own weather"), null, null, by -> true, null);
        var ownerless = new WorldEffects.Effect("ambient", null, WorldEffects.Type.WEATHER,
                Component.literal("Ambient weather"), null, null, by -> true, null);
        try (var fixture = new ProviderFixture(helper.getLevel(), () -> active.get()
                ? List.of(own, ownerless, new WorldEffects.Effect("gravity", foreign, WorldEffects.Type.GRAVITY,
                        Component.literal("Fixture gravity"), new WorldEffects.Magnitude(magnitude.get(), "strength"),
                        new WorldEffects.Bounds(-5, 5), by -> active.compareAndSet(true, false),
                        (by, value) -> {
                            magnitude.set(value);
                            return true;
                        }))
                : List.of(own, ownerless))) {
            var lock = fixture.lock("gravity");
            var shown = WorldEffectOverwrites.list(holder).stream()
                    .filter(entry -> entry.key().modId().equals(lock.key().modId())).toList();
            helper.assertTrue(shown.size() == 2 && shown.stream().noneMatch(entry -> entry.owner() == holder)
                            && shown.stream().anyMatch(entry -> entry.owner() == null),
                    "O58: the other user's effect and the ownerless effect must be visible and the holder's own hidden");
            var row = shown.stream().filter(entry -> entry.key().equals(lock.key())).findFirst().orElseThrow();
            helper.assertTrue(row.owner() == foreign && row.name().getString().equals("Fixture gravity")
                            && row.magnitude().equals(new WorldEffects.Magnitude(2, "strength"))
                            && row.bounds().equals(new WorldEffects.Bounds(-5, 5)) && row.canCancel() && row.canAlter(),
                    "O58: dimension rows must preserve owner, display name, unit, magnitude, bounds and capabilities");
            helper.assertTrue(WorldEffectOverwrites.quote(holder, fixture.lock("own"), CANCEL, 0).code()
                            == Code.TARGET_LOST, "O58: a forged binding to the holder's own effect must fail");
            var alter = WorldEffectOverwrites.quote(holder, lock, ALTER, -1.25);
            var cancel = WorldEffectOverwrites.quote(holder, lock, CANCEL, 0);
            helper.assertTrue(alter.equals(new Quote(Code.OK, 300)) && cancel.equals(new Quote(Code.OK, 600)),
                    "O58: non-time effect flat prices are 300 to alter and 600 to cancel");
            helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, ALTER, -1.25, ALTER_ID, alter.cost())
                            == ResultCode.SUCCESS && magnitude.get() == -1.25
                            && TwohSoulEnergy.get(holder) == STARTING_SOULS - 300,
                    "O58: the live provider's signed fractional range must be honored at the flat price");
            helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, CANCEL, 0, CANCEL_ID, cancel.cost())
                            == ResultCode.SUCCESS && !active.get()
                            && TwohSoulEnergy.get(holder) == STARTING_SOULS - 900,
                    "O58: non-time cancellation must remove the occurrence and charge exactly 600");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_effects")
    public static void o58WorldEffectBoundsAreCheckedBeforeProvider(GameTestHelper helper) {
        var holder = holder(helper);
        grantComplete(helper, holder, 20);
        var foreign = new TwohMockPlayer(helper);
        var maximum = new AtomicInteger(8);
        var calls = new AtomicInteger();
        try (var fixture = new ProviderFixture(helper.getLevel(), () -> List.of(new WorldEffects.Effect(
                "bounds", foreign, WorldEffects.Type.TIME_ACCELERATION, Component.literal("Fixture acceleration"),
                new WorldEffects.Magnitude(1, "multiplier"), new WorldEffects.Bounds(1, maximum.get()),
                null, (by, value) -> { calls.incrementAndGet(); return true; })))) {
            var lock = fixture.lock("bounds");
            var quoted = WorldEffectOverwrites.quote(holder, lock, ALTER, 8);
            helper.assertTrue(quoted.equals(new Quote(Code.OK, 600)), "Fixture: the initial inclusive bound is 8");
            maximum.set(4);
            helper.assertTrue(WorldEffectOverwrites.quote(holder, lock, ALTER, 8).equals(new Quote(Code.NO_PERMISSION, 0)),
                    "MO163: an out-of-bounds alteration must be refused by TWOH before reaching the C8 provider");
            helper.assertTrue(WorldEffectOverwrites.quote(holder, lock, ALTER, 0).code() == Code.NO_PERMISSION
                            && WorldEffectOverwrites.quote(holder, lock, ALTER, Double.NaN).code() == Code.WRONG_TARGET,
                    "O58: alteration must honor the live minimum and reject non-finite magnitudes");
            helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, ALTER, 8, ALTER_ID, quoted.cost())
                            == ResultCode.REFUSED && calls.get() == 0 && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                    "O58: bounds that narrow after selection must cause REFUSED with zero fee");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_effects")
    public static void o58WorldEffectLossAndProviderRefusalPreserveSouls(GameTestHelper helper) {
        var holder = holder(helper);
        var foreign = new TwohMockPlayer(helper);
        var occurrence = new AtomicReference<>("first");
        var calls = new AtomicInteger();
        try (var fixture = new ProviderFixture(helper.getLevel(), () -> List.of(new WorldEffects.Effect(
                occurrence.get(), foreign, WorldEffects.Type.WEATHER, Component.literal("Same visible weather"),
                null, null, by -> { calls.incrementAndGet(); return false; }, null)))) {
            var first = fixture.lock("first");
            var quoted = WorldEffectOverwrites.quote(holder, first, CANCEL, 0);
            helper.assertTrue(quoted.equals(new Quote(Code.OK, 600)), "Fixture: selected weather can be cancelled");
            occurrence.set("second");
            helper.assertTrue(WorldEffectOverwrites.apply(holder, first, CANCEL, 0, CANCEL_ID, quoted.cost())
                            == ResultCode.TARGET_LOST && calls.get() == 0
                            && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                    "O58: replacing a cast at the same visible row must yield TARGET_LOST with zero fee");
            var second = fixture.lock("second");
            helper.assertTrue(WorldEffectOverwrites.apply(holder, second, CANCEL, 0, CANCEL_ID, quoted.cost())
                            == ResultCode.REFUSED && calls.get() == 1
                            && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                    "O58: a provider returning false must yield REFUSED and recover the full reservation");
            TwohSoulEnergy.set(holder, quoted.cost() - 1);
            helper.assertTrue(WorldEffectOverwrites.apply(holder, second, CANCEL, 0, CANCEL_ID, quoted.cost())
                            == ResultCode.NO_SOULS && calls.get() == 1 && TwohSoulEnergy.get(holder) == quoted.cost() - 1,
                    "O58: no provider operation may run unless the price can be reserved");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_effects")
    public static void o58WorldEffectRechecksAfterPreWithoutRecharging(GameTestHelper helper) {
        var holder = holder(helper);
        var foreign = new TwohMockPlayer(helper);
        var occurrence = new AtomicReference<>("first");
        var type = new AtomicReference<>(WorldEffects.Type.GRAVITY);
        var calls = new AtomicInteger();
        try (var fixture = new ProviderFixture(helper.getLevel(), () -> List.of(new WorldEffects.Effect(
                occurrence.get(), foreign, type.get(), Component.literal("Fixture controlled effect"),
                null, null, by -> { calls.incrementAndGet(); return true; }, null)))) {
            var first = fixture.lock("first");
            var quoted = WorldEffectOverwrites.quote(holder, first, CANCEL, 0);
            helper.assertTrue(quoted.equals(new Quote(Code.OK, 600)), "Fixture: ordinary effect quoted 600");
            helper.assertTrue(WorldEffectOverwrites.apply(holder, first, CANCEL, 0, ALTER_ID, quoted.cost())
                            == ResultCode.REFUSED && calls.get() == 0
                            && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                    "O58: release cannot execute a cancellation under the alteration operation ID");
            Consumer<RealityOverwriteEvent.Pre> listener = event -> {
                if (event.user() == holder && event.operation().equals(CANCEL_ID)) {
                    if (occurrence.get().equals("first")) {
                        occurrence.set("second");
                    } else {
                        type.set(WorldEffects.Type.TIME_ERASE);
                    }
                }
            };
            NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Pre.class, listener);
            try {
                helper.assertTrue(WorldEffectOverwrites.apply(holder, first, CANCEL, 0, CANCEL_ID, quoted.cost())
                                == ResultCode.TARGET_LOST && calls.get() == 0
                                && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                        "O58: losing the locked occurrence during Pre must yield TARGET_LOST before payment");
                var second = fixture.lock("second");
                helper.assertTrue(WorldEffectOverwrites.apply(holder, second, CANCEL, 0, CANCEL_ID, quoted.cost())
                                == ResultCode.REFUSED && calls.get() == 0
                                && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                        "O58: a Pre listener changing the category must not apply the effect or change the quoted fee");
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_effects")
    public static void a53WorldEffectCancelUsesBodyRadiusAndEyes(GameTestHelper helper) {
        var holder = holder(helper);
        var foreign = new TwohMockPlayer(helper);
        var calls = new AtomicInteger();
        foreign.setPos(holder.position().add(32, 0, 0));
        try (var fixture = new ProviderFixture(helper.getLevel(), () -> List.of(new WorldEffects.Effect(
                "range", foreign, WorldEffects.Type.GRAVITY, Component.literal("Fixture distant gravity"),
                new WorldEffects.Magnitude(2, "strength"), new WorldEffects.Bounds(1, 4),
                by -> { calls.incrementAndGet(); return true; }, (by, value) -> true),
                new WorldEffects.Effect("ambient", null, WorldEffects.Type.WEATHER,
                        Component.literal("Fixture ambient weather"), null, null, by -> true, null)))) {
            var lock = fixture.lock("range");
            var ownerless = fixture.lock("ambient");
            var quoted = WorldEffectOverwrites.quote(holder, lock, CANCEL, 0);
            helper.assertTrue(quoted.equals(new Quote(Code.OK, 600)), "A53: the base radius includes exactly 32 blocks");
            foreign.setPos(holder.position().add(32, 1, 0));
            var far = WorldEffectOverwrites.quote(holder, lock, CANCEL, 0);
            if (TwohCorpseLimits.restrictionsEnabled()) {
                helper.assertTrue(far.equals(new Quote(Code.OUT_OF_REACH, 0))
                                && WorldEffectOverwrites.quote(holder, ownerless, CANCEL, 0).code() == Code.OUT_OF_REACH,
                        "A53: use three-dimensional body-to-owner distance and require a same-level living owner");
                helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, CANCEL, 0, CANCEL_ID, quoted.cost())
                                == ResultCode.OUT_OF_REACH && calls.get() == 0
                                && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                        "A53: moving beyond 32 blocks during charge must invalidate the local cancellation");
                var rightEye = TwohCorpseLimits.part("right_eye");
                holder.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(rightEye)));
                scan(holder, 20);
                helper.assertTrue(WorldEffectOverwrites.quote(holder, lock, CANCEL, 0).equals(far),
                        "A53: the right eye alone leaves cancellation local");
                var leftEye = TwohCorpseLimits.part("left_eye");
                holder.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(leftEye)));
                scan(holder, 40);
                helper.assertTrue(CorpsePower.partIds(holder).contains(leftEye), "Fixture: the left eye was not published");
                helper.assertTrue(WorldEffectOverwrites.quote(holder, lock, CANCEL, 0).equals(quoted)
                                && WorldEffectOverwrites.quote(holder, ownerless, CANCEL, 0).equals(quoted),
                        "A53: the left eye grants whole-dimension cancellation including ownerless effects");
                helper.assertTrue(WorldEffectOverwrites.quote(holder, lock, ALTER, 2).code()
                                == Code.CORPSE_ALL_NINE_REQUIRED, "A53: the left eye alone cannot alter a world effect");
                grantComplete(helper, holder, 60);
                var alter = WorldEffectOverwrites.quote(holder, lock, ALTER, 2);
                helper.assertTrue(alter.equals(new Quote(Code.OK, 300)), "A53: all ten parts unlock dimension-wide alteration");
                holder.getInventory().clearContent();
                scan(holder, 80);
                helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, ALTER, 2, ALTER_ID, alter.cost())
                                == ResultCode.REFUSED_PROTECTED && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                        "A53: loss of the complete corpse before release must block alteration with zero fee");
            } else {
                helper.assertTrue(far.equals(quoted) && WorldEffectOverwrites.quote(holder, ownerless, CANCEL, 0).equals(quoted)
                                && WorldEffectOverwrites.quote(holder, lock, ALTER, 2).equals(new Quote(Code.OK, 300)),
                        "A53: missing D4C or disabled restrictions enables both full overwrite tiers");
            }
            var otherDimension = lock.dimension().equals(Level.NETHER) ? Level.END : Level.NETHER;
            var otherLock = new Lock(otherDimension, lock.key());
            helper.assertTrue(WorldEffectOverwrites.quote(holder, otherLock, CANCEL, 0).code() == Code.TARGET_LOST,
                    "A53: whole dimension may never resolve a key bound in a different dimension");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_effects")
    public static void o58WorldEffectSwitchDisablesListingAndCommit(GameTestHelper helper) {
        var holder = holder(helper);
        var foreign = new TwohMockPlayer(helper);
        var calls = new AtomicInteger();
        try (var fixture = new ProviderFixture(helper.getLevel(), () -> List.of(new WorldEffects.Effect(
                "switch", foreign, WorldEffects.Type.WEATHER, Component.literal("Fixture toggled weather"),
                null, null, by -> { calls.incrementAndGet(); return true; }, null)))) {
            var lock = fixture.lock("switch");
            var quoted = WorldEffectOverwrites.quote(holder, lock, CANCEL, 0);
            helper.assertTrue(quoted.equals(new Quote(Code.OK, 600)), "Fixture: overwrite available with the switch on");
            var previous = WorldEffectOverwrites.configure(() -> false);
            try {
                helper.assertTrue(WorldEffectOverwrites.list(holder).isEmpty()
                                && WorldEffectOverwrites.quote(holder, lock, CANCEL, 0).code() == Code.DISABLED,
                        "O58: config off hides and disables dimension effect operations");
                helper.assertTrue(WorldEffectOverwrites.apply(holder, lock, CANCEL, 0, CANCEL_ID, quoted.cost())
                                == ResultCode.REFUSED_PROTECTED && calls.get() == 0
                                && TwohSoulEnergy.get(holder) == STARTING_SOULS,
                        "O58: config off invalidates an existing quote before payment");
            } finally {
                WorldEffectOverwrites.configure(previous);
            }
        }
        helper.succeed();
    }

    static TwohMockPlayer holder(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        TwohSoulEnergy.set(player, STARTING_SOULS);
        return player;
    }

    private static ServerPlayer trackedPlayer(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(player), "Fixture time-stop player was not tracked");
        return player;
    }

    private static TimeStopState.Instance stop(LivingEntity owner, int ticks) {
        return TimeStopState.Instance.of(owner.getId(), ticks, ticks, owner.chunkPosition(), 1,
                owner, "world_effects_game_test").withArea(FAR_AWAY, 1);
    }

    static void grantComplete(GameTestHelper helper, TwohMockPlayer player, int tick) {
        if (TwohCorpseLimits.restrictionsEnabled()) {
            player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(COMPLETE)));
            scan(player, tick);
            helper.assertTrue(CorpsePower.hasAll(player), "Fixture did not obtain all ten corpse parts");
        }
    }

    private static void scan(TwohMockPlayer player, int tick) {
        player.tickCount = tick;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }

    private static final class ProviderFixture implements AutoCloseable {
        private final String modId = "twoh_world_effect_test_" + UUID.randomUUID().toString().replace("-", "");
        private final ServerLevel level;
        private final WorldEffects.Registration registration;

        ProviderFixture(ServerLevel level, Supplier<List<WorldEffects.Effect>> effects) {
            this.level = level;
            registration = WorldEffects.register(modId, queriedLevel -> queriedLevel == level ? effects.get() : List.of());
        }

        Lock lock(String occurrence) {
            return new Lock(level.dimension(), new WorldEffects.Key(modId, occurrence));
        }

        @Override
        public void close() {
            registration.close();
        }
    }
}
