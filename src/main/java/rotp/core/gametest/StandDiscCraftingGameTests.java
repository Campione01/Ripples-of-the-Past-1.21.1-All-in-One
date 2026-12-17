package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandDiscCraftingGameTests {
	private static final ResourceLocation STAR = JojoMod.resLoc("star_platinum");
	private static final BlockPos POS = new BlockPos(2, 2, 2);

	@GameTest(template = "empty")
	public static void playerCraftingRetiresOnlyConsumedDiscs(GameTestHelper helper) {
		for (boolean shift : new boolean[] {false, true}) {
			try (Fixture f = new Fixture(helper)) {
				var inventory = f.player.getInventory();
				AbstractContainerMenu menu = shift ? new CraftingMenu(1, inventory,
						ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(POS))) : f.player.inventoryMenu;
				int slot = shift ? 8 : 3;
				menu.getSlot(slot).set(f.first);
				menu.getSlot(slot + 1).set(f.second);
				helper.assertTrue(menu.getSlot(0).getItem().is(Items.DIAMOND), "Missing crafting preview");
				f.checkIntact("Crafting preview");
				if (shift) {
					for (int i = 0; i < 36; i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
					menu.clicked(0, 0, ClickType.QUICK_MOVE, f.player);
					f.checkIntact("Failed shift-click");
					inventory.clearContent();
				}
				menu.clicked(0, 0, shift ? ClickType.QUICK_MOVE : ClickType.PICKUP, f.player);
				helper.assertTrue((shift ? inventory.countItem(Items.DIAMOND) == 1 : menu.getCarried().is(Items.DIAMOND))
						&& menu.getSlot(slot + 1).getItem().isEmpty(), "Crafting did not take the result");
				f.checkConsumed(menu.getSlot(slot).getItem(), shift ? "Shift-click" : "Normal click");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void automatedCraftingRetiresOnlyConsumedDiscs(GameTestHelper helper) {
		var level = helper.getLevel();
		helper.setBlock(POS, Blocks.CRAFTER);
		helper.setBlock(POS.north(), Blocks.BARREL);
		CrafterBlockEntity crafter = helper.getBlockEntity(POS);
		BarrelBlockEntity barrel = helper.getBlockEntity(POS.north());
		try (Fixture f = new Fixture(helper)) {
			crafter.setItem(7, f.first);
			helper.getBlockState(POS).tick(level, helper.absolutePos(POS), level.getRandom());
			helper.assertTrue(barrel.isEmpty(), "An incomplete recipe made an output");
			f.checkIntact("Failed crafter pulse");
			crafter.setItem(8, f.second);
			helper.assertTrue(CrafterBlock.getPotentialResults(level, crafter.asCraftInput()).isPresent(),
					"Missing crafter preview");
			f.checkIntact("Crafter preview");
			helper.getBlockState(POS).tick(level, helper.absolutePos(POS), level.getRandom());
			helper.assertTrue(crafter.isEmpty() && barrel.getItem(0).is(Items.DIAMOND), "Crafter failed to craft");
			f.checkConsumed(barrel.getItem(1), "Crafter");
		}
		finally {
			crafter.clearContent();
			barrel.clearContent();
			helper.setBlock(POS, Blocks.AIR);
			helper.setBlock(POS.north(), Blocks.AIR);
		}
		helper.succeed();
	}

	private static UUID id(ItemStack stack) {
		return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getUUID(StandDiscItem.PUT_OUT_TAG);
	}

	private static final class Fixture implements AutoCloseable {
		final GameTestHelper helper;
		final FakePlayer player;
		final StandHolders holders;
		final List<RecipeHolder<?>> recipes;
		final int before;
		final ItemStack first;
		final ItemStack second;
		final UUID spent;
		final UUID kept;

		Fixture(GameTestHelper helper) {
			this.helper = helper;
			var level = helper.getLevel();
			player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "DiscCraft"));
			holders = StandHolders.get(level.getServer());
			before = holders.getOnDisc(STAR);
			first = marked();
			second = marked();
			spent = id(first);
			kept = id(second);
			recipes = List.copyOf(level.getRecipeManager().getRecipes());
			var disc = Ingredient.of(ModItems.STAND_DISC.get());
			var recipe = new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(Items.DIAMOND),
					NonNullList.of(Ingredient.EMPTY, disc, disc)) {
				@Override
				public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
					// Move the other disc to the spent disc's slot. Both carry the same Stand.
					var remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
					remaining.set(0, input.getItem(1).copy());
					return remaining;
				}
			};
			level.getRecipeManager().replaceRecipes(List.of(new RecipeHolder<>(JojoMod.resLoc("test_disc_craft"), recipe)));
		}

		ItemStack marked() {
			ItemStack disc = StandDiscItem.withStand(new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(STAR)));
			StandDiscItem.markPutOut(player, disc);
			return disc;
		}

		void checkIntact(String action) {
			helper.assertTrue(holders.getOnDisc(STAR) == before + 2 && StandDiscItem.isPutOut(first)
					&& StandDiscItem.isPutOut(second), action + " spent a disc");
		}

		void checkConsumed(ItemStack remainder, String action) {
			helper.assertTrue(StandDiscItem.isPutOut(remainder) && kept.equals(id(remainder)),
					action + " lost the returned disc");
			helper.assertTrue(holders.getOnDisc(STAR) == before + 1 && holders.discRecords().contains(STAR + "#" + kept)
					&& !holders.discRecords().contains(STAR + "#" + spent), action + " retired the wrong disc records");
		}

		@Override
		public void close() {
			helper.getLevel().getRecipeManager().replaceRecipes(recipes);
			holders.takeFromDisc(spent, STAR);
			holders.takeFromDisc(kept, STAR);
			player.getInventory().clearContent();
			player.discard();
		}
	}
}
