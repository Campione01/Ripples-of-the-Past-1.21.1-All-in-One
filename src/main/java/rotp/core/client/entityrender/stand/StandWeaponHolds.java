package rotp.core.client.entityrender.stand;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;

import rotp.core.client.entityrender.stand.StandWeaponHold.InHand;
import rotp.core.client.entityrender.stand.StandWeaponHold.Place;
import rotp.core.client.entityrender.stand.StandWeaponHold.Stands;
import rotp.core.core.JojoMod;
import rotp.core.modcompat.RenderHook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * Where a weapon sits in a Stand's hand. Two things decide it, and each is said once: how a Stand holds its weapons, for
 * every weapon alike, and how an item is gripped, for every Stand alike.
 *
 * <p>The Stands: {@code assets/<any namespace>/stand_weapon_holds.json}. The skin's entry counts, else the Stand's, else the
 * item is right at the hand's item bone.</p>
 * <pre>{
 *   "stands": {
 *     "jojo_ripples:star_platinum": {"position": [0, 2, 0.5], "rotation": [0, 0, 10], "scale": [1.2, 1.2, 1.2]},
 *     "my_mod:my_stand": {"bone": "claw", "left": {"bone": "other_claw", "position": [1, 0, 0]}}
 *   },
 *   "skins": {"my_pack:my_skin": {"position": [0, 1, 0]}}
 * }</pre>
 *
 * <p>An item: {@code assets/<item's namespace>/stand_weapon_grips/<item's path>.json}, on top of the place its model has in
 * anybody's third person hand. A weapon whose model has no such place is held as vanilla holds a sword.</p>
 * <pre>{"position": [0, -1, 0], "rotation": [0, 0, 5], "scale": [1, 1, 1]}</pre>
 *
 * <p>How large: {@code held_size} of a Stand's or a skin's entry is the size of everything in its hands, plain items too,
 * against the same thing in a man's hand. It is for a Stand whose shape {@link StandEntityModel#heldSize} cannot read, and
 * stands above what that finds. An entry may give it alone; the place and the size are looked up each by itself.</p>
 * <pre>{"stands": {"my_mod:my_little_stand": {"held_size": 0.35}}}</pre>
 *
 * <p>All of it is optional. An entry is for the right hand; the left one mirrors it unless the entry has a {@code left} of
 * its own. {@link StandWeaponHold.Place} has the units, {@link StandWeaponHoldCommand} finds the numbers in the running
 * game. An item without a weapon profile and without a grip stays where a Stand always had it. Of several packs with one
 * file the upper one wins, entry by entry; over other namespaces a Stand's or a skin's own.</p>
 */
public final class StandWeaponHolds extends SimplePreparableReloadListener<StandWeaponHolds.Files> {
	static final String STANDS_FILE = "stand_weapon_holds.json";
	private static final FileToIdConverter GRIPS = FileToIdConverter.json("stand_weapon_grips");
	private static final StandWeaponHolds INSTANCE = new StandWeaponHolds();

	private Files files = new Files(Stands.NONE, Map.of());

	record Files(Stands stands, Map<ResourceLocation, StandWeaponHold> grips) {}

	private record StandsOf(String namespace, Stands stands) {}

	StandWeaponHolds() {}

	public static StandWeaponHolds getInstance() {
		return INSTANCE;
	}

	/**
	 * An item's way into a Stand's hand, null for one that stays where it always was.
	 *
	 * @param weapon whether the stack has a weapon profile
	 * @param withoutPlace whether its model has no place in a third person hand
	 */
	@Nullable
	InHand inHand(ItemStack stack, HumanoidArm arm, boolean weapon, @Nullable ResourceLocation standType, @Nullable ResourceLocation skin,
			BooleanSupplier withoutPlace) {
		if (stack.isEmpty()) {
			return null;
		}
		StandWeaponHold grip = grip(BuiltInRegistries.ITEM.getKey(stack.getItem()));
		if (grip == null && !weapon) {
			return null;
		}
		StandWeaponHold hold = files.stands().hold(standType, skin);
		return new InHand(hold != null ? hold.in(arm) : Place.AT_ITEM_BONE, grip != null ? grip.in(arm)
				: withoutPlace.getAsBoolean() ? Place.AS_VANILLA_SWORD : Place.AT_ITEM_BONE);
	}

	Stands stands() {
		return files.stands();
	}

	@Nullable
	StandWeaponHold grip(ResourceLocation item) {
		return files.grips().get(item);
	}

	/** Where an item's grip goes in a resource pack. */
	static String gripPath(ResourceLocation item) {
		ResourceLocation file = GRIPS.idToFile(item);
		return "assets/" + file.getNamespace() + "/" + file.getPath();
	}

	/** Until the next resource reload, for {@link StandWeaponHoldCommand}. */
	void editStands(UnaryOperator<Stands> change) {
		files = new Files(change.apply(files.stands()), files.grips());
	}

	/** Until the next resource reload, for {@link StandWeaponHoldCommand}; null for no grip. */
	void editGrip(ResourceLocation item, @Nullable StandWeaponHold grip) {
		files = new Files(files.stands(), StandWeaponHold.with(files.grips(), item, grip));
	}

	@Override
	protected Files prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
		List<StandsOf> stands = new ArrayList<>();
		for (String namespace : new TreeSet<>(resourceManager.getNamespaces())) {
			ResourceLocation path = ResourceLocation.fromNamespaceAndPath(namespace, STANDS_FILE);
			for (Resource pack : resourceManager.getResourceStack(path)) {
				Stands read = read(path, pack, Stands.CODEC);
				if (read != null) {
					stands.add(new StandsOf(namespace, read));
				}
			}
		}
		Map<ResourceLocation, StandWeaponHold> grips = new HashMap<>();
		GRIPS.listMatchingResourceStacks(resourceManager).forEach((path, packs) -> {
			ResourceLocation item = GRIPS.fileToId(path);
			// a grip may be for a mod that is not here
			if (!BuiltInRegistries.ITEM.containsKey(item) && RenderHook.isLoaded(item.getNamespace())) {
				JojoMod.getLogger().warn("The Stand weapon grip {} is for the item {}, which does not exist", path, item);
			}
			for (Resource pack : packs) {
				StandWeaponHold read = read(path, pack, StandWeaponHold.GRIP_CODEC);
				if (read != null) {
					grips.put(item, read);
				}
			}
		});
		return new Files(merged(stands), Map.copyOf(grips));
	}

	@Nullable
	private static <T> T read(ResourceLocation path, Resource pack, Codec<T> codec) {
		try (Reader reader = pack.openAsReader()) {
			JsonElement json = JsonParser.parseReader(reader);
			return codec.parse(JsonOps.INSTANCE, json).getOrThrow(JsonParseException::new);
		}
		catch (IOException | JsonParseException e) {
			JojoMod.getLogger().error("Ignored the Stand weapon file {} of the pack {}: {}", path, pack.sourcePackId(), e.getMessage());
			return null;
		}
	}

	private static Stands merged(List<StandsOf> files) {
		Map<ResourceLocation, StandWeaponHold> stands = new HashMap<>();
		Map<ResourceLocation, StandWeaponHold> skins = new HashMap<>();
		for (StandsOf file : files) {
			file.stands().stands().forEach((id, hold) -> putOver(stands, id, hold));
			file.stands().skins().forEach((id, hold) -> putOver(skins, id, hold));
		}
		// whoever made a Stand or a skin knows its hands best
		for (StandsOf file : files) {
			putOwn(file.namespace(), file.stands().stands(), stands);
			putOwn(file.namespace(), file.stands().skins(), skins);
		}
		return new Stands(Map.copyOf(stands), Map.copyOf(skins));
	}

	private static void putOwn(String namespace, Map<ResourceLocation, StandWeaponHold> from, Map<ResourceLocation, StandWeaponHold> to) {
		from.forEach((id, hold) -> {
			if (id.getNamespace().equals(namespace)) {
				putOver(to, id, hold);
			}
		});
	}

	private static void putOver(Map<ResourceLocation, StandWeaponHold> entries, ResourceLocation id, StandWeaponHold hold) {
		entries.put(id, hold.over(entries.get(id)));
	}

	@Override
	protected void apply(Files read, ResourceManager resourceManager, ProfilerFiller profiler) {
		files = read;
	}
}
