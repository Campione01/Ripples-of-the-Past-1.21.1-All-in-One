package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.twoh.realm.RealmCopyProtection;

@Mixin(FallingBlockEntity.class)
abstract class RealmCopyFallingBlockMixin {
    @Redirect(method = "fall", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean twoh$denyCopiedFallingEntity(Level targetLevel, Entity entity,
            Level level, BlockPos pos, BlockState state) {
        // Vanilla has already removed the unsupported state. Suppress its movable, lootable entity at the source.
        if (RealmCopyProtection.protects(level, pos, state)) {
            return false;
        }
        return targetLevel.addFreshEntity(entity);
    }
}
