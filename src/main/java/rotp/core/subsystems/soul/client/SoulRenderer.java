package rotp.core.subsystems.soul.client;

import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionMotion;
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
import net.minecraft.world.entity.player.Player;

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
		int life = soulEntity.getInitialLifeSpan();
		int lifeLeft = soulEntity.lifeSpanLeft(true);
		float alpha = SoulEntity.fadeAlpha(soulEntity.getLifeSpan(), life);
		int tint = SoulAscensionLook.soulTint(SoulAscensionLook.left(lifeLeft, partialTick));
		float age = SoulAscensionLook.age(life, lifeLeft, partialTick);
		double clock = SoulAscensionMotion.clock(age, life);
		float bodyYaw = soulEntity.getBodyYaw(partialTick);
		// a player looks round with its soul's head; any other soul has no look of its own
		SoulAscensionMotion.View view = originEntity instanceof Player ? new SoulAscensionMotion.View(
				SoulAscensionMotion.headYaw(Mth.rotLerp(partialTick, soulEntity.yRotO, soulEntity.getYRot()), bodyYaw),
				Mth.lerp(partialTick, soulEntity.xRotO, soulEntity.getXRot())) : null;
		SoulForm.draw(originEntity, bodyYaw, partialTick, poseStack, buffer, packedLight, SoulForm.SOUL_OVERLAY, tint, alpha,
				humanoid -> humanoid ? SoulAscensionMotion.humanoidPose(clock, age, soulEntity.getSlant(), view)
						: SoulAscensionMotion.simplePose(clock, age, view));
	}
}
