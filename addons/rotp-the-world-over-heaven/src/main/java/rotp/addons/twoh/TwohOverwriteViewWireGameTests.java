package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteWire.Assignment;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverwriteViewWireGameTests {
    private TwohOverwriteViewWireGameTests() {}

    @GameTest(template = "empty")
    public static void truthPageTargetNamesPreserveComponents(GameTestHelper helper) {
        var level = helper.getLevel();
        var viewer = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "twoh_names"),
                ClientInformation.createDefault());
        var state = new TwohOverwriteRuntime.UserState();
        var target = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        var mark = new Bound(TargetKind.MARK, target.getUUID(), false);
        var ordinary = TwohOverwriteView.descriptor(viewer, state, mark);
        var translated = Component.translatableWithFallback("fixture.twoh.target_name", "Target %s",
                Component.literal("Milo").withStyle(ChatFormatting.GREEN)).withStyle(ChatFormatting.ITALIC);
        target.setCustomName(translated);
        var custom = TwohOverwriteView.descriptor(viewer, state, mark);
        var literalName = Component.literal("entity.minecraft.zombie");
        target.setCustomName(literalName);
        var literal = TwohOverwriteView.descriptor(viewer, state, mark);

        BlockPos pos = helper.absolutePos(new BlockPos(2, 1, 1));
        var blockHit = new OverwriteReach.Target(CrosshairKind.BLOCK, BuiltInRegistries.BLOCK.getKey(Blocks.STONE),
                pos, null, null, Vec3.atCenterOf(pos), 1);
        var block = TwohOverwriteView.descriptor(viewer, state,
                Bound.object(TargetKind.CROSSHAIR, new OverwriteTargetLock(level.dimension(), blockHit, null)));
        var fluidHit = new OverwriteReach.Target(CrosshairKind.FLUID, BuiltInRegistries.FLUID.getKey(Fluids.WATER),
                pos, null, null, Vec3.atCenterOf(pos), 1);
        var fluid = TwohOverwriteView.descriptor(viewer, state,
                Bound.object(TargetKind.CROSSHAIR, new OverwriteTargetLock(level.dimension(), fluidHit, null)));

        var operation = new Operation(0, TargetMode.CROSSHAIR, 1, -1, -1, false, null, -1);
        var assignments = List.of(ordinary, custom, literal, block, fluid).stream()
                .map(descriptor -> new Assignment(descriptor, operation, 1)).toList();
        var packet = new OverwriteArmedPayload(operation, -1, assignments, assignments.size());
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OverwriteArmedPayload.STREAM_CODEC.encode(buffer, packet);
            var names = OverwriteArmedPayload.STREAM_CODEC.decode(buffer).assignments().stream()
                    .map(assignment -> assignment.target().name()).toList();
            helper.assertValueEqual(names.get(0), EntityType.ZOMBIE.getDescription(), "default mob translation");
            helper.assertValueEqual(names.get(1), translated, "custom translation with style, fallback and argument");
            helper.assertValueEqual(names.get(2), literalName, "literal custom name matching a translation key");
            helper.assertValueEqual(names.get(3), Blocks.STONE.getName(), "block translation");
            helper.assertValueEqual(names.get(4), Fluids.WATER.getFluidType().getDescription(), "fluid translation");
            helper.assertTrue(!buffer.isReadable(), "Unread target name bytes");
        } finally {
            buffer.release();
        }
        var follower = helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2));
        follower.setTame(true, true);
        follower.setOwnerUUID(viewer.getUUID());
        var hover = new HoverEvent(HoverEvent.Action.SHOW_ITEM,
                new HoverEvent.ItemStackInfo(new ItemStack(Items.STONE)));
        follower.setCustomName(translated.copy().withStyle(style -> style.withHoverEvent(hover)));
        var snapshot = ReviveSnapshot.capture(viewer.getUUID(), follower, ReviveSnapshot.Rules.DEFAULT,
                ReviveSnapshot.DEFAULT_MAX_BYTES);
        helper.assertTrue(snapshot != null, "Could not capture the follower");
        var records = new ReviveRecords();
        records.remember(viewer.getUUID(), snapshot, ReviveRecords.Limits.DEFAULT);
        var registries = level.registryAccess();
        var saved = records.save(new CompoundTag(), registries);
        var loaded = ReviveRecords.load(saved, registries).live(viewer.getUUID(), follower.getUUID());
        helper.assertTrue(loaded != null && snapshot.name().equals(loaded.name()),
                "Persisted target name lost its component");

        saved.getList("Live", Tag.TAG_COMPOUND).getCompound(0).getCompound("Snapshot")
                .putString("Name", "entity.minecraft.zombie");
        var legacy = ReviveRecords.load(saved, registries).live(viewer.getUUID(), follower.getUUID());
        helper.assertTrue(legacy != null && literalName.equals(legacy.name()),
                "An existing literal snapshot name was lost or interpreted as a translation key");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void livingSnapshotReportsRegisteredStandType(GameTestHelper helper) {
        var level = helper.getLevel();
        var viewer = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "twoh_wire"),
                ClientInformation.createDefault());
        var target = EntityType.ZOMBIE.create(level);
        var state = new TwohOverwriteRuntime.UserState();
        var withoutStand = TwohOverwriteView.mark(viewer, state, 0, target).snapshot();
        helper.assertTrue(withoutStand.standTypeId() == null && withoutStand.standName() == null,
                "A target without a Stand must have no Stand ID or name");

        PowerClass.STAND.attachGet(target).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var withStand = TwohOverwriteView.mark(viewer, state, 0, target).snapshot();
        helper.assertValueEqual(withStand.standTypeId(), TheWorldOverHeavenAddon.STAND_ID, "registered Stand type ID");
        helper.assertValueEqual(withStand.standName(), TheWorldOverHeavenAddon.STAND_ID.toString(), "legacy Stand name");
        helper.succeed();
    }
}
