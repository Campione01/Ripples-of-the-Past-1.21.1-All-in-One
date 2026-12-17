package rotp.core.subsystems.soul.client;

import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.soul.client.real.SoulRealFx;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

public class SoulRenderer<T extends SoulEntity> extends EntityRenderer<T> {

	public SoulRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public ResourceLocation getTextureLocation(T entity) {
		return null;
	}

	@Override
	public void render(T soulEntity, float yRotation, float partialTick, PoseStack poseStack,
			MultiBufferSource buffer, int packedLight) {
		if (!soulEntity.isInvisibleTo(Minecraft.getInstance().player)) {
			LivingEntity originEntity = soulEntity.getOriginEntity();
			if (originEntity != null) {
				renderSoul(originEntity, soulEntity, partialTick, poseStack, buffer, packedLight);
			}
			if (!SoulRealFx.claims(soulEntity)) {
				SoulAscensionFx.render(soulEntity, partialTick, poseStack, buffer, false);
			}
			super.render(soulEntity, yRotation, partialTick, poseStack, buffer, packedLight);
		}
	}

	private void renderSoul(LivingEntity originEntity, T soulEntity, float partialTick,
			PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		float yHeadRotation = Mth.rotLerp(partialTick, soulEntity.yRotO, soulEntity.getYRot());
		float xRotation = Mth.lerp(partialTick, soulEntity.xRotO, soulEntity.getXRot());
		float alpha = SoulEntity.fadeAlpha(soulEntity.getLifeSpan(), soulEntity.getInitialLifeSpan());
		int tint = SoulAscensionLook.soulTint(SoulAscensionLook.left(soulEntity.lifeSpanLeft(true), partialTick));
		SoulForm.draw(originEntity, yHeadRotation, yHeadRotation, xRotation, partialTick, poseStack, buffer, packedLight,
				SoulForm.SOUL_OVERLAY, tint, alpha);
	}
}
