package rotp.addons.twoh.overwrite.undo;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.KindNames;

/** What an author made of other blocks and things, asked where that stands now. Server thread, in a loaded chunk. */
public final class FormWrites {
    private static final ResourceLocation FORM = TheWorldOverHeavenAddon.id("form");

    /** @param former what it was before; null for something made out of nothing */
    public record Row(WriteLog.Write write, @Nullable Component former) {}

    private FormWrites() {}

    /** Whether it made something else of what it took. */
    public static boolean is(WriteLog.Write write) {
        return write.operation().equals(FORM);
    }

    /** By what write of his the block here is what it is; null when it is so by none. */
    public static @Nullable Row on(ServerLevel level, BlockPos pos, UUID author) {
        for (var cover : CoveredCells.on(level, pos).reversed()) {
            if (cover.stateOnly()) continue;
            if (!cover.put(level.getBlockState(pos))) return null;
            var before = cover.before();
            return row(WriteLog.find(level.getServer(), cover.write()), author,
                    before.isAir() ? null : KindNames.of(before.getBlock()));
        }
        return null;
    }

    /** The same for a creature, a dropped item or any other thing. */
    public static @Nullable Row on(Entity thing, UUID author) {
        return row(WriteLog.maker(thing.getServer(), thing.getUUID()), author, null);
    }

    /** @param own what was here itself, for a write that took things of several names */
    private static @Nullable Row row(@Nullable WriteLog.Write write, UUID author, @Nullable Component own) {
        return write == null || !is(write) || !write.author().equals(author) ? null
                : new Row(write, write.alike() ? write.first().orElse(null) : own);
    }
}
