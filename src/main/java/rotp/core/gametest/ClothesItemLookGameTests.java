package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import rotp.core.compat.v1_21_4.itemmodel.__ItemModelComponent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.ClothesItem;
import rotp.core.mechanics.clothes.itemdata.ClothesDataComponent;
import rotp.core.mechanics.clothes.itemdata.ClothesPiece;
import rotp.core.mechanics.clothes.itemdata.ClothesSet;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** How a clothes item looks wherever it is shown: its name, its model, and the piece that stands for a whole set. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClothesItemLookGameTests {
	private ClothesItemLookGameTests() {}

	// L1: a clothes item given by command with only its clothes data showed the raw item key and no model
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aClothesItemWithOnlyItsDataShowsItsPiece(GameTestHelper helper) {
		ClothesItem item = ModItems.CLOTHES_BASE_ITEM.get();
		ItemStack made = item.makeClothesPieceStack(anime(helper), ClothesSlotType.HEAD);
		ClothesDataComponent data = made.get(ModItemDataComponents.CLOTHES_PIECE.get());
		Component name = made.get(DataComponents.ITEM_NAME);
		helper.assertTrue(data != null && name != null && __ItemModelComponent.get(made) != null,
				"the sewing machine's stack carries the data, the name and the model");

		ItemStack given = new ItemStack(item);
		given.set(ModItemDataComponents.CLOTHES_PIECE.get(), data);
		helper.assertTrue(given.get(DataComponents.ITEM_NAME) == null && __ItemModelComponent.get(given) == null,
				"the given stack has no name or model of its own");
		helper.assertTrue(given.getHoverName().equals(name),
				"the given stack is named as its piece: " + given.getHoverName() + ", not " + name);
		helper.assertTrue(data.getPiece().itemModel.equals(ClothesItem.shownModel(given)),
				"the given stack is drawn with its piece's model, not " + ClothesItem.shownModel(given));
		helper.assertTrue(__ItemModelComponent.get(made).equals(ClothesItem.shownModel(made)),
				"a stack with its own model keeps it");

		ItemStack bare = new ItemStack(item);
		helper.assertTrue(ClothesItem.shownModel(bare) == null, "a stack without clothes data keeps the item's own model");
		helper.assertTrue(bare.getHoverName().getContents() instanceof TranslatableContents key
				&& key.getKey().equals("item.jojo_ripples.clothes"), "a stack without clothes data has the item's name");
		helper.succeed();
	}

	// L1: the sewing machine's character cells were blank; each shows a piece of the character's outfit
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSetIsShownByItsFirstPieceHeadToFeet(GameTestHelper helper) {
		ClothesItem item = ModItems.CLOTHES_BASE_ITEM.get();
		Holder<ClothesSet> anime = anime(helper);
		ItemStack shown = item.showcasePiece(anime);
		ClothesDataComponent data = shown.get(ModItemDataComponents.CLOTHES_PIECE.get());
		helper.assertTrue(data != null && data.getSlot() == ClothesSlotType.HEAD
				&& data.getPiece() == anime.value().getPiece(ClothesSlotType.HEAD)
				&& __ItemModelComponent.get(shown) != null, "Jotaro's anime set is shown by its cap, with its model");

		Holder<ClothesSet> shoesOnly = Holder.direct(new ClothesSet(anime.value().getCharacter(), anime.value().getStoryPart(),
				Map.of(ClothesSlotType.FEET, anime.value().getPiece(ClothesSlotType.FEET)), Optional.empty()));
		ClothesDataComponent feet = item.showcasePiece(shoesOnly).get(ModItemDataComponents.CLOTHES_PIECE.get());
		helper.assertTrue(feet != null && feet.getSlot() == ClothesSlotType.FEET, "a set of shoes only is shown by its shoes");
		helper.succeed();
	}

	// Jotaro's anime and manga clothes have the same names; the set's name is what tells them apart
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void onlyAPieceNamedAsInAnotherSetNamesItsSet(GameTestHelper helper) {
		ClothesItem item = ModItems.CLOTHES_BASE_ITEM.get();
		Holder<ClothesSet> anime = anime(helper);
		Holder<ClothesSet> manga = set(helper, "jotaro_p3_manga");
		for (Holder<ClothesSet> set : List.of(anime, manga)) {
			for (ClothesSlotType slot : ClothesSlotType.values()) {
				List<String> tooltip = tooltip(helper, item.makeClothesPieceStack(set, slot));
				helper.assertTrue(tooltip.stream().filter(set.value().getName().getString()::equals).count() == 1,
						set.getKey().location() + " " + slot + " does not name its set once: " + tooltip);
			}
		}

		ClothesPiece cap = anime.value().getPiece(ClothesSlotType.HEAD);
		ClothesSet other = new ClothesSet(anime.value().getCharacter(), Optional.empty(), Map.of(ClothesSlotType.HEAD, new ClothesPiece(
				cap.modelId, Optional.empty(), cap.itemModel, Component.literal("A cap of its own"), cap.equipSound, Optional.empty())), Optional.empty());
		other.initName(ResourceKey.create(JojoRegistries.CLOTHES_SETS_REG_KEY, JojoMod.resLoc("a_set_of_its_own")));
		List<String> tooltip = tooltip(helper, item.makeClothesPieceStack(Holder.direct(other), ClothesSlotType.HEAD));
		helper.assertTrue(tooltip.isEmpty(), "a piece with a name of its own says more: " + tooltip);
		helper.succeed();
	}

	private static List<String> tooltip(GameTestHelper helper, ItemStack stack) {
		List<Component> lines = new ArrayList<>();
		stack.getItem().appendHoverText(stack, Item.TooltipContext.of(helper.getLevel()), lines, TooltipFlag.NORMAL);
		return lines.stream().map(Component::getString).toList();
	}

	private static Holder<ClothesSet> anime(GameTestHelper helper) {
		return set(helper, "jotaro_p3_anime");
	}

	private static Holder<ClothesSet> set(GameTestHelper helper, String name) {
		return helper.getLevel().registryAccess().registryOrThrow(JojoRegistries.CLOTHES_SETS_REG_KEY).getHolderOrThrow(
				ResourceKey.create(JojoRegistries.CLOTHES_SETS_REG_KEY, JojoMod.resLoc(name)));
	}
}
