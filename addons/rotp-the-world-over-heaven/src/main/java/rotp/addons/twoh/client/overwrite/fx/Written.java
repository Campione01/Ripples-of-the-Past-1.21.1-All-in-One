package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A running release that is drawn the realistic way, as it is in one frame; {@link OwFx#written} hands them out.
 *
 * @param flares   the one picture of every write: the Stand's aura flares up on what is written on. False for a block, and
 *                 for a thing that is taken away: a front runs over it
 * @param entityId the body it is on, -1 where there is none: a block, a place, where somebody was taken away from
 * @param feet     where the target stands now (a thing that is gone: where it stood), in the world; for a flare on a thing as
 *                 {@link WritePlace} has it
 * @param width    in blocks, as is the height
 * @param age      ticks since the release, or since the target has come to this place, with the partial tick
 * @param share    0 to 1: how much of it is left besides, less than 1 while the body it is on dies
 * @param seenFrom where the viewer's eye was as it began
 * @param ownEyes  the viewer looks out of this very body
 * @param block    the written block, null for anything else
 * @param was      what stood there as this client heard of the write: the old block, or the new one when that was quicker
 */
public record Written(boolean flares, int entityId, Vec3 feet, float width, float height, float age, float share, int seed,
        Vec3 seenFrom, boolean ownEyes, @Nullable BlockPos block, @Nullable BlockState was) {}
