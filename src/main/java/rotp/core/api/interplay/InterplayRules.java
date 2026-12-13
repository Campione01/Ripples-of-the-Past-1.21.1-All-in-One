package rotp.core.api.interplay;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;

/** Register metadata at common setup. The mechanic supplies its action at the point of contact. */
public final class InterplayRules {
	public record Entry(ResourceLocation id, InterplayRule rule) {
		public String nameKey() { return id.toLanguageKey("interplay", "name"); }
		public String hintKey() { return id.toLanguageKey("interplay", "hint"); }
	}

	private static volatile Map<ResourceLocation, Entry> entries = Map.of();

	static {
		ResourceLocation red = JojoMod.resLoc("magicians_red");
		ResourceLocation chariot = JojoMod.resLoc("silver_chariot");
		for (String path : List.of("rapier_deflect", "rapier_hit", "rapier_projectile", "rapier_block")) {
			register(JojoMod.resLoc(path), InterplayRule.of(Element.FIRE, "silver_chariot", red, chariot));
		}
	}

	private InterplayRules() {}

	public static synchronized void register(ResourceLocation id, InterplayRule rule) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(rule, "rule");
		Map<ResourceLocation, Entry> next = new LinkedHashMap<>(entries);
		add(next, id, rule);
		entries = Collections.unmodifiableMap(next);
	}

	private static void add(Map<ResourceLocation, Entry> next, ResourceLocation id, InterplayRule rule) {
		if (next.putIfAbsent(id, new Entry(id, rule)) != null) {
			throw new IllegalStateException("Duplicate interplay rule: " + id);
		}
	}

	public static Collection<Entry> entries() {
		return entries.values();
	}

	public static List<Entry> lookup(@Nullable Element element, String targetKind) {
		return entries().stream().filter(entry -> entry.rule().trigger() == element
				&& entry.rule().targetKind().equals(targetKind)).toList();
	}

	/** Runs a new interaction only. Existing charges and fields expire independently. */
	public static boolean trigger(ResourceLocation id, @Nullable Element element, Entity source, @Nullable Entity target,
			@Nullable BlockPos pos, Runnable action) {
		Entry entry = entries.get(id);
		if (entry == null || entry.rule().trigger() != element || !(source.level() instanceof ServerLevel)
				|| !InterplayConfig.enabled(id.getPath())) {
			return false;
		}
		InterplayEvent.Pre pre = new InterplayEvent.Pre(entry, source, target, pos);
		NeoForge.EVENT_BUS.post(pre);
		if (pre.isCanceled()) {
			return false;
		}
		action.run();
		NeoForge.EVENT_BUS.post(new InterplayEvent.Post(pre));
		return true;
	}
}
