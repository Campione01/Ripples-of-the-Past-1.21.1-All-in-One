package rotp.core.gametest;

import java.util.List;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.powersystem.ability.controls.InputMethod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RestoreBannerGameTests {
	private RestoreBannerGameTests() {}

	@GameTest(template = "empty", batch = "restore_banner", timeoutTicks = 80)
	public static void restoreTerrainReturnsThePatternFromThePaidBanner(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		var level = scene.level;
		BlockPos pos = helper.absolutePos(new BlockPos(2, 13, 4));
		var support = level.getBlockState(pos.below());
		var cross = level.registryAccess().registryOrThrow(Registries.BANNER_PATTERN).getHolderOrThrow(BannerPatterns.CROSS);
		var pattern = new BannerPatternLayers(List.of(new BannerPatternLayers.Layer(cross, DyeColor.RED)));
		Runnable close = () -> {
			CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
			level.removeBlock(pos, false);
			level.setBlockAndUpdate(pos.below(), support);
			scene.close();
		};
		try {
			scene.start("crazy_diamond", 0, 2, "restore_terrain");
			var drops = scene.trackSpawns(entity -> entity instanceof ItemEntity item
					&& item.getItem().is(Items.WHITE_BANNER) && new AABB(pos).inflate(1).contains(item.position()));
			level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(pos, Blocks.WHITE_BANNER.defaultBlockState());
			ItemStack banner = new ItemStack(Items.WHITE_BANNER);
			banner.set(DataComponents.BANNER_PATTERNS, pattern);
			level.getBlockEntity(pos).applyComponentsFromItemStack(banner);
			helper.assertTrue(level.destroyBlock(pos, true) && drops.size() == 1
					&& ItemStack.matches(((ItemEntity) drops.getFirst()).getItem(), banner)
					&& scene.user.getInventory().countItem(Items.WHITE_BANNER) == 0, "Expected one patterned banner on the ground");
			helper.assertTrue(scene.pressOnBar("restore_terrain", InputMethod.HOLD, scene.power.getMaxStamina()),
					"Restore Terrain did not start");
			helper.runAfterDelay(15, () -> {
				try {
					helper.assertTrue(level.getBlockEntity(pos) instanceof BannerBlockEntity restored
							&& pattern.equals(restored.getPatterns()), "Restore Terrain lost the red cross");
					helper.assertTrue(drops.stream().noneMatch(e -> e.isAlive() && !((ItemEntity) e).getItem().isEmpty())
							&& scene.user.getInventory().countItem(Items.WHITE_BANNER) == 0, "A spare banner remains");
				}
				finally {
					close.run();
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | Error failure) {
			close.run();
			throw failure;
		}
	}
}
