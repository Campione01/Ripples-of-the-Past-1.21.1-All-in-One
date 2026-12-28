package rotp.addons.echoes.mixin;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.echoes.state.EchoesDisc;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;
import rotp.core.powersystem.standpower.StandInstance;

@Mixin(value = StandDiscItem.class, remap = false)
abstract class StandDiscMixin {
    @Inject(method = "withStand", at = @At("RETURN"))
    private static void echoes$write(StandInstance stand, CallbackInfoReturnable<ItemStack> cir) {
        EchoesDisc.write(cir.getReturnValue(), stand);
    }

    @ModifyVariable(method = "use", at = @At("STORE"), ordinal = 0)
    private StandWrittenOnDisc echoes$use(StandWrittenOnDisc stored, Level level, Player player, InteractionHand hand) {
        return EchoesDisc.read(player.getItemInHand(hand), stored);
    }

    @ModifyVariable(method = "giveStandFromDisc", at = @At("STORE"), ordinal = 0)
    private static StandWrittenOnDisc echoes$dispense(StandWrittenOnDisc stored, LivingEntity target, ItemStack stack) {
        return EchoesDisc.read(stack, stored);
    }

    @ModifyVariable(method = "getStandInstance", at = @At("STORE"), ordinal = 0)
    private static StandWrittenOnDisc echoes$instance(StandWrittenOnDisc stored, ItemStack stack) {
        return EchoesDisc.read(stack, stored);
    }

    @ModifyVariable(method = "appendHoverText", at = @At("STORE"), ordinal = 0)
    private StandWrittenOnDisc echoes$tooltip(StandWrittenOnDisc stored, ItemStack stack) {
        return EchoesDisc.read(stack, stored);
    }
}
