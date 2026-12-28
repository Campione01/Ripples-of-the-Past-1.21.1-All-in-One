package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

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
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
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

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void b37BlockToOwnedItemDebitsWithoutIncreasingLaterPrices(GameTestHelper helper) {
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
        var write = openWrite(helper, runtime, player, CrosshairKind.BLOCK, target,
                "form", new ResultRef(FormKind.ITEM, itemId, 1));
        var before = player.last(OverwriteCreatablePayload.class);
        helper.assertTrue(before != null && before.items().contains(new OverwriteCreatablePayload.Entry(itemId, 0)),
                "B37 page did not send the owned item with a flat creation price: " + before);
        long cost = quote(helper, player, write);
        player.sendToServer(write);
        var output = level.getEntitiesOfClass(ItemEntity.class, new AABB(target).inflate(0.5),
                candidate -> candidate.getItem().is(Items.DIAMOND));
        if (!output.isEmpty()) {
            drop.set(output.getFirst());
        }
        result(helper, player, ResultCode.SUCCESS);
        helper.assertTrue(level.isEmptyBlock(target) && output.size() == 1
                        && output.getFirst().getItem().getCount() == 1
                        && output.getFirst().getItem().getComponentsPatch().isEmpty(),
                "B37 expected one unmodified item and a consumed source on the write press");
        helper.assertTrue(TwohSoulEnergy.get(player) == SOULS - cost,
                "B37 settlement did not debit the quoted cost once");
        var picker = player.last(OverwriteCreatablePayload.class);
        helper.assertTrue(ItemCreation.picker(player).items().contains(new OverwriteCreatablePayload.Entry(itemId, 0)),
                "B37 successful settlement raised the next creation's price");
        helper.assertTrue(picker != null && picker != before
                        && picker.items().contains(new OverwriteCreatablePayload.Entry(itemId, 0)),
                "B37 success did not preserve the client creation price: " + picker);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void o43OutOfReachPressDoesNotQueueAndRetryPaysOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var original = level.getBlockState(target);
        var player = new RecordingPlayer(helper, () -> level.setBlockAndUpdate(target, original));
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        Vec3 near = blockEye(stand, target);
        placeEye(stand, near, -90);
        var write = openWrite(helper, runtime, player, CrosshairKind.BLOCK, target, "erase", null);
        long cost = quote(helper, player, write);
        long rewindPoint = level.getGameTime() - 1;

        placeEye(stand, near.add(-10, 0, 0), 90);
        double distance = target.getX() - stand.getBoundingBox().maxX;
        helper.assertTrue(distance > 10, "Fixture failed to move the Stand away from the selected block");
        player.sendToServer(write);
        var missed = result(helper, player, ResultCode.OUT_OF_REACH);
        helper.assertTrue(missed.number() != null && Math.abs(missed.number() - distance) < 0.0001,
                "OUT_OF_REACH must report the distance at the write press: " + missed);
        assertSkipped(helper, player, Code.OUT_OF_REACH);
        helper.assertTrue(level.getBlockState(target).is(Blocks.STONE) && TwohSoulEnergy.get(player) == SOULS,
                "An out-of-reach press erased the block or spent souls");
        helper.assertFalse(TimeImmunities.exemptFromRewind(level, target, rewindPoint),
                "An out-of-reach overwrite wrote a block journal entry");

        // The book still refers to the selected block even when the Stand returns facing away from it.
        placeEye(stand, near, 90);
        player.sendToServer(write);
        result(helper, player, ResultCode.SUCCESS);
        helper.assertTrue(level.isEmptyBlock(target), "A fresh in-range press did not erase the selected block");
        helper.assertTrue(TimeImmunities.exemptFromRewind(level, target, rewindPoint),
                "A successful block overwrite did not reach the core rewind journal");
        helper.assertTrue(TwohSoulEnergy.get(player) == SOULS - cost,
                "The successful press did not charge exactly the quoted cost once");
        player.sendToServer(write);
        helper.assertTrue(TwohSoulEnergy.get(player) == SOULS - cost,
                "Repeating the write after erasure charged for the missing block");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void o43ReplacedBlockIsRejectedAtPress(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var original = level.getBlockState(target);
        var player = new RecordingPlayer(helper, () -> level.setBlockAndUpdate(target, original));
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        Vec3 near = blockEye(stand, target);
        placeEye(stand, near, -90);
        var write = openWrite(helper, runtime, player, CrosshairKind.BLOCK, target, "erase", null);
        level.setBlockAndUpdate(target, Blocks.GOLD_BLOCK.defaultBlockState());
        player.sendToServer(write);
        result(helper, player, ResultCode.TARGET_LOST);
        assertSkipped(helper, player, Code.TARGET_LOST);
        helper.assertTrue(level.getBlockState(target).is(Blocks.GOLD_BLOCK) && TwohSoulEnergy.get(player) == SOULS,
                "Replacing the selected block still allowed an erase or debit");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void o43RemovedObjectIsRejectedWithoutRetargeting(GameTestHelper helper) {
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
        var write = openWrite(helper, runtime, player, CrosshairKind.ENTITY, null, "erase", null);
        original.discard();
        replacement.setPos(target);
        replacement.setNoGravity(true);
        helper.assertTrue(level.addFreshEntity(replacement), "The replacement object did not spawn");
        player.sendToServer(write);
        result(helper, player, ResultCode.TARGET_LOST);
        assertSkipped(helper, player, Code.TARGET_LOST);
        helper.assertTrue(replacement.isAlive() && TwohSoulEnergy.get(player) == SOULS,
                "Losing the selected entity still allowed an erase or debit");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void blockPropertiesAndTheirUndoReachAsFarAsTheCrosshair(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var original = level.getBlockState(target);
        var player = new RecordingPlayer(helper, () -> level.setBlockAndUpdate(target, original));
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        placeEye(stand, blockEye(stand, target, 4.4), -90);
        var write = openWrite(helper, runtime, player, CrosshairKind.BLOCK, target, "block_fireproof", null);
        quote(helper, player, write);
        player.sendToServer(write);
        result(helper, player, ResultCode.SUCCESS);
        helper.assertTrue(BlockOverwrites.fireproof(level, target), "The block 4.4 blocks away was not written");

        var row = BlockOverwrites.restorable(player, target).getFirst();
        var lock = OverwriteTargetLock.capture(level, player, stand);
        var undo = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR, 0, "", "",
                false, row.id());
        placeEye(stand, blockEye(stand, target, 4.6), -90);
        var bound = TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR, lock);
        helper.assertValueEqual(TwohOverwriteWrites.write(player, bound, CROSSHAIR, undo).code(), ResultCode.OUT_OF_REACH,
                "Undoing 4.6 blocks away");
        placeEye(stand, blockEye(stand, target, 4.4), -90);
        helper.assertValueEqual(TwohOverwriteWrites.write(player, bound, CROSSHAIR, undo).code(), ResultCode.SUCCESS,
                "Undoing 4.4 blocks away");
        helper.assertTrue(!BlockOverwrites.fireproof(level, target), "The block kept its property");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void anUndoFromTooFarAwaySaysThatAndNotThatItIsDone(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var original = level.getBlockState(target);
        var player = new RecordingPlayer(helper, () -> level.setBlockAndUpdate(target, original));
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        Vec3 near = blockEye(stand, target);
        placeEye(stand, near, -90);
        player.sendToServer(openWrite(helper, runtime, player, CrosshairKind.BLOCK, target, "block_fireproof", null));
        result(helper, player, ResultCode.SUCCESS);

        helper.assertTrue(runtime.openPage(player), "The page did not open again");
        var page = player.last(OverwritePagePayload.class);
        var written = page.crosshair().snapshot().states();
        helper.assertTrue(written.size() == 1, "The page tells of " + written);
        var undo = new OverwriteClientPayloads.Arm(page.nonce(), CROSSHAIR,
                TwohBlockUndoGameTests.operation("restore_truth", written.getFirst().index()), -1);
        placeEye(stand, near.add(-10, 0, 0), -90);
        player.sendToServer(undo);
        result(helper, player, ResultCode.OUT_OF_REACH);
        helper.assertTrue(BlockOverwrites.fireproof(level, target), "The stone was undone from too far away");

        placeEye(stand, near, -90);
        player.sendToServer(undo);
        result(helper, player, ResultCode.SUCCESS);
        helper.assertFalse(BlockOverwrites.fireproof(level, target), "The stone kept what was undone");
        player.sendToServer(undo);
        result(helper, player, ResultCode.ALREADY_EXISTS);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void objectsAreHeldAsFarAsTheCrosshairReaches(GameTestHelper helper) {
        var level = helper.getLevel();
        var boat = Objects.requireNonNull(EntityType.BOAT.create(level));
        var player = new RecordingPlayer(helper, boat::discard);
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        Vec3 eye = helper.absoluteVec(new Vec3(3.5, 12.2, 1.5));
        boat.setNoGravity(true);
        boat.setPos(eye.add(stand.getBbWidth() / 2 + 4.2 + boat.getBbWidth() / 2, -0.3, 0));
        helper.assertTrue(level.addFreshEntity(boat), "The boat did not spawn");
        placeEye(stand, eye, -90);
        var write = openWrite(helper, runtime, player, CrosshairKind.ENTITY, null, "proj_stasis", null);
        quote(helper, player, write);
        player.sendToServer(write);
        result(helper, player, ResultCode.SUCCESS);
        helper.assertTrue(TwohProjectileStasis.state(boat) != null, "The boat 4.2 blocks away was not held");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_object_overwrite")
    public static void aWallBeforeTheChosenObjectStopsTheWrite(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        var wall = BlockPos.betweenClosedStream(target.offset(-1, -1, -1), target.offset(-1, 1, 1))
                .map(BlockPos::immutable).toList();
        var original = level.getBlockState(target);
        var player = new RecordingPlayer(helper, () -> level.setBlockAndUpdate(target, original));
        var runtime = new TwohOverwriteRuntime();
        StandEntity stand = summon(helper, player);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        placeEye(stand, blockEye(stand, target, 4), -90);
        var write = openWrite(helper, runtime, player, CrosshairKind.BLOCK, target, "erase", null);
        long cost = quote(helper, player, write);
        try {
            wall.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.OBSIDIAN.defaultBlockState()));
            player.sendToServer(write);
            result(helper, player, ResultCode.OUT_OF_REACH);
            helper.assertTrue(level.getBlockState(target).is(Blocks.STONE) && TwohSoulEnergy.get(player) == SOULS,
                    "The block behind the wall was erased or paid for");
        } finally {
            wall.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        }
        player.sendToServer(write);
        result(helper, player, ResultCode.SUCCESS);
        helper.assertTrue(level.isEmptyBlock(target) && TwohSoulEnergy.get(player) == SOULS - cost,
                "The same press with a clear line did not erase the block once");
        helper.succeed();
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
        return blockEye(stand, target, 1.7);
    }

    /** The eye of a Stand whose box ends {@code gap} blocks west of the target. */
    private static Vec3 blockEye(StandEntity stand, BlockPos target, double gap) {
        return Vec3.atCenterOf(target).add(-0.5 - gap - stand.getBbWidth() / 2, -0.3, 0);
    }

    private static void placeEye(StandEntity stand, Vec3 eye, float yaw) {
        stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
        stand.setXRot(0);
        stand.setYRot(yaw);
        stand.setYHeadRot(yaw);
    }

    private static OverwriteClientPayloads.Arm openWrite(GameTestHelper helper, TwohOverwriteRuntime runtime, RecordingPlayer player,
            CrosshairKind kind, BlockPos position, String name, ResultRef form) {
        helper.assertTrue(runtime.openPage(player), "The overwrite page did not open");
        var page = player.last(OverwritePagePayload.class);
        helper.assertTrue(page != null && page.crosshair() != null && page.crosshair().present()
                        && page.crosshair().kind() == kind && Objects.equals(page.crosshair().position(), position),
                "The real page did not expose the expected crosshair row: " + page);
        int operation = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(name));
        helper.assertTrue(operation >= 0, name + " is missing from the live catalogue");
        var choice = new Operation(operation, TargetMode.CROSSHAIR, 0, -1, -1, false, form, -1);
        return new OverwriteClientPayloads.Arm(page.nonce(), CROSSHAIR, choice, -1);
    }

    private static long quote(GameTestHelper helper, RecordingPlayer player, OverwriteClientPayloads.Arm write) {
        var selection = new OverwriteQuotes.Selection(write.target(), write.operation());
        player.sendToServer(new OverwriteQuotes.Request(write.nonce(), 1, List.of(selection)));
        var reply = player.last(OverwriteQuotes.Reply.class);
        helper.assertTrue(reply != null && reply.quotes().size() == 1, "The crosshair preview did not reply: " + reply);
        var quote = reply.quotes().getFirst();
        helper.assertTrue(quote.selection().equals(selection) && quote.status() == Code.OK && quote.souls() > 0,
                "The crosshair preview must quote a positive soul cost for the selected row: " + quote);
        return quote.souls();
    }

    private static void assertSkipped(GameTestHelper helper, RecordingPlayer player, Code code) {
        var armed = player.last(OverwriteArmedPayload.class);
        helper.assertTrue(armed != null && armed.skipped().equals(List.of(new ArmSkip(CROSSHAIR, code))),
                "Expected " + code + " feedback for the skipped row: " + armed);
    }

    private static ChargeResult result(GameTestHelper helper, RecordingPlayer player, ResultCode code) {
        var end = player.last(OverwriteChargeV2Payload.class);
        helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.requiredTicks() == 0 && end.results().size() == 1
                        && end.results().getFirst().code() == code
                        && end.results().getFirst().target().target().equals(CROSSHAIR),
                "Expected one immediate " + code + " result for the selected crosshair row: " + end);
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
                            || custom.payload() instanceof OverwriteCreatablePayload
                            || custom.payload() instanceof OverwriteQuotes.Reply)) {
                        payloads.add(custom.payload());
                    }
                }
            };
            NetworkRegistry.configureMockConnection(transport);
            NetworkRegistry.onMinecraftRegister(transport, Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id()));
            setPos(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
            helper.testInfo.addListener(this);
        }

        <T extends CustomPacketPayload> T last(Class<T> type) {
            return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
        }

        void sendToServer(CustomPacketPayload payload) {
            NetworkRegistry.handleModdedPayload(connection, new ServerboundCustomPayloadPacket(payload));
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
