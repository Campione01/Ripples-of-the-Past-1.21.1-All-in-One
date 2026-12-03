package rotp.core.util.sound;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.resources.ResourceLocation;

/**
 * Whether a namespace's sounds.json covers its registered sound events: every registered event has an entry (the
 * client warns "Missing sound for event" at load for one without), and every audio file an entry names in the
 * namespace exists. An entry may list no sounds at all, for audio a resource pack is meant to bring.
 */
public final class SoundDefinitionCoverage {
	private SoundDefinitionCoverage() {}

	/**
	 * @param namespace  whose files are checked; files of other namespaces (vanilla's are in the asset index, not in
	 *                   the mod) are taken as they are
	 * @param oggExists  whether {@code assets/<namespace>/sounds/<path>.ogg} exists, by the location of the sound
	 * @param eventKnown whether a sound of type "event" names an event that exists, besides those in this file
	 */
	public static List<String> problems(String namespace, Collection<ResourceLocation> registered, JsonObject sounds,
			Predicate<ResourceLocation> oggExists, Predicate<ResourceLocation> eventKnown) {
		List<String> problems = new ArrayList<>();
		for (ResourceLocation event : registered) {
			if (namespace.equals(event.getNamespace()) && !sounds.has(event.getPath())) {
				problems.add("registered sound event " + event + " has no sounds.json entry");
			}
		}
		for (Map.Entry<String, JsonElement> entry : sounds.entrySet()) {
			JsonElement list = entry.getValue().isJsonObject() ? entry.getValue().getAsJsonObject().get("sounds") : null;
			if (list == null || !list.isJsonArray()) {
				problems.add(entry.getKey() + " has no sounds list");
				continue;
			}
			for (JsonElement sound : list.getAsJsonArray()) {
				String name;
				boolean event;
				if (sound.isJsonPrimitive()) {
					name = sound.getAsString();
					event = false;
				}
				else {
					JsonObject object = sound.getAsJsonObject();
					name = object.get("name").getAsString();
					event = object.has("type") && "event".equals(object.get("type").getAsString());
				}
				ResourceLocation location = ResourceLocation.parse(name);
				if (event) {
					boolean inThisFile = namespace.equals(location.getNamespace()) && sounds.has(location.getPath());
					if (!inThisFile && !eventKnown.test(location)) {
						problems.add(entry.getKey() + " plays the unknown event " + location);
					}
				}
				else if (namespace.equals(location.getNamespace()) && !oggExists.test(location)) {
					problems.add(entry.getKey() + " names a missing file sounds/" + location.getPath() + ".ogg");
				}
			}
		}
		return problems;
	}
}
