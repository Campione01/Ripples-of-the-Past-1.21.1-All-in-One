package rotp.core.gametest;

import java.util.EnumSet;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.TrClothesItemsPacket;
import rotp.core.mechanics.clothes.itemdata.ClothesDataComponent;
import rotp.core.mechanics.clothes.itemdata.ClothesPiece;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClothesSyncGameTests {
    private ClothesSyncGameTests() {}

    @GameTest(template = "empty")
    public static void clothesFullSyncOnLogin(GameTestHelper helper) {
        var owner = wearer(helper);
        EventHandler.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(owner));
        assertFull(helper, owner, owner);
    }

    @GameTest(template = "empty")
    public static void clothesFullSyncOnRespawn(GameTestHelper helper) {
        var replacement = wearer(helper);
        EventHandler.onPlayerRespawn(new PlayerEvent.PlayerRespawnEvent(replacement, false));
        assertFull(helper, replacement, replacement);
    }

    @GameTest(template = "empty")
    public static void clothesFullSyncOnDimensionChange(GameTestHelper helper) {
        var owner = wearer(helper);
        EventHandler.onPlayerChangedDimension(new PlayerEvent.PlayerChangedDimensionEvent(owner, Level.NETHER, Level.OVERWORLD));
        assertFull(helper, owner, owner);
    }

    @GameTest(template = "empty")
    public static void clothesFullSyncOnTracking(GameTestHelper helper) {
        var owner = wearer(helper);
        var viewer = new CreatureScene.TestPlayer(helper.getLevel(), "ClothesViewer");
        viewer.recordPackets();
        EventHandler.onStartTracking(new PlayerEvent.StartTracking(viewer, owner));
        assertFull(helper, owner, viewer);
    }

    private static CreatureScene.TestPlayer wearer(GameTestHelper helper) {
        var owner = new CreatureScene.TestPlayer(helper.getLevel(), "ClothesOwner");
        var clothes = owner.getData(ModDataAttachmentTypes.HUMANOID_CLOTHES);
        var set = owner.registryAccess().registryOrThrow(JojoRegistries.CLOTHES_SETS_REG_KEY).getHolderOrThrow(
                ResourceKey.create(JojoRegistries.CLOTHES_SETS_REG_KEY, JojoMod.resLoc("jotaro_p3_manga")));
        for (var slot : EnumSet.of(ClothesSlotType.HEAD, ClothesSlotType.CHEST)) {
            clothes.setItemSlot(slot, ModItems.CLOTHES_BASE_ITEM.get().makeClothesPieceStack(
                    new ClothesDataComponent(set, slot, ClothesPiece.SubClothingPiece.FULL)));
        }
        // Consume the delta before the client replaces its player.
        clothes.tick();
        owner.recordPackets();
        return owner;
    }

    private static void assertFull(GameTestHelper helper, CreatureScene.TestPlayer owner, CreatureScene.TestPlayer viewer) {
        var packets = viewer.sent(TrClothesItemsPacket.class);
        helper.assertTrue(packets.size() == 1 && packets.getFirst().entityId() == owner.getId(), "Missing clothes snapshot");
        var inventory = owner.getData(ModDataAttachmentTypes.HUMANOID_CLOTHES);
        var missing = EnumSet.allOf(ClothesSlotType.class);
        for (var pair : packets.getFirst().slots()) {
            helper.assertTrue(missing.remove(pair.getFirst())
                    && ItemStack.matches(inventory.getClothingPiece(pair.getFirst()), pair.getSecond()),
                    "Wrong or repeated clothes slot " + pair.getFirst());
        }
        helper.assertTrue(missing.isEmpty(), "Missing slots " + missing);
        helper.succeed();
    }
}
