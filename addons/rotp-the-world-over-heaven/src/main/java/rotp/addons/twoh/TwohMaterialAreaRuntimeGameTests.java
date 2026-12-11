package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohMaterialAreaRuntimeGameTests {
    private TwohMaterialAreaRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_material_form_shape")
    public static void materialCubeClampsItsSideAndBillsOnlyItsPermittedCells(GameTestHelper helper) {
        var opens = new ArrayList<OverwritePagePayload>();
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var armed = new ArrayList<OverwriteArmedPayload>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof OverwritePagePayload open) opens.add(open);
                if (custom.payload() instanceof OverwriteChargeV2Payload charge) charges.add(charge);
                if (custom.payload() instanceof OverwriteArmedPayload result) armed.add(result);
            }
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
        if (restricted) giveSpineAndThree(owner);
        var anchor = helper.absolutePos(BlockPos.ZERO).offset(6, 12, 0);
        var adjacent = anchor.east();
        var beyond = anchor.east(2);
        var denied = anchor.north();
        var cells = List.of(anchor, adjacent, beyond, denied);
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
            int changed = restricted ? 2 : 3;
            long expected = ItemCreation.price(owner, Items.STONE, changed, TwohItemScarcity.value(owner.server, Items.STONE));
            long initial = 5_000;
            TwohSoulEnergy.set(owner, initial);
            var runtime = new TwohOverwriteRuntime();
            helper.assertTrue(runtime.openPage(owner), "Could not capture the area form anchor");
            var page = opens.getLast();
            var row = page.crosshair();
            helper.assertTrue(row != null && row.kind() == CrosshairKind.BLOCK && anchor.equals(row.position()),
                    "Cube form could not lock its fixture anchor: " + row);
            var id = TheWorldOverHeavenAddon.id("form");
            var definition = OverwriteDefinitions.current().operation(id);
            int shape = definition.shapes().stream().map(OverwriteOperationDefinition::key).toList().indexOf("cube2");
            helper.assertTrue(shape >= 0, "Cube2 is missing from the form catalogue");
            var order = new Operation(OverwriteDefinitions.current().indexOf(id), TargetMode.CROSSHAIR, 0, shape, -1,
                    false, new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.STONE)), -1);
            TwohOverwriteRuntime.arm(owner, new Arm(page.nonce(), new TargetRef(TargetKind.CROSSHAIR, -1), order, -1));
            helper.assertTrue(!armed.isEmpty() && armed.getLast().assignments().size() == 1,
                    "Cube form arm was refused: " + armed);
            helper.assertTrue(runtime.startCharge(owner), "Cube form could not charge from its reachable anchor: " + charges);
            var charge = charges.getLast();
            helper.assertValueEqual(charge.cost(), expected, "Quote counts only permitted cells");
            var clock = owner.server.getWorldData().overworldData();
            long now = clock.getGameTime();
            try {
                clock.setGameTime(now + charge.requiredTicks());
                runtime.releaseCharge(owner, true);
            } finally {
                clock.setGameTime(now);
            }
            helper.assertTrue(level.getBlockState(anchor).is(Blocks.STONE) && level.getBlockState(adjacent).is(Blocks.STONE)
                            && level.getBlockState(denied).is(Blocks.DIRT)
                            && level.getBlockState(beyond).is(restricted ? Blocks.DIRT : Blocks.STONE),
                    "Cube form exceeded the actual corpse side or rewrote the vetoed cell");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), initial - expected, "Debit counts only successful writes");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
            for (int index = 0; index < cells.size(); index++) level.setBlockAndUpdate(cells.get(index), before.get(index));
        }
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    static void giveSpineAndThree(ServerPlayer player) {
        var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
        var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
        player.setData(attachment, Set.of(TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"),
                TwohCorpseLimits.part("left_arm")));
        player.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }
}
