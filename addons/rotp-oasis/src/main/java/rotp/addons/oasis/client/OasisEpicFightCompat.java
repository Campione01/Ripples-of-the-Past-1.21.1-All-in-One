package rotp.addons.oasis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EntityType;
import rotp.addons.oasis.OasisAddon;
import rotp.core.client.rendertype.ModRenderTypes;
import yesman.epicfight.api.client.event.EpicFightClientEventHooks;
import yesman.epicfight.api.client.event.types.registry.RegisterPatchedRenderersEvent;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.patched.entity.PPlayerRenderer;
import yesman.epicfight.client.renderer.patched.layer.PatchedLayer;
import yesman.epicfight.client.world.capabilites.entitypatch.player.AbstractClientPlayerPatch;

/** The suit on the body Epic Fight draws. Its mesh has no place for the raised stitches. Loaded only with that mod. */
final class OasisEpicFightCompat {
    private OasisEpicFightCompat() {}

    static void register() {
        EpicFightClientEventHooks.Registry.MODIFY_PATCHED_ENTITY.registerEvent(
                OasisEpicFightCompat::addSuit, OasisAddon.MOD_ID + ":player_layers", 0);
    }

    private static void addSuit(RegisterPatchedRenderersEvent.ModifyEntity event) {
        if (event.get(EntityType.PLAYER) instanceof PPlayerRenderer renderer) {
            renderer.addCustomLayer(new Suit());
        }
    }

    private static final class Suit extends PatchedLayer<AbstractClientPlayer, AbstractClientPlayerPatch<AbstractClientPlayer>,
            PlayerModel<AbstractClientPlayer>, RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>> {
        @Override
        public void renderLayer(AbstractClientPlayerPatch<AbstractClientPlayer> patch, AbstractClientPlayer wearer,
                RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> vanillaLayer, PoseStack poseStack,
                MultiBufferSource buffer, int light, OpenMatrix4f[] poses, float bob, float yRot, float xRot, float partialTick) {
            OasisSuitLayer.Look look = OasisSuitLayer.look(wearer, partialTick);
            if (look == null) {
                return;
            }
            boolean slim = wearer.getSkin().model() == PlayerSkin.Model.SLIM;
            SkinnedMesh mesh = (slim ? Meshes.ALEX : Meshes.BIPED).get();
            mesh.draw(poseStack, buffer, ModRenderTypes.standTranslucent(OasisSuitLayer.picture(look, slim), look.context().classicOutline()),
                    light, 1, 1, 1, look.context().effectiveAlpha(), LivingEntityRenderer.getOverlayCoords(wearer, 0),
                    patch.getArmature(), poses);
        }
    }
}
