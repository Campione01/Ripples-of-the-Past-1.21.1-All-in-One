package rotp.addons.kingcrimson.compat.voxy;

import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;

/** Links the empty-list helper before the first frame that can suppress sections. */
public final class KcVoxySodium {
    private static ChunkRenderListIterable empty;

    private KcVoxySodium() {}

    static boolean prepare() {
        if (empty != null) {
            return true;
        }
        try {
            empty = SortedRenderLists.empty();
            if (empty == null) {
                throw new IllegalStateException("Sodium returned no empty render list");
            }
            return true;
        } catch (RuntimeException | LinkageError failure) {
            String owner = "net/caffeinemc/mods/sodium/client/render/chunk/lists/SortedRenderLists";
            KcVoxyStatus.unavailable(new KcVoxyHostHooks.Problem(KcVoxyHostHooks.FAR, owner, "empty",
                    "()L" + owner + ";", failure.toString()));
            return false;
        }
    }

    public static ChunkRenderListIterable sections(ChunkRenderListIterable original) {
        return empty != null && KcVoxyFar.live() ? empty : original;
    }
}
