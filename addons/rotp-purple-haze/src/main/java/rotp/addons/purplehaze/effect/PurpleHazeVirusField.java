package rotp.addons.purplehaze.effect;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;

/** A virus grant and the recipients released from that cloud or aura activation. */
public final class PurpleHazeVirusField {
    private final UUID id;
    private final Set<UUID> released = new HashSet<>();

    public PurpleHazeVirusField() {
        this(UUID.randomUUID());
    }

    public PurpleHazeVirusField(UUID id) {
        this.id = id;
    }

    public UUID id() {
        return id;
    }

    public boolean canInfect(LivingEntity target) {
        return !released.contains(target.getUUID());
    }

    public void release(LivingEntity target) {
        if (canInfect(target) && PurpleHazeVirusEffect.releaseFieldInfection(target, id)) {
            released.add(target.getUUID());
        }
    }

    public void saveRelief(CompoundTag tag) {
        if (!released.isEmpty()) {
            ListTag entries = new ListTag();
            released.forEach(uuid -> entries.add(NbtUtils.createUUID(uuid)));
            tag.put("ReleasedTargets", entries);
        }
    }

    public void loadRelief(CompoundTag tag) {
        released.clear();
        for (Tag entry : tag.getList("ReleasedTargets", Tag.TAG_INT_ARRAY)) {
            if (entry instanceof IntArrayTag uuid && uuid.size() == 4) {
                released.add(NbtUtils.loadUUID(uuid));
            }
        }
    }
}
