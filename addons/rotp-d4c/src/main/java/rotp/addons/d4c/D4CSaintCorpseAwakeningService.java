package rotp.addons.d4c;

import java.util.List;
import java.util.Set;

import com.mojang.datafixers.util.Either;

import rotp.core.api.stand.StandAwakeningRolls;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Donor Saint Corpse awakening ({@code com.mrlang.rotp_d4c.ah.ao.onItemPickup} + {@code ao.ai}): the first time a
 * holder receives any individual part there is a chance (20% by default) to awaken a random Stand, and the first
 * complete corpse always does. The donor ran {@code /stand random <player>} as the server with feedback suppressed,
 * which leaves an existing Stand untouched; this calls the same core path directly.
 *
 * <p>The donor saw only pickups from the ground. Here every route counts (R773 corpse A4): the 20-tick scan of the
 * player's inventory (a chest, a crafting result, an extraction, a /give), a pickup, and absorption. A
 * part the Corpse Finder put into a Devil's Palm chest ({@code from_finder_system}) is recorded for the finder however
 * it reached him. The record lives in {@link Player#PERSISTED_NBT_TAG}, so dying does not grant a new roll; the donor's
 * root key {@code rotp_d4c_corpse_parts} is still read. Creative players neither roll nor record.</p>
 */
public final class D4CSaintCorpseAwakeningService {
    static final String PICKUP_RECORD = "rotp_d4c_corpse_parts";
    private static final ResourceLocation PART = D4CAddon.id("saint_corpse_part");
    private static final String COMPLETE_RECORD_ID = "complete_saint_corpse";

    private D4CSaintCorpseAwakeningService() {}

    /** Authenticated stacks and absorbed parts. Only a player can take credit for a Finder chest. */
    static void onReceived(LivingEntity holder, List<ItemStack> stacks, Set<ResourceLocation> absorbed) {
        if (holder.isSpectator() || holder instanceof Player player && player.isCreative()) {
            return;
        }
        for (ItemStack stack : stacks) {
            Item item = stack.getItem();
            if (D4CSaintCorpse.isPart(item)) {
                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                // A part the Corpse Finder put into a Devil's Palm chest counts as obtained through the finder.
                if (holder instanceof ServerPlayer player && D4CCorpseFinderService.consumeFinderMark(stack)) {
                    D4CCorpseFinderService.recordObtainedThroughFinder(player, id);
                }
                receive(holder, id, false);
            }
            else if (D4CSaintCorpse.isComplete(item)) {
                receive(holder, COMPLETE_RECORD_ID, true);
            }
            else if (D4CSaintCorpse.isEyeBundle(item)) {
                receive(holder, D4CAddon.SAINT_CORPSE_LEFT_EYE.getId().toString(), false);
                receive(holder, D4CAddon.SAINT_CORPSE_RIGHT_EYE.getId().toString(), false);
            }
        }
        for (ResourceLocation id : absorbed) {
            if (D4CSaintCorpse.part(id) != null) {
                receive(holder, id.toString(), false);
            }
        }
    }

    private static void receive(LivingEntity holder, String id, boolean complete) {
        if (receivedBefore(holder, id)) {
            return;
        }
        boolean firstPart = !complete && StandAwakeningRolls.tryFirstRoll(holder, PART) && !previousPart(holder);
        record(holder, id);
        if (!complete && !firstPart) return;
        // A sealed eye or the half-health route may already have succeeded during this same receipt.
        if (!(holder instanceof ServerPlayer) && D4CCorpseAwakenings.hasStand(holder)) {
            return;
        }
        if (complete || holder.getRandom().nextDouble() < D4CConfig.partAwakenChance()) {
            if (holder instanceof ServerPlayer player) {
                awakenRandomStand(player);
            }
            else {
                D4CCompanionAwakening.awakenRandom(holder,
                        complete ? D4CAddon.COMPLETE_SAINT_CORPSE.getId() : ResourceLocation.parse(id));
            }
        }
    }

    // The donor stored receipts outside PlayerPersisted, where death would discard them.
    static void migrateRootHistory(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (hasPartHistory(data)) {
            StandAwakeningRolls.tryFirstRoll(player, PART);
        }
        ListTag root = data.getList(PICKUP_RECORD, Tag.TAG_STRING);
        if (root.isEmpty()) {
            return;
        }
        // Every receipt, the complete corpse's guarantee too, moves where death keeps it.
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        ListTag kept = persisted.getList(PICKUP_RECORD, Tag.TAG_STRING);
        for (int i = 0; i < root.size(); i++) {
            if (!contains(kept, root.getString(i))) {
                kept.add(StringTag.valueOf(root.getString(i)));
            }
        }
        persisted.put(PICKUP_RECORD, kept);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        data.remove(PICKUP_RECORD);
    }

    private static boolean previousPart(LivingEntity holder) {
        CompoundTag data = holder.getPersistentData();
        return hasPartHistory(data) || holder instanceof Player
                && hasPartHistory(data.getCompound(Player.PERSISTED_NBT_TAG));
    }

    private static boolean hasPartHistory(CompoundTag data) {
        ListTag list = data.getList(PICKUP_RECORD, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            if (!COMPLETE_RECORD_ID.equals(list.getString(i))) return true;
        }
        return false;
    }

    static boolean receivedBefore(LivingEntity holder, String id) {
        CompoundTag data = holder.getPersistentData();
        return contains(data.getList(PICKUP_RECORD, Tag.TAG_STRING), id)
                || holder instanceof Player
                && contains(data.getCompound(Player.PERSISTED_NBT_TAG).getList(PICKUP_RECORD, Tag.TAG_STRING), id);
    }

    private static boolean contains(ListTag list, String id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.getString(i).equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static void record(LivingEntity holder, String id) {
        CompoundTag data = holder.getPersistentData();
        CompoundTag persisted = holder instanceof Player ? data.getCompound(Player.PERSISTED_NBT_TAG) : data;
        ListTag list = persisted.getList(PICKUP_RECORD, Tag.TAG_STRING);
        list.add(StringTag.valueOf(id));
        persisted.put(PICKUP_RECORD, list);
        if (holder instanceof Player) {
            data.put(Player.PERSISTED_NBT_TAG, persisted);
        }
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
