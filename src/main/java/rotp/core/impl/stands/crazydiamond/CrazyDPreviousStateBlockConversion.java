package rotp.core.impl.stands.crazydiamond;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import rotp.core.api.stand.StandProofItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * What Crazy Diamond's Revert turns a placed block back into (the block branch 1.16's CrazyDiamondPreviousState had in
 * comments): the single block one of it is cooked, cut or crafted from. The author picked one of the recipes at random;
 * here a block always has the same previous one, by his order of recipe kinds (cooking, stonecutting, crafting), then the
 * recipe's id, then the ingredient's first block, so glass goes back to sand and not to red sand.
 */
final class CrazyDPreviousStateBlockConversion {
	// each stands for several of the block's item
	private static final List<IntegerProperty> ITEM_COUNTS = List.of(BlockStateProperties.CANDLES, BlockStateProperties.PICKLES,
			BlockStateProperties.LAYERS, BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT);

	// The HUD asks for the block under the crosshair all the time, and a search reads every recipe. A reload gives the
	// manager a new collection of recipes, which drops what was found in the old one.
	private record Found(Collection<RecipeHolder<?>> recipes, Map<Block, Optional<Block>> previousBlocks) {}
	private static final Map<RecipeManager, Found> FOUND = Collections.synchronizedMap(new WeakHashMap<>());

	private CrazyDPreviousStateBlockConversion() {}

	/**
	 * The state the block here goes back to, its block's default one, or nothing when it has none or the change would lose
	 * or gain something: a block with a block entity or water in it, a state that stands for more or less than one item, an
	 * unbreakable or Stand-proof block, a previous block that cannot stay here or has something in its way. Both sides; it
	 * does not ask whether the Stand may change the block.
	 */
	static Optional<BlockState> previousState(Level level, BlockPos pos) {
		if (!level.hasChunkAt(pos)) {
			return Optional.empty();
		}
		BlockState state = level.getBlockState(pos);
		Block block = state.getBlock();
		if (state.hasBlockEntity() || !state.getFluidState().isEmpty() || !isOneItem(state)
				|| !(block.asItem() instanceof BlockItem item) || item.getBlock() != block
				|| StandProofItems.isProtected(new ItemStack(block)) || state.getDestroySpeed(level, pos) < 0) {
			return Optional.empty();
		}
		return previousBlock(level, block)
				.map(Block::defaultBlockState)
				.filter(previous -> isOneItem(previous) && !StandProofItems.isProtected(new ItemStack(previous.getBlock()))
						&& previous.canSurvive(level, pos) && level.isUnobstructed(previous, pos, CollisionContext.empty()));
	}

	private static boolean isOneItem(BlockState state) {
		if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || state.hasProperty(BlockStateProperties.BED_PART)
				|| state.getOptionalValue(BlockStateProperties.SLAB_TYPE).orElse(null) == SlabType.DOUBLE) {
			return false;
		}
		return ITEM_COUNTS.stream().noneMatch(count -> state.hasProperty(count) && state.getValue(count) > 1);
	}

	private static Optional<Block> previousBlock(Level level, Block block) {
		RecipeManager manager = level.getRecipeManager();
		Collection<RecipeHolder<?>> recipes = manager.getRecipes();
		Found found = FOUND.compute(manager, (key, known) -> known != null && known.recipes() == recipes ? known
				: new Found(recipes, new ConcurrentHashMap<>()));
		return found.previousBlocks().computeIfAbsent(block, key -> findPreviousBlock(recipes, key, level.registryAccess()));
	}

	private static Optional<Block> findPreviousBlock(Collection<RecipeHolder<?>> recipes, Block block, HolderLookup.Provider registries) {
		List<RecipeHolder<?>> producing = recipes.stream()
				.filter(recipe -> recipe.value().getResultItem(registries).is(block.asItem()))
				.toList();
		// 1.16 bannedItem: nothing that a blast furnace makes goes back
		if (producing.stream().anyMatch(recipe -> recipe.value() instanceof BlastingRecipe)) {
			return Optional.empty();
		}
		return producing.stream()
				.filter(recipe -> !recipe.value().isSpecial() && kindOrder(recipe.value()) < OTHER_KIND
						&& isOnePlainItem(recipe.value().getResultItem(registries)))
				.sorted(Comparator.<RecipeHolder<?>>comparingInt(recipe -> kindOrder(recipe.value())).thenComparing(RecipeHolder::id))
				.flatMap(recipe -> onlyIngredientBlock(recipe.value()).stream())
				.filter(previous -> previous != block)
				.findFirst();
	}

	private static final int OTHER_KIND = 3;

	private static int kindOrder(Recipe<?> recipe) {
		return recipe instanceof AbstractCookingRecipe ? 0
				: recipe instanceof StonecutterRecipe ? 1
				: recipe instanceof CraftingRecipe ? 2
				: OTHER_KIND;
	}

	private static Optional<Block> onlyIngredientBlock(Recipe<?> recipe) {
		if (recipe.getIngredients().size() != 1) {
			return Optional.empty();
		}
		for (ItemStack stack : recipe.getIngredients().get(0).getItems()) {
			if (stack.getItem() instanceof BlockItem item) {
				return isOnePlainItem(stack) && !stack.hasCraftingRemainingItem() ? Optional.of(item.getBlock()) : Optional.empty();
			}
		}
		return Optional.empty();
	}

	private static boolean isOnePlainItem(ItemStack stack) {
		return stack.getCount() == 1 && stack.getComponentsPatch().isEmpty();
	}
}
