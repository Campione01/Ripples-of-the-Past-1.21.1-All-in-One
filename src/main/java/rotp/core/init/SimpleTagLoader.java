package rotp.core.init;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.init.SimpleTagKey.LoadedTag;
import rotp.core.init.SimpleTagKey.SimpleTagType;
import rotp.core.network.s2c.SimpleTagSyncPacket;
import rotp.core.network.s2c.SimpleTagSyncPacket.TagValues;
import rotp.core.network.s2c.SimpleTagSyncPacket.TypeTags;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagFile;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Fills every SimpleTagKey type from the data packs at each load (the server start, /reload):
 * data/&lt;namespace&gt;/ripples_tags/&lt;type folder&gt;/&lt;tag path&gt;.json in the vanilla tag format ("replace", "values"
 * with optional entries and #tag references, NeoForge's "remove"), on top of the values the code adds. The files are read
 * off the server thread; the ids are checked and the tags set on it, after the data-driven Stands. Clients get the result
 * in one packet at login and after each reload (SimpleTagSyncPacket).
 */
public final class SimpleTagLoader extends SimplePreparableReloadListener<Map<SimpleTagType<?>, Map<ResourceLocation, List<SimpleTagLoader.SourcedFile>>>> {
	public static final String ROOT = "ripples_tags";

	/** A tag file and the data pack it came from. */
	public record SourcedFile(String pack, TagFile file) {}

	/** A type's tags from one load, and the warnings about what was skipped. */
	public record Built(Map<ResourceLocation, LoadedTag> tags, List<String> warnings) {}

	private record Entry(TagEntry entry, String pack, boolean remove) {}

	private record RawTag(boolean replace, List<Entry> entries) {}

	@Override
	protected Map<SimpleTagType<?>, Map<ResourceLocation, List<SourcedFile>>> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
		return read(resourceManager, SimpleTagType.registeredTypes());
	}

	@Override
	protected void apply(Map<SimpleTagType<?>, Map<ResourceLocation, List<SourcedFile>>> files, ResourceManager resourceManager, ProfilerFiller profiler) {
		applyAll(files);
	}

	/** What a load does, at once, from these resources. */
	public static void loadNow(ResourceManager resourceManager) {
		applyAll(read(resourceManager, SimpleTagType.registeredTypes()));
	}

	private static void applyAll(Map<SimpleTagType<?>, Map<ResourceLocation, List<SourcedFile>>> files) {
		int tagCount = 0;
		for (SimpleTagType<?> type : SimpleTagType.registeredTypes()) {
			Map<ResourceLocation, LoadedTag> tags;
			try {
				Built built = build(type, files.getOrDefault(type, Map.of()));
				built.warnings().forEach(JojoMod.getLogger()::warn);
				tags = built.tags();
			}
			catch (RuntimeException e) {
				JojoMod.getLogger().error("Couldn't load the ripples tags in {}, only the code's values are kept", type.directory(), e);
				tags = Map.of();
			}
			type.setLoaded(tags);
			tagCount += tags.size();
		}
		JojoMod.getLogger().info("Loaded {} ripples tags from data packs", tagCount);
	}

	/** Each type's tag files, lowest priority pack first. A file that cannot be read is skipped with an error. */
	public static Map<SimpleTagType<?>, Map<ResourceLocation, List<SourcedFile>>> read(ResourceManager resourceManager,
			Collection<SimpleTagType<?>> types) {
		Map<SimpleTagType<?>, Map<ResourceLocation, List<SourcedFile>>> result = new LinkedHashMap<>();
		for (SimpleTagType<?> type : types) {
			FileToIdConverter converter = FileToIdConverter.json(ROOT + "/" + type.directory());
			Map<ResourceLocation, List<SourcedFile>> tags = new LinkedHashMap<>();
			for (Map.Entry<ResourceLocation, List<Resource>> stack : converter.listMatchingResourceStacks(resourceManager).entrySet()) {
				ResourceLocation tag = converter.fileToId(stack.getKey());
				List<SourcedFile> layers = new ArrayList<>();
				for (Resource resource : stack.getValue()) {
					try (Reader reader = resource.openAsReader()) {
						JsonElement json = JsonParser.parseReader(reader);
						layers.add(new SourcedFile(resource.sourcePackId(), TagFile.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow()));
					}
					catch (Exception e) {
						JojoMod.getLogger().error("Couldn't read ripples tag {} from {} in data pack {}",
								tag, stack.getKey(), resource.sourcePackId(), e);
					}
				}
				if (!layers.isEmpty()) {
					tags.put(tag, layers);
				}
			}
			result.put(type, tags);
		}
		return result;
	}

	/**
	 * A type's tags from its files. An id the type does not know, or a #tag nobody declared, is skipped: with one warning
	 * per id when the entry is required, silently when it is optional or a removal.
	 */
	public static Built build(SimpleTagType<?> type, Map<ResourceLocation, List<SourcedFile>> files) {
		Map<ResourceLocation, RawTag> raw = new LinkedHashMap<>();
		for (Map.Entry<ResourceLocation, List<SourcedFile>> tag : files.entrySet()) {
			boolean replace = false;
			List<Entry> entries = new ArrayList<>();
			for (SourcedFile layer : tag.getValue()) {
				if (layer.file().replace()) {
					replace = true;
					entries.clear();
				}
				layer.file().entries().forEach(entry -> entries.add(new Entry(entry, layer.pack(), false)));
				layer.file().remove().forEach(entry -> entries.add(new Entry(entry, layer.pack(), true)));
			}
			raw.put(tag.getKey(), new RawTag(replace, entries));
		}
		Builder builder = new Builder(type, raw);
		raw.keySet().forEach(builder::resolve);
		return new Built(Collections.unmodifiableMap(builder.loaded), List.copyOf(builder.warnings));
	}

	private static final class Builder {
		private final SimpleTagType<?> type;
		private final Map<ResourceLocation, RawTag> raw;
		private final Map<ResourceLocation, LoadedTag> loaded = new LinkedHashMap<>();
		private final Map<ResourceLocation, Set<ResourceLocation>> resolved = new HashMap<>();
		private final Set<ResourceLocation> resolving = new HashSet<>();
		private final Set<String> warned = new HashSet<>();
		private final List<String> warnings = new ArrayList<>();

		private Builder(SimpleTagType<?> type, Map<ResourceLocation, RawTag> raw) {
			this.type = type;
			this.raw = raw;
		}

		/** The tag's values after this load; null when neither a file nor the code declares it. */
		@Nullable
		private Set<ResourceLocation> resolve(ResourceLocation tag) {
			Set<ResourceLocation> done = resolved.get(tag);
			if (done != null) {
				return done;
			}
			Set<ResourceLocation> code = type.hardcodedValues(tag);
			RawTag rawTag = raw.get(tag);
			if (rawTag == null) {
				return code;
			}
			if (!resolving.add(tag)) {
				warn("cycle #" + tag, "Ripples tag #" + tag + " (" + type.directory() + ") refers back to itself; the reference is skipped");
				return Set.of();
			}
			try {
				Map<ResourceLocation, Boolean> lastWord = new LinkedHashMap<>();
				for (Entry entry : rawTag.entries()) {
					TagEntry tagEntry = entry.entry();
					Collection<ResourceLocation> ids;
					if (tagEntry.isTag()) {
						ids = resolve(tagEntry.getId());
						if (ids == null) {
							warnUnknown(entry, "#" + tagEntry.getId(), tag);
							continue;
						}
					}
					else if (entry.remove() || type.isKnownId(tagEntry.getId())) {
						ids = List.of(tagEntry.getId());
					}
					else {
						warnUnknown(entry, tagEntry.getId().toString(), tag);
						continue;
					}
					for (ResourceLocation id : ids) {
						lastWord.remove(id);
						lastWord.put(id, !entry.remove());
					}
				}
				LoadedTag result = new LoadedTag(rawTag.replace(), Collections.unmodifiableMap(lastWord));
				loaded.put(tag, result);
				Set<ResourceLocation> values = LoadedTag.applyTo(result, code != null ? code : Set.of());
				resolved.put(tag, values);
				return values;
			}
			finally {
				resolving.remove(tag);
			}
		}

		private void warnUnknown(Entry entry, String id, ResourceLocation tag) {
			if (entry.entry().isRequired() && !entry.remove()) {
				warn(id, "Ripples tag " + tag + " (" + type.directory() + ") from data pack " + entry.pack()
						+ " lists " + id + ", which is unknown here; skipped");
			}
		}

		private void warn(String key, String message) {
			if (warned.add(key)) {
				warnings.add(message);
			}
		}
	}

	/** Every type's tags as this server holds them. */
	public static SimpleTagSyncPacket syncPayload() {
		List<TypeTags> types = new ArrayList<>();
		for (SimpleTagType<?> type : SimpleTagType.registeredTypes()) {
			if (types.size() == SimpleTagSyncPacket.MAX_TYPES || type.directory().length() > SimpleTagSyncPacket.MAX_DIRECTORY_LENGTH) {
				JojoMod.getLogger().error("Ripples tags in {} are past what the sync carries, clients keep their own", type.directory());
				continue;
			}
			List<TagValues> tags = new ArrayList<>();
			for (Map.Entry<ResourceLocation, Set<ResourceLocation>> tag : type.currentTags().entrySet()) {
				if (tags.size() == SimpleTagSyncPacket.MAX_TAGS_PER_TYPE || tag.getValue().size() > SimpleTagSyncPacket.MAX_VALUES_PER_TAG) {
					JojoMod.getLogger().error("Ripples tag {} ({}) is past what the sync carries, clients keep their own",
							tag.getKey(), type.directory());
					continue;
				}
				tags.add(new TagValues(tag.getKey(), List.copyOf(tag.getValue())));
			}
			types.add(new TypeTags(type.directory(), List.copyOf(tags)));
		}
		return new SimpleTagSyncPacket(List.copyOf(types));
	}

	public static void sendTo(Stream<ServerPlayer> players) {
		SimpleTagSyncPacket packet = null;
		for (ServerPlayer player : (Iterable<ServerPlayer>) players::iterator) {
			if (packet == null) {
				packet = syncPayload();
			}
			PacketDistributor.sendToPlayer(player, packet);
		}
	}

	/**
	 * The client's side of the sync. A remote server's tags replace the client's own until the next sync or a load of its
	 * own; a packet from the integrated server in this process changes nothing, the tags are the same objects.
	 */
	public static void receive(SimpleTagSyncPacket packet, boolean fromThisProcess) {
		if (fromThisProcess) {
			return;
		}
		Map<String, Map<ResourceLocation, Set<ResourceLocation>>> byFolder = new HashMap<>();
		for (TypeTags type : packet.types()) {
			Map<ResourceLocation, Set<ResourceLocation>> tags = new LinkedHashMap<>();
			type.tags().forEach(tag -> tags.put(tag.tag(), new LinkedHashSet<>(tag.values())));
			byFolder.put(type.directory(), tags);
		}
		for (SimpleTagType<?> type : SimpleTagType.registeredTypes()) {
			type.setReceived(byFolder.getOrDefault(type.directory(), Map.of()));
		}
	}

	/** Back to this side's own tags. */
	public static void forgetReceived() {
		SimpleTagType.registeredTypes().forEach(type -> type.setReceived(null));
	}
}
