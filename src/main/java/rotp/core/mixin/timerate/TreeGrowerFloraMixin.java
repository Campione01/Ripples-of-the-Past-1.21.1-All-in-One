package rotp.core.mixin.timerate;

import java.util.Optional;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.subsystems.time.NaturalFlora;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

/** Faster time does not stand up a whole wood in one tick: the trees over the limit wait for a later random tick. */
@Mixin(TreeGrower.class)
public abstract class TreeGrowerFloraMixin implements NaturalFlora.Grower {
	@Shadow @Final private Optional<ResourceKey<ConfiguredFeature<?, ?>>> megaTree;
	@Shadow @Final private Optional<ResourceKey<ConfiguredFeature<?, ?>>> tree;

	@Override
	public boolean jojo_ripples$needsFour() {
		return tree.isEmpty() && megaTree.isPresent();
	}

	@Inject(method = "growTree", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$waitForItsTurn(ServerLevel level, ChunkGenerator generator, BlockPos pos, BlockState state,
			RandomSource random, CallbackInfoReturnable<Boolean> cir) {
		if (!NaturalFlora.mayStandUp(level)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "growTree", at = @At("RETURN"), require = 1)
	private void jojo_ripples$countTree(ServerLevel level, ChunkGenerator generator, BlockPos pos, BlockState state,
			RandomSource random, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			NaturalFlora.stoodUp(level);
		}
	}
}
