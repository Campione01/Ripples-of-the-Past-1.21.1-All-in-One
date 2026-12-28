package rotp.addons.kingcrimson.epitaph.record;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;

/**
 * A phantom's state at the end of its track: its saved data, still naming phantoms by their own UUIDs, the saved data it
 * began with (its body's at the press, or that of its spawn; null when not known), and whom it was after.
 */
public record Checkpoint(CompoundTag data, @Nullable CompoundTag began, ActorKey target) {
}
