package rotp.addons.maidinheaven.compat.tlm;

import com.github.tartaricacid.touhoulittlemaid.api.event.InteractMaidEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;

import rotp.addons.maidinheaven.ops.MihOperations;

final class MihDiscGift {
    private MihDiscGift() {}

    static void register(IEventBus game) {
        game.addListener(MihDiscGift::onInteract);
    }

    private static void onInteract(InteractMaidEvent event) {
        EntityMaid maid = event.getMaid();
        ItemStack stack = event.getStack();
        if (!event.getPlayer().isShiftKeyDown() || MihOperations.giftable(event.getPlayer(), maid, stack) == null) {
            return;
        }
        if (event.getPlayer() instanceof ServerPlayer owner) {
            MihOperations.gift(owner, maid, stack);
        }
        // Both sides must suppress the TLM screen and item use for the gift click.
        event.setCanceled(true);
    }
}
