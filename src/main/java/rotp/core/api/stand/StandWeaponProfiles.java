package rotp.core.api.stand;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Which items are weapons a Stand knows how to fight with ({@link StandWeaponProfile}). A Stand that holds none of them
 * strikes, looks and sounds as it always did; the core ships no profile, so that goes for every sword of the game.
 *
 * <p>By data: {@code data/jojo_ripples/data_maps/item/stand_weapon_profiles.json}, a NeoForge data map
 * ({@code {"values": {"my_mod:my_sword": {"light": {"hand": "weapon"}, "clip_variant": "my_sword"}}}}, a key may be an item
 * tag with a #), which the server sends to its clients. In code: {@link #register}, the same on both sides, or
 * {@link #registerComponent} for something that makes a weapon of whatever item carries it. A stack's component counts
 * first, then the data for its item, then the item in code, then its tags. Feature flag:
 * {@link rotp.core.api.RotpAddonApi#FEATURE_STAND_WEAPON_PROFILES_V1}.</p>
 *
 * <p>Where the weapon sits in the hand is up to client resources, and any item fits as it is: it is held where its model has
 * it in a player's hand. {@code assets/<any namespace>/stand_weapon_holds.json} says how each Stand and skin holds its
 * weapons ({@code {"stands": {"jojo_ripples:star_platinum": {"position": [0, 1, 0], "rotation": [0, 0, 10]}}}}; position in
 * sixteenths of a block to the Stand's left, up and to its back, rotation in degrees), and
 * {@code assets/<item's namespace>/stand_weapon_grips/<item's path>.json} how one item is gripped
 * ({@code {"position": [0, -1, 0]}}). All of the format is in
 * {@code rotp.core.client.entityrender.stand.StandWeaponHolds}.</p>
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class StandWeaponProfiles {
	public static final DataMapType<Item, StandWeaponProfile> DATA = DataMapType.builder(
			JojoMod.resLoc("stand_weapon_profiles"), Registries.ITEM, StandWeaponProfile.CODEC)
			.synced(StandWeaponProfile.CODEC, false).build();

	/**
	 * The hand Silver Chariot takes such a weapon in to fight with two blades: its rapier then goes to the other hand. A
	 * weapon in that other hand leaves the rapier where it always is.
	 */
	public static final InteractionHand SILVER_CHARIOT_SECOND_SWORD_HAND = InteractionHand.MAIN_HAND;

	private static final Map<ResourceKey<Item>, StandWeaponProfile> ITEMS = new HashMap<>();
	// by name, so that two mods' tags on one item answer the same whichever mod came first; so do components
	private static final Map<TagKey<Item>, StandWeaponProfile> TAGS =
			new TreeMap<>(Comparator.comparing(TagKey<Item>::location));
	private static final Map<ResourceKey<DataComponentType<?>>, StandWeaponProfile> COMPONENTS =
			new TreeMap<>(Comparator.comparing(ResourceKey<DataComponentType<?>>::location));
	private static volatile Map<ResourceKey<Item>, StandWeaponProfile> items = Map.of();
	private static volatile List<Map.Entry<TagKey<Item>, StandWeaponProfile>> tags = List.of();
	private static volatile List<Map.Entry<ResourceKey<DataComponentType<?>>, StandWeaponProfile>> components = List.of();

	private StandWeaponProfiles() {}

	/**
	 * A weapon in a Stand's hand.
	 *
	 * @param hand the hand that holds it
	 * @param stack the stack in that hand, not a copy: read only
	 */
	public record Held(InteractionHand hand, ItemStack stack, StandWeaponProfile profile) {}

	/**
	 * Gives an item its profile. Call it on both sides, from the mod's constructor or its common setup; a deferred item works
	 * before it is registered. The same profile twice is fine.
	 *
	 * @throws IllegalStateException when the item has another profile in code already
	 */
	public static void register(Holder<Item> item, StandWeaponProfile profile) {
		ResourceKey<Item> key = key(item);
		synchronized (ITEMS) {
			put(ITEMS, key, profile);
			items = Map.copyOf(ITEMS);
		}
	}

	/** As {@link #register(Holder, StandWeaponProfile)}, for every item of the tag. Of several tags the first by name wins. */
	public static void register(TagKey<Item> tag, StandWeaponProfile profile) {
		synchronized (TAGS) {
			put(TAGS, tag, profile);
			tags = entries(TAGS);
		}
	}

	/**
	 * As {@link #register(Holder, StandWeaponProfile)}, for every stack that carries the component, whatever item it is: a
	 * spirit that may dwell in any sword. The component has to be sent to clients
	 * ({@link DataComponentType.Builder#networkSynchronized}), or they draw another hand than the server strikes with. Of
	 * several such components on one stack the first by name wins.
	 */
	public static void registerComponent(Holder<DataComponentType<?>> component, StandWeaponProfile profile) {
		ResourceKey<DataComponentType<?>> key = key(component);
		synchronized (COMPONENTS) {
			put(COMPONENTS, key, profile);
			components = entries(COMPONENTS);
		}
	}

	private static <T> ResourceKey<T> key(Holder<T> holder) {
		return holder.unwrapKey().orElseThrow(() -> new IllegalArgumentException("Not a registered object: " + holder));
	}

	private static <K> List<Map.Entry<K, StandWeaponProfile>> entries(Map<K, StandWeaponProfile> profiles) {
		return profiles.entrySet().stream().map(entry -> Map.entry(entry.getKey(), entry.getValue())).toList();
	}

	private static <K> void put(Map<K, StandWeaponProfile> profiles, K key, StandWeaponProfile profile) {
		StandWeaponProfile other = profiles.putIfAbsent(key, Objects.requireNonNull(profile, "profile"));
		if (other != null && !other.equals(profile)) {
			throw new IllegalStateException("Two Stand weapon profiles for " + key);
		}
	}

	/** @return the stack's profile, null for none. Both sides; a client knows the server's data once it has joined */
	@Nullable
	public static StandWeaponProfile of(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		for (Map.Entry<ResourceKey<DataComponentType<?>>, StandWeaponProfile> component : components) {
			DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(component.getKey());
			if (type != null && stack.has(type)) {
				return component.getValue();
			}
		}
		Holder.Reference<Item> item = stack.getItem().builtInRegistryHolder();
		StandWeaponProfile profile = item.getData(DATA);
		if (profile == null) {
			profile = items.get(item.key());
		}
		if (profile == null) {
			for (Map.Entry<TagKey<Item>, StandWeaponProfile> tag : tags) {
				if (item.is(tag.getKey())) {
					return tag.getValue();
				}
			}
		}
		return profile;
	}

	/** @return the weapon the Stand fights with, its main hand's before its off hand's, null for none. Both sides */
	@Nullable
	public static Held held(StandEntity stand) {
		Held main = held(stand, InteractionHand.MAIN_HAND);
		return main != null ? main : held(stand, InteractionHand.OFF_HAND);
	}

	/** @return the weapon in this hand of the Stand, null for none. Both sides */
	@Nullable
	public static Held held(StandEntity stand, InteractionHand hand) {
		ItemStack stack = stand.getItemInHand(hand);
		StandWeaponProfile profile = of(stack);
		return profile != null ? new Held(hand, stack, profile) : null;
	}

	@SubscribeEvent
	public static void registerMap(RegisterDataMapTypesEvent event) {
		event.register(DATA);
	}
}
