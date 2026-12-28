package rotp.addons.twoh.overwrite.slots;

import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CuriosSlotOverwriteGameTests {
    private CuriosSlotOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohCuriosSlots")
    public static void curiosSlotOverwriteResizesSafely(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohCurioTest"));
        var position = helper.absolutePos(new BlockPos(1, 2, 1)).getCenter();
        player.setPos(position.x, position.y, position.z);
        try {
            boolean loaded = ModList.get().isLoaded("curios");
            boolean offered = OverwriteDefinitions.current().operation(CuriosSlotOverwrites.ID) != null;
            helper.assertTrue(offered == loaded, "Curios slot operation availability disagrees with mod loading");
            if (loaded) {
                Present.check(helper, player);
            } else {
                helper.assertTrue(CuriosSlotOverwrites.slotIds().isEmpty() && CuriosSlotOverwrites.slots(player).isEmpty()
                                && !CuriosSlotOverwrites.canWrite(player, player, "twoh_fixture", 1),
                        "Curios is absent but its slot operation is available");
                CuriosSlotOverwrites.attach(player, "twoh_fixture", 1);
                CuriosSlotOverwrites.detach(player, "twoh_fixture");
                CuriosSlotOverwrites.reconcile(player);
            }
            helper.succeed();
        } finally {
            player.discard();
        }
    }

    private static final class Present {
        private static final String SLOT = "twoh_fixture";

        private static void preview(GameTestHelper helper, ServerPlayer player, int current, int delta, int after) {
            var view = CuriosSlotOverwrites.slots(player).stream().filter(row -> SLOT.equals(row.id())).findFirst().orElseThrow();
            helper.assertValueEqual(view.count(), current, "Current slots");
            helper.assertValueEqual(view.after(delta), after, "Slots after writing " + delta + " over " + current);
        }

        private static void check(GameTestHelper helper, ServerPlayer player) {
            var inventory = CuriosApi.getCuriosInventory(player).orElseThrow();
            helper.assertTrue(Set.copyOf(CuriosSlotOverwrites.slotIds()).equals(CuriosApi.getSlots(false).keySet())
                            && CuriosSlotOverwrites.slotIds().contains(SLOT),
                    "Catalogue must contain every runtime slot including the fixture slot");
            helper.assertTrue(CuriosSlotOverwrites.slots(player).stream().map(CuriosSlotOverwrites.SlotView::id)
                            .collect(Collectors.toSet()).equals(inventory.getCurios().keySet()),
                    "Target catalogue does not match its Curios inventory");
            var slot = inventory.getStacksHandler(SLOT).orElseThrow();
            preview(helper, player, 1, 1, 2);
            CuriosSlotOverwrites.attach(player, SLOT, 1);
            preview(helper, player, 2, 1, 2);
            preview(helper, player, 2, 2, 3);
            CuriosSlotOverwrites.attach(player, SLOT, 2);
            preview(helper, player, 3, 0, 1);
            CuriosSlotOverwrites.detach(player, SLOT);
            var nativeId = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "test_native_slot_modifier");
            var nativeModifier = new AttributeModifier(nativeId, 2, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            slot.addPermanentModifier(nativeModifier);
            helper.assertTrue(slot.getSlots() == 2, "Fixture must start from one slot doubled by a native modifier");
            helper.assertTrue(CuriosSlotOverwrites.canWrite(player, player, SLOT, 1)
                            && !CuriosSlotOverwrites.canWrite(player, player, "twoh_missing", 1),
                    "Slot eligibility did not use the target's assigned slots");

            CuriosSlotOverwrites.attach(player, SLOT, 1);
            helper.assertTrue(slot.getSlots() == 3, "Positive delta must add exactly one slot with a native multiplier");
            slot.removeModifier(nativeId);
            helper.assertTrue(slot.getSlots() == 2, "Positive delta changed when the native multiplier was removed");
            slot.addPermanentModifier(nativeModifier);
            helper.assertTrue(slot.getSlots() == 3, "Positive delta changed when the native multiplier was restored");
            slot.getStacks().setStackInSlot(2, new ItemStack(Items.IRON_INGOT, 2));
            slot.getCosmeticStacks().setStackInSlot(2, new ItemStack(Items.GOLD_INGOT, 3));
            CuriosSlotOverwrites.attach(player, SLOT, 1);
            helper.assertTrue(slot.getStacks().getStackInSlot(2).is(Items.IRON_INGOT)
                            && slot.getCosmeticStacks().getStackInSlot(2).is(Items.GOLD_INGOT),
                    "Reapplying a slot state must retain both stacks");

            CuriosSlotOverwrites.attach(player, SLOT, -1);
            var backpack = player.getInventory();
            helper.assertTrue(slot.getSlots() == 1 && backpack.countItem(Items.IRON_INGOT) == 2
                            && backpack.countItem(Items.GOLD_INGOT) == 3,
                    "Replacing the slot state must recover both displaced stacks to the backpack");
            CuriosSlotOverwrites.detach(player, SLOT);
            helper.assertTrue(slot.getSlots() == 2 && slot.getModifiers().equals(Map.of(nativeId, nativeModifier)),
                    "Restoration must remove only the TWOH modifier");

            for (int index = 0; index < backpack.items.size(); index++) {
                backpack.setItem(index, new ItemStack(Items.COBBLESTONE, 64));
            }
            CuriosSlotOverwrites.attach(player, SLOT, 1);
            slot.getStacks().setStackInSlot(2, new ItemStack(Items.DIAMOND, 4));
            slot.getCosmeticStacks().setStackInSlot(2, new ItemStack(Items.EMERALD, 5));
            CuriosSlotOverwrites.detach(player, SLOT);
            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2),
                    item -> item.getItem().is(Items.DIAMOND) || item.getItem().is(Items.EMERALD));
            try {
                helper.assertTrue(slot.getSlots() == 2 && drops.size() == 2
                                && drops.stream().anyMatch(item -> item.getItem().is(Items.DIAMOND) && item.getItem().getCount() == 4)
                                && drops.stream().anyMatch(item -> item.getItem().is(Items.EMERALD) && item.getItem().getCount() == 5),
                        "Restoring to fewer slots with a full backpack must drop both intact stacks near the player");
            } finally {
                drops.forEach(ItemEntity::discard);
            }
        }
    }
}
