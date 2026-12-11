package rotp.addons.twoh;

import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.core.api.history.SilentBlocks;

/** The world write for a single block converted to an entity. */
final class TwohBlockObjectForms {
    private TwohBlockObjectForms() {}

    record Plan(Resolution source, @Nullable BlockEntity blockEntity, EntityType<?> output, boolean livingResult, boolean permanent) {
        @Nullable Entity commit(ServerPlayer author, Supplier<Resolution> current) {
            var level = author.serverLevel();
            BlockPos pos = source.position();
            if (!sourceMatches(author, current.get()) || !ObjectErasure.permitted(author, source)
                    || !sourceMatches(author, current.get())) {
                return null;
            }

            var entity = output.create(level);
            if (entity == null) {
                return null;
            }
            Vec3 origin = Vec3.atBottomCenterOf(pos);
            boolean committed = false;
            try {
                if (livingResult) {
                    if (!(entity instanceof LivingEntity creature)) return null;
                    creature.setHealth(creature.getMaxHealth());
                }
                entity.moveTo(origin.x, origin.y, origin.z, 0, 0);
                if (!permanent) {
                    TwohRealm.ownSessionId(author).filter(session -> TwohRealm.containsRulePosition(level, pos, session))
                            .ifPresent(session -> TwohSoulEnergy.markRealmBound(entity, session));
                }
                if (!fits(author, pos, entity) || !level.addFreshEntity(entity)
                        || !entity.isAlive() || VesselLocations.entityAt(level, VesselLocations.entity(entity)) != entity
                        || !entity.position().equals(origin) || StandProof.carriesProtected(entity)
                        || !sourceMatches(author, current.get()) || !fits(author, pos, entity)) {
                    return null;
                }
                // Leave the original and its contents in place through cancellable spawn and protection hooks.
                committed = SilentBlocks.set(level, pos, Blocks.AIR.defaultBlockState());
                return committed ? entity : null;
            } finally {
                if (!committed) {
                    entity.discard();
                }
            }
        }

        private boolean sourceMatches(ServerPlayer author, Resolution current) {
            return current.code() == Code.OK && source.position().equals(current.position())
                    && source.state() == current.state() && current.entity() == null
                    && author.serverLevel().getBlockEntity(source.position()) == blockEntity
                    && OverwriteEntityCatalogue.formResult(output, author.serverLevel())
                    && ObjectErasure.quote(author, current).code() == Code.OK;
        }

        private static boolean fits(ServerPlayer author, BlockPos source, Entity output) {
            var level = author.serverLevel();
            var bounds = output.getBoundingBox();
            if (!level.getWorldBorder().isWithinBounds(bounds) || bounds.minY < level.getMinBuildHeight()
                    || bounds.maxY > level.getMaxBuildHeight() || !level.getEntityCollisions(output, bounds).isEmpty()) {
                return false;
            }
            var blocks = new BlockCollisions<BlockPos>(level, output, bounds, false, (pos, shape) -> pos);
            while (blocks.hasNext()) {
                if (!blocks.next().equals(source)) {
                    return false;
                }
            }
            return true;
        }
    }
}
