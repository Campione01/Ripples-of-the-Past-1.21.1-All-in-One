package rotp.core.api.creature;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public record LifeformGene(UUID id, String subtypeId, Component name, @Nullable ResourceLocation standId,
		int standResolveLevel, CompoundTag appearance, long extractedAt) {
	public static final int MAX_APPEARANCE_BYTES = 1024;
	public static final int MAX_SUBTYPE_ID_LENGTH = 256;

	public LifeformGene {
		Objects.requireNonNull(id);
		Objects.requireNonNull(name);
		if (subtypeId.isBlank() || subtypeId.length() > MAX_SUBTYPE_ID_LENGTH || standResolveLevel < 0
				|| appearance.sizeInBytes() > MAX_APPEARANCE_BYTES) {
			throw new IllegalArgumentException("Invalid lifeform gene");
		}
		appearance = appearance.copy();
		name = name.copy();
	}

	@Override public CompoundTag appearance() { return appearance.copy(); }

	public CompoundTag save(HolderLookup.Provider registries) {
		CompoundTag tag = new CompoundTag();
		tag.putUUID("Id", id);
		tag.putString("Kind", subtypeId);
		tag.putString("Name", Component.Serializer.toJson(name, registries));
		if (standId != null) tag.putString("Stand", standId.toString());
		tag.putInt("Resolve", standResolveLevel);
		tag.put("Appearance", appearance.copy());
		tag.putLong("ExtractedAt", extractedAt);
		return tag;
	}

	@Nullable
	public static LifeformGene load(CompoundTag tag, HolderLookup.Provider registries) {
		if (!tag.hasUUID("Id")) return null;
		try {
			Component name = Component.Serializer.fromJson(tag.getString("Name"), registries);
			ResourceLocation stand = tag.getString("Stand").isEmpty() ? null : ResourceLocation.tryParse(tag.getString("Stand"));
			return new LifeformGene(tag.getUUID("Id"), tag.getString("Kind"), name != null ? name : Component.empty(), stand,
					Math.max(0, tag.getInt("Resolve")), tag.getCompound("Appearance"), tag.getLong("ExtractedAt"));
		}
		catch (RuntimeException invalid) {
			LogOnce.warn(JojoMod.getLogger(), tag.getUUID("Id"), "A saved gene cannot be read and leaves the library: {}", tag, invalid);
			return null;
		}
	}
}
