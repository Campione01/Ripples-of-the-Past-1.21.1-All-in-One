package rotp.addons.tusk.effect;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.overwrite.TuskOverwriteProvider;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.simulation.EntitySimulations;

public final class InfiniteSpinState extends SavedData {
    static final String OWNER = "Owner";
    static final String GOLDEN = "Golden";
    static final String STARTED_AT = "StartedAt";
    static final String STEP = "Step";
    static final String RESTORED_TICKS = "RestoredTicks";

    private static final String DATA_KEY = "rotp_t:infinite_spin";
    private static final String FILE_NAME = "rotp_t_infinite_spin";
    private static final String NAIL_ANCHOR = "NailAnchor";
    private static final String PULL_PAUSE = "PullPause";
    private static final Factory<InfiniteSpinState> FACTORY = new Factory<>(InfiniteSpinState::new,
            InfiniteSpinState::load);

    /** Longer than Mandom's rewind reaches back. */
    private static final int ENDED_KEPT_TICKS = 200;

    private record Ended(UUID victim, CompoundTag state, long at) {}

    private final Map<UUID, CompoundTag> victims = new HashMap<>();
    // Not saved. Mandom puts back single beings and not this data, and of a player not the persistent data either.
    private final List<Ended> ended = new ArrayList<>();

    private static InfiniteSpinState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE_NAME);
    }

    private static InfiniteSpinState load(CompoundTag tag, HolderLookup.Provider registries) {
        InfiniteSpinState saved = new InfiniteSpinState();
        for (Tag entry : tag.getList("Victims", Tag.TAG_COMPOUND)) {
            CompoundTag victim = (CompoundTag) entry;
            if (victim.hasUUID("Victim") && victim.contains("State", Tag.TAG_COMPOUND)) {
                saved.victims.put(victim.getUUID("Victim"), victim.getCompound("State"));
            }
        }
        return saved;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        victims.forEach((id, data) -> {
            CompoundTag victim = new CompoundTag();
            victim.putUUID("Victim", id);
            victim.put("State", data.copy());
            list.add(victim);
        });
        tag.put("Victims", list);
        return tag;
    }

    @Nullable
    static CompoundTag find(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) {
            return null;
        }
        CompoundTag persistent = target.getPersistentData();
        // A copy carries its body's state in its own data under a UUID of its own: the record is the body's.
        if (EntitySimulations.isSimulated(target)) {
            return persistent.contains(DATA_KEY, Tag.TAG_COMPOUND) ? persistent.getCompound(DATA_KEY) : null;
        }
        InfiniteSpinState saved = get(level.getServer());
        CompoundTag state = saved.victims.get(target.getUUID());
        if (state == null && persistent.contains(DATA_KEY, Tag.TAG_COMPOUND)) {
            state = persistent.getCompound(DATA_KEY);
            saved.victims.put(target.getUUID(), state);
            saved.setDirty();
        }
        if (state != null && persistent.get(DATA_KEY) != state) {
            persistent.put(DATA_KEY, state);
        }
        return state;
    }

    static CompoundTag start(ServerLevel level, LivingEntity target, @Nullable LivingEntity owner,
                             boolean golden, int step) {
        CompoundTag state = new CompoundTag();
        if (owner != null) {
            state.putUUID(OWNER, owner.getUUID());
        }
        state.putBoolean(GOLDEN, golden);
        state.putLong(STARTED_AT, level.getGameTime());
        state.putInt(STEP, step);
        return store(level, target, state);
    }

    static void anchorNail(CompoundTag state, ServerLevel level, Vec3 feet) {
        CompoundTag anchor = new CompoundTag();
        // Even a second hit on the same tick at exactly the same point is a new anchor.
        anchor.putUUID("Identity", UUID.randomUUID());
        anchor.putString("Dimension", level.dimension().location().toString());
        anchor.putDouble("X", feet.x);
        anchor.putDouble("Y", feet.y);
        anchor.putDouble("Z", feet.z);
        state.put(NAIL_ANCHOR, anchor);
    }

    @Nullable
    static Vec3 nailAnchor(CompoundTag state, ServerLevel level) {
        if (!(state.get(NAIL_ANCHOR) instanceof CompoundTag anchor)
                || !level.dimension().location().toString().equals(anchor.getString("Dimension"))
                || !anchor.contains("X", Tag.TAG_DOUBLE) || !anchor.contains("Y", Tag.TAG_DOUBLE)
                || !anchor.contains("Z", Tag.TAG_DOUBLE)) {
            return null;
        }
        return new Vec3(anchor.getDouble("X"), anchor.getDouble("Y"), anchor.getDouble("Z"));
    }

    // Unlike find(), a preview must not adopt, attach or create any saved state.
    @Nullable
    private static CompoundTag view(ServerLevel level, LivingEntity body) {
        if (!EntitySimulations.isSimulated(body)) {
            InfiniteSpinState saved = level.getServer().overworld().getDataStorage().get(FACTORY, FILE_NAME);
            if (saved != null && saved.victims.containsKey(body.getUUID())) {
                return saved.victims.get(body.getUUID());
            }
        }
        return body.getPersistentData().get(DATA_KEY) instanceof CompoundTag state ? state : null;
    }

    @Nullable
    public static String pullGeneration(ServerLevel level, LivingEntity body) {
        CompoundTag state = view(level, body);
        if (state == null || !state.getBoolean(GOLDEN) || nailAnchor(state, level) == null) {
            return null;
        }
        // Older anchors have no Identity. Their owner, start, dimension and exact feet still identify the hit.
        String identity = body.getUUID() + "/" + state.get(OWNER) + "/" + state.getLong(STARTED_AT)
                + "/" + state.getCompound(NAIL_ANCHOR);
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
    }

    public static boolean hasPause(ServerLevel level, LivingEntity body, long now) {
        CompoundTag state = view(level, body);
        return state != null && state.get(PULL_PAUSE) instanceof CompoundTag pause && now < pause.getLong("Until");
    }

    public static void pausePull(ServerLevel level, LivingEntity body, UUID record, long until) {
        CompoundTag state = find(body);
        CompoundTag pause = new CompoundTag();
        pause.putUUID("Record", record);
        pause.putUUID("Body", body.getUUID());
        pause.putLong("Until", until);
        state.put(PULL_PAUSE, pause);
        dirty(level, body);
    }

    static boolean pullPaused(ServerLevel level, LivingEntity body, CompoundTag state) {
        if (!(state.get(PULL_PAUSE) instanceof CompoundTag pause) || !body.getUUID().equals(pause.getUUID("Body"))) {
            return false;
        }
        if (level.getServer().overworld().getGameTime() < pause.getLong("Until")) {
            return true;
        }
        state.remove(PULL_PAUSE);
        dirty(level, body);
        OverwriteLifecycle.complete(level.getServer(), TuskOverwriteProvider.HANDLER, pause.getUUID("Record"));
        return false;
    }

    public static RestoreOutcome resolvePause(ServerLevel level, LivingEntity body, UUID record, String generation,
                                              long now, boolean undo) {
        CompoundTag state = view(level, body);
        if (state == null) return RestoreOutcome.FINISHED;
        if (!generation.equals(pullGeneration(level, body))) return RestoreOutcome.SUPERSEDED;
        if (!(state.get(PULL_PAUSE) instanceof CompoundTag pause)) return RestoreOutcome.FINISHED;
        if (!pause.getUUID("Record").equals(record)) return RestoreOutcome.SUPERSEDED;
        boolean expired = now >= pause.getLong("Until");
        if (!undo && !expired) return RestoreOutcome.ACTIVE;
        state.remove(PULL_PAUSE);
        dirty(level, body);
        return expired ? RestoreOutcome.FINISHED : RestoreOutcome.RESTORED;
    }

    static CompoundTag adopt(ServerLevel level, LivingEntity target, CompoundTag moved) {
        return store(level, target, moved.copy());
    }

    private static CompoundTag store(ServerLevel level, LivingEntity target, CompoundTag state) {
        target.getPersistentData().put(DATA_KEY, state);
        if (!EntitySimulations.isSimulated(target)) {
            InfiniteSpinState saved = get(level.getServer());
            saved.victims.put(target.getUUID(), state);
            saved.setDirty();
        }
        return state;
    }

    static void dirty(ServerLevel level, LivingEntity target) {
        if (!EntitySimulations.isSimulated(target)) {
            get(level.getServer()).setDirty();
        }
    }

    static void clear(ServerLevel level, LivingEntity target) {
        InfiniteSpinState saved = get(level.getServer());
        CompoundTag previous = saved.victims.remove(target.getUUID());
        if (previous != null && previous.get(PULL_PAUSE) instanceof CompoundTag pause) {
            OverwriteLifecycle.complete(level.getServer(), TuskOverwriteProvider.HANDLER, pause.getUUID("Record"));
        }
        if (previous != null) {
            previous.remove(PULL_PAUSE);
            previous.remove(RESTORED_TICKS);
            long now = level.getGameTime();
            saved.ended.removeIf(spin -> now - spin.at() > ENDED_KEPT_TICKS);
            saved.ended.add(new Ended(target.getUUID(), previous, now));
            saved.setDirty();
        }
        target.getPersistentData().remove(DATA_KEY);
    }

    /** A record of an older save says no start: it began before anything a rewind of seconds can reach. */
    static boolean beganAfter(CompoundTag state, long gameTime) {
        return state.contains(STARTED_AT) && state.getLong(STARTED_AT) > gameTime;
    }

    /** Takes up the rotation again that was on the target at that game time and has ended since, if there was one. */
    static void resumeFrom(ServerLevel level, LivingEntity target, long gameTime) {
        for (Ended spin : get(level.getServer()).ended) {
            if (spin.victim().equals(target.getUUID()) && spin.at() > gameTime && !beganAfter(spin.state(), gameTime)) {
                adopt(level, target, spin.state());
                return;
            }
        }
    }

    static boolean contains(MinecraftServer server, UUID target) {
        return get(server).victims.containsKey(target);
    }
}
