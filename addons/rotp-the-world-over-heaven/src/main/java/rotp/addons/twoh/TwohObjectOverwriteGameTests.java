package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteCreatablePayload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.core.api.time.TimeImmunities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohObjectOverwriteGameTests {
    private static final TargetRef CROSSHAIR = new TargetRef(TargetKind.CROSSHAIR, -1);
    private static final long SOULS = 1000;

    private TwohObjectOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twoh_object_overwrite", timeoutTicks = 350)
    public static void b37BlockToOwnedItemDebitsAndRecordsTheCreationWindow(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var original = level.getBlockState(target);
        var drop = new java.util.concurrent.atomic.AtomicReference<ItemEntity>();
        var player = new RecordingPlayer(helper, () -> {
            if (drop.get() != null) {
                drop.get().discard();
            }
            level.setBlockAndUpdate(target, original);
        });
        var runtime = new TwohOverwriteRuntime();
        var stand = summon(helper, player);
        if (rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.restrictionsEnabled()) {
            TwohMaterialAreaRuntimeGameTests.giveSpineAndThree(player);
        }
        helper.assertTrue(TwohOwnedItems.add(player, Items.DIAMOND), "B37 fixture could not record an ordinary past possession");
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        Vec3 near = blockEye(stand, target);
        placeEye(stand, near, -90);
        int itemId = BuiltInRegistries.ITEM.getId(Items.DIAMOND);
        arm(helper, runtime, player, CrosshairKind.BLOCK, target, "form", new ResultRef(FormKind.ITEM, itemId, 1));
        var before = player.last(OverwriteCreatablePayload.class);
        helper.assertTrue(before != null && before.items().contains(new OverwriteCreatablePayload.Entry(itemId, 0)),
                "B37 page did not send the unspent creation window: " + before);

        afterReady(helper, runtime, player, () -> placeEye(stand, near, -90), charge -> {
            helper.assertTrue(charge.cost() == 2, "B37 expected the shipped single-diamond preview to cost two souls");
            runtime.releaseCharge(player, true);
            result(helper, player, ResultCode.SUCCESS);
            var output = level.getEntitiesOfClass(ItemEntity.class, new AABB(target).inflate(0.5),
                    candidate -> candidate.getItem().is(Items.DIAMOND));
            if (!output.isEmpty()) {
                drop.set(output.getFirst());
            }
            helper.assertTrue(level.isEmptyBlock(target) && output.size() == 1
                            && output.getFirst().getItem().getCount() == 1
                            && output.getFirst().getItem().getComponentsPatch().isEmpty(),
                    "B37 expected a single unmodified item and a consumed source");
            helper.assertTrue(TwohSoulEnergy.get(player) == SOULS - 2,
                    "B37 settlement did not debit the quoted cost once");
            var picker = player.last(OverwriteCreatablePayload.class);
            helper.assertTrue(ItemCreation.picker(player).items().contains(new OverwriteCreatablePayload.Entry(itemId, 1)),
                    "B37 successful settlement did not advance the server window");
            helper.assertTrue(picker != null && picker != before
                            && picker.items().contains(new OverwriteCreatablePayload.Entry(itemId, 1)),
                    "B37 success did not advance the server creation window: " + picker);
            assertCleared(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite", timeoutTicks = 350)
    public static void o43ReleaseOutOfReachKeepsAssignmentAndReturnPaysOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var original = level.getBlockState(target);
        var player = new RecordingPlayer(helper, () -> level.setBlockAndUpdate(target, original));
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        Vec3 near = blockEye(stand, target);
        placeEye(stand, near, -90);
        arm(helper, runtime, player, CrosshairKind.BLOCK, target);
        long rewindPoint = level.getGameTime();

        afterReady(helper, runtime, player, () -> placeEye(stand, near, -90), charge -> {
            placeEye(stand, near.add(-10, 0, 0), 90);
            double distance = target.getX() - stand.getBoundingBox().maxX;
            helper.assertTrue(distance > 10, "Fixture failed to move the Stand away from the locked block");
            runtime.releaseCharge(player, true);
            var missed = result(helper, player, ResultCode.OUT_OF_REACH);
            helper.assertTrue(missed.number() != null && Math.abs(missed.number() - distance) < 0.0001,
                    "OUT_OF_REACH did not carry the release-time distance from the Stand's box: " + missed);
            helper.assertTrue(level.getBlockState(target).is(Blocks.STONE) && TwohSoulEnergy.get(player) == SOULS,
                    "An out-of-reach release erased the block or spent souls");
            helper.assertFalse(TimeImmunities.exemptFromRewind(level, target, rewindPoint),
                    "An out-of-reach overwrite wrote a block journal entry");
            assertPending(helper, player);
            helper.assertTrue(TwohOverwriteRuntime.state(player).assignments.size() == 1,
                    "An out-of-reach release discarded the pending assignment");

            // Return facing away from the block. The same assignment must still target the saved block.
            placeEye(stand, near, 90);
            afterReady(helper, runtime, player, () -> placeEye(stand, near, 90), retry -> {
                helper.assertTrue(retry.cost() == charge.cost() && retry.cost() > 0,
                        "The retained assignment did not preserve the original positive quote");
                runtime.releaseCharge(player, true);
                result(helper, player, ResultCode.SUCCESS);
                helper.assertTrue(level.isEmptyBlock(target), "The retained assignment did not erase the locked block");
                helper.assertTrue(TimeImmunities.exemptFromRewind(level, target, rewindPoint),
                        "A successful block overwrite did not reach the core rewind journal");
                helper.assertTrue(TwohSoulEnergy.get(player) == SOULS - retry.cost(),
                        "The successful release did not charge exactly the quoted cost once");
                assertCleared(helper, player);
                runtime.releaseCharge(player, true);
                helper.assertTrue(TwohSoulEnergy.get(player) == SOULS - retry.cost(),
                        "A duplicate release charged for the same assignment again");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite", timeoutTicks = 180)
    public static void o43ReplacedBlockClearsAssignmentWithoutErasingReplacement(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var original = level.getBlockState(target);
        var player = new RecordingPlayer(helper, () -> level.setBlockAndUpdate(target, original));
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        Vec3 near = blockEye(stand, target);
        placeEye(stand, near, -90);
        arm(helper, runtime, player, CrosshairKind.BLOCK, target);

        afterReady(helper, runtime, player, () -> placeEye(stand, near, -90), charge -> {
            level.setBlockAndUpdate(target, Blocks.GOLD_BLOCK.defaultBlockState());
            runtime.releaseCharge(player, true);
            result(helper, player, ResultCode.TARGET_LOST);
            helper.assertTrue(level.getBlockState(target).is(Blocks.GOLD_BLOCK)
                    && TwohSoulEnergy.get(player) == SOULS,
                    "Replacing the locked block still allowed an erase or debit");
            assertCleared(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite", timeoutTicks = 180)
    public static void o43LostObjectIdentityClearsAssignmentWithoutRetargeting(GameTestHelper helper) {
        var level = helper.getLevel();
        var original = Objects.requireNonNull(EntityType.ARMOR_STAND.create(level));
        var replacement = Objects.requireNonNull(EntityType.ARMOR_STAND.create(level));
        var player = new RecordingPlayer(helper, () -> {
            original.discard();
            replacement.discard();
        });
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        Vec3 eye = helper.absoluteVec(new Vec3(3.5, 12.2, 1.5));
        Vec3 target = eye.add(1.7, -0.7, 0);
        original.setPos(target);
        original.setNoGravity(true);
        helper.assertTrue(level.addFreshEntity(original), "The original object did not spawn");
        placeEye(stand, eye, -90);
        arm(helper, runtime, player, CrosshairKind.ENTITY, null);

        afterReady(helper, runtime, player, () -> placeEye(stand, eye, -90), charge -> {
            original.discard();
            replacement.setPos(target);
            replacement.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(replacement), "The replacement object did not spawn");
            runtime.releaseCharge(player, true);
            result(helper, player, ResultCode.TARGET_LOST);
            helper.assertTrue(replacement.isAlive() && TwohSoulEnergy.get(player) == SOULS,
                    "Losing a locked UUID still allowed an erase or debit");
            assertCleared(helper, player);
            helper.succeed();
        });
    }

    private static StandEntity summon(GameTestHelper helper, RecordingPlayer player) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "Could not summon the object overwrite fixture's Stand");
        StandEntity stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null, "The object overwrite fixture has no Stand entity");
        stand.setManuallyControlled(true);
        TwohSoulEnergy.set(player, SOULS);
        return stand;
    }

    private static Vec3 blockEye(StandEntity stand, BlockPos target) {
        return Vec3.atCenterOf(target).add(-0.5 - 1.7 - stand.getBbWidth() / 2, -0.3, 0);
    }

    private static void placeEye(StandEntity stand, Vec3 eye, float yaw) {
        stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
        stand.setXRot(0);
        stand.setYRot(yaw);
        stand.setYHeadRot(yaw);
    }

    private static void arm(GameTestHelper helper, TwohOverwriteRuntime runtime, RecordingPlayer player,
            CrosshairKind kind, BlockPos position) {
        arm(helper, runtime, player, kind, position, "erase", null);
    }

    private static void arm(GameTestHelper helper, TwohOverwriteRuntime runtime, RecordingPlayer player,
            CrosshairKind kind, BlockPos position, String name, ResultRef form) {
        helper.assertTrue(runtime.openPage(player), "The overwrite page did not open");
        var page = player.last(OverwritePagePayload.class);
        helper.assertTrue(page != null && page.crosshair() != null && page.crosshair().present()
                        && page.crosshair().kind() == kind && Objects.equals(page.crosshair().position(), position),
                "The real page did not expose the expected locked crosshair row: " + page);
        int operation = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(name));
        helper.assertTrue(operation >= 0, name + " is missing from the live catalogue");
        var choice = new Operation(operation, TargetMode.CROSSHAIR, 0, -1, -1, false, form, -1);
        var request = new OverwriteClientPayloads.Arm(page.nonce(), CROSSHAIR, choice, -1);
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(request));
        assertPending(helper, player);
    }

    private static void afterReady(GameTestHelper helper, TwohOverwriteRuntime runtime, RecordingPlayer player,
            Runnable placeInReach, Consumer<OverwriteChargeV2Payload> ready) {
        helper.assertTrue(runtime.startCharge(player), "The armed crosshair row did not start a charge");
        var start = player.last(OverwriteChargeV2Payload.class);
        helper.assertTrue(start != null && start.phase() == ChargePhase.START && start.entries().size() == 1
                && start.entries().getFirst().target().target().equals(CROSSHAIR) && start.cost() > 0
                && start.requiredTicks() > 0, "START did not quote exactly the armed object: " + start);
        helper.runAfterDelay(start.requiredTicks() + 1, () -> {
            placeInReach.run();
            helper.assertTrue(runtime.tickCharge(player), "The in-range assignment was cancelled during charge");
            ready.accept(start);
        });
    }

    private static void assertPending(GameTestHelper helper, RecordingPlayer player) {
        var armed = player.last(OverwriteArmedPayload.class);
        helper.assertTrue(armed != null && armed.assignments().size() == 1
                        && armed.assignments().getFirst().target().target().equals(CROSSHAIR),
                "The server did not report the crosshair row as pending: " + armed);
    }

    private static void assertCleared(GameTestHelper helper, RecordingPlayer player) {
        var armed = player.last(OverwriteArmedPayload.class);
        helper.assertTrue(armed != null && armed.assignments().isEmpty()
                        && TwohOverwriteRuntime.state(player).assignments.isEmpty(),
                "The completed or permanently lost assignment stayed pending: " + armed);
    }

    private static ChargeResult result(GameTestHelper helper, RecordingPlayer player, ResultCode code) {
        var end = player.last(OverwriteChargeV2Payload.class);
        helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.results().size() == 1
                        && end.results().getFirst().code() == code
                        && end.results().getFirst().target().target().equals(CROSSHAIR),
                "Expected one " + code + " result for the locked crosshair row: " + end);
        return end.results().getFirst();
    }

    private static final class RecordingPlayer extends ServerPlayer implements GameTestListener {
        private final EmbeddedChannel channel;
        private final List<CustomPacketPayload> payloads = new ArrayList<>();
        private final Runnable cleanup;

        RecordingPlayer(GameTestHelper helper, Runnable cleanup) {
            super(helper.getLevel().getServer(), helper.getLevel(),
                    new GameProfile(UUID.randomUUID(), "TwohObjectTest"), ClientInformation.createDefault());
            this.cleanup = cleanup;
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && (custom.payload() instanceof OverwritePagePayload
                            || custom.payload() instanceof OverwriteArmedPayload
                            || custom.payload() instanceof OverwriteChargeV2Payload
                            || custom.payload() instanceof OverwriteCreatablePayload)) {
                        payloads.add(custom.payload());
                    }
                }
            };
            NetworkRegistry.configureMockConnection(transport);
            setPos(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
            helper.testInfo.addListener(this);
        }

        <T extends CustomPacketPayload> T last(Class<T> type) {
            return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
        }

        private void close() {
            try {
                TwohOverwriteRuntime.clear(this);
                var power = StandPower.get(this);
                if (power != null && power.isSummoned()) {
                    power.getPowerType().forceUnsummon(this, power);
                }
                discard();
            } finally {
                cleanup.run();
                channel.finishAndReleaseAll();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
