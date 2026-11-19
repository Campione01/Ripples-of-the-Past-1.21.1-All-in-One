package rotp.core.client.phantom;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.customobjects.PhantomCarrierEntity;

/**
 * Draws a phantom of a moment where its carrier stands (a copy of King Crimson's Epitaph phantom renderer): the phantom
 * itself, by the renderer of its own type, in its moment's look and fade. Inside the core's flag, so that what its
 * renderer looks up (a Stand its user, a rider its mount) is a phantom of the same moment. A renderer that throws ends the
 * drawing of that phantom, not the frame: it draws on a pose stack of its own.
 */
@OnlyIn(Dist.CLIENT)
public final class PhantomCarrierRenderer extends EntityRenderer<PhantomCarrierEntity> {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static boolean failureLogged;

	public PhantomCarrierRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public ResourceLocation getTextureLocation(PhantomCarrierEntity carrier) {
		return null;
	}

	@Override
	public void render(PhantomCarrierEntity carrier, float entityYaw, float partialTick, PoseStack pose,
			MultiBufferSource buffer, int packedLight) {
		Entity puppet = carrier.puppet();
		PhantomMomentsClient.Shown shown = puppet != null && !puppet.isRemoved() ? PhantomMomentsClient.ownerOf(puppet) : null;
		if (shown == null) {
			return;
		}
		// A phantom whose clip is over stands at its last pose, not between its last two.
		float part = shown.resting ? 1.0F : partialTick;
		float fade = shown.fade(partialTick);
		if (fade <= 0.0F) {
			return;
		}
		PoseStack own = new PoseStack();
		own.last().pose().set(pose.last().pose());
		own.last().normal().set(pose.last().normal());
		boolean active = PhantomContext.active;
		PhantomMomentsClient.Shown before = PhantomMomentsClient.enter(shown);
		PhantomContext.active = true;
		try {
			EntityRenderer<? super Entity> renderer = entityRenderDispatcher.getRenderer(puppet);
			Vec3 at = puppet.getPosition(part).subtract(carrier.getPosition(partialTick)).add(renderer.getRenderOffset(puppet, part));
			own.translate(at.x, at.y, at.z);
			shown.look.draw(renderer, puppet, Mth.lerp(part, puppet.yRotO, puppet.getYRot()), part, own, buffer, fade);
		}
		catch (RuntimeException failure) {
			if (!failureLogged) {
				failureLogged = true;
				LOGGER.warn("The phantom of a {} could not be drawn", puppet.getType().toShortString(), failure);
			}
		}
		finally {
			PhantomContext.active = active;
			PhantomMomentsClient.leave(before);
		}
	}
}
