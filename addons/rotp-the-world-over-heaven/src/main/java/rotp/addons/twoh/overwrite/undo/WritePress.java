package rotp.addons.twoh.overwrite.undo;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** One press of an author. It can hold several operations; each of them with one result is a row of its own. */
public final class WritePress {
    private record Kind(ResourceLocation operation, Optional<Component> result, int seconds, Optional<UUID> realm) {}

    private final ServerPlayer author;
    private final Map<Kind, WriteRun> runs = new HashMap<>();

    public WritePress(ServerPlayer author) {
        this.author = author;
    }

    /**
     * @param result  what everything becomes, null for an erasure
     * @param seconds how long it stays so before it is taken back by itself; 0 until an undo
     */
    public WriteRun run(ResourceLocation operation, @Nullable Component result, int seconds) {
        return run(operation, result, seconds, Optional.empty());
    }

    /** @param realm the arena of the Dark Dimension that it is taken back with; empty when it lasts */
    public WriteRun run(ResourceLocation operation, @Nullable Component result, int seconds, Optional<UUID> realm) {
        return runs.computeIfAbsent(new Kind(operation, Optional.ofNullable(result), seconds, realm),
                ignored -> new WriteRun(author, operation, result, seconds, realm.orElse(null)));
    }

    public void finish() {
        runs.values().forEach(WriteRun::finish);
    }
}
