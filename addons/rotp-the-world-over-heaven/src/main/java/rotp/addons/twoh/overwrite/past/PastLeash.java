package rotp.addons.twoh.overwrite.past;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import org.jetbrains.annotations.Nullable;

/** Who or what holds the lead of a being: somebody, a post, or nothing when it is on none. */
record PastLeash(Optional<UUID> holder, Optional<BlockPos> post) {
    static final PastLeash NONE = new PastLeash(Optional.empty(), Optional.empty());
    static final Codec<PastLeash> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("holder").forGetter(PastLeash::holder),
            BlockPos.CODEC.optionalFieldOf("post").forGetter(PastLeash::post)
    ).apply(instance, PastLeash::new));

    static PastLeash of(Mob mob) {
        Leashable.LeashData leash = mob.getLeashData();
        if (leash == null) return NONE;
        // After a load the game looks for the holder only at its next tick.
        if (leash.leashHolder == null) {
            return leash.delayedLeashInfo == null ? NONE
                    : new PastLeash(leash.delayedLeashInfo.left(), leash.delayedLeashInfo.right());
        }
        return leash.leashHolder instanceof LeashFenceKnotEntity knot ? new PastLeash(Optional.empty(), Optional.of(knot.getPos()))
                : heldBy(leash.leashHolder);
    }

    static PastLeash heldBy(Entity holder) {
        return new PastLeash(Optional.of(holder.getUUID()), Optional.empty());
    }

    boolean isNone() {
        return holder.isEmpty() && post.isEmpty();
    }

    /** It stays on none when whoever held it is not near any more, or the post is gone. */
    void put(Mob mob) {
        if (mob.isLeashed()) mob.dropLeash(true, false);
        else mob.setLeashData(null);
        Entity now = find((ServerLevel) mob.level());
        if (now != null && now.isAlive() && now.distanceTo(mob) <= Leashable.LEASH_TOO_FAR_DIST) mob.setLeashedTo(now, true);
    }

    @Nullable
    private Entity find(ServerLevel level) {
        if (holder.isPresent()) return level.getEntity(holder.get());
        return post.filter(pos -> level.isLoaded(pos) && level.getBlockState(pos).is(BlockTags.FENCES))
                .map(pos -> LeashFenceKnotEntity.getOrCreateKnot(level, pos)).orElse(null);
    }
}
