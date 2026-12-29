package rotp.addons.d4c.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.d4c.D4CLoveTrainManga;

// Mandom restores the effects separately, from the original sample rather than the merged inventory.
@Pseudo
@Mixin(targets = "rotp.addons.mandom.state.MandomEntityRestore", remap = false)
abstract class CorpseMandomMixin {
    @ModifyArg(method = "load(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;"
            + "Lrotp/addons/mandom/state/MandomEntitySnapshot;Lnet/minecraft/nbt/CompoundTag;"
            + "Ljava/util/Set;Ljava/util/List;Z)V", index = 1, at = @At(value = "INVOKE",
            target = "Lrotp/addons/mandom/state/MandomEntityRestore;restoreSnapshotEffects("
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/nbt/CompoundTag;)V"))
    private static CompoundTag d4c$keepEffects(Entity entity, CompoundTag sample) {
        return entity instanceof LivingEntity living ? D4CLoveTrainManga.effectsWithLoan(living, sample) : sample;
    }

    // An older Mandom has no such step before the restore.
    @ModifyArg(method = "endLaterEffects", index = 1, require = 0, at = @At(value = "INVOKE",
            target = "Lrotp/addons/mandom/state/MandomEntityRestore;endEffectsBeyond("
                    + "Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/nbt/CompoundTag;)V"))
    private static CompoundTag d4c$keepTrain(LivingEntity player, CompoundTag sample) {
        return D4CLoveTrainManga.effectsWithLoan(player, sample);
    }
}
