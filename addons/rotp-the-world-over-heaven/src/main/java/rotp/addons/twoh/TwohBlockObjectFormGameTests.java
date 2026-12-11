package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBlockObjectFormGameTests {
    private static final TargetRef CROSSHAIR = new TargetRef(TargetKind.CROSSHAIR, -1);
    private static final long SOULS = 1000;

    private TwohBlockObjectFormGameTests() {}

    @GameTest(template = "empty", batch = "twoh_block_object_form", timeoutTicks = 400)
    public static void h1d10TruthPageChangesLockedBlockIntoOneMinecart(GameTestHelper helper) {
        var scene = new Scene(helper);
        var payloads = new ArrayList<CustomPacketPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                payloads.add(custom.payload());
            }
        });
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection, Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id()));
        helper.assertTrue(player.connection.hasChannel(OverwriteQuotes.Reply.TYPE), "H1-D10 quote reply channel is unavailable");

        player.setPos(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
        var power = PowerClass.STAND.attachGet(player);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "H1-D10 could not summon TWOH");
        var stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null, "H1-D10 TWOH has no summoned entity");
        stand.setManuallyControlled(true);
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        var formId = TheWorldOverHeavenAddon.id("form");
        var parts = Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("left_arm"));
        if (restricted) {
            TwohMaterialAreaRuntimeGameTests.giveSpineAndThree(player);
            helper.assertValueEqual(CorpsePower.partIds(player), parts, "H1-D10 published D4C parts");
        } else {
            var gates = TwohCorpseLimits.forParts(formId, parts).gates();
            var object = TwohCorpseLimits.formParams(FormTarget.BLOCK, FormTarget.OBJECT, false, 0, 1);
            var living = TwohCorpseLimits.formParams(FormTarget.BLOCK, FormTarget.ENTITY, false, 0, 1);
            helper.assertTrue(gates.get(object.variant()).available() && !gates.get(living.variant()).available()
                            && gates.get(living.variant()).requirement().allNine(),
                    "H1-D10 spine plus three must allow a block to become an object and require all ten for a living form");
        }

        TwohSoulEnergy.set(player, SOULS);
        scene.level.setBlockAndUpdate(scene.target, Blocks.STONE.defaultBlockState());
        aim(stand, scene.target);
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(player), "H1-D10 could not open the Truth Page");
        var page = last(payloads, OverwritePagePayload.class);
        helper.assertTrue(page != null && page.crosshair() != null && page.crosshair().present()
                        && page.crosshair().kind() == CrosshairKind.BLOCK && scene.target.equals(page.crosshair().position()),
                "H1-D10 Truth Page did not lock the looked-at stone block");

        int operation = OverwriteDefinitions.current().indexOf(formId);
        helper.assertTrue(operation >= 0, "H1-D10 FORM is missing from the live catalogue");
        var minecart = new OverwriteQuotes.Selection(CROSSHAIR, form(operation, EntityType.MINECART));
        var chestMinecart = new OverwriteQuotes.Selection(CROSSHAIR, form(operation, EntityType.CHEST_MINECART));
        var wolf = new OverwriteQuotes.Selection(CROSSHAIR, form(operation, EntityType.WOLF));
        var selections = List.of(minecart, chestMinecart, wolf);
        dispatch(player, new OverwriteQuotes.Request(page.nonce(), 1, selections));
        var reply = last(payloads, OverwriteQuotes.Reply.class);
        helper.assertTrue(reply != null && reply.nonce().equals(page.nonce()) && reply.requestId() == 1
                        && reply.quotes().stream().map(OverwriteQuotes.Quote::selection).toList().equals(selections),
                "H1-D10 the server did not answer the matching FORM quote request: " + reply);
        var cartQuote = reply.quotes().getFirst();
        helper.assertTrue(cartQuote.status() == Code.OK && cartQuote.souls() > 0,
                "H1-D10 a reachable stone block must quote a positive cost for a minecart: " + cartQuote);
        helper.assertTrue(reply.quotes().get(1).status() == Code.OK && reply.quotes().get(1).souls() > 0,
                "H1-D10 a reachable stone block must also quote a chest minecart: " + reply.quotes().get(1));
        if (restricted) {
            helper.assertTrue(reply.quotes().getLast().status() == Code.CORPSE_ALL_NINE_REQUIRED,
                    "H1-D10 a wolf stays locked at spine plus three: " + reply.quotes().getLast());
            dispatch(player, new OverwriteClientPayloads.Arm(page.nonce(), CROSSHAIR, wolf.operation(), -1));
            var denied = last(payloads, OverwriteArmedPayload.class);
            helper.assertTrue(denied != null && denied.assignments().isEmpty()
                            && denied.skipped().equals(List.of(new ArmSkip(CROSSHAIR, Code.CORPSE_ALL_NINE_REQUIRED))),
                    "H1-D10 the server accepted an inscription that bypassed the ten-part gate: " + denied);
        }

        dispatch(player, new OverwriteClientPayloads.Arm(SessionNonce.from(UUID.randomUUID()), CROSSHAIR, minecart.operation(), -1));
        helper.assertTrue(!runtime.startCharge(player), "H1-D10 a forged nonce installed an assignment");
        runtime.releaseCharge(player, true);
        scene.assertUnchanged(player, "Quote and refused inscription");

        var inscription = new OverwriteClientPayloads.Arm(page.nonce(), CROSSHAIR, minecart.operation(), -1);
        dispatch(player, inscription);
        var armed = last(payloads, OverwriteArmedPayload.class);
        helper.assertTrue(armed != null && armed.assignments().size() == 1
                        && armed.assignments().getFirst().target().target().equals(CROSSHAIR)
                        && minecart.operation().result().equals(armed.assignments().getFirst().operation().result()),
                "H1-D10 the minecart inscription did not arm the locked block: " + armed);

        long price = cartQuote.souls();
        beginCharge(helper, runtime, player, payloads, price);
        runtime.releaseCharge(player, true);
        assertResult(helper, payloads, ResultCode.CANCELLED);
        scene.assertUnchanged(player, "Premature release");

        int ticks = beginCharge(helper, runtime, player, payloads, price);
        helper.runAfterDelay(ticks + 1, () -> {
            aim(stand, scene.target);
            helper.assertTrue(runtime.tickCharge(player), "H1-D10 the charge ended before the spawn veto");
            int[] joins = {0};
            Consumer<EntityJoinLevelEvent> veto = event -> {
                if (event.getLevel() == scene.level && event.getEntity().getType() == EntityType.MINECART
                        && scene.bounds.contains(event.getEntity().position())) {
                    joins[0]++;
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(veto);
            try {
                runtime.releaseCharge(player, true);
                helper.assertValueEqual(joins[0], 1, "H1-D10 native minecart spawn attempts");
                assertResult(helper, payloads, ResultCode.REFUSED);
                scene.assertUnchanged(player, "Vetoed spawn");
            } finally {
                NeoForge.EVENT_BUS.unregister(veto);
            }

            dispatch(player, inscription);
            int retryTicks = beginCharge(helper, runtime, player, payloads, price);
            helper.runAfterDelay(retryTicks + 1, () -> {
                aim(stand, scene.target);
                helper.assertTrue(runtime.tickCharge(player), "H1-D10 the retry ended before release");
                runtime.releaseCharge(player, true);
                assertResult(helper, payloads, ResultCode.SUCCESS);
                runtime.releaseCharge(player, true);

                var output = scene.outputs();
                helper.assertTrue(scene.level.isEmptyBlock(scene.target) && output.size() == 1
                                && output.getFirst().getType() == EntityType.MINECART
                                && output.getFirst().position().distanceToSqr(Vec3.atBottomCenterOf(scene.target)) < 1.0E-8,
                        "H1-D10 one minecart must replace the original block at its bottom center: " + output);
                helper.assertValueEqual(TwohSoulEnergy.get(player), SOULS - price, "H1-D10 the quoted cost is paid exactly once");
                helper.succeed();
            });
        });
    }

    private static Operation form(int operation, EntityType<?> entity) {
        int id = BuiltInRegistries.ENTITY_TYPE.getId(entity);
        return new Operation(operation, TargetMode.CROSSHAIR, 0, -1, -1, false, new ResultRef(FormKind.ENTITY, id, 1), -1);
    }

    private static void aim(StandEntity stand, BlockPos target) {
        Vec3 eye = Vec3.atCenterOf(target).add(-0.5 - 1.7 - stand.getBbWidth() / 2, -0.3, 0);
        stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
        stand.setXRot(0);
        stand.setYRot(-90);
        stand.setYHeadRot(-90);
    }

    private static void dispatch(TwohMockPlayer player, CustomPacketPayload payload) {
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
    }

    private static <T extends CustomPacketPayload> T last(List<CustomPacketPayload> payloads, Class<T> type) {
        return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
    }

    private static int beginCharge(GameTestHelper helper, TwohOverwriteRuntime runtime, TwohMockPlayer player,
            List<CustomPacketPayload> payloads, long price) {
        helper.assertTrue(runtime.startCharge(player), "H1-D10 the minecart inscription could not begin charging");
        var start = last(payloads, OverwriteChargeV2Payload.class);
        helper.assertTrue(start != null && start.phase() == ChargePhase.START && start.entries().size() == 1
                        && start.entries().getFirst().target().target().equals(CROSSHAIR)
                        && start.cost() == price && start.requiredTicks() > 0,
                "H1-D10 the charge must carry the matching crosshair quote: " + start);
        return start.requiredTicks();
    }

    private static void assertResult(GameTestHelper helper, List<CustomPacketPayload> payloads, ResultCode expected) {
        var end = last(payloads, OverwriteChargeV2Payload.class);
        helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.results().size() == 1
                        && end.results().getFirst().target().target().equals(CROSSHAIR)
                        && end.results().getFirst().code() == expected,
                "H1-D10 expected " + expected + " on release: " + end);
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos target;
        private final AABB bounds;
        private final BlockState original;
        private final CompoundTag originalBlockEntity;
        private final List<Entity> existing;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
            bounds = new AABB(target).inflate(2);
            original = level.getBlockState(target);
            var blockEntity = level.getBlockEntity(target);
            originalBlockEntity = blockEntity == null ? null : blockEntity.saveWithFullMetadata(level.registryAccess());
            existing = nearby();
            helper.testInfo.addListener(this);
        }

        private List<Entity> nearby() {
            return level.getEntitiesOfClass(Entity.class, bounds, entity -> entity.getType() == EntityType.MINECART
                    || entity.getType() == EntityType.CHEST_MINECART || entity.getType() == EntityType.WOLF
                    || entity instanceof ItemEntity);
        }

        private List<Entity> outputs() {
            return nearby().stream().filter(entity -> !existing.contains(entity)).toList();
        }

        private void assertUnchanged(TwohMockPlayer player, String when) {
            helper.assertTrue(level.getBlockState(target).is(Blocks.STONE) && outputs().isEmpty()
                            && TwohSoulEnergy.get(player) == SOULS,
                    "H1-D10 " + when + " changed the original block, spawned an output, or spent souls");
        }

        private void close() {
            outputs().forEach(Entity::discard);
            SilentBlocks.set(level, target, original);
            if (originalBlockEntity != null) {
                SilentBlocks.loadBlockEntity(level, target, originalBlockEntity);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
