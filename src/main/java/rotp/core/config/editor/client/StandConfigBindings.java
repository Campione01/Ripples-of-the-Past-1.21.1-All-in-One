package rotp.core.config.editor.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.StandConfigKeys;

/**
 * Who owns each settings row. A Stand's own rows, and the rows of an add-on that registered one Stand, are that Stand's:
 * they show on its card of the Stands page. The rules below name the rows whose mod id says nothing of their owner: the
 * core's few Stand-only values, the interplay switches, Spin's general rows beside Ball Breaker's, the Saint's Corpse
 * that five Stands read, and The Grateful Dead's settings under a mod id its Stand does not use. A row whose Stand is not
 * there stays on its own page, in the section a rule names or in its add-on's block.
 */
public final class StandConfigBindings {
	/** Where a row is shown: on a Stand's card in a group, shared by an add-on's Stands, or on its own page. */
	public record Place(@Nullable ResourceLocation stand, String group, @Nullable String section, List<ResourceLocation> sharedBy) {
		public boolean onCard() {
			return stand != null;
		}

		public boolean shared() {
			return !sharedBy.isEmpty();
		}

		public boolean onStandsPage() {
			return onCard() || shared();
		}
	}

	/**
	 * The Stands whose cards rows can join: for the server's rows the Stands the server listed, for the client's own the
	 * Stands this game registered. A page with none keeps every row.
	 */
	public record Stands(Set<ResourceLocation> server, Set<ResourceLocation> client) {
		public static final Stands NONE = new Stands(Set.of(), Set.of());

		public Set<ResourceLocation> of(Side side) {
			return side == Side.CLIENT ? client : server;
		}
	}

	public static final String CLIENT_DISPLAY = "client_display";
	public static final String SPECIAL = "special";

	private static final ResourceLocation KILLER_QUEEN = id("rotp_zkq", "killer_queen");
	private static final ResourceLocation CRAZY_DIAMOND = id("jojo_ripples", "crazy_diamond");
	private static final ResourceLocation MR_PRESIDENT = id("jojo_ripples", "mr_president");
	private static final ResourceLocation GOLD_EXPERIENCE = id("jojo_ripples", "gold_experience");
	private static final ResourceLocation SILVER_CHARIOT = id("jojo_ripples", "silver_chariot");
	private static final ResourceLocation HIEROPHANT_GREEN = id("jojo_ripples", "hierophant_green");
	private static final ResourceLocation THE_WORLD = id("jojo_ripples", "the_world");
	private static final ResourceLocation BOY_II_MAN = id("jojo_ripples", "boy_ii_man");
	// The Sun and The Grateful Dead keep the Next Album add-on's namespace, which their own add-ons no longer are
	private static final ResourceLocation THE_SUN = id("rotp_nextalbum", "the_sun");
	private static final ResourceLocation THE_GRATEFUL_DEAD = id("rotp_nextalbum", "the_grateful_dead");
	private static final ResourceLocation RHCP = id("rotp_rhcp", "rhcp");
	private static final ResourceLocation PURPLE_HAZE = id("rotp_ph", "purple_haze");
	private static final ResourceLocation CATCH_THE_RAINBOW = id("rotp_ctr", "catch_the_rainbow");
	private static final ResourceLocation TUSK = id("rotp_t", "tusk");
	private static final ResourceLocation D4C = id("rotp_d4c", "d4c");
	private static final ResourceLocation BALL_BREAKER = id("rotp_spin", "ball_breaker");
	private static final ResourceLocation MADE_IN_HEAVEN = id("rotp_mih", "made_in_heaven");
	private static final ResourceLocation TWOH = id("rotp_twoh", "the_world_over_heaven");

	private static final String INTERPLAY = "jojo_ripples/interplay.";

	/**
	 * One rule: a key, or every key under a prefix, and its owner. {@code stand} null keeps the row on its page; {@code section}
	 * is the core section of that page it joins (also where it goes when its Stand is not there), null for its add-on's block.
	 * {@code group} null leaves the row its own group on the card.
	 */
	private record Rule(String key, boolean prefix, @Nullable ResourceLocation stand, @Nullable String group, @Nullable String section) {
		boolean matches(String other) {
			return prefix ? other.startsWith(key) : other.equals(key);
		}
	}

	// the first rule that matches wins: a key before its prefix
	private static final List<Rule> RULES = List.of(
			key("phantomMomentLeadTicks", KILLER_QUEEN, null, "effects"),
			key("timeStopAnimation", null, null, "time_stop_client"),
			key("saveDestroyedBlocks", CRAZY_DIAMOND, "blocks", "world"),
			key("spawnCocoJumboTurtle", MR_PRESIDENT, "obtaining", "world"),
			key("cocoJumboTurtleChance", MR_PRESIDENT, "obtaining", "world"),
			key("goldExperienceLifeformExceptions", GOLD_EXPERIENCE, SPECIAL, "world"),
			key("goldExperience.lifeformAllowUndead", GOLD_EXPERIENCE, SPECIAL, "world"),
			prefix("lifeformReturn.", GOLD_EXPERIENCE, "lifeform_return", "world"),
			key("Stand settings.puppetOnPlayers", HIEROPHANT_GREEN, SPECIAL, "stand"),

			key(INTERPLAY + "rapierContactResolve", SILVER_CHARIOT, "interplay", "interplay"),
			key(INTERPLAY + "rapier_deflect", SILVER_CHARIOT, "interplay", "interplay"),
			key(INTERPLAY + "rapier_hit", SILVER_CHARIOT, "interplay", "interplay"),
			key(INTERPLAY + "rapier_block", SILVER_CHARIOT, "interplay", "interplay"),
			key(INTERPLAY + "rapier_projectile", SILVER_CHARIOT, "interplay", "interplay"),
			key(INTERPLAY + "sunRadius", THE_SUN, "interplay", "interplay"),
			key(INTERPLAY + "sun_light", THE_SUN, "interplay", "interplay"),
			key(INTERPLAY + "rhcp_water_field", RHCP, "interplay", "interplay"),
			key(INTERPLAY + "purple_haze_light", PURPLE_HAZE, "interplay", "interplay"),
			key(INTERPLAY + "catch_rain_field", CATCH_THE_RAINBOW, "interplay", "interplay"),
			key(INTERPLAY + "sheer_heart_heat", KILLER_QUEEN, "interplay", "interplay"),
			prefix(INTERPLAY, null, null, "interplay"),
			// the core's own file in the add-on catalog: its namespace is every core Stand's
			prefix("jojo_ripples/", null, null, null),

			prefix("rotp_spin/compat.tusk.", TUSK, "spin_compat", "spin"),
			prefix("rotp_spin/compat.d4c.", D4C, "spin_compat", "spin"),
			prefix("rotp_spin/ball_breaker.", BALL_BREAKER, null, "spin"),
			prefix("rotp_spin/", null, null, "spin"),

			prefix("rotp_d4c/saintCorpse.", null, null, "sbr_world"),
			prefix("rotp_d4c/devilPalm.", null, null, "sbr_world"),

			key("rotp_nextalbum/Stand Settings.unyieldingForSoulUsers", null, null, "stand"),
			prefix("rotp_nextalbum/", null, null, null),
			prefix("rotp_grateful_dead/", THE_GRATEFUL_DEAD, SPECIAL, null),

			key("rejojo/Ripples of the Past Reworked.enableTSResolve", THE_WORLD, SPECIAL, null),
			key("rejojo/Ripples of the Past Reworked.enableNewTSIcons", null, null, "time_stop_client"),
			prefix("rotp_time_stop_number/", null, null, "time_stop_client"),

			// Stand-Bearing Creatures registers a test Stand; its rules are every mob's
			key("rotp_mwp/Settings.spawnBoy2Man", BOY_II_MAN, "obtaining", null),
			prefix("rotp_mwp/", null, null, null),

			prefix("rotp_mih/", MADE_IN_HEAVEN, null, null),
			key("rotp_twoh/craftableDiary", TWOH, "obtaining", null),
			key("rotp_twoh/theWorldOnlyThroughShadow", TWOH, "obtaining", null),
			key("rotp_t/act.evolutionRoute", TUSK, "obtaining", null));

	private StandConfigBindings() {}

	private static ResourceLocation id(String namespace, String path) {
		return ResourceLocation.fromNamespaceAndPath(namespace, path);
	}

	private static Rule key(String key, @Nullable ResourceLocation stand, @Nullable String group, @Nullable String section) {
		return new Rule(key, false, stand, group, section);
	}

	private static Rule prefix(String prefix, @Nullable ResourceLocation stand, @Nullable String group, @Nullable String section) {
		return new Rule(prefix, true, stand, group, section);
	}

	private static @Nullable Rule rule(String key) {
		for (Rule rule : RULES) {
			if (rule.matches(key)) {
				return rule;
			}
		}
		return null;
	}

	public static Place place(ConfigEntry entry, Stands stands) {
		return place(entry, stands.of(entry.side()));
	}

	/** Where the row is shown when these Stands are there. */
	public static Place place(ConfigEntry entry, Set<ResourceLocation> stands) {
		String key = entry.key();
		if (StandConfigKeys.isStandKey(key)) {
			ResourceLocation stand = StandConfigKeys.standId(key);
			return stand != null ? card(stand, ConfigWidgetRules.standGroup(entry)) : page(null);
		}
		Rule rule = rule(key);
		if (rule != null) {
			if (rule.stand() != null && stands.contains(rule.stand())) {
				return card(rule.stand(), groupOf(entry, rule.group()));
			}
			return page(rule.section());
		}
		if (!AddonConfigKeys.isAddonKey(key)) {
			return page(null);
		}
		String modId = AddonConfigKeys.modId(key);
		List<ResourceLocation> own = new ArrayList<>();
		for (ResourceLocation stand : stands) {
			if (stand.getNamespace().equals(modId)) {
				own.add(stand);
			}
		}
		if (own.size() == 1) {
			return card(own.getFirst(), groupOf(entry, null));
		}
		// an add-on of several Stands shows its rules in each, saying so; its client values stay on the Client page
		if (own.size() > 1 && entry.side() == Side.SERVER) {
			own.sort(Comparator.comparing(ResourceLocation::toString));
			return new Place(null, groupOf(entry, null), null, List.copyOf(own));
		}
		return page(null);
	}

	/** The Stand whose card an add-on's own page joins, as all its settings of that side would, or null for the side's own page. */
	public static @Nullable ResourceLocation cardOf(String modId, Side side, Stands stands) {
		Set<ResourceLocation> there = stands.of(side);
		Rule rule = rule(modId + '/');
		if (rule != null) {
			return rule.stand() != null && there.contains(rule.stand()) ? rule.stand() : null;
		}
		List<ResourceLocation> own = there.stream().filter(stand -> stand.getNamespace().equals(modId)).toList();
		return own.size() == 1 ? own.getFirst() : null;
	}

	private static Place card(ResourceLocation stand, String group) {
		return new Place(stand, group, null, List.of());
	}

	private static Place page(@Nullable String section) {
		return new Place(null, "", section, List.of());
	}

	// a client value on a card is always in its client display group: that group is the client's store, editable at any time
	private static String groupOf(ConfigEntry entry, @Nullable String group) {
		if (entry.side() == Side.CLIENT) {
			return CLIENT_DISPLAY;
		}
		if (group != null) {
			return group;
		}
		String path = AddonConfigKeys.groupPath(entry.key());
		return path.isEmpty() ? SPECIAL : AddonConfigKeys.group(entry.key());
	}
}
