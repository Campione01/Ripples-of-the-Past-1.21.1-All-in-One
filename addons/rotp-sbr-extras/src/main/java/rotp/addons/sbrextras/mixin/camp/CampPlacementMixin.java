package rotp.addons.sbrextras.mixin.camp;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.sbrextras.camp.CampPlacement;

@Mixin(ChunkGeneratorStructureState.class)
abstract class CampPlacementMixin {
    @ModifyArg(method = {"createForNormal", "createForFlat"}, index = 4, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;<init>("
                    + "Lnet/minecraft/world/level/levelgen/RandomState;"
                    + "Lnet/minecraft/world/level/biome/BiomeSource;JJLjava/util/List;)V"))
    private static List<Holder<StructureSet>> rotpSbrExtras$campPlacement(List<Holder<StructureSet>> sets) {
        return CampPlacement.apply(sets);
    }
}
