package rotp.core.client.standskin.sprites;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

import javax.imageio.ImageIO;

import rotp.core.client.standskin.StandSkin;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.unlockableskill.UnlockableSkill;
import rotp.core.impl.stands._entitybase.StandEntityGrabReleaseAbility;

import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

public final class AbilityIconSpritesCompatibilitySmokeTest {
	private AbilityIconSpritesCompatibilitySmokeTest() {}

	/** Alone, for a mutant run; the add-on API smoke test runs it with the rest. */
	public static void main(String[] args) {
		run();
		System.out.println("AbilityIconSpritesCompatibilitySmokeTest: passed");
	}

	public static void run() {
		ResourceLocation legacy = AbilityIconSprites.memoize2.apply("heavy_punch");
		check("jojo_ripples".equals(legacy.getNamespace()),
				"legacy icon cache must keep the core namespace");
		check("ability/heavy_punch".equals(legacy.getPath()),
				"legacy icon cache must keep accepting String names");

		ResourceLocation addonAbility = ResourceLocation.fromNamespaceAndPath(
				"rotp_test", "heavy_punch");
		ResourceLocation namespaced = AbilityIconSprites.defaultSpritePath(addonAbility);
		check("rotp_test".equals(namespaced.getNamespace()),
				"namespaced icon cache must preserve the addon namespace");
		check("ability/heavy_punch".equals(namespaced.getPath()),
				"namespaced icon cache must use the standard ability path");

		// The Ultimate Lifeform's heavy_punch showed the user's Stand's heavy_punch icon.
		Object standPower = "stand";
		check("skin".equals(AbilityIconSprites.skinOfPower(standPower, standPower, "skin")),
				"a Stand's move must take its icon from its skin");
		check(AbilityIconSprites.skinOfPower("player", standPower, "skin") == null,
				"another power's move must not take its icon from the user's Stand skin");

		// OQ-C21: a marker's plain icon name is looked for in the add-on Stand's namespace first, then the core's
		Map<ResourceLocation, String> markerIcons = Map.of(
				ResourceLocation.fromNamespaceAndPath("rotp_test", "trap"), "add-on trap",
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "trap"), "core trap",
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "barrier"), "core barrier");
		ResourceLocation addonStand = ResourceLocation.fromNamespaceAndPath("rotp_test", "test_stand");
		check("add-on trap".equals(AbilityIconSprites.resolveMarkerIcon("trap", addonStand,
				id -> markerIcons.getOrDefault(id, "missing"), "missing")), "an add-on marker must find its own icon first");
		check("core barrier".equals(AbilityIconSprites.resolveMarkerIcon("barrier", addonStand,
				id -> markerIcons.getOrDefault(id, "missing"), "missing")), "an add-on marker must fall back on the core's icon");
		check("core trap".equals(AbilityIconSprites.resolveMarkerIcon("trap", null,
				id -> markerIcons.getOrDefault(id, "missing"), "missing")), "a marker with no Stand must take the core's icon");

		AbilityType<StandEntityGrabReleaseAbility> releaseType = new AbilityType<>(
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_grab_release"),
				StandEntityGrabReleaseAbility::new);
		StandEntityGrabReleaseAbility release = releaseType.createInstance(new AbilityId(
				null, ResourceLocation.fromNamespaceAndPath("rotp_test", "test_stand"), "grab_release"));
		check(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_grab_release")
				.equals(release.getSpriteId(null)), "addon release must use the shared release icon");
		check("jojo_ripples.ability.grab_release".equals(release.getTranslationKey()),
				"automatically added release must use its existing core translation");
		try (InputStream releaseIcon = AbilityIconSpritesCompatibilitySmokeTest.class.getResourceAsStream(
				"/assets/jojo_ripples/textures/ability/stand_grab_release.png")) {
			check(releaseIcon != null, "shared release icon must be packaged");
			BufferedImage icon = ImageIO.read(releaseIcon);
			check(icon != null && icon.getWidth() == 32 && icon.getHeight() == 32,
					"shared release icon must be a readable 32px PNG");
			int visiblePixels = 0;
			int transparentPixels = 0;
			for (int y = 0; y < icon.getHeight(); y++) {
				for (int x = 0; x < icon.getWidth(); x++) {
					if ((icon.getRGB(x, y) >>> 24) == 0) {
						transparentPixels++;
					}
					else {
						visiblePixels++;
					}
				}
			}
			check(visiblePixels > 0 && transparentPixels > 0,
					"shared release icon must have visible art on a transparent background");
		}
		catch (IOException exception) {
			throw new AssertionError("Could not read the shared release icon", exception);
		}

		checkSkinsOwnIconComesFirst();
		checkSkillIconAgreesWithHud();
		checkCancelArtFallsBackOnTheSkinsOwnStartArt();
		checkMissingVariantIconShowsTheBase();
		checkGeneTabShowsTheOpeningStandsIcon();
	}

	// R775: BlockTossGameTests held this order by a line of the lookup's source, which a rewrite that kept the order broke. A
	// GameTest server cannot load the atlas class, so the lookup itself is asked here.
	private static void checkSkinsOwnIconComesFirst() {
		ResourceLocation toss = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "block_toss");
		ResourceLocation stand = ResourceLocation.fromNamespaceAndPath("rotp_test", "grabbing_stand");
		StandSkin defaultSkin = new StandSkin(stand, stand, OptionalInt.empty(), Optional.empty());
		StandSkin otherSkin = new StandSkin(ResourceLocation.fromNamespaceAndPath("rotp_test", "other_skin"), stand,
				OptionalInt.empty(), Optional.empty());
		String others = "rotp_test:other_skin/block_toss";
		String stands = "rotp_test:grabbing_stand/block_toss";
		String core = "jojo_ripples:ability/block_toss";
		checkEquals(others, shownIcon(toss, otherSkin, others, stands, core), "a skin's own icon must come first");
		checkEquals(stands, shownIcon(toss, otherSkin, stands, core), "a skin without the icon must show its Stand's default skin's");
		checkEquals(core, shownIcon(toss, otherSkin, core), "a Stand whose skins have no such icon must show the core's");
		checkEquals(stands, shownIcon(toss, defaultSkin, others, stands, core), "a default skin's own icon must come first");
		checkEquals(core, shownIcon(toss, defaultSkin, others, core),
				"a default skin without the icon must show the core's, not another skin's");
		checkEquals(core, shownIcon(toss, null, others, stands, core), "with no Stand skin the core's icon must show");
		checkEquals(MISSING, shownIcon(toss, otherSkin), "an icon found nowhere must be missing");
	}

	/** What the lookup shows with only these sprites in its atlas. Its constructor, which this skips, needs a client. */
	private static String shownIcon(ResourceLocation spriteId, StandSkin skin, String... sprites) {
		try {
			Map<ResourceLocation, TextureAtlasSprite> inAtlas = new HashMap<>();
			for (String sprite : sprites) {
				inAtlas.put(ResourceLocation.parse(sprite), allocate(TextureAtlasSprite.class));
			}
			TextureAtlas atlas = allocate(TextureAtlas.class);
			atlas.texturesByName = inAtlas;
			atlas.missingSprite = allocate(TextureAtlasSprite.class);
			AbilityIconSprites icons = allocate(AbilityIconSprites.class);
			Field atlasOfIcons = AbilityIconSprites.class.getDeclaredField("textureAtlas");
			atlasOfIcons.setAccessible(true);
			atlasOfIcons.set(icons, atlas);

			TextureAtlasSprite shown = icons.getAbilityIcon(spriteId, skin);
			return icons.isMissing(shown) ? MISSING : inAtlas.entrySet().stream().filter(sprite -> sprite.getValue() == shown)
					.findFirst().orElseThrow().getKey().toString();
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError("Could not make an icon atlas without a client", exception);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return (T) unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type);
	}

	// D-P14A-05: Gold Experience Requiem's gene tab showed the missing texture: it asked for Gold Experience's icon by its
	// file, which only GE's skins ship; Requiem's skins ship theirs under their own namespace
	private static void checkGeneTabShowsTheOpeningStandsIcon() {
		ResourceLocation gold = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gold_experience");
		ResourceLocation requiem = ResourceLocation.fromNamespaceAndPath("geraddon", "ger_stand");
		ResourceLocation anime = ResourceLocation.fromNamespaceAndPath("geraddon", "ger_anime");
		ResourceLocation pack = ResourceLocation.fromNamespaceAndPath("geraddon", "ger_pack");
		ResourceLocation bare = ResourceLocation.fromNamespaceAndPath("rotp_test", "test_stand");
		// Requiem's gene ability takes the core ability type's namespace (useAbilityTypeResourceNamespace)
		ResourceLocation gene = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gene_extract");
		// the sprites the skins ship: GE's, and Requiem's in ger_stand, ger_pack, ger_manga_previous, ger_stand_previous
		Set<String> sprites = Set.of("jojo_ripples:gold_experience/gene_extract", "geraddon:ger_stand/gene_extract",
				"geraddon:ger_pack/gene_extract", "geraddon:ger_manga_previous/gene_extract",
				"geraddon:ger_stand_previous/gene_extract");
		checkEquals("geraddon:ger_stand/gene_extract", geneTab(gene, AbilityIconSprites.skinLevels(requiem, requiem, true), sprites),
				"Requiem's gene tab shows Requiem's own icon");
		checkEquals("geraddon:ger_stand/gene_extract", geneTab(gene, AbilityIconSprites.skinLevels(anime, requiem, false), sprites),
				"a Requiem skin without the icon shows its Stand's");
		checkEquals("geraddon:ger_pack/gene_extract", geneTab(gene, AbilityIconSprites.skinLevels(pack, requiem, false), sprites),
				"a Requiem skin with the icon shows its own");
		checkEquals("jojo_ripples:gold_experience/gene_extract", geneTab(gene, AbilityIconSprites.skinLevels(gold, gold, true), sprites),
				"Gold Experience's gene tab shows its own icon");
		checkEquals("jojo_ripples:gold_experience/gene_extract", geneTab(gene, AbilityIconSprites.skinLevels(bare, bare, true), sprites),
				"a Stand whose skins ship no gene icon shows Gold Experience's");
		checkEquals("jojo_ripples:gold_experience/gene_extract", AbilityIconSprites.ownOrStands(MISSING, "gene_extract", gold,
				id -> sprites.contains(id.toString()) ? id.toString() : MISSING, MISSING), "a Stand without the ability shows Gold Experience's");
		try (InputStream icon = AbilityIconSpritesCompatibilitySmokeTest.class.getResourceAsStream(
				"/assets/jojo_ripples/stand_skins/gold_experience/assets/jojo_ripples/textures/ability/gene_extract.png")) {
			check(icon != null, "Gold Experience's gene icon, the fallback, must be packaged");
		}
		catch (IOException exception) {
			throw new AssertionError("Could not read Gold Experience's gene icon", exception);
		}

		// the screen asks the opening Stand's icon by the ability's name, no file of a fixed namespace (the atlas needs a client)
		String screen;
		try {
			screen = Files.readString(Path.of(System.getProperty("user.dir"))
					.resolve("src/main/java/rotp/core/client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		}
		catch (IOException exception) {
			throw new AssertionError("Could not read GoldExperienceChooseLifeformScreen.java", exception);
		}
		int genes = screen.indexOf("case GENES ->");
		check(genes >= 0 && screen.indexOf("getStandAbilityIcon(GoldExperienceExtractGeneAbility.SLOT", genes) > genes
				&& !screen.contains("textures/ability/"), "the gene tab must show the opening Stand's own gene icon");
	}

	private static String geneTab(ResourceLocation spriteId, List<ResourceLocation> skinLevels, Set<String> sprites) {
		java.util.function.Function<ResourceLocation, String> atlas = id -> sprites.contains(id.toString()) ? id.toString() : MISSING;
		return AbilityIconSprites.ownOrStands(AbilityIconSprites.exactIcon(spriteId, skinLevels, atlas, MISSING), "gene_extract",
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gold_experience"), atlas, MISSING);
	}

	// R773: an add-on's back-shot or variant icon that does not exist (The World OH's ts_punch_back) showed the missing
	// texture; the ability's own icon shows instead, and the miss is logged once
	private static void checkMissingVariantIconShowsTheBase() {
		ResourceLocation back = ResourceLocation.fromNamespaceAndPath("rotp_test", "ts_punch_back");
		ResourceLocation base = ResourceLocation.fromNamespaceAndPath("rotp_test", "ts_punch");
		Map<ResourceLocation, String> onlyBase = Map.of(base, "ts_punch icon");
		List<ResourceLocation> misses = new java.util.ArrayList<>();
		checkEquals("ts_punch icon", AbilityIconSprites.iconOrBase(back, base,
				id -> onlyBase.getOrDefault(id, "missing"), "missing", misses::add),
				"a missing back-shot icon must show the ability's own icon");
		check(misses.equals(List.of(back)), "the missing icon must be reported: " + misses);
		Map<ResourceLocation, String> both = Map.of(base, "ts_punch icon", back, "ts_punch_back icon");
		checkEquals("ts_punch_back icon", AbilityIconSprites.iconOrBase(back, base,
				id -> both.getOrDefault(id, "missing"), "missing", misses::add),
				"an icon of the moment that exists must be shown");
		checkEquals("missing", AbilityIconSprites.iconOrBase(base, base,
				id -> Map.<ResourceLocation, String>of().getOrDefault(id, "missing"), "missing", misses::add),
				"an ability with no icon at all still shows the missing texture");
		check(misses.size() == 1, "only a fallback is reported: " + misses);
		ResourceLocation once = ResourceLocation.fromNamespaceAndPath("rotp_test", "reported_once_" + System.nanoTime());
		check(AbilityIconSprites.reportMissingIcon(once) && !AbilityIconSprites.reportMissingIcon(once),
				"a missing icon is logged the first time only");
	}

	// R773: every Cancel shows the resume art; a skin with no resume art keeps its own start art, never another skin's
	private static void checkCancelArtFallsBackOnTheSkinsOwnStartArt() {
		ResourceLocation platinum = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
		ResourceLocation alternate = ResourceLocation.fromNamespaceAndPath("rotp_test", "star_platinum_alt");
		ResourceLocation bare = ResourceLocation.fromNamespaceAndPath("rotp_test", "star_platinum_bare");
		ResourceLocation addonStand = ResourceLocation.fromNamespaceAndPath("rotp_test", "addon_world");
		ResourceLocation crimson = ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "kingcrimson");
		ResourceLocation donor = ResourceLocation.fromNamespaceAndPath("rotp_kingcrimson", "skina");
		Set<String> sprites = Set.of(
				"jojo_ripples:star_platinum/time_stop", "jojo_ripples:star_platinum/time_resume",
				"rotp_test:star_platinum_alt/time_stop",
				"rotp_test:addon_world/time_stop",
				"rotp_kingcrimson:kingcrimson/kingcrimson_timeerase", "rotp_kingcrimson:kingcrimson/kingcrimson_timeerase_end",
				"rotp_kingcrimson:skina/kingcrimson_timeerase");

		checkEquals("time_stop", AbilityIconSprites.skinOwnFallback("time_resume"), "a Time Stop Cancel falls back on time_stop");
		checkEquals("kingcrimson_timeerase", AbilityIconSprites.skinOwnFallback("kingcrimson_timeerase_end"),
				"a Time Erase End falls back on the erase");
		check(AbilityIconSprites.skinOwnFallback("grab") == null && AbilityIconSprites.skinOwnFallback("time_stop") == null,
				"other icons keep the usual order, the skin's own alias does not come first for them");
		checkEquals("jojo_ripples:star_platinum/time_resume", skinOwn("time_resume", platinum, platinum, true, sprites),
				"a default skin with resume art shows it");
		checkEquals("rotp_test:star_platinum_alt/time_stop", skinOwn("time_resume", alternate, platinum, false, sprites),
				"a skin with no resume art shows its own time_stop, not its Stand's resume art");
		checkEquals("jojo_ripples:star_platinum/time_resume", skinOwn("time_resume", bare, platinum, false, sprites),
				"a skin with neither takes its Stand's resume art");
		checkEquals("rotp_test:addon_world/time_stop", skinOwn("time_resume", addonStand, addonStand, true, sprites),
				"an add-on Stand's default skin with no resume art shows its own time_stop");
		checkEquals("rotp_kingcrimson:kingcrimson/kingcrimson_timeerase_end",
				skinOwn("kingcrimson_timeerase_end", crimson, crimson, true, sprites), "King Crimson's own skin shows the End art");
		checkEquals("rotp_kingcrimson:skina/kingcrimson_timeerase",
				skinOwn("kingcrimson_timeerase_end", donor, crimson, false, sprites),
				"a King Crimson skin with its own erase art and no End art shows its own erase art");
		checkEquals(MISSING, skinOwn("time_resume", ResourceLocation.fromNamespaceAndPath("rotp_test", "nothing"),
				ResourceLocation.fromNamespaceAndPath("rotp_test", "nothing"), true, sprites),
				"no skin art leaves the icon to the namespace's own art");

		// the atlas lookup asks the skins this way before its usual order (the atlas itself needs a client)
		String source;
		try {
			source = Files.readString(Path.of(System.getProperty("user.dir"))
					.resolve("src/main/java/rotp/core/client/standskin/sprites/AbilityIconSprites.java"));
		}
		catch (IOException exception) {
			throw new AssertionError("Could not read AbilityIconSprites.java", exception);
		}
		int lookup = source.indexOf("public TextureAtlasSprite getAbilityIcon(ResourceLocation abilitySpriteId");
		int skinOwn = source.indexOf("skinOwnIcon(abilitySpriteId.getPath(), ownFallback,", lookup);
		int exact = source.indexOf("getAbilityIconExact(abilitySpriteId, curStandSkin);", lookup);
		check(lookup >= 0 && skinOwn > lookup && exact > skinOwn,
				"the icon lookup must ask the skin's own art of a Cancel before the usual order");
	}

	private static String skinOwn(String name, ResourceLocation skin, ResourceLocation stand, boolean isDefault, Set<String> sprites) {
		return AbilityIconSprites.skinOwnIcon(name, AbilityIconSprites.skinOwnFallback(name),
				AbilityIconSprites.skinLevels(skin, stand, isDefault),
				id -> sprites.contains(id.toString()) ? id.toString() : MISSING, MISSING);
	}

	// The skills screen must not take the core's icon of a name while the HUD shows the add-on's.
	private static void checkSkillIconAgreesWithHud() {
		ResourceLocation stand = ResourceLocation.fromNamespaceAndPath("rotp_test", "test_stand");
		AbilityType<Ability> type = new AbilityType<>(
				ResourceLocation.fromNamespaceAndPath("rotp_test", "plain"), Ability::new);
		AbilityType<Ability> fixedSpriteType = new AbilityType<>(
				ResourceLocation.fromNamespaceAndPath("rotp_test", "fixed_sprite"),
				(abilityType, id) -> new Ability(abilityType, id) {
					@Override public String getSpriteName(Power<?> context) { return "block"; }
				});
		Map<String, Ability> abilities = new LinkedHashMap<>();
		for (String name : List.of("punch", "second_of_group", "core_only")) {
			abilities.put(name, type.createInstance(new AbilityId(null, stand, name)));
		}
		abilities.put("guard", fixedSpriteType.createInstance(new AbilityId(null, stand, "guard")));
		Moveset moveset = new Moveset(abilities, null, stand);

		Set<String> icons = Set.of("rotp_test:punch", "jojo_ripples:punch",
				"rotp_test:block", "jojo_ripples:guard",
				"rotp_test:group", "jojo_ripples:group",
				"rotp_test:second_of_group", "jojo_ripples:core_only");

		checkEquals("rotp_test:punch", skillIcon(StandUnlockableSkill.startingAbility("punch"), moveset, stand, icons),
				"an add-on icon with a core name must win, as on the HUD");
		checkEquals("rotp_test:block", skillIcon(StandUnlockableSkill.startingAbility("guard"), moveset, stand, icons),
				"a fixed sprite of the ability must win over the core's icon of the skill's name, as on the HUD");
		checkEquals("rotp_test:group", skillIcon(new StandUnlockableSkill("group").withAbility("second_of_group"), moveset, stand, icons),
				"a skill with no ability of its name must take its own icon from its Stand's namespace");
		checkEquals("rotp_test:second_of_group", skillIcon(new StandUnlockableSkill("no_own_icon").withAbility("second_of_group"), moveset, stand, icons),
				"a skill with no icon of its own must take the icon of an ability it unlocks");
		checkEquals("jojo_ripples:core_only", skillIcon(StandUnlockableSkill.startingAbility("core_only"), moveset, stand, icons),
				"a skill with no add-on icon keeps the core's icon of that name");
		checkEquals(MISSING, skillIcon(new StandUnlockableSkill("nothing").withAbility("not_in_moveset"), moveset, stand, icons),
				"a skill with no icon anywhere is missing");
		checkEquals("jojo_ripples:punch", skillIcon(StandUnlockableSkill.startingAbility("punch"), null, null, icons),
				"with no power only the core's icon is left");
	}

	private static final String MISSING = "missing";

	private static String skillIcon(UnlockableSkill skill, Moveset moveset, ResourceLocation stand, Set<String> icons) {
		return AbilityIconSprites.resolveSkillIcon(skill, moveset, stand, null,
				id -> icons.contains(id.toString()) ? id.toString() : MISSING, MISSING);
	}

	private static void checkEquals(String expected, String actual, String message) {
		check(expected.equals(actual), message + ": expected " + expected + ", got " + actual);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
