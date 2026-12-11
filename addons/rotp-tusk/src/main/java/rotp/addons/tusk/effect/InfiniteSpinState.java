package rotp.addons.tusk.effect;

import java.util.HashMap;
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
import rotp.core.api.simulation.EntitySimulations;

public final class InfiniteSpinState extends SavedData {
    static final String OWNER = "Owner";
    static final String GOLDEN = "Golden";
    static final String STARTED_AT = "StartedAt";
    static final String STEP = "Step";

    private static final String DATA_KEY = "rotp_t:infinite_spin";
    private static final String FILE_NAME = "rotp_t_infinite_spin";
    private static final Factory<InfiniteSpinState> FACTORY = new Factory<>(InfiniteSpinState::new,
            InfiniteSpinState::load);

    private final Map<UUID, CompoundTag> victims = new HashMap<>();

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
        if (saved.victims.remove(target.getUUID()) != null) {
            saved.setDirty();
        }
        target.getPersistentData().remove(DATA_KEY);
    }

    static boolean contains(MinecraftServer server, UUID target) {
        return get(server).victims.containsKey(target);
    }
}
