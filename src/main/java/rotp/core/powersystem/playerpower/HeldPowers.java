package rotp.core.powersystem.playerpower;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.util.functions_network.NetworkUtil;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * Which types a {@link PlayerPower} holds. Unchangeable: every change makes a new one, so a failed change goes back whole.
 *
 * @param types           the held types in the order they were got, none twice
 * @param main            the one last got or chosen; null only while none is held
 * @param temporary       the one that is there for a while only (PlayerPowerTransitions#forceTemporary), or null
 * @param beforeTemporary the main one of the moment the temporary one came, while it is still held
 * @param missing         ids a save names whose mod is not installed: written back, so the power is there again with its mod
 */
@ApiStatus.Internal
public record HeldPowers(List<PlayerPowerType<?>> types, @Nullable PlayerPowerType<?> main,
		@Nullable PlayerPowerType<?> temporary, @Nullable PlayerPowerType<?> beforeTemporary, List<ResourceLocation> missing) {
	public static final HeldPowers NONE = new HeldPowers(List.of(), null, null, null, List.of());

	private static final String MAIN_KEY = "PowerType";
	private static final String TYPES_KEY = "HeldPowers";
	private static final String TEMPORARY_KEY = "TemporaryPower";
	private static final String BEFORE_TEMPORARY_KEY = "PowerBeforeTemporary";
	/** Saves of before the held list: the one power a temporary "PowerType" had put to sleep. */
	private static final String OLD_SUSPENDED_KEY = "TemporarilySuspendedPowerType";
	private static final ResourceLocation LEGACY_PILLAR_MAN_ID = JojoMod.resLoc("pillar_man");
	private static final ResourceLocation PILLAR_MAN_ID = JojoMod.resLoc("pillarman");
	private static final int MAX_SENT = 256;

	private static final StreamCodec<RegistryFriendlyByteBuf, PlayerPowerType<?>> TYPE_CODEC =
			NetworkUtil.registryCodec(JojoRegistries.PLAYER_POWER_TYPES_REG_KEY);
	public static final StreamCodec<RegistryFriendlyByteBuf, HeldPowers> STREAM_CODEC = StreamCodec.composite(
			TYPE_CODEC.apply(ByteBufCodecs.list(MAX_SENT)), HeldPowers::types,
			NetworkUtil.nullableCodec(TYPE_CODEC), HeldPowers::main,
			NetworkUtil.nullableCodec(TYPE_CODEC), HeldPowers::temporary,
			NetworkUtil.nullableCodec(TYPE_CODEC), HeldPowers::beforeTemporary,
			(types, main, temporary, beforeTemporary) -> new HeldPowers(types, main, temporary, beforeTemporary, List.of()));

	/** Whatever is named as main, temporary or before it and is not among the types counts as not named. */
	public HeldPowers {
		types = List.copyOf(types);
		missing = List.copyOf(missing);
		main = isIn(types, main) ? main : types.isEmpty() ? null : types.getFirst();
		temporary = isIn(types, temporary) ? temporary : null;
		beforeTemporary = temporary != null && isIn(types, beforeTemporary) ? beforeTemporary : null;
	}

	public boolean has(@Nullable PlayerPowerType<?> type) {
		return isIn(types, type);
	}

	// an unmodifiable list throws when asked for null
	private static boolean isIn(List<PlayerPowerType<?>> types, @Nullable PlayerPowerType<?> type) {
		return type != null && types.contains(type);
	}

	/** {@code type} beside the held ones, as the main one if asked or if it is the first. */
	public HeldPowers with(PlayerPowerType<?> type, boolean asMain) {
		List<PlayerPowerType<?>> more = new ArrayList<>(types);
		more.add(type);
		return new HeldPowers(more, asMain ? type : main, temporary, beforeTemporary, missing);
	}

	public HeldPowers withTemporary(PlayerPowerType<?> type) {
		HeldPowers more = with(type, true);
		return new HeldPowers(more.types, type, type, main, missing);
	}

	/** A main one that goes gives way to the one before it if it was temporary, else to the first one left. */
	public HeldPowers without(PlayerPowerType<?> type) {
		return keeping(held -> held != type);
	}

	public HeldPowers keeping(Predicate<PlayerPowerType<?>> kept) {
		List<PlayerPowerType<?>> left = types.stream().filter(kept).toList();
		PlayerPowerType<?> next = isIn(left, main) ? main : main == temporary ? beforeTemporary : null;
		return new HeldPowers(left, next, temporary, beforeTemporary, missing);
	}

	/** {@code next} in the place of {@code old}, and as the main one. */
	public HeldPowers replacing(PlayerPowerType<?> old, PlayerPowerType<?> next) {
		List<PlayerPowerType<?>> changed = new ArrayList<>(types);
		changed.set(changed.indexOf(old), next);
		return new HeldPowers(changed, next, temporary, beforeTemporary == old ? next : beforeTemporary, missing);
	}

	public HeldPowers choosing(PlayerPowerType<?> type) {
		return new HeldPowers(types, type, temporary, beforeTemporary, missing);
	}

	/**
	 * What the user's own client holds once the server has named {@code named}. Its main one stays that while it is held,
	 * where the server had not heard of it yet and where the server's is one just got beside an open bar: a new power leaves
	 * that bar as it is.
	 *
	 * @param outdated the server wrote this before it heard the client's last choice, which is still on its way
	 * @param barOpen  the bar of the main one is open
	 */
	HeldPowers named(HeldPowers named, boolean outdated, boolean barOpen) {
		boolean mainStays = outdated || barOpen && !has(named.main);
		return mainStays && named.has(main) ? named.choosing(main) : named;
	}


	/** The main one stays under the key it always had: an older version reads that one power and lets the others lie. */
	void save(CompoundTag nbt) {
		if (main != null) {
			nbt.putString(MAIN_KEY, main.getId().toString());
		}
		if (temporary != null) {
			nbt.putString(TEMPORARY_KEY, temporary.getId().toString());
		}
		if (beforeTemporary != null) {
			nbt.putString(BEFORE_TEMPORARY_KEY, beforeTemporary.getId().toString());
		}
		ListTag ids = new ListTag();
		types.forEach(type -> ids.add(StringTag.valueOf(type.getId().toString())));
		missing.forEach(id -> ids.add(StringTag.valueOf(id.toString())));
		if (!ids.isEmpty()) {
			nbt.put(TYPES_KEY, ids);
		}
	}

	/** Reads what {@link #save} writes, and saves with one "PowerType" as that power held alone. */
	static HeldPowers load(CompoundTag nbt, String owner) {
		List<ResourceLocation> ids = new ArrayList<>();
		ResourceLocation main = readId(nbt, MAIN_KEY, owner);
		ResourceLocation temporary = readId(nbt, TEMPORARY_KEY, owner);
		ResourceLocation beforeTemporary = readId(nbt, BEFORE_TEMPORARY_KEY, owner);
		if (nbt.contains(TYPES_KEY, Tag.TAG_LIST)) {
			for (Tag id : nbt.getList(TYPES_KEY, Tag.TAG_STRING)) {
				addId(ids, parse(id.getAsString(), owner));
			}
		}
		else {
			beforeTemporary = readId(nbt, OLD_SUSPENDED_KEY, owner);
			temporary = beforeTemporary != null ? main : null;
			addId(ids, beforeTemporary);
		}
		addId(ids, main);

		List<PlayerPowerType<?>> types = new ArrayList<>();
		List<ResourceLocation> missing = new ArrayList<>();
		for (ResourceLocation id : ids) {
			PlayerPowerType<?> type = PlayerPowerType.fromId(id);
			if (type != null) {
				types.add(type);
			}
			else {
				missing.add(id);
			}
		}
		return new HeldPowers(types, typeOf(main), typeOf(temporary), typeOf(beforeTemporary), missing);
	}

	private static void addId(List<ResourceLocation> ids, @Nullable ResourceLocation id) {
		if (id != null && !ids.contains(id)) {
			ids.add(id);
		}
	}

	@Nullable
	private static PlayerPowerType<?> typeOf(@Nullable ResourceLocation id) {
		return id != null ? PlayerPowerType.fromId(id) : null;
	}

	@Nullable
	private static ResourceLocation readId(CompoundTag nbt, String key, String owner) {
		return nbt.contains(key, Tag.TAG_STRING) ? parse(nbt.getString(key), owner) : null;
	}

	@Nullable
	private static ResourceLocation parse(String text, String owner) {
		ResourceLocation id = ResourceLocation.tryParse(text);
		if (id == null) {
			JojoMod.getLogger().warn("Ignoring invalid PlayerPower ID \"{}\" for {}", text, owner);
		}
		return LEGACY_PILLAR_MAN_ID.equals(id) ? PILLAR_MAN_ID : id;
	}
}
