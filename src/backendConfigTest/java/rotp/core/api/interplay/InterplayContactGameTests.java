package rotp.core.api.interplay;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import rotp.core.api.hamon.HamonBlockContactEvent;
import rotp.core.api.hamon.HamonBlockContactEvent.Kind;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InterplayContactGameTests {
	private static final ResourceLocation FIXTURE = JojoMod.resLoc("gametest_hamon_contact");

	private InterplayContactGameTests() {}

	@GameTest(template = "empty")
	public static void hamonContactsPreserveEveryKindAndProjectile(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Player user = helper.makeMockPlayer(GameType.SURVIVAL);
		Snowball projectile = new Snowball(level, user);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockState state = Blocks.CYAN_GLAZED_TERRACOTTA.defaultBlockState();
		HamonBlockContactEvent.register(state.getBlock());
		List<HamonBlockContactEvent> legacy = new ArrayList<>();
		List<ElementContactEvent> contacts = new ArrayList<>();
		Consumer<HamonBlockContactEvent> oldListener = legacy::add;
		Consumer<ElementContactEvent> listener = contacts::add;
		NeoForge.EVENT_BUS.addListener(HamonBlockContactEvent.class, oldListener);
		NeoForge.EVENT_BUS.addListener(ElementContactEvent.class, listener);
		try {
			for (Kind kind : Kind.values()) {
				legacy.clear();
				contacts.clear();
				if (kind == Kind.PROJECTILE) {
					HamonBlockContactEvent.postProjectile(level, pos, state, user, projectile);
				}
				else {
					HamonBlockContactEvent.post(level, pos, state, user, kind);
				}
				helper.assertTrue(legacy.size() == 1 && legacy.getFirst().getKind() == kind
						&& contacts.size() == 1, "Expected one legacy and one elemental contact for " + kind);
				ElementContactEvent contact = contacts.getFirst();
				helper.assertTrue(contact.getSource() == user && contact.getElement() == Element.HAMON
						&& contact.getKind().name().equals(kind.name()) && contact.getLevel() == level
						&& state.equals(contact.getState()) && pos.equals(contact.getPos())
						&& contact.getProjectile() == (kind == Kind.PROJECTILE ? projectile : null),
						"Lost contact context for " + kind);
			}
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
			NeoForge.EVENT_BUS.unregister(oldListener);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void datapackContactChargesOnlyOnMatchingPunch(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Player user = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockState state = Blocks.LIME_GLAZED_TERRACOTTA.defaultBlockState();
		helper.assertTrue(HamonBlockContactEvent.isRegistered(state)
				&& InterplayRules.lookup(Element.HAMON, "minecraft:lime_glazed_terracotta").stream()
						.anyMatch(entry -> entry.id().equals(FIXTURE)), "Missing contact from test data pack");
		List<HamonBlockContactEvent> legacy = new ArrayList<>();
		List<InterplayEvent.Post> posts = new ArrayList<>();
		Consumer<HamonBlockContactEvent> oldListener = legacy::add;
		Consumer<InterplayEvent.Post> post = posts::add;
		Consumer<InterplayEvent.Pre> cancel = event -> {
			if (event.getSource() == user && event.getId().equals(FIXTURE)) {
				event.setCanceled(true);
			}
		};
		NeoForge.EVENT_BUS.addListener(HamonBlockContactEvent.class, oldListener);
		NeoForge.EVENT_BUS.addListener(InterplayEvent.Post.class, post);
		try {
			HamonBlockContactEvent.post(level, pos, state, user, Kind.WAVE);
			ElementContactEvent.post(level, pos, state, user, Element.COLD, ElementContactEvent.Kind.PUNCH, null);
			ElementContactEvent.post(level, pos, Blocks.STONE.defaultBlockState(), user,
					Element.HAMON, ElementContactEvent.Kind.PUNCH, null);
			helper.assertTrue(Interplay.strength(user, Element.ELECTRIC) == 0 && posts.isEmpty(),
					"Wrong kind, element or block triggered the rule");
			NeoForge.EVENT_BUS.addListener(InterplayEvent.Pre.class, cancel);
			try {
				HamonBlockContactEvent.post(level, pos, state, user, Kind.PUNCH);
				helper.assertTrue(Interplay.strength(user, Element.ELECTRIC) == 0 && posts.isEmpty(),
						"Cancelled data rule still ran");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(cancel);
			}
			HamonBlockContactEvent.post(level, pos, state, user, Kind.PUNCH);
			helper.assertTrue(legacy.isEmpty(), "Data pack changed legacy Hamon subscriptions");
			helper.assertTrue(Interplay.strength(user, Element.ELECTRIC) == 2 && posts.size() == 1
					&& posts.getFirst().getId().equals(FIXTURE) && posts.getFirst().getSource() == user
					&& posts.getFirst().getTarget() == null && pos.equals(posts.getFirst().getPos()),
					"Expected one data-driven charge and Post");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(post);
			NeoForge.EVENT_BUS.unregister(oldListener);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void contactReloadKeepsJavaRulesAndRejectsCollisions(GameTestHelper helper) {
		InterplayDataRules.Contacts loaded = InterplayRules.contacts();
		ResourceLocation rapier = JojoMod.resLoc("rapier_hit");
		InterplayDataRules.Rule json = loaded.rules.get(FIXTURE);
		helper.assertTrue(json != null, "The fixture JSON was not loaded");
		try {
			boolean rejected = false;
			try {
				InterplayRules.replaceContacts(new InterplayDataRules.Contacts(Map.of(rapier, json)));
			}
			catch (IllegalStateException expected) {
				rejected = true;
			}
			helper.assertTrue(rejected && InterplayRules.contacts() == loaded,
					"Conflicting data replaced existing rules");
			InterplayRules.replaceContacts(new InterplayDataRules.Contacts(Map.of()));
			helper.assertTrue(!InterplayDataRules.acceptsHamon(json.block())
					&& InterplayRules.entries().stream().noneMatch(e -> e.id().equals(FIXTURE))
					&& InterplayRules.lookup(Element.FIRE, "silver_chariot").stream().anyMatch(e -> e.id().equals(rapier)),
					"Reload failed to remove only the pack rules");
		}
		finally {
			InterplayRules.replaceContacts(loaded);
		}
		helper.assertTrue(InterplayDataRules.acceptsHamon(json.block()), "Failed to restore loaded contacts");
		helper.succeed();
	}
}
