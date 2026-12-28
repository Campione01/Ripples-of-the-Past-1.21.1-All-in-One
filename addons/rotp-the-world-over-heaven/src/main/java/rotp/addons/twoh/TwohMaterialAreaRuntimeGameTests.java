package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohMaterialAreaRuntimeGameTests {
    private TwohMaterialAreaRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_material_form_shape")
    public static void materialCubeIncludesLandVetoCellsByDefault(GameTestHelper helper) {
        checkMaterialCube(helper, false);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_material_form_shape")
    public static void materialCubeClampsItsSideAndBillsOnlyItsPermittedCells(GameTestHelper helper) {
        var previous = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        try {
            TwohConfig.RESPECT_LAND_PROTECTION.set(true);
            checkMaterialCube(helper, true);
        } finally {
            TwohConfig.RESPECT_LAND_PROTECTION.set(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_material_form_once")
    public static void aCubeAsksForEachOfItsPlacesOnce(GameTestHelper helper) {
        var scene = new TwohErasedUndoGameTests.Scene(helper);
        var player = scene.author.player;
        TwohOwnedItems.add(player, Items.STONE);
        var once = new HashMap<BlockPos, Integer>();
        for (var cell : BlockPos.betweenClosed(scene.pos.offset(-1, -1, -1), scene.pos.offset(1, 1, 1))) {
            // An empty place lets him see the middle one.
            if (cell.equals(scene.pos.west())) continue;
            once.put(cell.immutable(), 1);
            scene.level.setBlockAndUpdate(cell, Blocks.DIRT.defaultBlockState());
        }
        Map<BlockPos, Integer> broken = new HashMap<>();
        Map<BlockPos, Integer> placed = new HashMap<>();
        Consumer<BlockEvent.BreakEvent> breaking = event -> {
            if (event.getPlayer() == player) broken.merge(event.getPos().immutable(), 1, Integer::sum);
        };
        Consumer<BlockEvent.EntityPlaceEvent> placing = event -> {
            if (event.getEntity() == player) placed.merge(event.getPos().immutable(), 1, Integer::sum);
        };
        var probe = TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE);
        var land = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        TwohConfig.ERASE_PROTECTION_PROBE.set(EraseProbe.Mode.BREAK_EVENT);
        TwohConfig.RESPECT_LAND_PROTECTION.set(true);
        NeoForge.EVENT_BUS.addListener(breaking);
        NeoForge.EVENT_BUS.addListener(placing);
        try {
            scene.write(TwohErasedUndoGameTests.cube());
        } finally {
            NeoForge.EVENT_BUS.unregister(breaking);
            NeoForge.EVENT_BUS.unregister(placing);
            TwohConfig.ERASE_PROTECTION_PROBE.set(probe);
            TwohConfig.RESPECT_LAND_PROTECTION.set(land);
        }
        helper.assertValueEqual(scene.count(Blocks.STONE), once.size(), "The blocks reshaped");
        helper.assertValueEqual(broken, once, "How often each place was asked whether it may be broken");
        helper.assertValueEqual(placed, once, "How often each place was asked whether it may be built on");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_material_form_half")
    public static void aCubeThatBreaksOffHalfWayLeavesAllAsItWas(GameTestHelper helper) {
        var scene = new TwohErasedUndoGameTests.Scene(helper);
        var player = scene.author.player;
        var level = scene.level;
        TwohOwnedItems.add(player, Items.STONE);
        var chest = scene.pos.north();
        var being = scene.pos.above();
        // The farthest place, so it is written last.
        var broken = scene.pos.offset(1, 1, 1);
        var pig = scene.living(EntityType.PIG);
        pig.moveTo(Vec3.atBottomCenterOf(being));
        var hay = ConversionService.convert(player, pig, ConversionResult.block(Blocks.HAY_BLOCK.defaultBlockState()), 120, null, () -> true);
        var before = new HashMap<BlockPos, BlockState>();
        for (var cell : BlockPos.betweenClosed(scene.pos.offset(-1, -1, -1), scene.pos.offset(1, 1, 1))) {
            // An empty place lets him see the middle one.
            if (cell.equals(scene.pos.west())) continue;
            if (!cell.equals(being)) {
                level.setBlockAndUpdate(cell, (cell.equals(chest) || cell.equals(broken) ? Blocks.CHEST : Blocks.DIRT).defaultBlockState());
            }
            before.put(cell.immutable(), level.getBlockState(cell));
        }
        helper.assertTrue(hay.success() && before.get(being).is(Blocks.HAY_BLOCK), "The fixture could not make the pig a block");
        scene.fill(chest);
        int[] reshaped = {0};
        level.setBlockEntity(new ChestBlockEntity(broken, before.get(broken)) {
            @Override
            public ItemStack getItem(int slot) {
                if (level.getBlockState(scene.pos).is(Blocks.STONE)) {
                    reshaped[0] = scene.count(Blocks.STONE);
                    throw new IllegalStateException("A chest of another mod breaks off");
                }
                return super.getItem(slot);
            }
        });
        long souls = TwohSoulEnergy.get(player);

        var page = scene.author.openBook(helper);
        scene.author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.CROSSHAIR, -1),
                TwohErasedUndoGameTests.cube(), -1));
        helper.assertValueEqual(reshaped[0], before.size() - 1, "The places that were stone when it broke off");
        helper.assertValueEqual(scene.author.last(OverwriteChargeV2Payload.class).results().stream().map(ChargeResult::code).toList(),
                List.of(ResultCode.REFUSED), "What he is told");
        before.forEach((cell, state) -> helper.assertValueEqual(level.getBlockState(cell), state, "The block at " + cell));
        scene.assertFull(chest);
        helper.assertValueEqual(ConversionService.recordsFor(player).stream().map(ConversionService.RecordView::id).toList(),
                List.of(hay.recordId()), "The writes on the pig");
        helper.assertTrue(OwnWrites.rows(player).stream().noneMatch(row -> row.kind() == OwnWrites.Kind.COVERED),
                "The write is still on his list");
        helper.assertValueEqual(TwohSoulEnergy.get(player), souls, "His souls");
        helper.succeed();
    }

    private static void checkMaterialCube(GameTestHelper helper, boolean protectedLand) {
        var receipts = new ArrayList<OverwriteChargeV2Payload>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload receipt) receipts.add(receipt);
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        var level = helper.getLevel();
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        TwohOwnedItems.add(owner, Items.STONE);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "Could not summon for the area form");
        var stand = power.getSummonedStandEntity();
        stand.setManuallyControlled(true);
        var anchor = helper.absolutePos(BlockPos.ZERO).offset(6, 12, 0);
        var line = List.of(anchor, anchor.east(), anchor.east(2), anchor.east(3));
        var denied = anchor.north();
        var cells = List.of(anchor, anchor.east(), anchor.east(2), anchor.east(3), denied);
        var before = cells.stream().map(level::getBlockState).toList();
        var eye = Vec3.atCenterOf(anchor).add(-0.5 - 1.7 - stand.getBbWidth() / 2, -0.3, 0);
        stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
        stand.setXRot(0);
        stand.setYRot(-90);
        stand.setYHeadRot(-90);
        int[] probes = {0};
        Consumer<BlockEvent.EntityPlaceEvent> veto = event -> {
            if (event.getEntity() == owner) {
                probes[0]++;
                if (event.getPos().equals(denied)) event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            cells.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState()));
            TwohSoulEnergy.set(owner, 5_000);
            var lock = OverwriteTargetLock.capture(level, owner, stand);
            helper.assertTrue(lock != null && anchor.equals(lock.selection().position()), "Could not lock the area form anchor");
            var bound = TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR, lock);
            var target = new TargetRef(TargetKind.CROSSHAIR, -1);
            var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR, 0, "cube3", "",
                    false, null, new TwohOverwriteOrder.ResultSelection(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("stone"), 1));
            if (restricted) {
                helper.assertValueEqual(TwohOverwriteChecks.check(owner, bound, order).code(),
                        Code.CORPSE_SPINE_AND_THREE_REQUIRED, "A starter cannot quote a cube as a single-cell form");
                helper.assertValueEqual(TwohOverwriteWrites.write(owner, bound, target, order).code(),
                        ResultCode.CORPSE_SPINE_AND_THREE_REQUIRED, "A starter cannot write a cube");
                helper.assertTrue(cells.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.DIRT))
                                && TwohSoulEnergy.get(owner) == 5_000, "The refused area must leave every cell and balance intact");
                giveSpineAndThree(owner);
                assertAreaWrite(helper, owner, bound, target, order, line, denied, 2, protectedLand, receipts);
                cells.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState()));
                giveParts(owner, Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"),
                        TwohCorpseLimits.part("left_arm"), TwohCorpseLimits.part("head"), CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE), 40);
                assertAreaWrite(helper, owner, bound, target, order, line, denied, 3, protectedLand, receipts);
                cells.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState()));
                giveParts(owner, CorpsePower.allPartIds(), 60);
            }
            assertAreaWrite(helper, owner, bound, target, order, line, denied, 4, protectedLand, receipts);
            helper.assertTrue((probes[0] > 0) == protectedLand, "Area placement probes must be opt-in");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
            for (int index = 0; index < cells.size(); index++) level.setBlockAndUpdate(cells.get(index), before.get(index));
        }
    }

    private static void assertAreaWrite(GameTestHelper helper, ServerPlayer owner, TwohOverwriteRuntime.Bound bound,
            TargetRef target, TwohOverwriteOrder order, List<BlockPos> line, BlockPos denied, int lineCount, boolean protectedLand,
            List<OverwriteChargeV2Payload> receipts) {
        long before = TwohSoulEnergy.get(owner);
        int changed = lineCount + (protectedLand ? 0 : 1);
        long cost = ItemCreation.price(owner, Items.STONE, changed, TwohItemScarcity.value(owner.server, Items.STONE));
        int beforeReceipts = receipts.size();
        var result = TwohOverwriteWrites.write(owner, bound, target, order);
        helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "The unlocked cube must write immediately");
        helper.assertTrue(receipts.size() == beforeReceipts + 1 && receipts.getLast().phase() == ChargePhase.END
                        && receipts.getLast().cost() == cost, "The write must quote only permitted cells in its immediate receipt");
        for (int index = 0; index < line.size(); index++) {
            helper.assertTrue(helper.getLevel().getBlockState(line.get(index)).is(index < lineCount ? Blocks.STONE : Blocks.DIRT),
                    "The cube reached the wrong cell: " + line.get(index));
        }
        helper.assertTrue(helper.getLevel().getBlockState(denied).is(protectedLand ? Blocks.DIRT : Blocks.STONE),
                "A simulated place veto must exclude its cell only on opted-in servers");
        helper.assertValueEqual(TwohSoulEnergy.get(owner), before - cost, "Debit counts only permitted cells actually written");
    }

    static void giveSpineAndThree(ServerPlayer player) {
        giveParts(player, Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"),
                TwohCorpseLimits.part("left_arm")), 20);
    }

    public static void giveFullCorpse(ServerPlayer player) {
        giveParts(player, CorpsePower.allPartIds(), 20);
    }

    @SuppressWarnings("unchecked")
    static void giveParts(ServerPlayer player, Set<ResourceLocation> parts, int tick) {
        var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
        var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
        player.setData(attachment, parts);
        player.tickCount = tick;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }
}
