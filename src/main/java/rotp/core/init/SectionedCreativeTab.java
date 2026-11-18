package rotp.core.init;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

import rotp.core.core.JojoMod;
import rotp.core.init.CreativeTabSections.Header;
import rotp.core.init.CreativeTabSections.Layout;
import rotp.core.init.CreativeTabSections.Section;
import rotp.core.mechanics.clothes.ClothesItem;
import rotp.core.mechanics.clothes.itemdata.ClothesDataComponent;
import rotp.core.mechanics.standdisc.StandDiscItem;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Sorts what the tab holds after every add-on has put its items in: a stack goes to its section by its item, so an add-on's
 * disc, clothes or anything else lands in the right one with no work of its own. The search tab keeps its plain list.
 */
public class SectionedCreativeTab extends CreativeModeTab {
	public enum ItemSection { ITEMS, STAND_DISCS, CLOTHES }

	private Collection<ItemStack> sectioned;
	private List<Header<Component>> headers = List.of();

	public SectionedCreativeTab(CreativeModeTab.Builder builder) {
		super(builder);
	}

	/** Outfits an add-on adds as plain items (armour with no ClothesItem behind it); a data tag, so an add-on lists its own. */
	public static final TagKey<Item> CLOTHES_TAG = TagKey.create(Registries.ITEM, JojoMod.resLoc("creative_tab_clothes"));

	private static boolean isTaggedOutfit(ItemStack stack) {
		return stack.is(CLOTHES_TAG);
	}

	public static ItemSection sectionOf(ItemStack stack) {
		return sectionOf(stack, SectionedCreativeTab::isTaggedOutfit);
	}

	/** {@code taggedOutfit} stands for {@link #CLOTHES_TAG}, which a test cannot extend. */
	public static ItemSection sectionOf(ItemStack stack, Predicate<ItemStack> taggedOutfit) {
		if (stack.getItem() instanceof StandDiscItem) {
			return ItemSection.STAND_DISCS;
		}
		if (stack.getItem() instanceof ClothesItem || taggedOutfit.test(stack) || stack.is(ModItems.SEWING_MACHINE.get())
				|| stack.is(ModItems.SEWING_NEEDLE.get()) || stack.is(ModItems.MANNEQUIN.get()) || stack.is(ModItems.MANNEQUIN_SLIM.get())) {
			return ItemSection.CLOTHES;
		}
		return ItemSection.ITEMS;
	}

	@Override
	public void buildContents(CreativeModeTab.ItemDisplayParameters parameters) {
		sectioned = null;
		super.buildContents(parameters);
		Layout<ItemStack, Component> layout = layoutOf(super.getDisplayItems(), SectionedCreativeTab::isTaggedOutfit);
		sectioned = layout.slots();
		headers = layout.headers();
	}

	/** The clothes section holds the tools, then each clothes set, then the tagged outfits of each add-on together, namespace by namespace. */
	public static Layout<ItemStack, Component> layoutOf(Iterable<ItemStack> stacks, Predicate<ItemStack> taggedOutfit) {
		List<ItemStack> items = new ArrayList<>();
		List<ItemStack> discs = new ArrayList<>();
		List<ItemStack> clothesTools = new ArrayList<>();
		Map<Object, List<ItemStack>> clothesSets = new LinkedHashMap<>();
		Map<String, List<ItemStack>> addonOutfits = new TreeMap<>();
		for (ItemStack stack : stacks) {
			switch (sectionOf(stack, taggedOutfit)) {
				case STAND_DISCS -> discs.add(stack);
				case CLOTHES -> {
					ClothesDataComponent clothes = stack.get(ModItemDataComponents.CLOTHES_PIECE.get());
					if (clothes != null) {
						clothesSets.computeIfAbsent(clothes.getClothesSet(), __ -> new ArrayList<>()).add(stack);
					}
					else if (taggedOutfit.test(stack)) {
						addonOutfits.computeIfAbsent(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace(), __ -> new ArrayList<>()).add(stack);
					}
					else {
						clothesTools.add(stack);
					}
				}
				default -> items.add(stack);
			}
		}
		List<List<ItemStack>> clothesGroups = new ArrayList<>();
		clothesGroups.add(clothesTools);
		clothesGroups.addAll(clothesSets.values());
		clothesGroups.addAll(addonOutfits.values());
		return CreativeTabSections.layout(List.of(
				new Section<>(null, List.of(items)),
				new Section<>(Component.translatable("jojo_ripples.creative_tab.stand_discs"), List.of(discs)),
				new Section<>(Component.translatable("jojo_ripples.creative_tab.clothes"), clothesGroups)),
				ItemStack.EMPTY);
	}

	@Override
	public Collection<ItemStack> getDisplayItems() {
		return sectioned != null ? sectioned : super.getDisplayItems();
	}

	public List<Header<Component>> getHeaders() {
		return headers;
	}
}
