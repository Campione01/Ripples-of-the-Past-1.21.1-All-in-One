package rotp.addons.killerqueen.btd;

import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.entity.SheerHeartAttackEntity;
import rotp.addons.killerqueen.state.ItemBombService;
import rotp.addons.killerqueen.state.KillerQueenState;
import rotp.addons.killerqueen.state.KillerQueenStateService;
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
 * Killer Queen's answers to Gold Experience Requiem's Disabler (DESIGN 5.5, rows KQ1, KQ2, KQ3, KQ5): every other
 * owner's bomb whose bombed thing is in range is taken back without exploding. Row KQ6, Bites the Dust, answers the
 * time phase ({@link BitesTheDustService#onNullificationTime}).
 */
public final class BitesTheDustDisablerAnswers {
    private BitesTheDustDisablerAnswers() {}

    public static void answer(StandNullificationEvent.Others event) {
        for (ServerPlayer owner : event.getLevel().getServer().getPlayerList().getPlayers()) {
            if (event.isCaster(owner.getUUID()) || !owner.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)) {
                continue;
            }
            KillerQueenState state = KillerQueenAddon.state(owner);
            // KQ1: the bombed creature's own place
            if (state.hasPrimaryBomb()
                    && event.getLevel().getEntity(state.primaryTargetUuid()) instanceof LivingEntity target
                    && event.isInRange(target)) {
                KillerQueenStateService.clearPrimaryBomb(owner);
            }
            // KQ2: the bombed block
            BlockPos block = state.blockBombPos();
            if (block != null
                    && event.getLevel().dimension().location().equals(state.blockBombDimension())
                    && event.isInRange(block)) {
                KillerQueenStateService.clearBlockBomb(owner);
            }
            // KQ5: the Sheer Heart Attack itself
            UUID sheerUuid = state.sheerHeartUuid();
            if (sheerUuid != null
                    && event.getLevel().getEntity(sheerUuid) instanceof SheerHeartAttackEntity sheer
                    && event.isInRange(sheer)) {
                KillerQueenStateService.releaseSheerHeart(owner, sheerUuid);
                sheer.discard();
            }
        }
        // KQ3: item bombs on the ground and carried by creatures in range lose their mark
        for (ItemEntity item : event.getLevel().getEntitiesOfClass(ItemEntity.class, event.getRegion())) {
            ItemStack stack = item.getItem();
            if (unmark(stack, event)) {
                item.setItem(stack);
            }
        }
        for (LivingEntity carrier : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            if (carrier instanceof Player player) {
                for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                    unmark(player.getInventory().getItem(slot), event);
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
        UUID bomber = data.copyTag().hasUUID(ItemBombService.OWNER_TAG)
                ? data.copyTag().getUUID(ItemBombService.OWNER_TAG) : null;
        if (event.isCaster(bomber)) {
            return false;
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(ItemBombService.OWNER_TAG));
        return true;
    }
}
