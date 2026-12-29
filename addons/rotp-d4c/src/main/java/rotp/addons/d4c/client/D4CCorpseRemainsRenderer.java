package rotp.addons.d4c.client;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.entity.D4CCorpseRemainsEntity;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/** The remains have no body: their golden light comes from their own client tick. */
public final class D4CCorpseRemainsRenderer extends EntityRenderer<D4CCorpseRemainsEntity> {
    private static final ResourceLocation TEXTURE = D4CAddon.id("textures/item/complete_saint_corpse.png");

    public D4CCorpseRemainsRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(D4CCorpseRemainsEntity entity) {
        return TEXTURE;
    }
}
