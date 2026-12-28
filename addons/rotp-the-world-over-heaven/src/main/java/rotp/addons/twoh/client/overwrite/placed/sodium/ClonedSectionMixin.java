package rotp.addons.twoh.client.overwrite.placed.sodium;

import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ReferenceMap;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.client.overwrite.placed.ChunkPaint;
import rotp.addons.twoh.client.overwrite.placed.DrawnCells;
import rotp.addons.twoh.client.overwrite.placed.LookLight;
import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;
import rotp.addons.twoh.compat.SodiumLooksGuard;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/** The copy of a section from which Sodium draws it and those beside it. It is made on the client's own thread. */
@Pseudo
@Mixin(targets = SodiumLooksGuard.SECTION_COPY, remap = false)
abstract class ClonedSectionMixin {
    @Shadow @Final @Mutable @Nullable private Int2ReferenceMap<BlockEntity> blockEntityMap;
    @Shadow @Final @Mutable @Nullable private PalettedContainerRO<BlockState> blockData;
    @Shadow @Final private DataLayer[] lightDataArrays;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void twoh$paintLooks(Level level, LevelChunk chunk, @Nullable LevelChunkSection section, SectionPos pos, CallbackInfo callback) {
        if (!PlacedLooks.any() || section == null) return;
        List<Part> drawn = DrawnCells.in(chunk, pos.minBlockY(), pos.maxBlockY());
        if (!drawn.isEmpty()) {
            blockData = ChunkPaint.painted(blockData, drawn);
            blockEntityMap = ChunkPaint.painted(chunk, blockEntityMap, drawn);
        }
        LookLight.shine(chunk, pos, lightDataArrays);
    }
}
