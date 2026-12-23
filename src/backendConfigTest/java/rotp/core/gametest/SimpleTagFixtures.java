package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import rotp.core.core.JojoMod;
import rotp.core.init.SimpleTagKey;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * The core game test server's ripples tags data pack (simple-tag-fixtures): test tags only, the real Arrow tag untouched.
 * Its second type, gametest_things, stands for any SimpleTagKey type that is not Stands. The tags are declared in code
 * when the pack is found, before the server's first load, as the core's own tags are. An item tag of Curios lies there as
 * well, for StandItemUseGameTests.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SimpleTagFixtures {
	public record Thing(ResourceLocation id) {}

	static final String THINGS_FOLDER = "gametest_things";
	static final ResourceLocation FIRST_THING = JojoMod.resLoc("first_thing");
	static final ResourceLocation SECOND_THING = JojoMod.resLoc("second_thing");
	static final ResourceLocation THIRD_THING = JojoMod.resLoc("third_thing");
	private static final Set<ResourceLocation> KNOWN_THINGS = Set.of(FIRST_THING, SECOND_THING, THIRD_THING);
	private static final AtomicBoolean DECLARED = new AtomicBoolean();
	// what the tags held once the server had started, before any test could load or sync tags itself
	private static volatile Map<ResourceLocation, Set<ResourceLocation>> atServerStart = Map.of();

	private SimpleTagFixtures() {}

	static Set<ResourceLocation> atServerStart(ResourceLocation tag) {
		return atServerStart.getOrDefault(tag, Set.of());
	}

	/** Code: Star Platinum. The pack: The World, an optional and a required id no Stand has. */
	static SimpleTagKey<StandType> merge() {
		SimpleTagKey<StandType> tag = SimpleTagKey.create(StandType.class, JojoMod.resLoc("gametest/arrow_merge"));
		tag.add(ModStands.STAR_PLATINUM);
		return tag;
	}

	/** Code: Star Platinum and Hierophant Green. The pack replaces them with Crazy Diamond. */
	static SimpleTagKey<StandType> replace() {
		SimpleTagKey<StandType> tag = SimpleTagKey.create(StandType.class, JojoMod.resLoc("gametest/arrow_replace"));
		tag.add(ModStands.STAR_PLATINUM);
		tag.add(ModStands.HIEROPHANT_GREEN);
		return tag;
	}

	/** No code values; the pack lists the first two things. */
	static SimpleTagKey<Thing> things() {
		return SimpleTagKey.create(Thing.class, JojoMod.resLoc("gametest/things"));
	}

	@SubscribeEvent
	public static void pack(AddPackFindersEvent event) {
		if (event.getPackType() != PackType.SERVER_DATA || !testsEnabled()) {
			return;
		}
		if (DECLARED.compareAndSet(false, true)) {
			SimpleTagKey.SimpleTagType.registerType(Thing.class, Thing::id, THINGS_FOLDER, KNOWN_THINGS::contains);
			merge();
			replace();
			things();
		}
		event.addPackFinders(JojoMod.resLoc("simple-tag-fixtures"), PackType.SERVER_DATA,
				Component.literal("Ripples tags GameTest fixtures"), PackSource.BUILT_IN, true, Pack.Position.TOP);
	}

	@SubscribeEvent
	public static void started(ServerStartedEvent event) {
		if (testsEnabled()) {
			Map<ResourceLocation, Set<ResourceLocation>> tags = new LinkedHashMap<>();
			for (SimpleTagKey<?> tag : List.<SimpleTagKey<?>>of(merge(), replace(), things(), ModStands.PLAYER_CAN_GET_FROM_ARROW)) {
				tags.put(tag.getTagName(), tag.values());
			}
			atServerStart = Map.copyOf(tags);
		}
	}

	private static boolean testsEnabled() {
		return Boolean.getBoolean("neoforge.gameTestServer")
				&& System.getProperty("neoforge.enabledGameTestNamespaces", "").equals(JojoMod.MOD_ID);
	}
}
