package rotp.addons.killerqueenlion.state;

import java.util.List;
import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.killerqueenlion.KillerQueenLionAddon;
import rotp.addons.killerqueenlion.entity.SheerHeartAttackEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Killer Queen (JoJolion)'s answers to Gold Experience Requiem's Disabler (ADDON-ANSWERS rows QL1, QL2, QL3, QL5, QL8):
 * every other owner's bomb whose bombed thing is in range is taken back without exploding. The core discards the bubble
 * marks in flight (QL8); the bubble block marks they left are bombed blocks, so those in range go as the block bomb does.
 */
public final class KillerQueenDisablerAnswers {
    private KillerQueenDisablerAnswers() {}

    public static void answer(StandNullificationEvent.Others event) {
        for (ServerPlayer owner : event.getLevel().getServer().getPlayerList().getPlayers()) {
            if (event.isCaster(owner.getUUID()) || !owner.hasData(KillerQueenLionAddon.KILLER_QUEEN_STATE)) {
                continue;
            }
            KillerQueenState state = KillerQueenLionAddon.state(owner);
            // QL1: the bombed creature's own place
            UUID target = state.primaryTargetUuid();
            if (target != null
                    && event.getLevel().getEntity(target) instanceof LivingEntity living
                    && event.isInRange(living)) {
                KillerQueenStateService.clearPrimaryBomb(owner);
            }
            // QL2: the bombed block
            BlockPos block = state.blockBombPos();
            if (block != null
                    && event.getLevel().dimension().location().equals(state.blockBombDimension())
                    && event.isInRange(block)) {
                KillerQueenStateService.clearBlockBomb(owner);
            }
            if (event.getLevel().dimension().location().equals(state.bubbleBlockDimension())
                    && state.removeBubbleBlockMarks(event::isInRange)) {
                KillerQueenLionAddon.syncState(owner);
            }
        }
        // QL5: the bombs themselves; a summon is let go once none of its bombs is left near its owner. A bomb with no
        // owner stays, as the core leaves an owner-less projectile (owner Q9)
        List<SheerHeartAttackEntity> bombs = event.getLevel().getEntitiesOfClass(
                SheerHeartAttackEntity.class, event.getRegion(),
                sheer -> !sheer.isRemoved() && sheer.getOwnerUuid() != null && !event.isCaster(sheer.getOwnerUuid()));
        for (SheerHeartAttackEntity sheer : bombs) {
            UUID ownerUuid = sheer.getOwnerUuid();
            UUID link = sheer.summonLink();
            sheer.discard();
            ServerPlayer owner = event.getLevel().getServer().getPlayerList().getPlayer(ownerUuid);
            if (owner != null) {
                KillerQueenStateService.releaseSheerHeart(owner, link);
            }
        }
        // QL3: item bombs on the ground and carried by creatures in range lose their mark
        for (ItemEntity item : event.getLevel().getEntitiesOfClass(ItemEntity.class, event.getRegion())) {
            ItemStack stack = item.getItem();
            if (unmark(stack, event)) {
                item.setItem(stack);
            }
        }
        for (LivingEntity carrier : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            if (carrier instanceof Player player) {
                boolean changed = false;
                for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                    changed = unmark(player.getInventory().getItem(slot), event) || changed;
                }
                if (changed) {
                    player.getInventory().setChanged();
                }
            } else {
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    unmark(carrier.getItemBySlot(slot), event);
                }
            }
        }
    }

    private static boolean unmark(ItemStack stack, StandNullificationEvent event) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(ItemBombService.OWNER_TAG)) {
            return false;
        }
        var tag = data.copyTag();
        UUID bomber = tag.hasUUID(ItemBombService.OWNER_TAG) ? tag.getUUID(ItemBombService.OWNER_TAG) : null;
        if (event.isCaster(bomber)) {
            return false;
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, kept -> kept.remove(ItemBombService.OWNER_TAG));
        return true;
    }
}
