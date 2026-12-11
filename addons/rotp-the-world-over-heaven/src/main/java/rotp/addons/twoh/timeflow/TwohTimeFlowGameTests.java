package rotp.addons.twoh.timeflow;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.timeflow.TimeFlowSpec.Thought;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTimeFlowGameTests {
    private static final String BATCH = "twoh_time_flow_policy";

    private TwohTimeFlowGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowUsesAbsorbedGradeAgainAtWrite(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var area = spec(Scope.AREA, 24, 2);
        var outsideRadius = spec(Scope.AREA, 25, 2);
        var dimension = spec(Scope.DIMENSION, 0, 2);
        var universe = spec(Scope.UNIVERSE, 0, 2);
        if (TwohCorpseLimits.restrictionsEnabled()) {
            Set<ResourceLocation> all = CorpsePower.allPartIds();
            caster.setData(corpseAttachment("held_saint_corpse"), all);
            helper.assertTrue(TwohTimeFlow.limits(caster).absorbedParts() == 0
                            && quote(caster, spec(Scope.AREA, 2, 2)).code() == Code.LIMIT_REACHED
                            && quote(caster, universe).code() == Code.CORPSE_ALL_NINE_REQUIRED,
                    "A62_SCOPE_HELD_NOT_ABSORBED");
            var absorbed = corpseAttachment("absorbed_saint_corpse");
            for (var missingEye : List.of(CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE)) {
                var nine = new HashSet<>(all);
                nine.remove(missingEye);
                caster.setData(absorbed, Set.copyOf(nine));
                var limits = TwohTimeFlow.limits(caster);
                helper.assertTrue(limits.absorbedParts() == 9 && limits.areaRadiusChunks() == 24
                                && !limits.dimension() && !limits.universe()
                                && quote(caster, dimension).code() == Code.CORPSE_ALL_NINE_REQUIRED
                                && quote(caster, universe).code() == Code.CORPSE_ALL_NINE_REQUIRED,
                        "EYES_TIME_FLOW_NINE_ABSORBED_STAYS_AREA_ONLY_WITHOUT " + missingEye);
                helper.assertTrue(quote(caster, area).code() == Code.OK
                                && quote(caster, outsideRadius).code() == Code.LIMIT_REACHED,
                        "EYES_TIME_FLOW_NINE_ABSORBED_RADIUS_CAP_WITHOUT " + missingEye);
            }

            caster.setData(absorbed, all);
            var selected = TwohTimeFlow.select(caster, universe);
            var full = TwohTimeFlow.quote(caster, selected);
            var limits = TwohTimeFlow.limits(caster);
            helper.assertTrue(limits.absorbedParts() == 10 && limits.areaRadiusChunks() == 24
                            && limits.dimension() && limits.universe()
                            && full.code() == Code.OK && quote(caster, dimension).code() == Code.OK
                            && quote(caster, area).code() == Code.OK
                            && quote(caster, outsideRadius).code() == Code.LIMIT_REACHED,
                    "EYES_TIME_FLOW_TEN_ABSORBED_UNLOCKS_ALL_SCOPES_WITH_RADIUS_CAP");
            var extracted = new HashSet<>(all);
            extracted.remove(CorpsePower.RIGHT_EYE);
            caster.setData(absorbed, Set.copyOf(extracted));
            try {
                helper.assertTrue(!TwohTimeFlow.install(caster, selected, full) && TwohTimeFlow.rows(caster).isEmpty(),
                        "A62_SCOPE_REQUERY_AT_WRITE_AFTER_EXTRACTION");
            } finally {
                clear(caster);
            }
        } else {
            var limits = TwohTimeFlow.limits(caster);
            helper.assertTrue(limits.absorbedParts() == 10 && limits.areaRadiusChunks() == 24
                            && limits.dimension() && limits.universe()
                            && quote(caster, universe).code() == Code.OK && quote(caster, dimension).code() == Code.OK
                            && quote(caster, area).code() == Code.OK
                            && quote(caster, outsideRadius).code() == Code.LIMIT_REACHED,
                    "A62_NO_D4C_FULL_SCOPE");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowScopesAndEntityChoicesUseFixedRates(GameTestHelper helper) {
        var login = new Online(helper, new Vec3(0.5, 1, 0.5));
        var caster = login.player;
        var other = new TwohMockPlayer(helper);
        ServerLevel level = helper.getLevel();
        var nether = level.getServer().getLevel(Level.NETHER);
        var cow = EntityType.COW.create(level);
        var excludedCow = EntityType.COW.create(level);
        var far = EntityType.COW.create(level);
        var elsewhere = EntityType.COW.create(nether);
        var pig = EntityType.PIG.create(level);
        var center = new ChunkPos(caster.blockPosition());
        cow.setPos(center.getMinBlockX() + 17, caster.getY(), center.getMinBlockZ() + 17);
        far.setPos(center.getMinBlockX() + 33, caster.getY(), center.getMinBlockZ() + 17);
        pig.setPos(caster.position());
        excludedCow.setPos(caster.position());
        var cowType = BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.COW);
        var edited = new TimeFlowSpec(Scope.AREA, 1, 4, Thought.DISABLED,
                Map.of(cow.getUUID(), true, other.getUUID(), true), Map.of(cowType, false));
        var server = level.getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            helper.assertTrue(server.getPlayerList().getPlayer(caster.getUUID()) == caster && caster.canHarmPlayer(other),
                    "Time-flow fixture did not establish its online caster and PvP access");
            cast(helper, caster, edited);
            helper.assertTrue(TimeFlowFields.entityRate(cow) == 4 && TimeFlowFields.entityRate(other) == 4
                            && TimeFlowFields.entityRate(pig) == 4 && Float.isNaN(TimeFlowFields.entityRate(caster))
                            && Float.isNaN(TimeFlowFields.entityRate(excludedCow)),
                    "A62_ENTITY_EXACT_OVERRIDE_AND_DEFAULT_PLAYER_EXEMPTION");
            helper.assertTrue(Float.isNaN(TimeFlowFields.entityRate(far)) && Float.isNaN(TimeFlowFields.entityRate(elsewhere)),
                    "A62_AREA_INCLUSIVE_SQUARE_OWN_DIMENSION");
            var liveId = TwohTimeFlow.rows(caster).getFirst().id();
            cast(helper, caster, spec(Scope.AREA, 1, 0.5F));
            helper.assertTrue(TwohTimeFlow.rows(caster).size() == 1 && TwohTimeFlow.rows(caster).getFirst().id().equals(liveId)
                            && TimeFlowFields.entityRate(pig) == 0.5F && TimeFlowFields.entityRate(other) == 0.5F
                            && Float.isNaN(TimeFlowFields.entityRate(caster)),
                    "A62_REPLACEMENT_AND_DEFAULT_SLOW_CASTER_EXEMPTION rows=" + TwohTimeFlow.rows(caster)
                            + ", rates=" + TimeFlowFields.entityRate(pig) + "/" + TimeFlowFields.entityRate(other)
                            + "/" + TimeFlowFields.entityRate(caster));
            if (TwohCorpseLimits.restrictionsEnabled()) {
                caster.setData(corpseAttachment("absorbed_saint_corpse"), CorpsePower.allPartIds());
            }
            cast(helper, caster, spec(Scope.DIMENSION, 0, 2));
            helper.assertTrue(TimeFlowFields.entityRate(far) == 2 && Float.isNaN(TimeFlowFields.entityRate(elsewhere)),
                    "A62_DIMENSION_COVERS_ONLY_ORIGIN");
            cast(helper, caster, spec(Scope.UNIVERSE, 0, 3));
            helper.assertTrue(TimeFlowFields.entityRate(elsewhere) == 3 && TimeFlowFields.entityRate(far) == 2
                            && TimeFlowFields.entityRate(pig) == 0.5F,
                    "A62_UNIVERSE_CROSSES_DIMENSIONS_WITH_SLOWEST_OVERLAP");
            login.close();
            helper.assertTrue(server.getPlayerList().getPlayer(caster.getUUID()) == null
                            && Float.isNaN(TimeFlowFields.entityRate(other)) && TimeFlowFields.entityRate(pig) == 0.5F,
                    "A62_OFFLINE_AUTHOR_DOES_NOT_SLOW_OTHER_PLAYERS");
        } finally {
            server.setPvpAllowed(pvp);
            clear(caster);
            login.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowCapsTheServerRateAndDisallowsThoughtInSlowMode(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        helper.assertTrue(quote(caster, spec(Scope.AREA, 1, 8)).code() == Code.OK
                        && quote(caster, spec(Scope.AREA, 1, 8.1F)).code() == Code.LIMIT_REACHED,
                "A62_MAX_ACCELERATION_DEFAULT_EIGHT");
        helper.assertTrue(quote(caster, new TimeFlowSpec(Scope.AREA, 1, 0.5F, Thought.ENABLED, Map.of(), Map.of())).code()
                        == Code.WRONG_TARGET && quote(caster, spec(Scope.AREA, 1, 0)).code() == Code.WRONG_TARGET,
                "A62_EXPLICIT_THOUGHT_REQUIRES_ACCELERATION");
        var unknown = new TimeFlowSpec(Scope.AREA, 1, 2, Thought.DISABLED, Map.of(),
                Map.of(TheWorldOverHeavenAddon.id("unregistered_time_flow_entity"), false));
        helper.assertTrue(quote(caster, unknown).code() == Code.WRONG_TARGET, "A62_EDIT_ONLY_REGISTERED_ENTITY_TYPES");
        double original = TwohConfig.value(TwohConfig.TIME_FLOW_MAX_ACCELERATION);
        try {
            TwohConfig.TIME_FLOW_MAX_ACCELERATION.set(3.0);
            helper.assertTrue(TwohTimeFlow.limits(caster).maximum() == 3
                            && quote(caster, spec(Scope.AREA, 1, 4)).code() == Code.LIMIT_REACHED
                            && quote(caster, spec(Scope.AREA, 1, 3)).code() == Code.OK,
                    "A62_LOWER_ADMIN_RATE_CAP");
        } finally {
            TwohConfig.TIME_FLOW_MAX_ACCELERATION.set(original);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_time_flow_thought", timeoutTicks = 50)
    public static void timeFlowDefaultThoughtUsesItsOwnCasterAndReciprocal(GameTestHelper helper) {
        var caster = new Online(helper, new Vec3(0.5, 1, 0.5)).player;
        var bystander = new Online(helper, new Vec3(2.5, 1, 0.5)).player;
        var cow = EntityType.COW.create(helper.getLevel());
        var pig = EntityType.PIG.create(helper.getLevel());
        cow.setPos(caster.position());
        pig.setPos(caster.position());
        PowerClass.STAND.attachGet(caster).setStand(TheWorldOverHeavenAddon.TWOH.get());
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { clear(caster); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { clear(caster); }
            @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { clear(caster); }
        });
        cast(helper, caster, new TimeFlowSpec(Scope.AREA, 1, 4, Thought.DEFAULT,
                Map.of(pig.getUUID(), false), Map.of()));
        helper.assertTrue(TimeFlowFields.entityRate(cow) == 4, "A62_THOUGHT_STARTS_IN_FIXED_ACCELERATION");
        var server = helper.getLevel().getServer();
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(caster.getUUID().equals(TimeFlowFields.activeThoughtTrigger(server))
                            && TimeFlowFields.entityRate(cow) == 0.25F && Float.isNaN(TimeFlowFields.entityRate(pig))
                            && Float.isNaN(TimeFlowFields.entityRate(bystander)),
                    "A62_THOUGHT_ONLY_CASTER_RECIPROCAL_AND_EXEMPTIONS");
            caster.setPos(caster.position().add(0.01, 0, 0));
            helper.runAfterDelay(1, () -> {
                caster.setPos(caster.position().add(0.01, 0, 0));
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(TimeFlowFields.entityRate(cow) == 4,
                            "A62_THOUGHT_MOVEMENT_RETURNS_TO_FIXED_RATE");
                    cast(helper, caster, spec(Scope.AREA, 1, 4));
                    helper.runAfterDelay(12, () -> {
                        helper.assertTrue(TimeFlowFields.activeThoughtTrigger(server) == null
                                        && TimeFlowFields.entityRate(cow) == 4,
                                "A62_THOUGHT_CAN_BE_DISABLED");
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowRequestAndDurableRowsPreserveChoices(GameTestHelper helper) {
        var nonce = SessionNonce.from(UUID.randomUUID());
        var caster = new TwohMockPlayer(helper);
        var spec = new TimeFlowSpec(Scope.AREA, 1, 1.75F, Thought.ENABLED,
                Map.of(caster.getUUID(), true), Map.of(ResourceLocation.withDefaultNamespace("cow"), false));
        var request = new TimeFlowPayloads.Edit(nonce, 2, true, spec);
        helper.assertTrue(request.equals(wireRoundTrip(helper, request, TimeFlowPayloads.Edit.STREAM_CODEC, 32_767)),
                "A62_EDIT_WIRE_ROUNDTRIP");
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        if (restricted) {
            caster.setData(corpseAttachment("held_saint_corpse"), CorpsePower.allPartIds());
            caster.setData(corpseAttachment("absorbed_saint_corpse"),
                    Set.of(CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE));
        }
        var limits = TwohTimeFlow.limits(caster);
        var reply = new TimeFlowPayloads.Reply(request.revision(), true, spec, Code.OK, 19, 60);
        var active = new TwohTimeFlow.ActiveRow(UUID.randomUUID(), spec, caster.serverLevel().dimension().location(),
                caster.chunkPosition().x, caster.chunkPosition().z, null, true);
        var state = new TimeFlowPayloads.State(nonce, limits, spec, reply, List.of(active));
        var receiver = new TimeFlowPayloads.StateReceiver();
        TimeFlowPayloads.sendState(state, packet -> {
            var decodedState = receiver.accept(wireRoundTrip(
                    helper, packet, TimeFlowPayloads.StatePart.STREAM_CODEC, 1_048_576));
            helper.assertTrue(state.equals(decodedState), "A62_STATE_WIRE_ROUNDTRIP");
            helper.assertTrue(decodedState.limits().absorbedParts() == (restricted ? 2 : 10),
                    "EYES_TIME_FLOW_STATE_WIRE_CARRIES_ABSORBED_OR_EFFECTIVE_COUNT");
        });

        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeUUID(nonce.value());
            buffer.writeVarInt(3);
            buffer.writeBoolean(true);
            buffer.writeVarInt(0);
            buffer.writeVarInt(Integer.MAX_VALUE);
            buffer.writeVarInt(0);
            buffer.writeEnum(Scope.AREA);
            buffer.writeVarInt(1);
            buffer.writeFloat(2);
            buffer.writeEnum(Thought.DEFAULT);
            buffer.writeVarInt(Integer.MAX_VALUE);
            boolean refused = false;
            try {
                TimeFlowPayloads.Edit.STREAM_CODEC.decode(buffer);
            } catch (DecoderException expected) {
                refused = true;
            }
            helper.assertTrue(refused, "A62_EDIT_WIRE_BOUNDED_DECODE");
        } finally {
            buffer.release();
        }

        var stored = new TimeFlowSavedData();
        var row = new TwohTimeFlow.Applied(UUID.randomUUID(), caster.getUUID(), TwohTimeFlow.select(caster, spec));
        stored.put(row);
        var registries = helper.getLevel().registryAccess();
        CompoundTag serialized = stored.save(new CompoundTag(), registries);
        var entries = serialized.getList("Fields", Tag.TAG_COMPOUND);
        var invalid = entries.getCompound(0).copy();
        invalid.putString("Scope", "REALM");
        invalid.putInt("Radius", 0);
        invalid.putUUID("Id", UUID.randomUUID());
        entries.add(invalid);
        var decoded = TimeFlowSavedData.load(serialized, registries);
        helper.assertTrue(decoded.rows().equals(stored.rows()), "A62_SAVE_ROUNDTRIP_AND_REJECT_REALM");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowLargeListsRoundTripInBoundedPlayPayloads(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var nonce = SessionNonce.from(UUID.randomUUID());
        var exact = new HashMap<UUID, Boolean>();
        var types = new HashMap<ResourceLocation, Boolean>();
        String namespace = "rotp_twoh";
        String padding = "x".repeat(TimeFlowSpec.MAX_TYPE_ID_LENGTH - namespace.length() - 1);
        for (int i = 0; i < 16_384; i++) exact.put(new UUID(0, i), (i & 1) != 0);
        for (int i = 0; i < 480; i++) {
            String serial = Integer.toHexString(i);
            types.put(ResourceLocation.fromNamespaceAndPath(namespace, padding.substring(serial.length()) + serial),
                    (i & 1) != 0);
        }
        var large = new TimeFlowSpec(Scope.AREA, 1, 2, Thought.DISABLED, exact, types);
        var request = new TimeFlowPayloads.Edit(nonce, Integer.MAX_VALUE, true, large);
        var receiver = new TimeFlowPayloads.EditReceiver();
        receiver.retain(nonce, 0);
        int parts = 0;
        var largestEdit = new java.util.concurrent.atomic.AtomicInteger();
        var fragments = TimeFlowPayloads.editParts(request);
        while (fragments.hasNext()) {
            var fragment = wireRoundTrip(helper, fragments.next(), TimeFlowPayloads.Edit.STREAM_CODEC, 32_767,
                    bytes -> largestEdit.accumulateAndGet(bytes, Math::max));
            var complete = receiver.accept(fragment, parts++);
            helper.assertTrue(fragments.hasNext() ? complete == null : request.equals(complete),
                    "A62_EDIT_ONLY_COMMITS_COMPLETE_UUID_AND_MAX_LENGTH_TYPE_LISTS");
        }
        helper.assertTrue(parts > 2, "A62_EDIT_EXERCISES_MULTIPLE_32_KIB_PLAY_PAYLOADS");

        var fields = new ArrayList<TwohTimeFlow.ActiveRow>();
        var plain = spec(Scope.AREA, 1, 2);
        var dimension = caster.serverLevel().dimension().location();
        for (int i = 0; i < 40; i++) {
            fields.add(new TwohTimeFlow.ActiveRow(new UUID(1, i), i == 0 ? large : plain, dimension,
                    i, -i, null, i % 2 == 0));
        }
        var state = new TimeFlowPayloads.State(nonce, TwohTimeFlow.limits(caster), large,
                new TimeFlowPayloads.Reply(request.revision(), true, large, Code.OK, 19, 60), fields);
        var outgoing = new ArrayList<TimeFlowPayloads.StatePart>();
        TimeFlowPayloads.sendState(state, outgoing::add);
        long total = outgoing.stream().mapToLong(part -> part.bytes().length).sum();
        helper.assertTrue(outgoing.size() >= 2 && total > 1_048_576, "A62_STATE_EXCEEDS_SINGLE_VANILLA_PAYLOAD");
        var incoming = new TimeFlowPayloads.StateReceiver();
        var largestState = new java.util.concurrent.atomic.AtomicInteger();
        for (int i = 0; i < outgoing.size(); i++) {
            var complete = incoming.accept(wireRoundTrip(helper, outgoing.get(i), TimeFlowPayloads.StatePart.STREAM_CODEC,
                    1_048_576, bytes -> largestState.accumulateAndGet(bytes, Math::max)));
            helper.assertTrue(i + 1 < outgoing.size() ? complete == null : state.equals(complete),
                    "A62_STATE_PUBLISHES_ALL_FIELDS_AND_CHOICES_TOGETHER");
        }

        var stored = new TimeFlowSavedData();
        stored.put(new TwohTimeFlow.Applied(UUID.randomUUID(), caster.getUUID(), TwohTimeFlow.select(caster, plain)));
        stored.put(new TwohTimeFlow.Applied(UUID.randomUUID(), caster.getUUID(), TwohTimeFlow.select(caster, large)));
        var registries = helper.getLevel().registryAccess();
        CompoundTag nbt = stored.save(new CompoundTag(), registries);
        helper.assertTrue(TimeFlowSavedData.load(nbt, registries).rows().equals(stored.rows()),
                "A62_NEW_LARGE_AND_OLD_SMALL_LISTS_SURVIVE_NBT_ROUNDTRIP");
        com.mojang.logging.LogUtils.getLogger().info(
                "TWOH-LISTS A62 C2S parts={} max_bytes={} S2C parts={} max_bytes={} state_bytes={}",
                parts, largestEdit.get(), outgoing.size(), largestState.get(), total);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowDiscardsIncompleteAndStaleTransfers(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var nonce = SessionNonce.from(UUID.randomUUID());
        var receiver = new TimeFlowPayloads.EditReceiver();
        receiver.retain(nonce, 0);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var firstSpec = new TimeFlowSpec(Scope.AREA, 1, 2, Thought.DISABLED, Map.of(first, true), Map.of());
        var secondSpec = new TimeFlowSpec(Scope.AREA, 1, 2, Thought.DISABLED, Map.of(second, false), Map.of());
        var start = new TimeFlowPayloads.Edit(nonce, 1, true, 0, 2, 0, firstSpec);
        var duplicate = new TimeFlowPayloads.Edit(nonce, 1, true, 1, 2, 0, firstSpec);
        var end = new TimeFlowPayloads.Edit(nonce, 1, true, 1, 2, 0, secondSpec);
        helper.assertTrue(receiver.accept(start, 0) == null && receiver.accept(duplicate, 1) == null
                        && receiver.accept(end, 2) == null,
                "A62_DUPLICATE_UUID_ACROSS_PARTS_INVALIDATES_THE_EDIT");

        start = new TimeFlowPayloads.Edit(nonce, 2, true, 0, 2, 0, firstSpec);
        end = new TimeFlowPayloads.Edit(nonce, 2, true, 1, 2, 0, secondSpec);
        helper.assertTrue(receiver.accept(start, 10) == null
                        && receiver.accept(end, 10 + TimeFlowPayloads.EDIT_IDLE_TICKS) == null,
                "A62_INTERRUPTED_EDIT_EXPIRES_WITHOUT_COMMIT");

        start = new TimeFlowPayloads.Edit(nonce, 3, true, 0, 2, 0, firstSpec);
        end = new TimeFlowPayloads.Edit(nonce, 3, true, 1, 2, 0, secondSpec);
        var newest = new TimeFlowPayloads.Edit(nonce, 4, false, firstSpec);
        helper.assertTrue(receiver.accept(start, 111) == null && newest.equals(receiver.accept(newest, 112))
                        && receiver.accept(end, 113) == null && receiver.accept(newest, 114) == null,
                "A62_NEW_REVISION_SUPERSEDES_PENDING_EDIT_AND_CANNOT_REPLAY");


        start = new TimeFlowPayloads.Edit(nonce, 5, true, 0, 2, 0, firstSpec);
        var gap = new TimeFlowPayloads.Edit(nonce, 5, true, 2, 2, 0, secondSpec);
        end = new TimeFlowPayloads.Edit(nonce, 5, true, 1, 2, 0, secondSpec);
        helper.assertTrue(receiver.accept(start, 115) == null && receiver.accept(gap, 116) == null
                        && receiver.accept(end, 117) == null,
                "A62_MISSING_FRAGMENT_INVALIDATES_EVEN_A_COMPLETE_CHOICE_COUNT");

        start = new TimeFlowPayloads.Edit(nonce, 6, true, 0, 2, 0, firstSpec);
        end = new TimeFlowPayloads.Edit(nonce, 6, true, 1, 2, 0, secondSpec);
        helper.assertTrue(receiver.accept(start, 118) == null, "A62_FIRST_FRAGMENT_DOES_NOT_ARM");
        var nextNonce = SessionNonce.from(UUID.randomUUID());
        receiver.retain(nextNonce, 119);
        var current = new TimeFlowPayloads.Edit(nextNonce, 0, true, secondSpec);
        helper.assertTrue(receiver.accept(end, 120) == null && current.equals(receiver.accept(current, 120)),
                "A62_OLD_PAGE_CANNOT_FINISH_AND_NEW_PAGE_RESTARTS_REVISION");

        var state = new TimeFlowPayloads.State(nonce, TwohTimeFlow.limits(caster), null, null, List.of());
        var nextState = new TimeFlowPayloads.State(nextNonce, state.limits(), null, null, List.of());
        var packets = new ArrayList<TimeFlowPayloads.StatePart>();
        TimeFlowPayloads.sendState(state, packets::add);
        TimeFlowPayloads.sendState(nextState, packets::add);
        var old = packets.getFirst();
        byte[] bytes = old.bytes();
        var view = new TimeFlowPayloads.StateReceiver();
        var oldStart = new TimeFlowPayloads.StatePart(old.sequence(), 0, false, new byte[] {bytes[0]});
        var oldEnd = new TimeFlowPayloads.StatePart(old.sequence(), 1, true, Arrays.copyOfRange(bytes, 1, bytes.length));
        helper.assertTrue(view.accept(oldStart) == null && nextState.equals(view.accept(packets.getLast()))
                        && view.accept(oldEnd) == null,
                "A62_NEW_SNAPSHOT_DISCARDS_UNFINISHED_OLDER_SNAPSHOT");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowLargeListsUseIndexedMatchAndFallBack(GameTestHelper helper) {
        UUID target = UUID.randomUUID();
        UUID outside = UUID.randomUUID();
        var exact = new HashMap<UUID, Boolean>();
        for (int i = 0; i < 4_096; i++) exact.put(new UUID(0, i), false);
        exact.put(target, true);
        var cow = BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.COW);
        var pig = BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.PIG);
        var kinds = new HashMap<ResourceLocation, Boolean>();
        BuiltInRegistries.ENTITY_TYPE.keySet().forEach(type -> kinds.put(type, false));
        kinds.remove(pig);
        var spec = new TimeFlowSpec(Scope.AREA, 1, 2, Thought.DISABLED, exact, kinds);
        var entities = new LookupMap<>(spec.entities());
        var types = new LookupMap<>(spec.types());
        helper.assertTrue(TimeFlowSpec.affects(entities, types, target, EntityType.COW, false)
                        && entities.lookups == 1 && types.lookups == 0,
                "A62_UUID_INDEX_PRECEDES_TYPE_WITH_ONE_LOOKUP");
        helper.assertTrue(!TimeFlowSpec.affects(entities, types, outside, EntityType.COW, true)
                        && entities.lookups == 2 && types.lookups == 1 && !spec.types().get(cow),
                "A62_TYPE_INDEX_AFTER_UUID_MISS_WITH_ONE_LOOKUP");
        helper.assertTrue(TimeFlowSpec.affects(entities, types, outside, EntityType.PIG, true)
                        && entities.lookups == 3 && types.lookups == 2,
                "A62_MATCH_DEFAULT_AFTER_TWO_MISSES");
        int matched = 0;
        int probes = 100_000;
        long start = System.nanoTime();
        for (int i = 0; i < probes; i++) {
            UUID probe = (i & 1) == 0 ? target : outside;
            if (TimeFlowSpec.affects(spec.entities(), spec.types(), probe, EntityType.COW, false)) matched++;
        }
        double nanosPerMatch = (System.nanoTime() - start) / (double) probes;
        helper.assertValueEqual(matched, probes / 2, "A62_LARGE_INDEX_MATCHES");
        com.mojang.logging.LogUtils.getLogger().info("TWOH-LISTS A62 {} lookups at {} ns per lookup", probes, nanosPerMatch);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowListsAllRowsAllowedByServerPolicy(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        var settings = TwohWorldRules.settings();
        var previous = TwohWorldRules.configureSettings(() -> new TwohWorldRules.Settings(settings.masterEnabled(),
                settings.enabled(), settings.disabledKeepsEnforcing(), settings.dimensionRules(), settings.universeRules(),
                settings.inscribedRules(), settings.maxRadius(), 36, 128, settings.maxUniverse(), settings.blockedDimensions(),
                settings.allowGamerules(), settings.realmCostFactor(), settings.costMultiplier()));
        var spec = spec(Scope.AREA, 1, 2);
        Vec3 start = caster.position();
        try {
            for (int i = 0; i < 36; i++) {
                caster.setPos(start.add(i * 48.0, 0, 0));
                cast(helper, caster, spec);
            }
            var rows = TwohTimeFlow.rows(caster);
            helper.assertTrue(rows.size() == 36, "A62_ACTIVE_ROWS_ARE_NOT_TRUNCATED_TO_32");
            caster.setPos(start.add(36 * 48.0, 0, 0));
            helper.assertTrue(quote(caster, spec).code() == Code.LIMIT_REACHED, "A62_EXPLICIT_SERVER_CAPACITY_STILL_APPLIES");
            helper.assertTrue(TwohTimeFlow.stop(caster, rows.getLast().id()) && TwohTimeFlow.rows(caster).size() == 35,
                    "A62_LAST_VISIBLE_FIELD_CAN_BE_STOPPED");
        } finally {
            for (int pass = 0; pass < 2 && !TwohTimeFlow.rows(caster).isEmpty(); pass++) clear(caster);
            TwohWorldRules.configureSettings(previous);
        }
        helper.succeed();
    }

    private static <P extends CustomPacketPayload> P wireRoundTrip(GameTestHelper helper, P packet,
            StreamCodec<FriendlyByteBuf, P> codec, int limit) {
        return wireRoundTrip(helper, packet, codec, limit, bytes -> {});
    }

    private static <P extends CustomPacketPayload> P wireRoundTrip(GameTestHelper helper, P packet,
            StreamCodec<FriendlyByteBuf, P> codec, int limit, java.util.function.IntConsumer measure) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeResourceLocation(packet.type().id());
            codec.encode(buf, packet);
            helper.assertTrue(buf.readableBytes() <= limit, "A62_PLAY_PAYLOAD_BYTE_LIMIT " + packet.type().id());
            measure.accept(buf.readableBytes());
            helper.assertTrue(buf.readResourceLocation().equals(packet.type().id()), "A62_PAYLOAD_TYPE");
            P decoded = codec.decode(buf);
            helper.assertTrue(!buf.isReadable(), "A62_PACKET_CONSUMED_ALL_BYTES");
            return decoded;
        } finally {
            buf.release();
        }
    }

    private static final class LookupMap<K> extends AbstractMap<K, Boolean> {
        private final Map<K, Boolean> index;
        private int lookups;

        LookupMap(Map<K, Boolean> index) {
            this.index = index;
        }

        @Override
        public Boolean get(Object key) {
            lookups++;
            return index.get(key);
        }

        @Override
        public Set<Entry<K, Boolean>> entrySet() {
            throw new AssertionError("A62_ENTITY_MATCH_MUST_NOT_SCAN_CHOICES");
        }
    }

    private static TimeFlowSpec spec(Scope scope, int radius, float rate) {
        return new TimeFlowSpec(scope, radius, rate, Thought.DISABLED, Map.of(), Map.of());
    }

    private static TwohTimeFlow.Quote quote(ServerPlayer player, TimeFlowSpec spec) {
        return TwohTimeFlow.quote(player, TwohTimeFlow.select(player, spec));
    }

    private static void cast(GameTestHelper helper, ServerPlayer player, TimeFlowSpec spec) {
        var selection = TwohTimeFlow.select(player, spec);
        var quote = TwohTimeFlow.quote(player, selection);
        helper.assertTrue(quote.code() == Code.OK && TwohTimeFlow.install(player, selection, quote),
                "Time-flow fixture failed to install " + spec + " with " + quote);
    }

    private static void clear(ServerPlayer player) {
        TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
    }

    @SuppressWarnings("unchecked")
    private static AttachmentType<Set<ResourceLocation>> corpseAttachment(String path) {
        return (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES
                .get(ResourceLocation.fromNamespaceAndPath("rotp_d4c", path));
    }

    private static final class Online implements GameTestListener {
        private final PlayerList players;
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private boolean closed;

        Online(GameTestHelper helper, Vec3 position) {
            var level = helper.getLevel();
            var server = level.getServer();
            var uuid = UUID.randomUUID();
            var profile = new GameProfile(uuid, "timeflow" + uuid.toString().substring(0, 8));
            var info = ClientInformation.createDefault();
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            players = server.getPlayerList();
            player = new ServerPlayer(server, level, profile, info);
            helper.testInfo.addListener(this);
            NetworkRegistry.configureMockConnection(connection);
            players.placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE));
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(helper.absoluteVec(position));
            player.setNoGravity(true);
        }

        void close() {
            if (closed) return;
            closed = true;
            try {
                if (players.getPlayer(player.getUUID()) == player) players.remove(player);
            } finally {
                channel.finishAndReleaseAll();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { close(); }
    }
}
