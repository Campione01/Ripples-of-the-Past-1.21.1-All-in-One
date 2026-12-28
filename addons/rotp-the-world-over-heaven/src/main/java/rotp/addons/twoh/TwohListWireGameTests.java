package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteListPayload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwritesPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.worldrules.WorldRuleViews.PricingSettings;
import rotp.addons.twoh.worldrules.WorldRuleViews.WorldEffect;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohListWireGameTests {
    private static final SessionNonce NONCE = SessionNonce.from(new UUID(1200, 500));
    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation ZOMBIE = ResourceLocation.withDefaultNamespace("zombie");
    private static final ResourceLocation OP = TheWorldOverHeavenAddon.id("attr_set");
    private static final String LONG_NAME = "印記".repeat(256);

    private TwohListWireGameTests() {}

    @GameTest(template = "empty", batch = "twoh_large_wire")
    public static void largeTruthPageRoundTripsEveryRow(GameTestHelper helper) {
        var facts = new TargetFacts(new Facts(Target.LIVING));
        var living = new LivingSnapshot(Component.literal(LONG_NAME), ZOMBIE, 10, 20, 2, 3, 0.2,
                List.of(), null, null, List.of(), 11);
        var marks = IntStream.range(0, 1000).mapToObj(row -> new MarkRow(
                row, 10_000 + row, row, Vec3.ZERO, facts, living, null, row == 999)).toList();
        var dead = IntStream.range(0, 1100).mapToObj(row -> new DeadRow(row, Component.literal(LONG_NAME), ZOMBIE,
                row < 500 ? DeadCategory.GENERAL : row < 800 ? DeadCategory.FOLLOWER : DeadCategory.PLAYER,
                0, 400L + row, OVERWORLD, BlockPos.ZERO, new DeadSnapshot(20, 20, List.of(), null, null),
                125, Code.OK, null)).toList();
        var registered = dead.stream().map(row -> new RegisteredRow(3000 + row.row(), row.name(), row.type(),
                RegistrationState.FALLEN, true, row.row())).toList();
        var restorable = IntStream.range(2000, 3100).mapToObj(row -> new RestorableRow(row,
                Component.literal("Vessel " + row), ZOMBIE, OVERWORLD, new BlockPos(row, 10, 0), row, Code.OK)).toList();
        var stands = IntStream.range(0, 300).mapToObj(row -> new StandRow(row, -1,
                TheWorldOverHeavenAddon.STAND_ID, Component.literal("Stand"), Component.literal(LONG_NAME), 1, 4, false, null, List.of())).toList();
        var zones = IntStream.range(1, 4201).mapToObj(row -> new WorldZone(row, 0, 1, RuleScope.RADIUS,
                BlockPos.ZERO, 16, "Author", RuleForm.INSCRIBED)).toList();
        var effects = IntStream.range(0, 300).mapToObj(row -> new WorldEffect(
                new WorldEffects.Key("rotp_twoh", "effect_" + row), "other", "Author", null, true, false, null)).toList();
        var world = new WorldView(zones, List.of(), 4, List.of(), effects, 0,
                new PricingSettings(0.1, 1), effects.stream().<Component>map(effect -> Component.literal(effect.type())).toList());
        var self = new SelfRow(facts, living, null);
        var authored = authored(4097);
        var open = new OverwritePagePayload(NONCE, 829, OVERWORLD, new TargetRef(TargetKind.MARK, 999),
                marks, dead, null, false, self, null, null, world, authored, List.of(), List.of(), null, 10, stands,
                false, registered, restorable);
        measure(helper, open, "open");
        var removedMarks = IntStream.range(1000, 2000).boxed().toList();
        var update = new OverwritePageUpdatePayload(NONCE, marks, removedMarks, dead, List.of(1101), null,
                false, self, null, null, world, List.of(), List.of(), List.of(), null, 10, stands,
                List.of(301), 930, false, registered, List.of(4100), restorable, List.of(3100));
        measure(helper, update, "update");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_large_wire")
    public static void largeLedgerAndMarksPreserveTheLastRow(GameTestHelper helper) {
        var ledger = new OverwritesPayload(
                IntStream.range(0, 4097).mapToObj(index -> new StateOnSelf(OP, "move", LONG_NAME)).toList());
        var pages = measure(helper, ledger, "ledger");
        try {
            new OverwriteListPayload.Receiver().accept(pages.get(1));
            helper.fail("Out-of-order ledger page was accepted");
        } catch (DecoderException expected) {
            // An interrupted page stream must not publish a partial state.
        }
        var marks = new TouchMarksV2Payload(IntStream.range(0, 1000)
                .mapToObj(id -> new TouchMarksV2Payload.Mark(id, id % 2 == 0, false)).toList());
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeResourceLocation(marks.type().id());
            TouchMarksV2Payload.STREAM_CODEC.encode(buf, marks);
            int bytes = buf.readableBytes();
            buf.readResourceLocation();
            helper.assertTrue(TouchMarksV2Payload.STREAM_CODEC.decode(buf).equals(marks) && !buf.isReadable(),
                    "The true mark payload lost rows");
            LogUtils.getLogger().info("TWOH-LISTS touch marks rows={} packet_bytes={}", marks.marks().size(), bytes);
        } finally {
            buf.release();
        }
        var timed = new TouchMarksV2Payload(IntStream.range(0, 10_000)
                .mapToObj(id -> new TouchMarksV2Payload.Mark(id, id % 2 == 0, false, 3_000_000_000L + id)).toList());
        measure(helper, timed, "timed marks");
        var last = timed.marks().getLast();
        helper.assertTrue(last.remainingTicks(last.expiresAt() - 1) == 1
                        && last.remainingTicks(last.expiresAt()) == 0
                        && last.remainingTicks(last.expiresAt() + 1) == 0
                        && marks.marks().getFirst().remainingTicks(3_000_000_000L) == Long.MAX_VALUE,
                "Timed marks must stop at their deadline and permanent marks must never count down");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_large_wire")
    public static void configuredListsDefaultToUnlimitedAndKeepZeroForSnapshots(GameTestHelper helper) {
        for (var value : List.of(TwohConfig.MAX_ENTITY_MARKS, TwohConfig.MAX_DEAD_RECORDS,
                TwohConfig.MAX_FOLLOWER_SNAPSHOTS, TwohConfig.MAX_PLAYER_SNAPSHOTS,
                TwohConfig.MAX_OVERWRITES_PER_TARGET, TwohConfig.MAX_OVERWRITES_PER_AUTHOR)) {
            helper.assertTrue(value.getDefault() == TwohConfig.UNLIMITED, "A list still defaults to a finite cap");
            helper.assertTrue(TwohConfig.SERVER.getSpec().get(value.getPath()) instanceof net.neoforged.neoforge.common.ModConfigSpec.ValueSpec spec
                    && spec.test(10_000) && !spec.test(-2), "List config still rejects counts above the former hard cap");
        }
        helper.assertTrue(!TwohConfig.limitReached(1000, TwohConfig.UNLIMITED) && TwohConfig.limitReached(0, 0)
                && TwohConfig.limitReached(32, 32) && !TwohConfig.limitReached(31, 32), "Invalid list limit semantics");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_large_wire")
    public static void largeMarkPageUsesStableRowsAndBoundedRefreshWork(GameTestHelper helper) {
        var opens = new ArrayList<OverwritePagePayload>();
        var receiver = new OverwriteListPayload.Receiver();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                var payload = custom.payload();
                if (payload instanceof OverwriteListPayload part) payload = receiver.accept(part);
                if (payload instanceof OverwritePagePayload open) opens.add(open);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(TheWorldOverHeavenAddon.TWOH.get());
        power.getPowerType().summon(player, power);
        var targets = new ArrayList<LivingEntity>();
        int oldLimit = TwohConfig.maxEntityMarks();
        TwohConfig.MAX_ENTITY_MARKS.set(TwohConfig.UNLIMITED);
        try {
            for (int i = 0; i < 1000; i++) {
                var target = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
                targets.add(target);
                helper.assertTrue(OverwriteMarks.contact(player, target), "Could not mark target " + i);
            }
            var cpu = java.lang.management.ManagementFactory.getThreadMXBean();
            long start = cpu.getCurrentThreadCpuTime();
            long wallStart = System.nanoTime();
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player) && opens.size() == 1,
                    "Production page did not complete once");
            double openWallMs = (System.nanoTime() - wallStart) / 1_000_000d;
            double openMs = (cpu.getCurrentThreadCpuTime() - start) / 1_000_000d;
            var open = opens.getFirst();
            helper.assertTrue(open.marks().size() <= 65 && open.marks().getFirst().entityId() == targets.getLast().getId(),
                    "Initial page did not limit first-tick work or reordered marks");
            var rows = new HashSet<Integer>();
            var delivered = new java.util.HashMap<Integer, Integer>();
            open.marks().forEach(row -> delivered.put(row.row(), row.entityId()));
            var data = TwohOverwriteRuntime.state(player);
            long refreshCpu = 0;
            long maxRefreshCpu = 0;
            long refreshWall = 0;
            long maxRefreshWall = 0;
            int maxRows = 0;
            int updates = 0;
            while (data.session.hasInitialPageBacklog() && updates < 16) {
                updates++;
                start = cpu.getCurrentThreadCpuTime();
                wallStart = System.nanoTime();
                var refresh = data.session.refresh(player, data);
                long wallElapsed = System.nanoTime() - wallStart;
                long elapsed = cpu.getCurrentThreadCpuTime() - start;
                refreshCpu += elapsed;
                maxRefreshCpu = Math.max(maxRefreshCpu, elapsed);
                refreshWall += wallElapsed;
                maxRefreshWall = Math.max(maxRefreshWall, wallElapsed);
                maxRows = Math.max(maxRows, refresh.marks().size());
                refresh.marks().forEach(row -> delivered.put(row.row(), row.entityId()));
                helper.assertTrue(!refresh.replaceAuthored() && refresh.removedMarks().isEmpty(),
                        "An unchanged ledger or existing mark was replaced");
            }
            helper.assertTrue(maxRows <= 64 && delivered.size() == 1000 && updates == 15,
                    "Initial windows lost rows or refreshed too many");
            for (int i = 0; i < 16; i++) {
                var refresh = data.session.refresh(player, data);
                refresh.marks().forEach(row -> rows.add(row.row()));
            }
            helper.assertTrue(rows.size() == 1000, "Later refresh windows did not revisit every row");
            int oldest = delivered.entrySet().stream().filter(row -> row.getValue() == targets.getFirst().getId())
                    .findFirst().orElseThrow().getKey();
            helper.assertTrue(OverwriteMarks.forget(player, targets.getFirst().getUUID())
                    && data.session.refresh(player, data).removedMarks().contains(oldest)
                    && data.session.resolve(new TargetRef(TargetKind.MARK, oldest)) == null,
                    "The oldest row stayed actionable after removal");
            LogUtils.getLogger().info(
                    "TWOH-LISTS real page rows={} initial_rows={} following_updates={} open_cpu_ms={} open_wall_ms={} "
                    + "refresh_rows={} refresh_cpu_mean_ms={} refresh_cpu_max_ms={} refresh_wall_mean_ms={} refresh_wall_max_ms={}",
                    rows.size(), open.marks().size(), updates, openMs, openWallMs, maxRows,
                    refreshCpu / (updates * 1_000_000d), maxRefreshCpu / 1_000_000d,
                    refreshWall / (updates * 1_000_000d), maxRefreshWall / 1_000_000d);
        } finally {
            targets.forEach(LivingEntity::discard);
            TwohConfig.MAX_ENTITY_MARKS.set(oldLimit);
        }
        helper.succeed();
    }

    private static List<AuthoredState> authored(int count) {
        return IntStream.range(0, count).mapToObj(row -> new AuthoredState(row, OP, Component.literal(LONG_NAME),
                GlobalPos.of(Level.OVERWORLD, new BlockPos(row, 64, -row)), row % 7 == 0)).toList();
    }

    private static List<OverwriteListPayload> measure(GameTestHelper helper, CustomPacketPayload truth, String channel) {
        var frames = new ArrayList<OverwriteListPayload>();
        long start = System.nanoTime();
        helper.assertTrue(OverwriteListPayload.sendPages(truth, frames::add) && frames.size() > 1,
                "Large " + channel + " did not page");
        double encode = (System.nanoTime() - start) / 1_000_000d;
        var receiver = new OverwriteListPayload.Receiver();
        int max = 0;
        long total = 0;
        CustomPacketPayload read = null;
        for (var frame : frames) {
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                buf.writeResourceLocation(frame.type().id());
                OverwriteListPayload.STREAM_CODEC.encode(buf, frame);
                int bytes = buf.readableBytes();
                max = Math.max(max, bytes);
                total += bytes;
                helper.assertTrue(bytes < 1_048_576, "Oversized S2C play packet " + bytes);
                buf.readResourceLocation();
                read = receiver.accept(OverwriteListPayload.STREAM_CODEC.decode(buf));
                helper.assertTrue(!buf.isReadable() && (read != null) == frame.last(),
                        "Incomplete " + channel + " became visible");
            } finally {
                buf.release();
            }
        }
        helper.assertTrue(truth.equals(read), "Lost rows in paged " + channel);
        LogUtils.getLogger().info("TWOH-LISTS {} pages={} max_packet_bytes={} total_packet_bytes={} encode_ms={}",
                channel, frames.size(), max, total, encode);
        return frames;
    }
}
