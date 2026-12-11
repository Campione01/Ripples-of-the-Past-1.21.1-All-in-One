package rotp.addons.twoh.client.diary;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.twoh.DiaryPaths;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.item.DioDiaryItem;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Every call the diary screen makes into the add-on's own backend, in one place, so the screen follows the backend
 * when its names move: the path of a reader (DiaryPaths), the star and the owner. The place and the new moon are read
 * from HeavenPlace by the screen (the page and the server run the same code); the friend, the phrases and the courage
 * come in the server's snapshot (DiaryState). The core's sinner API is called directly; Way to Heaven only by id.
 */
final class DiaryBackend {
    private DiaryBackend() {}

    /** The path of the Stand he has now; NONE for no Stand. */
    static DiaryPath path(LivingEntity reader) {
        return pathOf(TwohStands.standId(reader).orElse(null));
    }

    /** The backend's rule for one Stand id (DiaryPaths, its config list), in the diary's own terms. */
    static DiaryPath pathOf(@Nullable ResourceLocation standId) {
        return switch (DiaryPaths.pathOf(standId)) {
            case OVER_HEAVEN -> DiaryPath.OVER_HEAVEN;
            case WHITESNAKE -> DiaryPath.WHITESNAKE;
            case NONE -> DiaryPath.NONE;
        };
    }

    /** The nether star placed in this diary (owner's rule 18), or EMPTY. */
    static ItemStack star(ItemStack diary) {
        return DioDiaryItem.star(diary);
    }

    /** The name of the first player who recorded a soul in it. */
    static Optional<String> ownerName(ItemStack diary) {
        return DioDiaryItem.ownerName(diary);
    }

    // ---------------------------------------------------------------------------------------------- Way to Heaven
    /** Way to Heaven's bone, when that add-on is on this client. */
    static Optional<Item> bone() {
        return BuiltInRegistries.ITEM.getOptional(WhitesnakeSteps.BONE);
    }

    /** The first bone in his inventory, in inventory order, or EMPTY. */
    static ItemStack firstBone(Player player) {
        Optional<Item> bone = bone();
        if (bone.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(bone.get())) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    static boolean boneInOffhand(Player player) {
        return bone().map(item -> player.getOffhandItem().is(item)).orElse(false);
    }

    static int resolveLevel(Player player) {
        return StandPower.getOptional(player).map(StandPower::getResolveLevel).orElse(0);
    }
}
