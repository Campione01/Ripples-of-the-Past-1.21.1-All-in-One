package rotp.addons.d4c.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;

@Mixin(AbstractContainerMenu.class)
public abstract class CreativeCorpseMenuMixin {
    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void d4c$rejectCorpseClone(int slot, int button, ClickType type, Player player, CallbackInfo callback) {
        if (!(player instanceof ServerPlayer serverPlayer) || !player.hasInfiniteMaterials()
                || !D4CCorpseRegistry.enforced(serverPlayer.server)) {
            return;
        }
        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        boolean clone = type == ClickType.CLONE && menu.getCarried().isEmpty() && slot >= 0 && slot < menu.slots.size()
                && D4CSaintCorpse.isCorpse(menu.getSlot(slot).getItem());
        boolean fillDrag = type == ClickType.QUICK_CRAFT && AbstractContainerMenu.getQuickcraftType(button) == 2
                && D4CSaintCorpse.isCorpse(menu.getCarried());
        if (clone || fillDrag) {
            callback.cancel();
            serverPlayer.displayClientMessage(Component.translatable("d4c.saint_corpse.issue.creative_denied"), true);
        }
    }
}
