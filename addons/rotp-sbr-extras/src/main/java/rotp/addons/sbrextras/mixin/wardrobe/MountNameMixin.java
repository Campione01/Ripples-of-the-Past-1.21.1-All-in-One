package rotp.addons.sbrextras.mixin.wardrobe;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Horse;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.sbrextras.mount.MountSync;

@Mixin(Entity.class)
abstract class MountNameMixin {
    // Covers name tags, commands and clearing a name. The initial pairing handles names loaded from disk.
    @WrapMethod(method = "setCustomName")
    private void sbrExtras$refreshCoat(Component name, Operation<Void> original) {
        if ((Object) this instanceof Mob mount && (mount instanceof Horse || mount instanceof Camel)
                && !mount.level().isClientSide() && mount.isAddedToLevel()) {
            var previous = MountSync.coat(mount);
            original.call(name);
            if (!previous.equals(MountSync.coat(mount))) MountSync.refresh(mount);
        } else {
            original.call(name);
        }
    }
}
