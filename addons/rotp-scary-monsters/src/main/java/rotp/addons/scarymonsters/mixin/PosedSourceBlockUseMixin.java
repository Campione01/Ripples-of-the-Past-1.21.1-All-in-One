package rotp.addons.scarymonsters.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.scarymonsters.object.SourcePose;

@Mixin(ServerPlayerGameMode.class)
abstract class PosedSourceBlockUseMixin {
    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void scaryMonsters$afterUsingSource(ServerPlayer player, Level level, ItemStack stack,
            InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> result) {
        if (result.getReturnValue().consumesAction() && level instanceof ServerLevel server) {
            SourcePose.usedBlock(server, hit.getBlockPos(), player);
        }
    }
}
