package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.modcompat.ViewerItemKinds;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a recipe viewer is told of Stand recipes and Stand discs, on a server that has none. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandUserRecipeViewGameTests {
	private static final ResourceLocation STAR = JojoMod.resLoc("star_platinum");
	private static final ResourceLocation WORLD = JojoMod.resLoc("the_world");
	private static final String HINT = "jojo.stand_user_crafting.jei_hint.";

	@GameTest(template = "empty")
	public static void standRecipeTellsItsStandsAndItsMissingIds(GameTestHelper helper) {
		var loaded = helper.getLevel().getRecipeManager().byKey(JojoMod.resLoc("road_roller")).orElseThrow().value();
		helper.assertTrue(loaded instanceof StandUserShapedRecipe roller && roller.getMissingStandIds().isEmpty()
				&& roller.getStandTypes().equals(List.of(StandType.fromId(WORLD)))
				&& roller.getWidth() == 3 && roller.getHeight() == 3,
				"The road roller, which names jojo:the_world, does not lead to The World");

		ResourceLocation unknown = ResourceLocation.fromNamespaceAndPath("rotp_not_installed", "nobody");
		ResourceLocation unknownLegacy = ResourceLocation.fromNamespaceAndPath("jojo", "nobody");
		StandUserShapedRecipe several = recipe(List.of(STAR, unknown, ResourceLocation.fromNamespaceAndPath("jojo", "the_world"),
				WORLD, unknownLegacy));
		helper.assertValueEqual(several.getStandTypes(), List.of(StandType.fromId(STAR), StandType.fromId(WORLD)), "Stands of the recipe");
		helper.assertValueEqual(several.getMissingStandIds(), List.of(unknown, unknownLegacy), "missing ids of the recipe");
		Component star = StandType.fromId(STAR).name.get();
		Component world = StandType.fromId(WORLD).name.get();
		helper.assertValueEqual(several.getStandHint(), List.of(Component.translatable(HINT + "multiple"), star, world,
				Component.translatable(HINT + "error"), Component.literal(unknown.toString()), Component.literal(unknownLegacy.toString())),
				"hint of a recipe for several Stands");
		helper.assertValueEqual(((StandUserShapedRecipe) loaded).getStandHint(), List.of(Component.translatable(HINT + "single", world)),
				"hint of the road roller");

		StandUserShapedRecipe any = recipe(List.of());
		helper.assertTrue(any.getStandTypes().isEmpty() && any.getMissingStandIds().isEmpty() && any.getStandHint().isEmpty(),
				"A recipe for any Stand's user names one");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void standDiscsAreToldApartByTheirStand(GameTestHelper helper) {
		ItemStack star = disc(STAR);
		StandInstance armless = new StandInstance(StandType.fromId(STAR));
		armless.removePart(StandInstance.StandPart.ARMS);
		helper.assertValueEqual(StandDiscItem.getStandId(star), STAR, "Stand of a disc");
		helper.assertValueEqual(StandDiscItem.getStandId(StandDiscItem.withStand(armless)), STAR, "Stand of a disc without its arms");
		helper.assertValueEqual(StandDiscItem.getStandId(disc(WORLD)), WORLD, "Stand of another disc");
		helper.assertTrue(StandDiscItem.getStandId(new ItemStack(ModItems.STAND_DISC.get())) == null, "An empty disc has a Stand");
		helper.succeed();
	}

	/** What a viewer lists it takes from the tab, once for each kind: so each kind must be there, once, and none blank. */
	@GameTest(template = "empty")
	public static void theTabHoldsEveryDiscAndEveryPieceOfClothesOnce(GameTestHelper helper) {
		var registries = helper.getLevel().registryAccess();
		CreativeModeTab tab = ModItems.MAIN_TAB.get();
		tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), false, registries));
		List<ItemStack> listed = tab.getSearchTabDisplayItems().stream()
				.filter(stack -> ViewerItemKinds.items().contains(stack.getItem())).toList();
		helper.assertTrue(listed.stream().noneMatch(ViewerItemKinds::isBlank), "The tab holds a blank one");
		List<String> kinds = listed.stream().map(ViewerItemKinds::textOf).sorted().toList();

		List<String> wanted = new ArrayList<>(StandType.getAllEnabledStands().map(stand -> stand.getId().toString()).toList());
		registries.lookupOrThrow(JojoRegistries.CLOTHES_SETS_REG_KEY).listElements().forEach(set -> {
			for (ClothesSlotType slot : ClothesSlotType.values()) {
				ItemStack piece = ModItems.CLOTHES_BASE_ITEM.get().makeClothesPieceStack(set, slot);
				if (!piece.isEmpty()) {
					wanted.add(ViewerItemKinds.textOf(piece));
					helper.assertTrue(listed.stream().anyMatch(stack -> ViewerItemKinds.kindOf(piece).equals(ViewerItemKinds.kindOf(stack))),
							"Another kind in the tab: " + ViewerItemKinds.textOf(piece));
				}
			}
		});
		wanted.sort(null);
		helper.assertTrue(wanted.contains("jojo_ripples:jotaro_p3_manga/head"), "No clothes among " + wanted);
		helper.assertValueEqual(kinds, wanted, "discs and clothes of the tab");
		helper.assertTrue(Set.copyOf(kinds).size() == kinds.size(), "One kind twice in the tab: " + kinds);
		helper.assertTrue(ViewerItemKinds.isBlank(new ItemStack(ModItems.CLOTHES_BASE_ITEM.get())), "Clothes of no set are no blank ones");
		helper.assertFalse(ViewerItemKinds.isBlank(new ItemStack(Items.STONE)), "Stone is a blank one");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void nothingOfJeiOrEmiIsNeededWithoutThem(GameTestHelper helper) {
		assertAloneInItsPackage(helper, "jei", "mezz.jei.", "JeiJojoPlugin");
		assertAloneInItsPackage(helper, "emi", "dev.emi.emi.", "EmiJojoPlugin");
		helper.succeed();
	}

	private static void assertAloneInItsPackage(GameTestHelper helper, String viewer, String itsClasses, String plugin) {
		helper.assertFalse(ModList.get().isLoaded(viewer), viewer + " is on this server: the test shows nothing");
		String ourPackage = "rotp.core.modcompat." + viewer + ".";
		var scan = ModList.get().getModFileById(JojoMod.MOD_ID).getFile().getScanResult();
		List<String> plugins = scan.getAnnotations().stream()
				.filter(annotation -> annotation.annotationType().getClassName().startsWith(itsClasses))
				.map(annotation -> annotation.clazz().getClassName()).toList();
		helper.assertValueEqual(plugins, List.of(ourPackage + plugin), "classes " + viewer + " finds by its annotation");
		List<String> outside = scan.getClasses().stream()
				.filter(type -> type.parent().getClassName().startsWith(itsClasses)
						|| type.interfaces().stream().anyMatch(face -> face.getClassName().startsWith(itsClasses)))
				.map(type -> type.clazz().getClassName()).filter(name -> !name.startsWith(ourPackage)).toList();
		helper.assertTrue(outside.isEmpty(), "Built on " + viewer + " outside its package: " + outside);
	}

	private static ItemStack disc(ResourceLocation stand) {
		return StandDiscItem.withStand(new StandInstance(StandType.fromId(stand)));
	}

	private static StandUserShapedRecipe recipe(List<ResourceLocation> stands) {
		return new StandUserShapedRecipe(new ShapedRecipe("", CraftingBookCategory.MISC,
				ShapedRecipePattern.of(java.util.Map.of('s', Ingredient.of(Items.STONE)), "s"), new ItemStack(Items.DIAMOND)), stands);
	}
}
