package rotp.core.impl.stands.goldexperience;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

final class BornWithAbilityKinds extends SavedData {
	private static final String FILE = "jojo_ripples_lifeform_born_with_ability";
	private static final Factory<BornWithAbilityKinds> FACTORY = new Factory<>(BornWithAbilityKinds::new, BornWithAbilityKinds::load);
	private final Set<String> kinds = new HashSet<>();

	static boolean contains(EntitySubtype<?> kind, ServerLevel level) {
		return get(level).kinds.contains(kind.getId().toString());
	}

	static void remember(EntitySubtype<?> kind, ServerLevel level) {
		BornWithAbilityKinds data = get(level);
		if (data.kinds.add(kind.getId().toString())) {
			data.setDirty();
		}
	}

	private static BornWithAbilityKinds get(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
	}

	private static BornWithAbilityKinds load(CompoundTag tag, HolderLookup.Provider registries) {
		BornWithAbilityKinds data = new BornWithAbilityKinds();
		tag.getList("Kinds", Tag.TAG_STRING).forEach(kind -> data.kinds.add(kind.getAsString()));
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag list = new ListTag();
		kinds.stream().sorted().map(StringTag::valueOf).forEach(list::add);
		tag.put("Kinds", list);
		return tag;
	}
}
