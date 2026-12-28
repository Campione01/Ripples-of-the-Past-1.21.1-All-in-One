package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.mandom.MandomTransfers;

// An armour stand lets itself and what it wears fall as a block does, which does not say whose the stacks were.
@Mixin(ArmorStand.class)
abstract class ArmorStandTransferMixin {
    @WrapMethod(method = "brokenByPlayer")
    private void rotpMandom$brokenByPlayer(ServerLevel level, DamageSource source, Operation<Void> original) {
        MandomTransfers.spilling(this, () -> original.call(level, source));
    }

    @WrapMethod(method = "brokenByAnything")
    private void rotpMandom$brokenByAnything(ServerLevel level, DamageSource source, Operation<Void> original) {
        MandomTransfers.spilling(this, () -> original.call(level, source));
    }
}
