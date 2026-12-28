package rotp.core.api.interplay;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.core.api.interplay.ElementContactEvent.Kind;
import rotp.core.core.JojoMod;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * data/&lt;namespace&gt;/interplay_rules/&lt;path&gt;.json registers namespace:path.
 * A contact matching trigger, block and optional kind charges the source.
 * Example: {"trigger":"hamon","block":"minecraft:copper_block","kind":"punch",
 * "charge":"electric","strength":2,"ticks":40,"stands":[]}.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class InterplayDataRules {
	private InterplayDataRules() {}

	private static final Codec<Element> ELEMENT = Codec.STRING.xmap(
			name -> Element.valueOf(name.toUpperCase(Locale.ROOT)), Element::name);
	private static final Codec<Kind> KIND = Codec.STRING.xmap(
			name -> Kind.valueOf(name.toUpperCase(Locale.ROOT)), Kind::name);

	record Rule(Element trigger, Block block, Optional<Kind> kind, Element charge, int strength, int ticks,
			List<ResourceLocation> stands) {
		private static final Codec<Rule> CODEC = RecordCodecBuilder.create(builder -> builder.group(
				ELEMENT.fieldOf("trigger").forGetter(Rule::trigger),
				BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Rule::block),
				KIND.optionalFieldOf("kind").forGetter(Rule::kind),
				ELEMENT.fieldOf("charge").forGetter(Rule::charge),
				Codec.intRange(1, 3).fieldOf("strength").forGetter(Rule::strength),
				Codec.intRange(1, Integer.MAX_VALUE).fieldOf("ticks").forGetter(Rule::ticks),
				ResourceLocation.CODEC.listOf().optionalFieldOf("stands", List.of()).forGetter(Rule::stands)
		).apply(builder, Rule::new));

		InterplayRule metadata() {
			return new InterplayRule(trigger, BuiltInRegistries.BLOCK.getKey(block).toString(), stands);
		}
	}

	/** Store the index with the rule metadata so a rejected reload cannot partly change dispatch. */
	static final class Contacts {
		final Map<ResourceLocation, Rule> rules;
		private final Map<Element, Map<Block, List<ResourceLocation>>> index;

		Contacts(Map<ResourceLocation, Rule> rules) {
			this.rules = rules;
			index = rules.keySet().stream().collect(Collectors.groupingBy(id -> rules.get(id).trigger(),
					Collectors.groupingBy(id -> rules.get(id).block())));
		}

		Map<Block, List<ResourceLocation>> forElement(Element element) {
			return index.getOrDefault(element, Map.of());
		}
	}

	public static boolean hasHamonContacts() {
		return !InterplayRules.contacts().forElement(Element.HAMON).isEmpty();
	}

	public static boolean acceptsHamon(Block block) {
		return InterplayRules.contacts().forElement(Element.HAMON).containsKey(block);
	}

	@SubscribeEvent
	public static void onContact(ElementContactEvent event) {
		Contacts contacts = InterplayRules.contacts();
		List<ResourceLocation> ids = contacts.forElement(event.getElement()).get(event.getState().getBlock());
		if (ids == null) {
			return;
		}
		Entity source = event.getSource();
		for (ResourceLocation id : ids) {
			Rule rule = contacts.rules.get(id);
			if (rule.kind().isEmpty() || rule.kind().get() == event.getKind()) {
				InterplayRules.trigger(id, event.getElement(), source, null, event.getPos(),
						() -> Interplay.charge(source, rule.charge(), rule.strength(), rule.ticks(), source.getUUID()));
			}
		}
	}

	@SubscribeEvent
	public static void onReload(AddReloadListenerEvent event) {
		event.addListener(new Loader());
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		InterplayRules.replaceContacts(new Contacts(Map.of()));
	}

	private static final class Loader extends SimpleJsonResourceReloadListener {
		Loader() {
			super(new Gson(), "interplay_rules");
		}

		@Override
		protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
			Map<ResourceLocation, Rule> next = new LinkedHashMap<>();
			for (ResourceLocation id : files.keySet().stream().sorted().toList()) {
				try {
					next.put(id, Rule.CODEC.parse(JsonOps.INSTANCE, files.get(id)).getOrThrow());
				}
				catch (RuntimeException error) {
					throw new IllegalArgumentException("Invalid interplay rule " + id, error);
				}
			}
			InterplayRules.replaceContacts(new Contacts(next));
		}
	}
}
