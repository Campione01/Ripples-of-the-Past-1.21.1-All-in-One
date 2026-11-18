package rotp.core.subsystems.uniqueness;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandUniquenessApi.Identity;
import rotp.core.core.JojoMod;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Which Stand ids are one Stand. A family is a file, data/&lt;ns&gt;/stand_families/&lt;name&gt;.json:
 * {"members": [ids], "replace": false, "unique": true}. Packs add to a family as they add to a tag; families that share a
 * member are one. A Stand no family names is its own. "unique": false leaves its members out of the uniqueness rules.
 */
public final class StandFamilies {
	public static final String DIRECTORY = "stand_families";
	private static volatile Families current = Families.EMPTY;
	@Nullable private static volatile Families testOverride;

	private StandFamilies() {}

	public record Families(Map<ResourceLocation, ResourceLocation> familyOfMember,
			Map<ResourceLocation, List<ResourceLocation>> members, Set<ResourceLocation> exempt) {
		static final Families EMPTY = new Families(Map.of(), Map.of(), Set.of());
	}

	/** A file's members as one pack stack declared them, in load order. */
	public record Declared(List<ResourceLocation> members, boolean unique) {}

	public static Families families() {
		Families override = testOverride;
		return override != null ? override : current;
	}

	/** The Stand's identity under the standIdentity setting: its family, or the id itself. */
	public static ResourceLocation identityOf(ResourceLocation standId) {
		if (JojoModConfig.getCommonConfigInstance(false).standIdentity.get() == Identity.STAND_ID) {
			return standId;
		}
		return families().familyOfMember().getOrDefault(standId, standId);
	}

	public static boolean isExempt(ResourceLocation standId) {
		return families().exempt().contains(standId);
	}

	/** Merges the declared families: those sharing a member become one, named by the smallest family id. */
	public static Families build(Map<ResourceLocation, Declared> declared) {
		Map<ResourceLocation, ResourceLocation> parent = new HashMap<>();
		Map<ResourceLocation, ResourceLocation> firstFamilyOfMember = new HashMap<>();
		TreeMap<ResourceLocation, Declared> sorted = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
		sorted.putAll(declared);
		for (var entry : sorted.entrySet()) {
			ResourceLocation family = entry.getKey();
			parent.putIfAbsent(family, family);
			for (ResourceLocation member : entry.getValue().members()) {
				ResourceLocation other = firstFamilyOfMember.putIfAbsent(member, family);
				if (other != null && !find(parent, other).equals(find(parent, family))) {
					JojoMod.getLogger().warn("Stand families {} and {} both name {}; they are one Stand", other, family, member);
					union(parent, other, family);
				}
			}
		}
		Map<ResourceLocation, ResourceLocation> familyOfMember = new HashMap<>();
		Map<ResourceLocation, Set<ResourceLocation>> members = new LinkedHashMap<>();
		Set<ResourceLocation> notUnique = new LinkedHashSet<>();
		for (var entry : sorted.entrySet()) {
			ResourceLocation root = find(parent, entry.getKey());
			Set<ResourceLocation> rootMembers = members.computeIfAbsent(root, __ -> new LinkedHashSet<>());
			rootMembers.addAll(entry.getValue().members());
			if (!entry.getValue().unique()) {
				notUnique.add(root);
			}
		}
		Map<ResourceLocation, List<ResourceLocation>> frozenMembers = new LinkedHashMap<>();
		Set<ResourceLocation> exempt = new LinkedHashSet<>();
		members.forEach((root, ids) -> {
			ids.forEach(id -> familyOfMember.put(id, root));
			frozenMembers.put(root, List.copyOf(ids));
			if (notUnique.contains(root)) {
				exempt.addAll(ids);
			}
		});
		return new Families(Map.copyOf(familyOfMember), java.util.Collections.unmodifiableMap(frozenMembers), Set.copyOf(exempt));
	}

	private static ResourceLocation find(Map<ResourceLocation, ResourceLocation> parent, ResourceLocation id) {
		ResourceLocation root = id;
		while (!parent.getOrDefault(root, root).equals(root)) {
			root = parent.get(root);
		}
		parent.put(id, root);
		return root;
	}

	private static void union(Map<ResourceLocation, ResourceLocation> parent, ResourceLocation a, ResourceLocation b) {
		ResourceLocation rootA = find(parent, a);
		ResourceLocation rootB = find(parent, b);
		// the smaller id names the merged family, whatever order the packs loaded in
		if (rootA.toString().compareTo(rootB.toString()) <= 0) {
			parent.put(rootB, rootA);
		}
		else {
			parent.put(rootA, rootB);
		}
	}

	/** Reads one family's stack, lowest pack first: a later "replace": true drops what came before. */
	public static Declared read(Collection<JsonObject> stack, String fileForLog) {
		List<ResourceLocation> members = new ArrayList<>();
		boolean unique = true;
		for (JsonObject json : stack) {
			if (json.has("replace") && json.get("replace").getAsBoolean()) {
				members.clear();
				unique = true;
			}
			if (json.has("unique")) {
				unique = json.get("unique").getAsBoolean();
			}
			JsonArray list = json.has("members") ? json.getAsJsonArray("members") : new JsonArray();
			for (JsonElement element : list) {
				ResourceLocation id = ResourceLocation.tryParse(element.getAsString());
				if (id == null) {
					JojoMod.getLogger().warn("Stand family {} names an invalid Stand id {}", fileForLog, element);
				}
				else if (!members.contains(id)) {
					members.add(id);
				}
			}
		}
		return new Declared(List.copyOf(members), unique);
	}

	@ApiStatus.Internal
	public static void setForTests(@Nullable Families families) {
		testOverride = families;
	}

	public static final class Loader extends SimplePreparableReloadListener<Families> {
		@Override
		protected Families prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
			Map<ResourceLocation, Declared> declared = new LinkedHashMap<>();
			Map<ResourceLocation, List<Resource>> stacks = resourceManager.listResourceStacks(DIRECTORY,
					path -> path.getPath().endsWith(".json"));
			stacks.forEach((file, resources) -> {
				String path = file.getPath();
				ResourceLocation family = ResourceLocation.fromNamespaceAndPath(file.getNamespace(),
						path.substring(DIRECTORY.length() + 1, path.length() - ".json".length()));
				List<JsonObject> stack = new ArrayList<>();
				for (Resource resource : resources) {
					try (Reader reader = resource.openAsReader()) {
						stack.add(JsonParser.parseReader(reader).getAsJsonObject());
					}
					catch (Exception e) {
						JojoMod.getLogger().error("Could not read the Stand family {} from {}", file, resource.sourcePackId(), e);
					}
				}
				declared.put(family, read(stack, file.toString()));
			});
			return build(declared);
		}

		@Override
		protected void apply(Families families, ResourceManager resourceManager, ProfilerFiller profiler) {
			current = families;
			JojoMod.getLogger().debug("Loaded {} Stand families", families.members().size());
		}
	}
}
