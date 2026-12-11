package rotp.addons.d4c;

import java.util.List;
import java.util.Set;

import com.mojang.datafixers.util.Either;

import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Donor Saint Corpse awakening ({@code com.mrlang.rotp_d4c.ah.ao.onItemPickup} + {@code ao.ai}): the first time a
 * player receives each individual part there is a chance (20% by default) to awaken a random Stand, and the first
 * complete corpse always does. The donor ran {@code /stand random <player>} as the server with feedback suppressed,
 * which leaves an existing Stand untouched; this calls the same core path directly.
 *
 * <p>The donor saw only pickups from the ground. Here every route counts (R773 corpse A4): the 20-tick scan of the
 * player's inventory and Curios slots (a chest, a crafting result, an extraction, a /give), a pickup, and absorption. A
 * part the Corpse Finder put into a Devil's Palm chest ({@code from_finder_system}) is recorded for the finder however
 * it reached him. The record lives in {@link Player#PERSISTED_NBT_TAG}, so dying does not grant a new roll; the donor's
 * root key {@code rotp_d4c_corpse_parts} is still read. Creative players neither roll nor record.</p>
 */
public final class D4CSaintCorpseAwakeningService {
    static final String PICKUP_RECORD = "rotp_d4c_corpse_parts";
    private static final String COMPLETE_RECORD_ID = "complete_saint_corpse";

    private D4CSaintCorpseAwakeningService() {}

    /** Called from {@code ItemEntityPickupEvent.Pre}; the donor event fired only once the pickup delay was over. */
    public static void onPickupAttempt(ServerPlayer player, ItemEntity itemEntity) {
        // With uniqueness enabled, the inventory scan verifies the stack before it counts as received.
        if (itemEntity.hasPickUpDelay() || !D4CSaintCorpse.isCorpse(itemEntity.getItem())
                || D4CCorpseRegistry.enforced(player.server)) {
            return;
        }
        onReceived(player, List.of(itemEntity.getItem()), Set.of());
    }

    /** Real (or, uniqueness off, any) corpse stacks the player has, and his absorbed parts. */
    static void onReceived(ServerPlayer player, List<ItemStack> stacks, Set<ResourceLocation> absorbed) {
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        for (ItemStack stack : stacks) {
            Item item = stack.getItem();
            if (D4CSaintCorpse.isPart(item)) {
                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                // A part the Corpse Finder put into a Devil's Palm chest counts as obtained through the finder.
                if (D4CSaintCorpseXrayService.removeFlag(stack, D4CCorpseFinderService.FROM_FINDER_SYSTEM)) {
                    D4CCorpseFinderService.recordObtainedThroughFinder(player, id);
                }
                receive(player, id, false);
            }
            else if (D4CSaintCorpse.isComplete(item)) {
                receive(player, COMPLETE_RECORD_ID, true);
            }
            else if (D4CSaintCorpse.isEyeBundle(item)) {
                receive(player, D4CAddon.SAINT_CORPSE_LEFT_EYE.getId().toString(), false);
                receive(player, D4CAddon.SAINT_CORPSE_RIGHT_EYE.getId().toString(), false);
            }
        }
        for (ResourceLocation id : absorbed) {
            if (D4CSaintCorpse.part(id) != null) {
                receive(player, id.toString(), false);
            }
        }
    }

    private static void receive(ServerPlayer player, String id, boolean complete) {
        if (receivedBefore(player, id)) {
            return;
        }
        record(player, id);
        if (complete || player.getRandom().nextDouble() < D4CConfig.partAwakenChance()) {
            awakenRandomStand(player);
        }
    }

    static boolean receivedBefore(Player player, String id) {
        return contains(persisted(player).getList(PICKUP_RECORD, Tag.TAG_STRING), id)
                || contains(player.getPersistentData().getList(PICKUP_RECORD, Tag.TAG_STRING), id);
    }

    private static boolean contains(ListTag list, String id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.getString(i).equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static void record(Player player, String id) {
        CompoundTag persisted = persisted(player);
        ListTag list = persisted.getList(PICKUP_RECORD, Tag.TAG_STRING);
        list.add(StringTag.valueOf(id));
        persisted.put(PICKUP_RECORD, list);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    private static CompoundTag persisted(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    /** Same outcome as the core {@code stand random <player>} without {@code replace}, with no chat feedback. */
    static void awakenRandomStand(ServerPlayer player) {
        PowerClass.STAND.attachPower(player);
        StandPower power = PowerClass.STAND.get(player);
        if (power == null || power.hasPower()) {
            return;
        }
        Either<StandType, Component> stand =
                StandUtil.randomStandOrError(player, player.getRandom());
        stand.left().ifPresent(power::setStand);
    }
}
