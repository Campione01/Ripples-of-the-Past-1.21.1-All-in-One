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

    @GameTest(template = "empty", batch = "twoh_block_object_form")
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
        if (!restricted) {
            var gates = TwohCorpseLimits.forParts(formId, parts).gates();
            var object = TwohCorpseLimits.formParams(FormTarget.BLOCK, FormTarget.OBJECT, false, 0, 1);
            var living = TwohCorpseLimits.formParams(FormTarget.BLOCK, FormTarget.ENTITY, false, 0, 1);
            helper.assertTrue(!gates.containsKey(object.variant()) && gates.get(living.variant()).available(),
                    "The spine and three parts unlock living results from blocks");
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
        if (restricted) {
            var starter = quote(helper, player, payloads, page.nonce(), selections, 1);
            helper.assertTrue(starter.getFirst().status() == Code.NOT_OWNED && starter.get(1).status() == Code.NOT_OWNED
                            && starter.getLast().status() == Code.CORPSE_SPINE_AND_THREE_REQUIRED,
                    "The starter material form cannot produce a free-standing entity: " + starter);
            dispatch(player, new OverwriteClientPayloads.Arm(page.nonce(), CROSSHAIR, minecart.operation(), -1));
            assertResult(helper, payloads, ResultCode.NOT_OWNED);
            scene.assertUnchanged(player, "starter object form refusal");
            TwohMaterialAreaRuntimeGameTests.giveSpineAndThree(player);
            helper.assertValueEqual(CorpsePower.partIds(player), parts, "H1-D10 published D4C parts");
        }
        var quotes = quote(helper, player, payloads, page.nonce(), selections, 2);
        var cartQuote = quotes.getFirst();
        helper.assertTrue(cartQuote.status() == Code.OK && cartQuote.souls() > 0,
                "H1-D10 a reachable stone block must quote a positive cost for a minecart: " + cartQuote);
        helper.assertTrue(quotes.get(1).status() == Code.OK && quotes.get(1).souls() > 0,
                "H1-D10 a reachable stone block must also quote a chest minecart: " + quotes.get(1));
        helper.assertValueEqual(quotes.getLast().status(), Code.OK, "Spine and three parts unlocked the block-to-wolf quote");

        dispatch(player, new OverwriteClientPayloads.Arm(SessionNonce.from(UUID.randomUUID()), CROSSHAIR, minecart.operation(), -1));
        scene.assertUnchanged(player, "quote and forged nonce");

        var inscription = new OverwriteClientPayloads.Arm(page.nonce(), CROSSHAIR, minecart.operation(), -1);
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
            dispatch(player, inscription);
            helper.assertValueEqual(joins[0], 1, "H1-D10 native minecart spawn attempts");
            assertResult(helper, payloads, ResultCode.REFUSED);
            scene.assertUnchanged(player, "vetoed spawn");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }

        dispatch(player, inscription);
        assertResult(helper, payloads, ResultCode.SUCCESS);
        var output = scene.outputs();
        helper.assertTrue(scene.level.isEmptyBlock(scene.target) && output.size() == 1
                        && output.getFirst().getType() == EntityType.MINECART
                        && output.getFirst().position().distanceToSqr(Vec3.atBottomCenterOf(scene.target)) < 1.0E-8,
                "H1-D10 one minecart must replace the original block at its bottom center: " + output);
        helper.assertValueEqual(TwohSoulEnergy.get(player), SOULS - cartQuote.souls(), "H1-D10 the quoted cost is paid once");
        helper.succeed();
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

    private static List<OverwriteQuotes.Quote> quote(GameTestHelper helper, TwohMockPlayer player,
            List<CustomPacketPayload> payloads, SessionNonce nonce, List<OverwriteQuotes.Selection> selections, int request) {
        dispatch(player, new OverwriteQuotes.Request(nonce, request, selections));
        var reply = last(payloads, OverwriteQuotes.Reply.class);
        helper.assertTrue(reply != null && reply.nonce().equals(nonce) && reply.requestId() == request
                        && reply.quotes().stream().map(OverwriteQuotes.Quote::selection).toList().equals(selections),
                "H1-D10 the server did not answer the matching FORM quote request: " + reply);
        return reply.quotes();
    }

    private static void assertResult(GameTestHelper helper, List<CustomPacketPayload> payloads, ResultCode expected) {
        var end = last(payloads, OverwriteChargeV2Payload.class);
        helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.requiredTicks() == 0 && end.results().size() == 1
                        && end.results().getFirst().target().target().equals(CROSSHAIR)
                        && end.results().getFirst().code() == expected,
                "H1-D10 expected an immediate " + expected + " result: " + end);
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
