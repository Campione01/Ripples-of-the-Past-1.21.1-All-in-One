package rotp.addons.highwaystar.smell;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.google.common.collect.Sets;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;

/** The 1.16 smell_targets player capability: every creature the user has smelled, and the one picked for tracking. */
public final class SmellTargets {
    public static final Codec<SmellTargets> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.listOf().fieldOf("targets").forGetter(targets -> new ArrayList<>(targets.targets)),
            UUIDUtil.CODEC.optionalFieldOf("selected").forGetter(targets -> Optional.ofNullable(targets.selected)),
            UUIDUtil.CODEC.optionalFieldOf("room_scent").forGetter(targets -> Optional.ofNullable(targets.roomScent))
    ).apply(instance, SmellTargets::new));

    private final Set<UUID> targets = new LinkedHashSet<>();
    @Nullable private UUID selected;
    @Nullable private UUID roomScent;

    public SmellTargets() {}

    private SmellTargets(List<UUID> targets, Optional<UUID> selected, Optional<UUID> roomScent) {
        this.targets.addAll(targets);
        this.selected = selected.orElse(null);
        this.roomScent = roomScent.orElse(null);
    }

    public Set<UUID> getTargets() {
        // A creature can be known by both Smell and the Room. Replacing the Room's scent keeps the former.
        return roomScent == null ? targets : Sets.union(targets, Set.of(roomScent));
    }

    public void takeRoomScent(UUID uuid) {
        roomScent = uuid;
        selected = uuid;
    }

    public void addTarget(UUID uuid) {
        targets.add(uuid);
    }

    public void removeTarget(UUID uuid) {
        targets.remove(uuid);
        if (uuid != null && uuid.equals(roomScent)) {
            roomScent = null;
        }
        if (uuid != null && uuid.equals(selected)) {
            selected = null;
        }
    }

    public void clear() {
        targets.clear();
        roomScent = null;
        selected = null;
    }

    @Nullable
    public UUID getSelectedTrackingTarget() {
        return selected;
    }

    public void setSelectedTrackingTarget(@Nullable UUID uuid) {
        selected = uuid;
    }
}
