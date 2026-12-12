package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The Truth Page accepts starter forms through the same payload and quote as the form picker. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohFormInscriptionGameTests {
    private static final long SOULS = 100_000;
    private static final Set<ResourceLocation> ALL_PARTS = Set.of(
            TwohCorpseLimits.part("ears"), TwohCorpseLimits.part("left_eye"), TwohCorpseLimits.part("head"),
            TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("left_arm"), TwohCorpseLimits.part("right_arm"),
            TwohCorpseLimits.part("legs"), TwohCorpseLimits.part("thorax"), TwohCorpseLimits.part("spine"),
            TwohCorpseLimits.part("right_eye"));

    private TwohFormInscriptionGameTests() {}

    @GameTest(template = "empty", batch = "twoh_form_inscription", timeoutTicks = 100)
    public static void frontOwnedItemIsCreatedImmediately(GameTestHelper helper) {
        var scene = new Scene(helper);
        helper.assertTrue(TwohOwnedItems.add(scene.player, Items.IRON_INGOT),
                "US2-D06 could not record the iron ingot as once held");
        var page = scene.open();
        // the picker's inscription: shape index 0 (single, the shape list is offered), one item
        var target = new TargetRef(TargetKind.CROSSHAIR_FRONT, -1);
        var result = new ResultRef(FormKind.ITEM, BuiltInRegistries.ITEM.getId(Items.IRON_INGOT), 1);
        var operation = formOperation(scene, TargetMode.CROSSHAIR_FRONT, result);
        scene.write(page, target, operation, 1);
        var front = scene.block.west();
        var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(front),
                item -> item.getItem().is(Items.IRON_INGOT));
        try {
            helper.assertTrue(items.size() == 1 && items.getFirst().getItem().getCount() == 1
                            && helper.getLevel().getBlockState(scene.block).is(Blocks.STONE),
                    "The owned ingot must appear at the front cell without consuming the source block");
        } finally {
            items.forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_form_inscription", timeoutTicks = 100)
    public static void starterSingleBlockFormUsesPreviouslyOwnedCommonMaterial(GameTestHelper helper) {
        var scene = new Scene(helper);
        var page = scene.open();
        var target = new TargetRef(TargetKind.CROSSHAIR, -1);
        var stone = formOperation(scene, TargetMode.CROSSHAIR,
                new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.COBBLESTONE), 1));
        helper.assertValueEqual(scene.quote(page, target, stone, 1).status(), Code.NOT_OWNED,
                "The starter cannot make a block it has never owned");
        helper.assertTrue(TwohOwnedItems.add(scene.player, Items.COBBLESTONE), "Could not record cobblestone ownership");
        var front = new TargetRef(TargetKind.CROSSHAIR_FRONT, -1);
        TwohOwnedItems.add(scene.player, Items.DIRT);
        var fromNothing = formOperation(scene, TargetMode.CROSSHAIR_FRONT,
                new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.DIRT), 1));
        if (TwohCorpseLimits.restrictionsEnabled()) {
            TwohOwnedItems.add(scene.player, Items.ANCIENT_DEBRIS);
            var rare = formOperation(scene, TargetMode.CROSSHAIR,
                    new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.ANCIENT_DEBRIS), 1));
            helper.assertValueEqual(scene.quote(page, target, rare, 2).status(), Code.TOO_RARE,
                    "A scarce material must stay locked even after owning it");
            var itemless = formOperation(scene, TargetMode.CROSSHAIR,
                    new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.WATER), 1));
            helper.assertValueEqual(scene.quote(page, target, itemless, 3).status(), Code.NOT_OWNED,
                    "Itemless matter cannot bypass the starter ownership rule");
            helper.assertValueEqual(scene.quote(page, front, fromNothing, 4).status(), Code.CORPSE_ALL_NINE_REQUIRED,
                    "Starting with air and creating a block needs all ten parts");
        }
        helper.assertTrue(CorpsePower.partIds(scene.player).isEmpty(), "The single block fixture must have no corpse parts");
        scene.write(page, target, stone, 5);
        var level = helper.getLevel();
        helper.assertTrue(level.getBlockState(scene.block).is(Blocks.COBBLESTONE)
                        && level.getBlockState(scene.block.east()).is(Blocks.STONE),
                "The starter block form must change the selected block and leave its neighbor alone");
        if (TwohCorpseLimits.restrictionsEnabled()) scene.publishAllParts();
        scene.write(scene.open(), front, fromNothing, 6);
        helper.assertTrue(level.getBlockState(scene.block.west()).is(Blocks.DIRT),
                "All ten parts must make the front block creation route usable");
        helper.succeed();
    }

    private static Operation formOperation(Scene scene, TargetMode mode, ResultRef result) {
        return new Operation(scene.form(), mode, 0, 0, -1, false, result, -1);
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final List<CustomPacketPayload> payloads = new ArrayList<>();
        private final TwohMockPlayer player;
        private final BlockPos block;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            var level = helper.getLevel();
            block = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
            BlockState original = level.getBlockState(block);
            BlockState front = level.getBlockState(block.west());
            BlockState adjacent = level.getBlockState(block.east());
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    payloads.add(custom.payload());
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            NetworkRegistry.onMinecraftRegister(player.connection.getConnection(),
                    Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id()));
            player.setPos(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
            var power = PowerClass.STAND.attachGet(player);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "US2-D06 could not summon TWOH");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "US2-D06 TWOH has no summoned entity");
            stand.setManuallyControlled(true);
            TwohSoulEnergy.set(player, SOULS);
            SilentBlocks.set(level, block, Blocks.STONE.defaultBlockState());
            SilentBlocks.set(level, block.west(), Blocks.AIR.defaultBlockState());
            SilentBlocks.set(level, block.east(), Blocks.STONE.defaultBlockState());
            Vec3 eye = Vec3.atCenterOf(block).add(-0.5 - 1.7 - stand.getBbWidth() / 2, -0.3, 0);
            stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
            stand.setXRot(0);
            stand.setYRot(-90);
            stand.setYHeadRot(-90);
            helper.testInfo.addListener(new net.minecraft.gametest.framework.GameTestListener() {
                private void restore() {
                    SilentBlocks.set(level, block, original);
                    SilentBlocks.set(level, block.west(), front);
                    SilentBlocks.set(level, block.east(), adjacent);
                }

                @Override public void testStructureLoaded(net.minecraft.gametest.framework.GameTestInfo test) {}
                @Override public void testPassed(net.minecraft.gametest.framework.GameTestInfo test,
                        net.minecraft.gametest.framework.GameTestRunner runner) { restore(); }
                @Override public void testFailed(net.minecraft.gametest.framework.GameTestInfo test,
                        net.minecraft.gametest.framework.GameTestRunner runner) { restore(); }
                @Override public void testAddedForRerun(net.minecraft.gametest.framework.GameTestInfo test,
                        net.minecraft.gametest.framework.GameTestInfo rerun,
                        net.minecraft.gametest.framework.GameTestRunner runner) {}
            });
        }

        @SuppressWarnings("unchecked")
        private void publishAllParts() {
            var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
            var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
            helper.assertTrue(attachment != null, "US2-D06 the D4C absorbed corpse attachment is unavailable");
            player.setData(attachment, ALL_PARTS);
            player.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            helper.assertValueEqual(CorpsePower.partIds(player), ALL_PARTS, "US2-D06 published parts");
        }

        OverwritePagePayload open() {
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "US2-D06 the Truth Page did not open");
            var page = last(OverwritePagePayload.class);
            helper.assertTrue(page != null && page.crosshair() != null && page.crosshair().present()
                            && page.crosshair().kind() == CrosshairKind.BLOCK && block.equals(page.crosshair().position()),
                    "US2-D06 the page did not lock the looked-at stone: " + page);
            return page;
        }

        int form() {
            int index = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("form"));
            helper.assertTrue(index >= 0, "US2-D06 form is missing from the live catalogue");
            return index;
        }

        void dispatch(CustomPacketPayload payload) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
        }

        OverwriteQuotes.Quote quote(OverwritePagePayload page, TargetRef target, Operation operation, int request) {
            var selection = new OverwriteQuotes.Selection(target, operation);
            dispatch(new OverwriteQuotes.Request(page.nonce(), request, List.of(selection)));
            var reply = last(OverwriteQuotes.Reply.class);
            helper.assertTrue(reply != null && reply.requestId() == request && reply.quotes().size() == 1
                            && reply.quotes().getFirst().selection().equals(selection), "Missing form quote: " + reply);
            return reply.quotes().getFirst();
        }

        void write(OverwritePagePayload page, TargetRef target, Operation operation, int request) {
            var quote = quote(page, target, operation, request);
            helper.assertTrue(quote.status() == Code.OK && quote.souls() > 0, "Missing payable form quote: " + quote);
            long before = TwohSoulEnergy.get(player);
            dispatch(new Arm(page.nonce(), target, operation, -1));
            var result = last(OverwriteChargeV2Payload.class);
            helper.assertTrue(result != null && result.phase() == ChargePhase.END && result.requiredTicks() == 0
                            && result.results().size() == 1 && result.results().getFirst().target().target().equals(target)
                            && result.results().getFirst().code() == ResultCode.SUCCESS
                            && TwohSoulEnergy.get(player) == before - quote.souls(),
                    "The form must apply through the Truth Page immediately at the displayed price: " + result);
        }

        private <T extends CustomPacketPayload> T last(Class<T> type) {
            return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
        }
    }
}
