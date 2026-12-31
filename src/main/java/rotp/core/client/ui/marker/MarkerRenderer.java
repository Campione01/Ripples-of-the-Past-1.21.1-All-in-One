package rotp.core.client.ui.marker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.rendertype.CustomMultiBufferSource;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import rotp.core.util.functions.MathUtil;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

public abstract class MarkerRenderer {
	@Nullable protected GuiIcon icon;
	@Nullable protected String iconAbilityName;
	protected TextureAtlasSprite _abilityIconSprite;
	private final List<MarkerInstance> positions = new ArrayList<>();
	// somewhere between 1.21.2 and 1.21.4, the markers stop rendering through blocks except in fabulous mode
	protected boolean renderThroughBlocks = true;
	protected final Minecraft mc;
	
	protected int color = FastColor.ARGB32.colorFromFloat(1.0f, 1.0f, 1.0f, 1.0f);
	protected boolean useStandSkinColor = false;
	protected static int _curStandSkinColor = -1;
	
	public static void registerMarkerRenderer(MarkerRenderer markerRenderer) {
		MarkerRenderer.Handler.RENDERERS.add(markerRenderer);
	}
	

	public MarkerRenderer(int color, ResourceLocation iconTexture, Minecraft mc) {
		this(iconTexture, mc);
		this.color = color;
	}

	public MarkerRenderer(ResourceLocation iconTexture, Minecraft mc) {
		this(iconTexture != null ? new GuiIcon(iconTexture, 16, 16) : null, null, mc);
	}

	public MarkerRenderer(String iconAbilityName, Minecraft mc) {
		this(null, iconAbilityName, mc);
	}

	public MarkerRenderer(GuiIcon icon, String iconAbilityName, Minecraft mc) {
		this.icon = icon;
		this.iconAbilityName = iconAbilityName;
		this.mc = mc;
	}
	

	protected void render(PoseStack poseStack, Camera camera, float partialTick, StandSkin standSkin) {
		if (shouldRender()) {
			positions.clear();
			updatePositions(positions, partialTick);
			if (!positions.isEmpty()) {
				poseStack.pushPose();
				poseStack.mulPose(camera.rotation());
				poseStack.mulPose(Axis.ZP.rotationDegrees(camera.getRoll()));
				poseStack.mulPose(Axis.XP.rotationDegrees(camera.getXRot()));
				poseStack.mulPose(Axis.YP.rotationDegrees(camera.getYRot()));
				
				int color = getColor();
				_abilityIconSprite = null;
				if (iconAbilityName != null) {
					_abilityIconSprite = StandSkinsLoader.getInstance().abilityIcons.getMarkerIcon(iconAbilityName, standSkin);
				}

				positions.forEach(marker -> {
					if (renderThroughBlocks) {
						RenderSystem.disableDepthTest();
					} else {
						rotp.core.client.postfx.SceneDepth.restoreMainDepth();
						RenderSystem.enableDepthTest();
					}
					Vec3 diff = marker.pos.subtract(camera.getPosition())
							.yRot(camera.getYRot() * MathUtil.DEG_TO_RAD)
							.xRot(camera.getXRot() * MathUtil.DEG_TO_RAD)
							.zRot(camera.getRoll() * MathUtil.DEG_TO_RAD);
					float alpha = Handler.clearance(poseStack, diff);
					boolean dimmed = alpha < 1.0F;
					boolean blend = dimmed && GL11.glIsEnabled(GL11.GL_BLEND);
					if (dimmed) {
						RenderSystem.enableBlend();
						RenderSystem.defaultBlendFunc();
						RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
					}
					renderAt(poseStack, marker, camera, diff, partialTick, standSkin, color);
					if (dimmed) {
						RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
						if (!blend) RenderSystem.disableBlend();
					}
				});
				RenderSystem.enableDepthTest();

				poseStack.popPose();
			}
		}
	}

	protected void renderAt(PoseStack poseStack, MarkerInstance marker, Camera camera, 
			Vec3 diff, float partialTick, StandSkin standSkin, int color) {
		poseStack.pushPose();

		double distance = diff.length();
		if (distance > 256) {
			poseStack.popPose();
			return;
		}

		float scale = markerScale(distance);

		poseStack.translate(diff.x, diff.y, diff.z);
		poseStack.scale(-scale, -scale, 1);
		poseStack.scale(0.8f, 0.8f, 0.8f);

		poseStack.pushPose();
		poseStack.translate(-8, -28, 0);
		renderIcon(poseStack, marker, partialTick, standSkin);
		poseStack.popPose();
		renderBorder(poseStack, marker, partialTick, color);

		poseStack.pushPose();
		poseStack.translate(-8, -28, 0);
		RenderSystem.disableDepthTest();
		renderIconOnBorder(poseStack, marker, partialTick);
		RenderSystem.enableDepthTest();
		poseStack.popPose();

		poseStack.popPose();
	}

	/** How large a marker is drawn at this distance from the camera: about the same size on the screen up to 32 blocks. */
	protected static float markerScale(double distance) {
		return Math.min((float) Math.pow(2, (16 - Math.min(distance, 32)) / 16) * (float) distance / 256, 1);
	}

	protected void renderIcon(PoseStack poseStack, MarkerInstance marker, float partialTick, StandSkin standSkin) {
		if (this._abilityIconSprite != null) {
			BlitFloat.blit(poseStack, mc, _abilityIconSprite, 0, 0, 16, 16, 0, BlitFloat.NO_TINT);
		}
		else if (this.icon != null) {
			this.icon.render(poseStack, 0, 0);
		}
	}

	public static MultiBufferSource.BufferSource noDepthBuffers = null;
	public void renderItem(PoseStack poseStack, ItemStack item, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
		
		BakedModel bakedmodel = mc.getItemRenderer().getModel(item, mc.level, null, 0);
		poseStack.pushPose();
		poseStack.translate(8, 8, 0);
		poseStack.scale(16, 16, 0.0625f);
		poseStack.scale(1, -1, -1);

		boolean flag = !bakedmodel.usesBlockLight();
		if (flag) {
			Lighting.setupForFlatItems();
		}
		if (renderThroughBlocks) {
			RenderSystem.disableDepthTest();
			if (noDepthBuffers == null) {
				RenderStateShard.OutputStateShard targetShard = new RenderStateShard.OutputStateShard(
						"item_no_depth", 
						() -> RenderSystem.disableDepthTest(), 
						() -> RenderSystem.enableDepthTest());
				noDepthBuffers = CustomMultiBufferSource.create(mc, targetShard);
			}
			bufferSource = noDepthBuffers;
		}

		mc.getItemRenderer().render(item, ItemDisplayContext.GUI, false, poseStack, bufferSource, 
				ClientUtil.MAX_LIGHT, OverlayTexture.NO_OVERLAY, bakedmodel);
		bufferSource.endBatch();
		
		if (!renderThroughBlocks) {
			RenderSystem.enableDepthTest();
		}
		if (flag) {
			if (mc.level.effects().constantAmbientLight()) {
				Lighting.setupNetherLevel();
			} else {
				Lighting.setupLevel();
			}
		}
		poseStack.popPose();
	}

	public static final GuiIcon MARKER_BORDER = new GuiIcon(JojoMod.resLoc("textures/hud/marker.png"), 32, 32);
	public static final GuiIcon MARKER_BORDER_OUTLINE = new GuiIcon(JojoMod.resLoc("textures/hud/marker_highlight.png"), 32, 32);

	protected void renderBorder(PoseStack poseStack, MarkerInstance marker, float partialTick, int color) {
        MARKER_BORDER.render(poseStack, -16, -32, color);
        if (marker.outlined) {
        	MARKER_BORDER_OUTLINE.render(poseStack, -16, -32);
        }
	}

	protected void renderIconOnBorder(PoseStack poseStack, MarkerInstance marker, float partialTick) {}

	protected Optional<? extends StandEffectInstance> getStandEffect(MarkerInstance marker) {
		return marker.standEffect;
	}

	protected static Optional<? extends StandEffectInstance> getMarkerStandEffect(MarkerInstance marker) {
		return marker.standEffect;
	}

	protected abstract boolean shouldRender();
	protected abstract void updatePositions(List<MarkerInstance> list, float partialTick);

	protected static void fillWithStandEffectTargets(List<MarkerInstance> list, float partialTick, 
			EntityCustomEffectType<? extends StandEffectInstance> standEffect, double range, Minecraft mc, boolean highlightLookedAt) {
		StandPower stand = ClientPowerCache.getPower(PowerClass.STAND);
		if (stand != null) {
			List<StandEffectInstance> targets = UserStandEffects.getEffectsInRange(stand, standEffect, range, mc.player).collect(Collectors.toList());
			Optional<StandEffectInstance> outlined = highlightLookedAt ? UserStandEffects.getTargetLookedAt(targets.stream(), mc.player) : Optional.empty();
			targets.forEach(effect -> {
				Entity target = effect.getTarget();
				if (target != null) {
					list.add(new MarkerInstance(
							entityMarkerPos(target, partialTick), 
							highlightLookedAt && outlined.map(outlinedEffect -> effect == outlinedEffect).orElse(false),
							Optional.of(effect)));
				}
			});
		}
	}
	
	/**
	 * Over the entity's head, where it is drawn this frame.
	 *
	 * @param partialTick the frame's, not looked at: a held or slowed entity is drawn by its own ({@link #drawnPosition})
	 */
	public static Vec3 entityMarkerPos(Entity entity, float partialTick) {
		return drawnPosition(entity).add(0, entity.getBbHeight() * 1.1, 0);
	}

	/** The entity's feet, where it is drawn this frame: a mark on a being held by a stop of time stands as still as it does. */
	public static Vec3 drawnPosition(Entity entity) {
		return entity.level().isClientSide() ? entity.getPosition(ClientUtil.partialTick(entity)) : entity.position();
	}
	
	public static Vec3 blockMarkerPos(BlockPos blockPos) {
		return Vec3.upFromBottomCenterOf(blockPos, 1.0);
	}

	protected static void setMarkerPos(MarkerInstance marker, Vec3 pos) {
		marker.pos = pos;
	}
	
	protected int getColor() {
		if (useStandSkinColor && _curStandSkinColor != -1) {
			return _curStandSkinColor;
		}
		return color;
	}

	@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
	public static class Handler {
		private static Collection<MarkerRenderer> RENDERERS = new ArrayList<>();

		@SubscribeEvent(priority = EventPriority.LOW)
		public static void renderMarkers(RenderLevelStageEvent event) {
			if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
				Minecraft mc = Minecraft.getInstance();
				if (!mc.options.hideGui) {
					RenderSystem.disableDepthTest();
					// XXX (marker) fabulous graphics fix
//					if (mc.options.graphicsMode().get() == GraphicsStatus.FABULOUS) { // it just works
//						RenderSystem.enableTexture();
//					}

					float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
					StandSkin standSkin = StandSkinsLoader.getCurSkin();
					_curStandSkinColor = standSkin != null ? standSkin.getColor() : -1;
					noteActionBar(mc, event.getPartialTick().getGameTimeDeltaPartialTick(false));
					RENDERERS.forEach(marker -> marker.render(event.getPoseStack(), event.getCamera(), partialTick, standSkin));

					mc.renderBuffers().bufferSource().endBatch();
					RenderSystem.enableDepthTest();
				}
			}
		}

		// the action bar's message this frame (ActionBarClearance): the HUD draws it after the world, at these places
		@Nullable private static ActionBarClearance.Box messageBox;
		private static float messageStrength;
		private static int guiWidth;
		private static int guiHeight;

		private static void noteActionBar(Minecraft mc, float partialTick) {
			GuiAccessor gui = (GuiAccessor) mc.gui;
			Component message = gui.getOverlayMessageString();
			guiWidth = mc.getWindow().getGuiScaledWidth();
			guiHeight = mc.getWindow().getGuiScaledHeight();
			messageStrength = message != null ? ActionBarClearance.messageStrength(gui.getOverlayMessageTime(), partialTick) : 0.0F;
			messageBox = messageStrength > 0.0F
					? ActionBarClearance.messageBox(guiWidth, guiHeight, mc.gui.leftHeight, mc.gui.rightHeight, mc.font.width(message))
					: null;
		}

		/** How much of a marker drawn here shows: less while it lies under the action bar's message. */
		static float clearance(PoseStack poseStack, Vec3 diff) {
			return messageBox != null ? ActionBarClearance.markerAlpha(screenBox(poseStack, diff), messageBox, messageStrength) : 1.0F;
		}

		// the screen box of the 32-pixel badge renderAt draws over this point; the shaders take projection x model view x pose
		@Nullable
		private static ActionBarClearance.Box screenBox(PoseStack poseStack, Vec3 diff) {
			double distance = diff.length();
			if (distance > 256) return null;
			float scale = markerScale(distance) * 0.8F;
			Matrix4f toClip = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix())
					.mul(poseStack.last().pose()).translate((float) diff.x, (float) diff.y, (float) diff.z).scale(-scale, -scale, 1.0F);
			return ActionBarClearance.around(gui(toClip, -16, -32), gui(toClip, 16, -32), gui(toClip, -16, 0), gui(toClip, 16, 0));
		}

		@Nullable
		private static float[] gui(Matrix4f toClip, float x, float y) {
			Vector4f clip = toClip.transform(new Vector4f(x, y, 0.0F, 1.0F));
			return ActionBarClearance.toGui(clip.x, clip.y, clip.w, guiWidth, guiHeight);
		}
	}



	protected static class MarkerInstance {
		protected Vec3 pos;
		protected boolean outlined;
		protected final Optional<? extends StandEffectInstance> standEffect;

		public MarkerInstance(Vec3 pos) {
			this(pos, false);
		}

		public MarkerInstance(Vec3 pos, boolean outlined) {
			this(pos, outlined, Optional.empty());
		}

		public MarkerInstance(Vec3 pos, boolean outlined, Optional<? extends StandEffectInstance> standEffect) {
			this.pos = pos;
			this.outlined = outlined;
			this.standEffect = standEffect;
		}
	}
}
