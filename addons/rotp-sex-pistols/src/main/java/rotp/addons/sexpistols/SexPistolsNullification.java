package rotp.addons.sexpistols;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.sexpistols.content.revolver.item.RevolverItem;
import rotp.addons.sexpistols.content.revolver.state.RevolverMemberAttachments;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsCoordinator;
import rotp.addons.sexpistols.registry.SexPistolsAttachments;
import rotp.addons.sexpistols.registry.SexPistolsEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Sex Pistols' row of the Disabler table (R773).
 * <ul>
 * <li>XP3: the members are his Stand and stay. The ones another user has loaded into a revolver he carries are let out
 * of it, as the recall lets them out, and the Joyful effect leaves the creatures that are not players (the core clears
 * the players').</li>
 * <li>XP1, XP2: the revolver bullets are projectiles on the core's base and go with the core's sweep.</li>
 * </ul>
 */
@EventBusSubscriber(modid = SexPistolsIds.MOD_ID)
public final class SexPistolsNullification {
    private SexPistolsNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity creature : level.getEntitiesOfClass(
                LivingEntity.class,
                event.getRegion(),
                creature -> creature.isAlive()
                        && !event.isCastersOwn(creature))) {
            if (!(creature instanceof Player)) {
                creature.removeEffect(SexPistolsEffects.JOYFUL);
            }
            if (creature.hasData(
                    SexPistolsAttachments.SEX_PISTOLS_COORDINATOR)) {
                releaseAttachedMembers(level, creature);
            }
        }
    }

    private static void releaseAttachedMembers(
            ServerLevel level, LivingEntity owner) {
        SexPistolsCoordinator coordinator =
                SexPistolsAttachments.coordinator(owner);
        // A member in flight rides a bullet, which the core's sweep discards.
        int attached = coordinator.loadedMemberMask()
                & ~coordinator.inFlightMemberMask()
                & 0x3F;
        if (attached == 0) {
            return;
        }
        if (owner instanceof Player player) {
            for (int slot = 0;
                    slot < player.getInventory().getContainerSize();
                    slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (stack.getItem() instanceof RevolverItem) {
                    RevolverMemberAttachments.detachMembers(
                            stack, attached);
                }
            }
        }
        coordinator.releaseAttachedMembers(
                level,
                owner,
                attached,
                owner.position().add(
                        0.0D, owner.getBbHeight() * 0.65D, 0.0D));
    }
}
