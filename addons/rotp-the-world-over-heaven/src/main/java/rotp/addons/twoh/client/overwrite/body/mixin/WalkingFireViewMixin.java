package rotp.addons.twoh.client.overwrite.body.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.body.WalkingBodyClient;

/** Who walks about as fire looks out of its flames, and no other block burns in the eyes of the one who is it. */
@Mixin(ScreenEffectRenderer.class)
abstract class WalkingFireViewMixin {
    @ModifyExpressionValue(method = "renderScreenEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isOnFire()Z"))
    private static boolean twoh$looksOutOfFlames(boolean onFire) {
        BlockState block = WalkingBodyClient.ownBlock();
        return block == null ? onFire : block.getBlock() instanceof BaseFireBlock;
    }

    @ModifyExpressionValue(method = "renderFire", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/model/Material;"
            + "sprite()Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;"))
    private static TextureAtlasSprite twoh$ownFlames(TextureAtlasSprite flames) {
        BlockState block = WalkingBodyClient.ownBlock();
        return block == null ? flames : Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(block);
    }
}
