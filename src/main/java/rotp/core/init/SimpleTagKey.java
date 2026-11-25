package rotp.core.init;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;

/** 
 * Similar to Minecraft's tag system, but unlike the vanilla code, 
 * doesn't have 100500 safety checks, doesn't require the values to be wrapped in a holder
 * or registered in a registry, and doesn't twist my fucking balls
 * <p>
 * A tag holds the values its code adds, merged with the data packs' files
 * data/&lt;namespace&gt;/ripples_tags/&lt;type folder&gt;/&lt;tag path&gt;.json (SimpleTagLoader). A client of a remote
 * server holds what that server sent.
 */
@SuppressWarnings("unchecked")
public class SimpleTagKey<V> {
	protected final SimpleTagType<V> type;
	protected final ResourceLocation tagName;
	// guarded by the type
	protected final Set<ResourceLocation> hardcodedValues = new LinkedHashSet<>();
	// replaced whole, never changed in place: a reload, a sync and their readers can be on different threads
	protected volatile Set<ResourceLocation> values;
	
	protected SimpleTagKey(SimpleTagType<V> type, ResourceLocation tagName) {
		this.type = type;
		this.tagName = tagName;
		this.values = type.effectiveValues(tagName, hardcodedValues);
	}
	
	public static <V> SimpleTagKey<V> create(Class<V> type, ResourceLocation tagName) {
		SimpleTagType<V> tagType = SimpleTagType.of(type);
		synchronized (tagType) {
			return tagType.tagKeysCache.computeIfAbsent(tagName, __ -> new SimpleTagKey<>(tagType, tagName));
		}
	}
	
	
	public V add(V value) {
		addId(type.getId.apply(value));
		return value;
	}
	
	public <H extends Holder<V>> H add(H holder) {
		addId(holder.getKey().location());
		return holder;
	}

	private void addId(ResourceLocation id) {
		synchronized (type) {
			if (hardcodedValues.add(id)) {
				refresh();
			}
		}
	}

	private void refresh() {
		values = type.effectiveValues(tagName, hardcodedValues);
	}
	
	
	public boolean contains(V value) {
		return values.contains(type.getId.apply(value));
	}
	
	public boolean contains(Holder<V> value) {
		return values.contains(value.getKey().location());
	}
	
	public boolean contains(ResourceLocation id) {
		return values.contains(id);
	}
	
	/** The ids the tag holds now (unmodifiable). */
	public Set<ResourceLocation> values() {
		return values;
	}

	public ResourceLocation getTagName() {
		return tagName;
	}

	public SimpleTagType<V> getType() {
		return type;
	}

	
	
	public static class SimpleTagType<V> {
		protected static final Map<Class<?>, SimpleTagType<?>> TYPES = new ConcurrentHashMap<>();
		
		public static <V> void registerType(Class<V> clazz, 
				@Nullable Function<V, ResourceLocation> getId, // No need for getId function if you use holders
				String directory) {
			registerType(clazz, getId, directory, null, false);
		}
		
		public static <V> void registerType(Class<V> clazz, @Nullable Function<V, ResourceLocation> getId, String directory, boolean overwrite) {
			registerType(clazz, getId, directory, null, overwrite);
		}

		/**
		 * @param knownId the ids a data pack may list; a required entry it refuses is skipped with a warning. Null takes
		 * every id.
		 */
		public static <V> void registerType(Class<V> clazz, @Nullable Function<V, ResourceLocation> getId, String directory,
				@Nullable Predicate<ResourceLocation> knownId) {
			registerType(clazz, getId, directory, knownId, false);
		}

		private static <V> void registerType(Class<V> clazz, @Nullable Function<V, ResourceLocation> getId, String directory,
				@Nullable Predicate<ResourceLocation> knownId, boolean overwrite) {
			SimpleTagType<V> type = of(clazz);
			synchronized (type) {
				if (type.typeInitialized) {
					JojoMod.getLogger().warn("SimpleTagType for class {} is already registered", clazz.getName());
					if (!overwrite) return;
				}
				for (SimpleTagType<?> other : TYPES.values()) {
					if (other != type && directory.equals(other.directory)) {
						JojoMod.getLogger().warn("SimpleTagType for class {} uses the folder {} of another type", clazz.getName(), directory);
					}
				}
				type.init(getId, directory, knownId);
			}
		}
			
		static <V> SimpleTagType<V> of(Class<V> clazz) {
			return (SimpleTagType<V>) TYPES.computeIfAbsent(clazz, __ -> new SimpleTagType<>());
		}

		/** The types a data pack can fill, by folder. */
		public static List<SimpleTagType<?>> registeredTypes() {
			return TYPES.values().stream()
					.filter(type -> type.directory != null)
					.sorted(Comparator.comparing(SimpleTagType::directory))
					.toList();
		}

		@Nullable
		public static SimpleTagType<?> byDirectory(String directory) {
			for (SimpleTagType<?> type : TYPES.values()) {
				if (directory.equals(type.directory)) {
					return type;
				}
			}
			return null;
		}
		
		protected boolean typeInitialized = false;
		// guarded by this
		protected Map<ResourceLocation, SimpleTagKey<V>> tagKeysCache = new LinkedHashMap<>();
		
		protected Function<V, ResourceLocation> getId;
		protected volatile String directory;
		@Nullable
		protected volatile Predicate<ResourceLocation> knownId;
		// the data packs' word on each tag, from the last load on this side
		private volatile Map<ResourceLocation, LoadedTag> loaded = Map.of();
		// a remote server's tags as it holds them; null while this side loads its own data packs
		@Nullable
		private volatile Map<ResourceLocation, Set<ResourceLocation>> received;
		
		protected void init(Function<V, ResourceLocation> getId, String directory, @Nullable Predicate<ResourceLocation> knownId) {
			this.getId = getId;
			this.directory = directory;
			this.knownId = knownId;
			this.typeInitialized = true;
		}

		public String directory() {
			return directory;
		}

		public boolean isKnownId(ResourceLocation id) {
			Predicate<ResourceLocation> known = knownId;
			return known == null || known.test(id);
		}

		/** The code's values of a tag, or null when no code declared it. */
		@Nullable
		public synchronized Set<ResourceLocation> hardcodedValues(ResourceLocation tagName) {
			SimpleTagKey<V> key = tagKeysCache.get(tagName);
			return key != null ? Set.copyOf(key.hardcodedValues) : null;
		}

		/** Every tag of this type with the ids it holds now: the code's tags and the data packs' (or a remote server's). */
		public synchronized Map<ResourceLocation, Set<ResourceLocation>> currentTags() {
			Map<ResourceLocation, Set<ResourceLocation>> tags = new LinkedHashMap<>();
			tagKeysCache.forEach((name, key) -> tags.put(name, key.values));
			Map<ResourceLocation, Set<ResourceLocation>> fromServer = received;
			for (ResourceLocation name : fromServer != null ? fromServer.keySet() : loaded.keySet()) {
				tags.computeIfAbsent(name, __ -> effectiveValues(name, Set.of()));
			}
			return tags;
		}

		Set<ResourceLocation> effectiveValues(ResourceLocation tagName, Set<ResourceLocation> hardcoded) {
			Map<ResourceLocation, Set<ResourceLocation>> fromServer = received;
			if (fromServer != null) {
				Set<ResourceLocation> sent = fromServer.get(tagName);
				return sent != null ? sent : LoadedTag.applyTo(null, hardcoded);
			}
			return LoadedTag.applyTo(loaded.get(tagName), hardcoded);
		}

		/** The data packs' word on each tag from the last load on this side (unmodifiable). */
		public Map<ResourceLocation, LoadedTag> loadedTags() {
			return loaded;
		}

		/** A load of this side's data packs: their tags replace the last load's and anything a server sent. */
		public synchronized void setLoaded(Map<ResourceLocation, LoadedTag> tags) {
			loaded = Map.copyOf(tags);
			received = null;
			tagKeysCache.values().forEach(SimpleTagKey::refresh);
		}

		/** A remote server's tags, or null to go back to this side's own. */
		public synchronized void setReceived(@Nullable Map<ResourceLocation, Set<ResourceLocation>> tags) {
			if (tags != null) {
				Map<ResourceLocation, Set<ResourceLocation>> copy = new LinkedHashMap<>();
				tags.forEach((name, ids) -> copy.put(name, Collections.unmodifiableSet(new LinkedHashSet<>(ids))));
				received = Collections.unmodifiableMap(copy);
			}
			else {
				received = null;
			}
			tagKeysCache.values().forEach(SimpleTagKey::refresh);
		}
		
	}
	
	/**
	 * A tag as the data packs left it, the vanilla way: a file with "replace" drops what came before it, the code's values
	 * too, and each id keeps the last word a file said on it (listed, or removed).
	 */
	public record LoadedTag(boolean replace, Map<ResourceLocation, Boolean> lastWord) {

		public static Set<ResourceLocation> applyTo(@Nullable LoadedTag loaded, Set<ResourceLocation> hardcoded) {
			if (loaded == null) {
				return Collections.unmodifiableSet(new LinkedHashSet<>(hardcoded));
			}
			Set<ResourceLocation> values = loaded.replace() ? new LinkedHashSet<>() : new LinkedHashSet<>(hardcoded);
			loaded.lastWord().forEach((id, listed) -> {
				if (listed) {
					values.add(id);
				}
				else {
					values.remove(id);
				}
			});
			return Collections.unmodifiableSet(values);
		}
	}

}
