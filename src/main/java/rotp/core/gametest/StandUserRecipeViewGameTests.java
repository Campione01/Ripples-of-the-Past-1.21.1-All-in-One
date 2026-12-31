package rotp.core.gametest;

import java.util.List;

import rotp.core.core.JojoMod;
import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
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
	private static final String JEI_CLASSES = "mezz.jei.";
	private static final String OUR_JEI_CLASSES = "rotp.core.modcompat.jei.";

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

		StandUserShapedRecipe any = recipe(List.of());
		helper.assertTrue(any.getStandTypes().isEmpty() && any.getMissingStandIds().isEmpty(), "A recipe for any Stand's user names one");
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

	@GameTest(template = "empty")
	public static void nothingOfJeiIsNeededWithoutIt(GameTestHelper helper) {
		helper.assertFalse(ModList.get().isLoaded("jei"), "JEI is on this server: the test shows nothing");
		var scan = ModList.get().getModFileById(JojoMod.MOD_ID).getFile().getScanResult();
		List<String> plugins = scan.getAnnotations().stream()
				.filter(annotation -> annotation.annotationType().getClassName().startsWith(JEI_CLASSES))
				.map(annotation -> annotation.clazz().getClassName()).toList();
		helper.assertValueEqual(plugins, List.of(OUR_JEI_CLASSES + "JeiJojoPlugin"), "classes JEI finds by its annotation");
		List<String> outside = scan.getClasses().stream()
				.filter(type -> type.parent().getClassName().startsWith(JEI_CLASSES)
						|| type.interfaces().stream().anyMatch(face -> face.getClassName().startsWith(JEI_CLASSES)))
				.map(type -> type.clazz().getClassName()).filter(name -> !name.startsWith(OUR_JEI_CLASSES)).toList();
		helper.assertTrue(outside.isEmpty(), "Built on JEI outside its package: " + outside);
		helper.succeed();
	}

	private static ItemStack disc(ResourceLocation stand) {
		return StandDiscItem.withStand(new StandInstance(StandType.fromId(stand)));
	}

	private static StandUserShapedRecipe recipe(List<ResourceLocation> stands) {
		return new StandUserShapedRecipe(new ShapedRecipe("", CraftingBookCategory.MISC,
				ShapedRecipePattern.of(java.util.Map.of('s', Ingredient.of(Items.STONE)), "s"), new ItemStack(Items.DIAMOND)), stands);
	}
}
