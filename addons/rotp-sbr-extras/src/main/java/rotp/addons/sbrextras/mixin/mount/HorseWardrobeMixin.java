package rotp.addons.sbrextras.mixin.mount;

import net.minecraft.world.Container;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.mount.MountMenu;
import rotp.addons.sbrextras.mount.MountWardrobe;

@Mixin(HorseInventoryMenu.class)
abstract class HorseWardrobeMixin extends AbstractContainerMenu implements MountMenu.Host {
    @Shadow @Final private AbstractHorse horse;
    @Unique private MountMenu extras$mountMenu;

    protected HorseWardrobeMixin(MenuType<?> type, int id) {
        super(type, id);
    }

    // The third addSlot instruction constructs each ordinary chest slot, after saddle and body armor.
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", ordinal = 2,
            target = "Lnet/minecraft/world/inventory/HorseInventoryMenu;addSlot(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/world/inventory/Slot;"),
            index = 0)
    private Slot extras$chestPage(Slot slot) {
        return MountWardrobe.supports(horse) ? MountMenu.chestSlot(this, slot) : slot;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void extras$append(int id, Inventory inventory, Container container, AbstractHorse mount,
            int columns, CallbackInfo ci) {
        if (MountWardrobe.supports(mount)) {
            extras$mountMenu = new MountMenu(this, inventory, mount, this::addSlot);
        }
    }

    @Override
    public MountMenu extras$wardrobe() {
        return extras$mountMenu;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        return extras$mountMenu != null && extras$mountMenu.selectPage(button)
                || super.clickMenuButton(player, button);
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void extras$quickMove(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        if (extras$mountMenu != null) {
            ItemStack moved = extras$mountMenu.quickMove(index, this::moveItemStackTo);
            if (moved != null) {
                cir.setReturnValue(moved);
            }
        }
    }

    @ModifyArg(method = "quickMoveStack", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/inventory/HorseInventoryMenu;moveItemStackTo(Lnet/minecraft/world/item/ItemStack;IIZ)Z"),
            index = 2)
    private int extras$vanillaPlayerEnd(int end) {
        return extras$mountMenu == null ? end : extras$mountMenu.playerEnd();
    }
}
