package rotp.addons.softandwet.plunder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetPayloads;
import rotp.core.api.history.BodyTraces;

public record PlunderedState(List<Entry> entries, long sightCooldownUntil) implements BodyTraces {
    public static final PlunderedState EMPTY = new PlunderedState(List.of(), 0);
    public static final Codec<PlunderedState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Entry.CODEC.listOf().fieldOf("entries").forGetter(PlunderedState::entries),
            Codec.LONG.optionalFieldOf("sight_cooldown_until", 0L).forGetter(PlunderedState::sightCooldownUntil)
    ).apply(instance, PlunderedState::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlunderedState> STREAM_CODEC =
            ByteBufCodecs.fromCodec(CODEC).cast();

    public PlunderedState {
        entries = List.copyOf(entries);
    }

    public static PlunderedState get(LivingEntity target) {
        PlunderedState stored = target.getExistingDataOrNull(SoftAndWetAddon.PLUNDERED);
        return stored == null ? EMPTY : stored;
    }

    static void update(LivingEntity target, PlunderedState state) {
        if (state.isEmpty()) {
            target.removeData(SoftAndWetAddon.PLUNDERED);
        } else {
            target.setData(SoftAndWetAddon.PLUNDERED, state);
        }
        SoftAndWetPayloads.syncPlundered(target, state);
    }

    // a rewind removes this without a packet, and the clients' copy would stay
    @Override
    public void onBodyPutBack(LivingEntity body) {
        SoftAndWetPayloads.syncPlundered(body, EMPTY);
    }

    public boolean isEmpty() {
        return entries.isEmpty() && sightCooldownUntil == 0;
    }

    public boolean has(PlunderKind kind) {
        return entry(kind) != null;
    }

    @Nullable
    public Entry entry(PlunderKind kind) {
        for (Entry entry : entries) {
            if (entry.kind() == kind) {
                return entry;
            }
        }
        return null;
    }

    PlunderedState with(Entry entry, long cooldownUntil) {
        List<Entry> updated = new ArrayList<>(entries);
        updated.removeIf(previous -> previous.kind() == entry.kind());
        updated.add(entry);
        return new PlunderedState(updated, cooldownUntil);
    }

    PlunderedState without(Entry entry) {
        List<Entry> updated = new ArrayList<>(entries);
        updated.remove(entry);
        return new PlunderedState(updated, sightCooldownUntil);
    }

    public record Entry(PlunderKind kind, UUID ownerId, UUID bubbleId, long expiresAt, int previousValue,
                        int managedEffects) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PlunderKind.CODEC.fieldOf("kind").forGetter(Entry::kind),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Entry::ownerId),
                UUIDUtil.CODEC.fieldOf("bubble").forGetter(Entry::bubbleId),
                Codec.LONG.fieldOf("expires_at").forGetter(Entry::expiresAt),
                Codec.INT.optionalFieldOf("previous_value", 0).forGetter(Entry::previousValue),
                Codec.INT.optionalFieldOf("managed_effects", 0).forGetter(Entry::managedEffects)
        ).apply(instance, Entry::new));

        Entry withManagedEffects(int effects) {
            return new Entry(kind, ownerId, bubbleId, expiresAt, previousValue, effects);
        }
    }
}
