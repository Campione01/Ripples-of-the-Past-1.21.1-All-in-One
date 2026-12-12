package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohMaterialAreaRuntimeGameTests {
    private TwohMaterialAreaRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_material_form_shape")
    public static void materialCubeClampsItsSideAndBillsOnlyItsPermittedCells(GameTestHelper helper) {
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
        Consumer<BlockEvent.EntityPlaceEvent> veto = event -> {
            if (event.getEntity() == owner && event.getPos().equals(denied)) event.setCanceled(true);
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
                helper.assertValueEqual(TwohOverwriteRuntime.check(owner, bound, order).code(),
                        Code.CORPSE_SPINE_AND_THREE_REQUIRED, "A starter cannot quote a cube as a single-cell form");
                helper.assertValueEqual(TwohOverwriteRuntime.write(owner, bound, target, order).code(),
                        ResultCode.CORPSE_SPINE_AND_THREE_REQUIRED, "A starter cannot write a cube");
                helper.assertTrue(cells.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.DIRT))
                                && TwohSoulEnergy.get(owner) == 5_000, "The refused area must leave every cell and balance intact");
                giveSpineAndThree(owner);
                assertAreaWrite(helper, owner, bound, target, order, line, denied, 2, receipts);
                line.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState()));
                giveParts(owner, Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"),
                        TwohCorpseLimits.part("left_arm"), TwohCorpseLimits.part("head"), CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE), 40);
                assertAreaWrite(helper, owner, bound, target, order, line, denied, 3, receipts);
                line.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState()));
                giveParts(owner, CorpsePower.allPartIds(), 60);
            }
            assertAreaWrite(helper, owner, bound, target, order, line, denied, 4, receipts);
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
            for (int index = 0; index < cells.size(); index++) level.setBlockAndUpdate(cells.get(index), before.get(index));
        }
        helper.succeed();
    }

    private static void assertAreaWrite(GameTestHelper helper, ServerPlayer owner, TwohOverwriteRuntime.Bound bound,
            TargetRef target, TwohOverwriteOrder order, List<BlockPos> line, BlockPos denied, int changed,
            List<OverwriteChargeV2Payload> receipts) {
        long before = TwohSoulEnergy.get(owner);
        long cost = ItemCreation.price(owner, Items.STONE, changed, TwohItemScarcity.value(owner.server, Items.STONE));
        int beforeReceipts = receipts.size();
        var result = TwohOverwriteRuntime.write(owner, bound, target, order);
        helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "The unlocked cube must write immediately");
        helper.assertTrue(receipts.size() == beforeReceipts + 1 && receipts.getLast().phase() == ChargePhase.END
                        && receipts.getLast().cost() == cost, "The write must quote only permitted cells in its immediate receipt");
        for (int index = 0; index < line.size(); index++) {
            helper.assertTrue(helper.getLevel().getBlockState(line.get(index)).is(index < changed ? Blocks.STONE : Blocks.DIRT),
                    "The cube reached the wrong cell: " + line.get(index));
        }
        helper.assertTrue(helper.getLevel().getBlockState(denied).is(Blocks.DIRT), "A place veto must keep its cell");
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
    private static void giveParts(ServerPlayer player, Set<ResourceLocation> parts, int tick) {
        var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
        var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
        player.setData(attachment, parts);
        player.tickCount = tick;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }
}
