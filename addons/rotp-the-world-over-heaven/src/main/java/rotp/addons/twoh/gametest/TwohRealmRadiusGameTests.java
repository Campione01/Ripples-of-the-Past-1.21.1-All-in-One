package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.RealmFxPayload.CopyPhase;
import rotp.addons.twoh.net.RealmFxPayload.Phase;
import rotp.addons.twoh.net.RealmRadiusPayload;
import rotp.addons.twoh.net.RealmRadiusPayload.SetPreference;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmEvolution;
import rotp.addons.twoh.realm.RealmRadius;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmRadiusGameTests {
    private static final String D4C = "rotp_d4c";
    private static final ResourceLocation ABSORBED = d4cId("absorbed_saint_corpse");
    private static final ResourceLocation HELD = d4cId("held_saint_corpse");
    private static final ResourceLocation HEART = part("heart");
    private static final Set<ResourceLocation> ONE_PART = Set.of(HEART);
    private static final Set<ResourceLocation> FOUR_PARTS = Set.of(HEART, part("head"), part("left_eye"), part("ears"));
    private static final Set<ResourceLocation> ALL_PARTS = TwohCorpsePartIdsGameTests.FULL_CORPSE;
    // GameTest observes the preceding ServerTickEvent.Post.
    private static final int OPEN_SAMPLE = 27;

    private TwohRealmRadiusGameTests() {}

    @GameTest(template = "empty", batch = "twoh_a60_n0")
    public static void a60RadiusN0(GameTestHelper helper) {
        if (!hasExpectedD4c(helper, true, "A60_N0")) return;
        var player = new TwohMockPlayer(helper);
        player.setData(attachment(helper, HELD), ONE_PART);
        helper.assertTrue(!player.hasData(attachment(helper, ABSORBED)), "A60_N0_ABSORPTION_PRESENT");
        assertMaximum(helper, player, 0, 45, "A60_N0");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_n1")
    public static void a60RadiusN1(GameTestHelper helper) {
        if (!hasExpectedD4c(helper, true, "A60_N1")) return;
        var player = new TwohMockPlayer(helper);
        player.setData(attachment(helper, ABSORBED), Set.of(HEART, part("unrecognized")));
        assertMaximum(helper, player, 1, 69, "A60_N1");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_n10_n11")
    public static void a60RadiusN10AndN11(GameTestHelper helper) {
        if (!hasExpectedD4c(helper, true, "A60_N10")) return;
        var player = new TwohMockPlayer(helper);
        player.setData(attachment(helper, HELD), ALL_PARTS);
        for (String missing : List.of("left_eye", "right_leg")) {
            var ten = new HashSet<>(ALL_PARTS);
            ten.remove(part(missing));
            player.setData(attachment(helper, ABSORBED), Set.copyOf(ten));
            assertMaximum(helper, player, 10, 256, "A60_N10_MISSING_" + missing);
        }
        player.setData(attachment(helper, ABSORBED), ALL_PARTS);
        assertMaximum(helper, player, 11, 256, "A60_N11");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_without_d4c")
    public static void a60RadiusWithoutD4c(GameTestHelper helper) {
        if (!hasExpectedD4c(helper, false, "A60_NO_D4C")) return;
        assertMaximum(helper, new TwohMockPlayer(helper), 11, 256, "A60_NO_D4C");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_config")
    public static void a60RadiusConfigAndDisabledUnlocks(GameTestHelper helper) {
        if (!hasExpectedD4c(helper, true, "A60_UNLOCKS_OFF")) return;
        var player = new TwohMockPlayer(helper);
        int base = TwohConfig.value(TwohConfig.REALM_RADIUS_BASE);
        int increment = TwohConfig.value(TwohConfig.REALM_RADIUS_PER_CORPSE_PART);
        var previousEvolution = RealmEvolution.configure(() -> false, () -> 2.0);
        try {
            TwohConfig.REALM_RADIUS_BASE.set(23);
            TwohConfig.REALM_RADIUS_PER_CORPSE_PART.set(5);
            assertMaximum(helper, player, 11, 78, "A60_UNLOCKS_OFF");
            TwohConfig.REALM_RADIUS_BASE.set(240);
            TwohConfig.REALM_RADIUS_PER_CORPSE_PART.set(64);
            assertMaximum(helper, player, 11, 256, "A60_CONFIG_CAP");
        } finally {
            TwohConfig.REALM_RADIUS_BASE.set(base);
            TwohConfig.REALM_RADIUS_PER_CORPSE_PART.set(increment);
            RealmEvolution.configure(previousEvolution.corpseUnlocks(), previousEvolution.regenBase());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_choice")
    public static void a60RadiusPlayerChoice(GameTestHelper helper) {
        if (!hasExpectedD4c(helper, true, "A60_CHOICE")) return;
        var player = new TwohMockPlayer(helper);
        var other = new TwohMockPlayer(helper);
        assertMaximum(helper, player, 0, 45, "A60_DEFAULT_CHOICE");
        helper.assertTrue(RealmRadius.setPreference(player, 38), "A60_MINIMUM_REJECTED");
        helper.assertValueEqual(RealmRadius.resolve(player), 38, "A60_FIXED_CHOICE");
        helper.assertTrue(!RealmRadius.setPreference(player, 37) && !RealmRadius.setPreference(player, -1),
                "A60_INVALID_CHOICE_ACCEPTED");
        helper.assertValueEqual(RealmRadius.preferred(player), 38, "A60_REJECTED_CHOICE_CHANGED_PREFERENCE");
        int minimum = TwohConfig.value(TwohConfig.REALM_RADIUS_MIN);
        try {
            TwohConfig.REALM_RADIUS_MIN.set(42);
            helper.assertTrue(!RealmRadius.setPreference(player, 41), "A60_CONFIGURED_MINIMUM_IGNORED");
            var restored = new TwohMockPlayer(helper);
            restored.load(player.saveWithoutId(new CompoundTag()));
            helper.assertValueEqual(RealmRadius.preferred(restored), 38, "A60_PRIOR_PREFERENCE_PRESERVED");
            helper.assertValueEqual(RealmRadius.resolve(restored), 42, "A60_PRIOR_PREFERENCE_EFFECTIVE_MINIMUM");
            helper.assertTrue(RealmRadius.setPreference(player, 42), "A60_CONFIGURED_MINIMUM_REJECTED");
            TwohConfig.REALM_RADIUS_MIN.set(64);
            helper.assertValueEqual(RealmRadius.resolve(player), 45, "A60_MAXIMUM_WINS_OVER_CONFIGURED_MINIMUM");
        } finally {
            TwohConfig.REALM_RADIUS_MIN.set(minimum);
        }
        helper.assertTrue(RealmRadius.setPreference(player, 500), "A60_OVERSIZE_CHOICE_REJECTED");
        helper.assertValueEqual(RealmRadius.preferred(player), 500, "A60_OVERSIZE_CHOICE_STORED_RAW");
        helper.assertValueEqual(RealmRadius.resolve(player), 45, "A60_OVERSIZE_CHOICE_CLAMPED");
        helper.assertTrue(RealmRadius.setPreference(player, 57), "A60_FUTURE_FIXED_CHOICE_REJECTED");
        helper.assertValueEqual(RealmRadius.resolve(player), 45, "A60_FUTURE_FIXED_CHOICE_CLAMPED");
        player.setData(attachment(helper, ABSORBED), FOUR_PARTS);
        helper.assertValueEqual(RealmRadius.resolve(player), 57, "A60_FUTURE_FIXED_CHOICE_UNLOCKED");
        helper.assertTrue(RealmRadius.setPreference(player, 0), "A60_MAXIMUM_CHOICE_REJECTED");
        assertMaximum(helper, player, 4, 141, "A60_MAXIMUM_CHOICE");
        player.setData(attachment(helper, ABSORBED), Set.of(HEART, part("head"), part("left_eye"), part("ears"),
                part("left_arm")));
        assertMaximum(helper, player, 5, 165, "A60_MAXIMUM_CHOICE_N5");
        player.setData(attachment(helper, ABSORBED), ALL_PARTS);
        assertMaximum(helper, player, 11, 256, "A60_MAXIMUM_CHOICE_GROWS");
        assertMaximum(helper, other, 0, 45, "A60_OTHER_PLAYER_UNCHANGED");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_persistence")
    public static void a60RadiusPersistsThroughReloadAndDeath(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        helper.assertTrue(RealmRadius.setPreference(player, 500), "A60_PERSISTENCE_PREFERENCE_REJECTED");
        var saved = player.saveWithoutId(new CompoundTag());
        var loginPackets = new ArrayList<RealmRadiusPayload>();
        var reloaded = radiusRecipient(helper, loginPackets);
        reloaded.load(saved);
        helper.assertValueEqual(RealmRadius.preferred(reloaded), 500, "A60_NBT_RELOAD");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(reloaded));
        helper.assertValueEqual(loginPackets, List.of(RealmRadius.snapshot(reloaded)), "A60_LOGIN_SYNC");

        var respawnPackets = new ArrayList<RealmRadiusPayload>();
        var respawned = radiusRecipient(helper, respawnPackets);
        respawned.restoreFrom(reloaded, false);
        helper.assertValueEqual(RealmRadius.preferred(respawned), 500, "A60_DEATH_CLONE");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(respawned, false));
        helper.assertValueEqual(respawnPackets, List.of(RealmRadius.snapshot(respawned)), "A60_RESPAWN_SYNC");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_wire")
    public static void a60RadiusWireAndOwnerSync(GameTestHelper helper) {
        if (!hasExpectedD4c(helper, true, "A60_RADIUS_WIRE")) return;
        assertWire(helper, SetPreference.STREAM_CODEC, new SetPreference(0), "A60_C2S_MAXIMUM");
        assertWire(helper, SetPreference.STREAM_CODEC, new SetPreference(500), "A60_C2S_FIXED");
        assertWire(helper, RealmRadiusPayload.STREAM_CODEC, new RealmRadiusPayload(500, 69, 1, 38), "A60_S2C_STATE");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            RealmRadiusPayload.STREAM_CODEC.encode(buffer, new RealmRadiusPayload(500, 69, 1, 42));
            helper.assertTrue(buffer.readVarInt() == 500 && buffer.readVarInt() == 69
                            && buffer.readVarInt() == 1 && buffer.readVarInt() == 42 && !buffer.isReadable(),
                    "A60_S2C_MIN_WIRE_ORDER");
        } finally {
            buffer.release();
        }
        var ownerPackets = new ArrayList<RealmRadiusPayload>();
        var otherPackets = new ArrayList<RealmRadiusPayload>();
        var owner = radiusRecipient(helper, ownerPackets);
        var other = radiusRecipient(helper, otherPackets);
        NetworkRegistry.handleModdedPayload(owner.connection, new ServerboundCustomPayloadPacket(new SetPreference(500)));
        helper.assertValueEqual(RealmRadius.preferred(owner), 500, "A60_C2S_PREFERENCE_NOT_STORED");
        NetworkRegistry.handleModdedPayload(owner.connection, new ServerboundCustomPayloadPacket(new SetPreference(37)));
        helper.assertValueEqual(RealmRadius.preferred(owner), 500, "A60_C2S_INVALID_PREFERENCE_ACCEPTED");
        owner.setData(attachment(helper, ABSORBED), ONE_PART);
        owner.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
        helper.assertValueEqual(ownerPackets, List.of(new RealmRadiusPayload(500, 45, 0, 38),
                new RealmRadiusPayload(500, 45, 0, 38), new RealmRadiusPayload(500, 69, 1, 38)), "A60_OWNER_SYNC");
        int minimum = TwohConfig.value(TwohConfig.REALM_RADIUS_MIN);
        try {
            TwohConfig.REALM_RADIUS_MIN.set(42);
            ownerPackets.clear();
            owner.tickCount = 40;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            helper.assertValueEqual(ownerPackets, List.of(new RealmRadiusPayload(500, 69, 1, 42)),
                    "A60_S2C_MIN_SYNC");
            NetworkRegistry.handleModdedPayload(owner.connection, new ServerboundCustomPayloadPacket(new SetPreference(41)));
            helper.assertValueEqual(RealmRadius.preferred(owner), 500, "A60_C2S_CONFIGURED_MIN_REJECTS");
            helper.assertValueEqual(ownerPackets.getLast().minRadius(), 42, "A60_S2C_MIN_AFTER_REJECTION");
            NetworkRegistry.handleModdedPayload(owner.connection, new ServerboundCustomPayloadPacket(new SetPreference(42)));
            helper.assertValueEqual(RealmRadius.preferred(owner), 42, "A60_C2S_CONFIGURED_MIN_ACCEPTS");
            helper.assertValueEqual(ownerPackets.getLast(), new RealmRadiusPayload(42, 69, 1, 42),
                    "A60_S2C_MIN_AFTER_ACCEPTANCE");
        } finally {
            TwohConfig.REALM_RADIUS_MIN.set(minimum);
        }
        helper.assertTrue(otherPackets.isEmpty() && RealmRadius.preferred(other) == 0, "A60_RADIUS_SYNC_LEAKED");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a60_cast", timeoutTicks = 70)
    public static void a60OrdinaryCastSnapshotsRadiusAndPull(GameTestHelper helper) throws IOException {
        if (!hasExpectedD4c(helper, true, "A60_CAST")) return;
        var scene = new Scene(helper);
        var caster = scene.caster;
        var absorbed = attachment(helper, ABSORBED);
        caster.setData(absorbed, ONE_PART);
        var inside = scene.pig(scene.origin.add(0, 65.75, 0));
        var outside = scene.pig(scene.origin.add(0, 66.25, 0));

        TwohSoulEnergy.set(caster, 250);
        RealmArrivalFixtures.warmNextCast(caster);
        helper.assertTrue(RealmService.toggle(caster), "A60_ORDINARY_CAST_NOT_STARTED");
        helper.assertValueEqual(TwohSoulEnergy.get(caster), 150L, "A60_ORDINARY_CAST_COST");
        var cast = scene.cue(Phase.CAST);
        helper.assertValueEqual(cast.pullRadius(), 66.0F, "A60_CAST_PULL_RADIUS");
        helper.assertTrue(cast.targets().contains(inside.getId()) && !cast.targets().contains(outside.getId()),
                "A60_CAST_PULL_PREVIEW");
        assertWire(helper, RealmFxPayload.STREAM_CODEC, cast, "A60_CAST_FX_CODEC");

        helper.runAfterDelay(8, () -> {
            caster.setData(absorbed, FOUR_PARTS);
            helper.assertValueEqual(RealmRadius.resolve(caster), 141, "A60_LIVE_RADIUS_DURING_CAST");
        });
        helper.runAfterDelay(OPEN_SAMPLE, () -> {
            helper.assertTrue(caster.level() == scene.heaven && TwohRealm.isInOwnRealm(caster), "A60_CAST_NOT_OPENED");
            helper.assertTrue(inside.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                            && scene.source.getEntity(outside.getUUID()) == outside,
                    "A60_ACTUAL_PULL_BOUNDARY");
            var session = scene.cue(Phase.SESSION);
            helper.assertValueEqual(session.arenaRadius(), 69.0F, "A60_SESSION_FX_RADIUS");
            assertWire(helper, RealmFxPayload.STREAM_CODEC, session, "A60_SESSION_FX_CODEC");
            scene.assertArenaRadius(69);
            caster.setData(absorbed, ALL_PARTS);
            helper.assertValueEqual(RealmRadius.resolve(caster), 256, "A60_LIVE_RADIUS_DURING_SESSION");
        });
        helper.runAfterDelay(OPEN_SAMPLE + 2, () -> {
            scene.assertArenaRadius(69);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_a60_copy_arena")
    public static void a60CopyRadiusLimitedByArena(GameTestHelper helper) throws IOException {
        assertCopyRadius(helper, 38, 39, "A60_COPY_ARENA_CLAMP");
    }

    @GameTest(template = "empty", batch = "twoh_a60_copy_config")
    public static void a60CopyRadiusLimitedByConfig(GameTestHelper helper) throws IOException {
        assertCopyRadius(helper, 39, 16, "A60_COPY_CONFIG_CLAMP");
    }

    private static void assertCopyRadius(GameTestHelper helper, int arenaRadius, int copyCap, String label)
            throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster;
        if (ModList.get().isLoaded(D4C)) caster.setData(attachment(helper, ABSORBED), ONE_PART);
        helper.assertValueEqual(TwohRealm.CopySettings.DEFAULT.radius(), 128, label + "_DEFAULT_CAP");
        scene.previousCopySettings = TwohRealm.configureRealityCopy(() -> new TwohRealm.CopySettings(copyCap, 0, 0, 8));
        helper.assertValueEqual(TwohRealm.realityCopySettings().radius(), copyCap, label + "_FIXTURE_CAP");
        helper.assertTrue(RealmRadius.setPreference(caster, arenaRadius), label + "_PREFERENCE_REJECTED");
        TwohSoulEnergy.set(caster, 250);
        var ability = TwohRealm.COPY_ABILITY.get().createInstance(
                new AbilityId(PowerClass.STAND, TheWorldOverHeavenAddon.STAND_ID, TwohRealm.COPY_ABILITY_NAME));
        ability.onKeyPress(caster.level(), caster, null, InputMethod.CLICK, 0.0F, BufferingState.clickOnly());
        var frame = TwohRealm.realityCopyProgress(caster).orElse(null);
        helper.assertTrue(frame != null && frame.phase() == CopyPhase.START && frame.processed() == 0,
                label + "_COPY_NOT_STARTED");
        helper.assertValueEqual(frame.radius(), Math.min(arenaRadius, copyCap), label);
        var arena = RealmRecovery.get(scene.source.getServer()).arenas().stream()
                .filter(candidate -> candidate.id().equals(frame.sessionId())).findFirst().orElseThrow();
        helper.assertValueEqual(arena.radius(), (double) arenaRadius, label + "_ARENA_RADIUS");
        helper.succeed();
    }

    private static void assertMaximum(GameTestHelper helper, ServerPlayer player, int parts, int radius, String label) {
        helper.assertValueEqual(RealmRadius.snapshot(player),
                new RealmRadiusPayload(0, radius, parts, TwohConfig.value(TwohConfig.REALM_RADIUS_MIN)), label + "_STATE");
        helper.assertValueEqual(RealmRadius.resolve(player), radius, label + "_MAXIMUM");
    }

    private static TwohMockPlayer radiusRecipient(GameTestHelper helper, List<RealmRadiusPayload> received) {
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof RealmRadiusPayload radius) {
                received.add(radius);
            }
        });
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection, Set.of(RealmRadiusPayload.TYPE.id(), SetPreference.TYPE.id()));
        helper.assertTrue(player.connection.hasChannel(RealmRadiusPayload.TYPE), "A60_FIXTURE_RADIUS_CHANNEL_MISSING");
        return player;
    }

    private static <T> void assertWire(GameTestHelper helper, StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            T value, String label) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        try {
            codec.encode(buffer, value);
            helper.assertValueEqual(codec.decode(buffer), value, label);
            helper.assertTrue(!buffer.isReadable(), label + "_TRAILING_BYTES");
        } finally {
            buffer.release();
        }
    }

    private static boolean hasExpectedD4c(GameTestHelper helper, boolean expected, String label) {
        boolean loaded = ModList.get().isLoaded(D4C);
        helper.assertValueEqual(NeoForgeRegistries.ATTACHMENT_TYPES.containsKey(ABSORBED), loaded,
                "A60_NATIVE_D4C_ABSORPTION_REGISTRATION");
        if (loaded == expected) return true;
        LogUtils.getLogger().info("A60_SKIP {} requires D4C loaded={}", label, expected);
        helper.succeed();
        return false;
    }

    private static ResourceLocation part(String name) {
        return d4cId("saint_corpse_" + name);
    }

    private static ResourceLocation d4cId(String path) {
        return ResourceLocation.fromNamespaceAndPath(D4C, path);
    }

    @SuppressWarnings("unchecked")
    private static AttachmentType<Set<ResourceLocation>> attachment(GameTestHelper helper, ResourceLocation id) {
        var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(id);
        helper.assertTrue(type != null, "A60_NATIVE_ATTACHMENT_MISSING " + id);
        return (AttachmentType<Set<ResourceLocation>>) type;
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel source;
        private final ServerLevel heaven;
        private final Vec3 origin;
        private final TwohMockPlayer caster;
        private final List<UUID> pigs = new ArrayList<>();
        private final List<RealmFxPayload> cues = new ArrayList<>();
        private Supplier<TwohRealm.CopySettings> previousCopySettings;

        private Scene(GameTestHelper helper) throws IOException {
            this.helper = helper;
            source = helper.getLevel();
            heaven = TwohRealmGameTests.heavenLevel(source);
            origin = helper.absoluteVec(new Vec3(0.5, 6, 0.5));
            helper.testInfo.addListener(this);
            caster = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof RealmFxPayload cue) {
                    cues.add(cue);
                }
            });
            NetworkRegistry.onMinecraftRegister(caster.connection.getConnection(), Set.of(RealmFxPayload.TYPE.id()));
            helper.assertTrue(caster.connection.hasChannel(RealmFxPayload.TYPE), "A60_FIXTURE_REALM_CHANNEL_MISSING");
            caster.setPos(origin);
            caster.setNoGravity(true);
            source.addNewPlayer(caster);
            helper.assertTrue(source.getEntity(caster.getUUID()) == caster, "A60_FIXTURE_CASTER_UNTRACKED");
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(caster);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(caster, power), "A60_FIXTURE_COULD_NOT_SUMMON_TWOH");
            power.setStamina(power.getMaxStamina());
        }

        private Pig pig(Vec3 position) {
            var pig = helper.spawnWithNoFreeWill(EntityType.PIG, helper.relativeVec(position));
            pig.setNoGravity(true);
            helper.assertTrue(source.getEntity(pig.getUUID()) == pig, "A60_FIXTURE_PIG_UNTRACKED");
            pigs.add(pig.getUUID());
            return pig;
        }

        private RealmFxPayload cue(Phase phase) {
            var result = cues.stream().filter(candidate -> candidate.stage() == phase).findFirst().orElse(null);
            helper.assertTrue(result != null, "A60_FX_CUE_MISSING " + phase);
            return result;
        }

        private void assertArenaRadius(int expected) {
            var id = TwohRealm.ownSessionId(caster).orElseThrow();
            helper.assertValueEqual(TwohRealm.ownArenaRadius(caster), (double) expected, "A60_SESSION_SNAPSHOT_RADIUS");
            var geometry = TwohRealm.ruleGeometry(heaven, id).orElseThrow();
            helper.assertValueEqual(geometry.radius(), (double) expected, "A60_WORLD_RULE_RADIUS");
            var center = BlockPos.containing(geometry.centre());
            helper.assertTrue(TwohRealm.containsRulePosition(heaven, center.offset(expected, 0, 0), id)
                            && !TwohRealm.containsRulePosition(heaven, center.offset(expected + 1, 0, 0), id),
                    "A60_WORLD_RULE_BOUNDARY");
        }

        private void cleanup() {
            try {
                if (caster != null && !RealmService.back(caster)) {
                    NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(caster));
                }
                for (var level : List.of(source, heaven)) {
                    for (var id : pigs) {
                        var pig = level.getEntity(id);
                        if (pig != null) pig.discard();
                    }
                }
            } finally {
                if (previousCopySettings != null) TwohRealm.configureRealityCopy(previousCopySettings);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { cleanup(); }
    }
}
