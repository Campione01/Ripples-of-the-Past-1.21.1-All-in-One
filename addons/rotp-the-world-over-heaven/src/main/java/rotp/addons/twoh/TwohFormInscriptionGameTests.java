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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * US2-D06 (TW-MAT-2, TW-MAT-1): a form inscription sent the way the page's picker sends it becomes pending. What the
 * client's request window does after a world with a later clock (the live failure) is the client-side contract's.
 */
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
    public static void us2d06FrontIronIngotInscriptionIsPending(GameTestHelper helper) {
        var scene = new Scene(helper);
        helper.assertTrue(TwohOwnedItems.add(scene.player, Items.IRON_INGOT),
                "US2-D06 could not record the iron ingot as once held");
        var page = scene.open();
        // the picker's inscription: shape index 0 (single, the shape list is offered), one item
        var target = new TargetRef(TargetKind.CROSSHAIR_FRONT, -1);
        var result = new ResultRef(FormKind.ITEM, BuiltInRegistries.ITEM.getId(Items.IRON_INGOT), 1);
        scene.dispatch(new Arm(page.nonce(), target, new Operation(scene.form(), TargetMode.CROSSHAIR_FRONT, 0, 0, -1,
                false, result, -1), -1));
        scene.assertPending(target, result);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_form_inscription", timeoutTicks = 100)
    public static void us2d06SingleStoneBlockInscriptionIsPending(GameTestHelper helper) {
        var scene = new Scene(helper);
        helper.assertTrue(TwohOwnedItems.add(scene.player, Items.GOLD_BLOCK),
                "US2-D06 could not record the gold block as once held");
        var page = scene.open();
        var target = new TargetRef(TargetKind.CROSSHAIR, -1);
        var result = new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.GOLD_BLOCK), 1);
        scene.dispatch(new Arm(page.nonce(), target, new Operation(scene.form(), TargetMode.CROSSHAIR, 0, 0, -1,
                false, result, -1), -1));
        scene.assertPending(target, result);
        helper.succeed();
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
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    payloads.add(custom.payload());
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            player.setPos(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
            var power = PowerClass.STAND.attachGet(player);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "US2-D06 could not summon TWOH");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "US2-D06 TWOH has no summoned entity");
            stand.setManuallyControlled(true);
            if (TwohCorpseLimits.restrictionsEnabled()) publishAllParts();
            TwohSoulEnergy.set(player, SOULS);
            SilentBlocks.set(level, block, Blocks.STONE.defaultBlockState());
            SilentBlocks.set(level, block.west(), Blocks.AIR.defaultBlockState());
            Vec3 eye = Vec3.atCenterOf(block).add(-0.5 - 1.7 - stand.getBbWidth() / 2, -0.3, 0);
            stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
            stand.setXRot(0);
            stand.setYRot(-90);
            stand.setYHeadRot(-90);
            helper.testInfo.addListener(new net.minecraft.gametest.framework.GameTestListener() {
                private void restore() {
                    SilentBlocks.set(level, block, original);
                    SilentBlocks.set(level, block.west(), front);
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

        void assertPending(TargetRef target, ResultRef result) {
            var armed = last(OverwriteArmedPayload.class);
            helper.assertTrue(armed != null && armed.skipped().isEmpty() && armed.assignments().size() == 1
                            && armed.assignments().getFirst().target().target().equals(target)
                            && result.equals(armed.assignments().getFirst().operation().result())
                            && armed.assignments().getFirst().cost() > 0,
                    "US2-D06 the inscription was not pending: " + armed + " assignments="
                            + TwohOverwriteRuntime.state(player).assignments);
        }

        private <T extends CustomPacketPayload> T last(Class<T> type) {
            return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
        }
    }
}
