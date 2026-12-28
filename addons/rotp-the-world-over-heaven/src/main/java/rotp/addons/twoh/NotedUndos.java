package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.twoh.overwrite.SavedNames;

/** Undos that wait for their target, and what their authors still have to be told. */
final class NotedUndos extends SavedData {
    static final String DATA_NAME = "rotp_twoh_undo_notes";
    private static final int VERSION = 1;
    private static final Factory<NotedUndos> FACTORY = new Factory<>(NotedUndos::new, NotedUndos::load);

    /**
     * An undo that waits.
     *
     * @param label   what the author's list called the row
     * @param pressed whether the author asked for it themselves; a note of an older version does not say and counts as theirs
     */
    record Waiting(UUID id, UUID author, OwnWrites.Kind kind, Component label, boolean pressed) {
        private static final Codec<Waiting> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Waiting::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Waiting::author),
                Codec.STRING.xmap(OwnWrites.Kind::valueOf, OwnWrites.Kind::name).fieldOf("kind").forGetter(Waiting::kind),
                SavedNames.CODEC.fieldOf("label").forGetter(Waiting::label),
                Codec.BOOL.optionalFieldOf("pressed", true).forGetter(Waiting::pressed)
        ).apply(instance, Waiting::new));
    }

    private record Untold(UUID author, List<Component> lines) {
        private static final Codec<Untold> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("author").forGetter(Untold::author),
                SavedNames.CODEC.listOf().fieldOf("lines").forGetter(Untold::lines)
        ).apply(instance, Untold::new));
    }

    private final Map<UUID, Waiting> waiting = new LinkedHashMap<>();
    private final Map<UUID, List<Component>> untold = new HashMap<>();

    static NotedUndos get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    Collection<Waiting> waiting() {
        return List.copyOf(waiting.values());
    }

    boolean waits(UUID id) {
        return waiting.containsKey(id);
    }

    /** What its author has pressed stays their own undo, whoever else asks for it as well. */
    void note(Waiting undo) {
        var noted = waiting.get(undo.id());
        if (noted != null && noted.pressed() && !undo.pressed()) return;
        waiting.put(undo.id(), undo);
        if (!undo.equals(noted)) setDirty();
    }

    Waiting forget(UUID id) {
        var undo = waiting.remove(id);
        if (undo != null) setDirty();
        return undo;
    }

    void keep(UUID author, Component line) {
        untold.computeIfAbsent(author, ignored -> new ArrayList<>()).add(line);
        setDirty();
    }

    List<Component> takeUntold(UUID author) {
        var lines = untold.remove(author);
        if (lines == null) return List.of();
        setDirty();
        return lines;
    }

    private static NotedUndos load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new NotedUndos();
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        for (Tag entry : tag.getList("waiting", Tag.TAG_COMPOUND)) {
            Waiting.CODEC.parse(ops, entry).resultOrPartial(NotedUndos::unread)
                    .ifPresent(undo -> data.waiting.put(undo.id(), undo));
        }
        for (Tag entry : tag.getList("untold", Tag.TAG_COMPOUND)) {
            Untold.CODEC.parse(ops, entry).resultOrPartial(NotedUndos::unread)
                    .ifPresent(notes -> data.untold.put(notes.author(), new ArrayList<>(notes.lines())));
        }
        return data;
    }

    private static void unread(String reason) {
        LogUtils.getLogger().warn("Dropping an unreadable noted undo: {}", reason);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        tag.putInt("version", VERSION);
        tag.put("waiting", Waiting.CODEC.listOf().encodeStart(ops, List.copyOf(waiting.values())).getOrThrow());
        tag.put("untold", Untold.CODEC.listOf().encodeStart(ops, untold.entrySet().stream()
                .map(entry -> new Untold(entry.getKey(), entry.getValue())).toList()).getOrThrow());
        return tag;
    }
}
