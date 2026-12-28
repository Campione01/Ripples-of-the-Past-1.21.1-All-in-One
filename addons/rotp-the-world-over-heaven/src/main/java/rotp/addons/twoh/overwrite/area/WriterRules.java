package rotp.addons.twoh.overwrite.area;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.undo.Aging;
import rotp.core.api.history.AreaRules;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.powersystem.standpower.StandPower;

/**
 * What stays when a writer has a place go back: what they may not write on, and they themselves with their Stand.
 *
 * @param operation what they write, as it stands on the write's label
 */
record WriterRules(ServerPlayer writer, ResourceLocation operation) implements AreaRules {
    /** The undo asks nobody: it gives a place back. */
    record OfAnUndo(boolean leavesOwnersBag) implements AreaRules {
        @Override
        public boolean changedByItself(ServerLevel level, BlockPos pos, BlockState written, BlockState now) {
            return Aging.turnsInto(written.getBlock(), now.getBlock());
        }
    }

    @Override
    public Rewinder rewinder() {
        return new Rewinder(operation, writer.getUUID());
    }

    @Override
    public boolean leavesBlock(ServerLevel level, BlockPos pos) {
        return !BlockOverwrites.mayWrite(writer, pos, level.getBlockState(pos));
    }

    @Override
    public boolean leavesEntity(Entity entity) {
        var power = StandPower.get(writer);
        return entity == writer || power != null && entity == power.getSummonedStandEntity()
                || !HostileWrites.allowed(writer, entity) || HostileWrites.hasWholeCorpse(writer, entity);
    }
}
