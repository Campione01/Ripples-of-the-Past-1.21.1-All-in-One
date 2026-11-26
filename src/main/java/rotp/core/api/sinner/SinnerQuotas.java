package rotp.core.api.sinner;

import java.io.IOException;
import java.io.Reader;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.core.core.JojoMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;

public final class SinnerQuotas {
	public static final ResourceLocation FILE = JojoMod.resLoc("rotp/sinner_quotas.json");
	public static final TagKey<EntityType<?>> SINNERS = TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("sinners"));

	private static final Quotas DEFAULTS = new Quotas(36, List.of(
			defaultKind("robber", 12, false), defaultKind("murderer", 10, false),
			defaultKind("poisoner", 8, false), defaultKind("cult_leader", 6, false),
			defaultKind("wildcard", 0, true)));
	private static volatile Quotas current = DEFAULTS;

	private SinnerQuotas() {}

	public static Quotas current() {
		return current;
	}

	public static Optional<Kind> kindOf(EntityType<?> type) {
		return current().kindOf(type);
	}

	public record Kind(String id, TagKey<EntityType<?>> tag, int count, boolean wildcard,
			String name, String crime, String where) {
		private static final Codec<Kind> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.fieldOf("id").forGetter(Kind::id),
				TagKey.codec(Registries.ENTITY_TYPE).fieldOf("tag").forGetter(Kind::tag),
				Codec.INT.fieldOf("count").forGetter(Kind::count),
				Codec.BOOL.fieldOf("wildcard").forGetter(Kind::wildcard),
				Codec.STRING.fieldOf("name").forGetter(Kind::name),
				Codec.STRING.fieldOf("crime").forGetter(Kind::crime),
				Codec.STRING.fieldOf("where").forGetter(Kind::where)
		).apply(instance, Kind::new));
	}

	public record Quotas(int total, List<Kind> kinds) {
		public static final Codec<Quotas> CODEC = RecordCodecBuilder.<Quotas>create(instance -> instance.group(
				Codec.INT.fieldOf("total").forGetter(Quotas::total),
				Kind.CODEC.listOf().fieldOf("kinds").forGetter(Quotas::kinds)
		).apply(instance, Quotas::new)).validate(Quotas::validate);

		public Quotas {
			kinds = List.copyOf(kinds);
		}

		public Optional<Kind> kind(String id) {
			return kinds.stream().filter(kind -> kind.id().equals(id)).findFirst();
		}

		public Kind wildcardKind() {
			return kinds.stream().filter(Kind::wildcard).findFirst().orElseThrow();
		}

		public Optional<Kind> kindOf(EntityType<?> type) {
			for (Kind kind : kinds) {
				if (!kind.wildcard() && type.is(kind.tag())) {
					return Optional.of(kind);
				}
			}
			Kind wildcard = wildcardKind();
			return type.is(wildcard.tag()) ? Optional.of(wildcard) : Optional.empty();
		}

		private DataResult<Quotas> validate() {
			Set<String> ids = new HashSet<>();
			int wildcards = 0;
			long sum = 0;
			for (Kind kind : kinds) {
				if (kind.id().isBlank() || !ids.add(kind.id())) {
					return DataResult.error(() -> "Invalid or duplicate sinner id: " + kind.id());
				}
				if (kind.count() < 0) {
					return DataResult.error(() -> "Negative quota for " + kind.id());
				}
				if (kind.wildcard()) {
					wildcards++;
				}
				else {
					sum += kind.count();
				}
			}
			if (wildcards != 1 || sum != total) {
				return DataResult.error(() -> "Expected one wildcard and non-wildcard quotas summing to " + total);
			}
			return DataResult.success(this);
		}
	}

	private static Kind defaultKind(String id, int count, boolean wildcard) {
		String key = JojoMod.MOD_ID + ".sinner." + id;
		return new Kind(id, TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("sinners/" + id)),
				count, wildcard, key + ".name", key + ".crime", key + ".where");
	}

	public static final class Loader extends SimplePreparableReloadListener<Optional<Quotas>> {
		@Override
		protected Optional<Quotas> prepare(ResourceManager manager, ProfilerFiller profiler) {
			try (Reader reader = manager.getResourceOrThrow(FILE).openAsReader()) {
				return Optional.of(Quotas.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow());
			}
			catch (IOException | RuntimeException error) {
				JojoMod.getLogger().error("Cannot load sinner quotas {}: {}", FILE, error.getMessage());
				return Optional.empty();
			}
		}

		@Override
		protected void apply(Optional<Quotas> quotas, ResourceManager manager, ProfilerFiller profiler) {
			quotas.ifPresent(value -> current = value);
		}
	}

	static void acceptClientQuotas(Quotas quotas) {
		current = quotas;
	}
}
