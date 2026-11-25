package rotp.core.client.render.creature;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.creature.ClientTargetMarks;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.creature.CreatureMark;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The owner's view of his creatures (CreatureOutlines): each creature marked for the local player is drawn with an
 * outline of its theme colour through walls; a creature hiding in a disguise shows its icon over its hiding place
 * instead. The way of Scary Monsters' Dinosaur Form outline, made shared:
 * <ol>
 * <li>At AFTER_ENTITIES the world's camera matrices are kept.</li>
 * <li>In a GUI layer under all others, so after the world is finished (by an Iris shader pack too, which owns the
 * world's targets until then), the creatures of one colour are drawn again by their own renderers into a private target,
 * with those matrices and no depth test against the world, and every pixel within the outline's width of their
 * silhouette but outside it is painted on the main target by the creature_outline shader, inside their screen rectangle
 * only; then the next colour.</li>
 * </ol>
 * The beings marked for the local player alone (ClientTargetMarks: what his scouts spotted) are outlined the same way, in
 * their mark's colour. Nothing is drawn and the private target is released while nothing is marked.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class CreatureOutlineRenderer {
	public static final ResourceLocation LAYER = JojoMod.resLoc("creature_outline");
	private static final ResourceLocation SHADER = JojoMod.resLoc("creature_outline");
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int BUFFER_BYTES = 262144;
	private static final double MAX_DISTANCE = 96.0D;
	private static final int OUTLINE_PIXELS_AT_1080 = 2;
	private static final int MIN_OUTLINE_PIXELS = 1;
	private static final int MAX_OUTLINE_PIXELS = 6;
	private static final Matrix4f VIEW = new Matrix4f();
	private static final Matrix4f PROJECTION = new Matrix4f();
	private static final Map<RenderType, RenderType> REDIRECTS = new IdentityHashMap<>();
	@Nullable private static ShaderInstance shader;
	@Nullable private static TextureTarget silhouettes;
	private static Vec3 camera = Vec3.ZERO;
	private static boolean captured;
	private static boolean failureLogged;

	private CreatureOutlineRenderer() {}

	@SubscribeEvent
	public static void registerShader(RegisterShadersEvent event) {
		try {
			event.registerShader(new OutlineShader(event.getResourceProvider(), SHADER), loaded -> shader = loaded);
		}
		catch (IOException exception) {
			LOGGER.error("Could not load the creature outline shader {}", SHADER, exception);
			shader = null;
		}
	}

	@SubscribeEvent
	public static void registerLayer(RegisterGuiLayersEvent event) {
		event.registerBelowAll(LAYER, CreatureOutlineRenderer::render);
	}

	@SubscribeEvent
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		captured = false;
		if (!anyMarked() || ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		VIEW.set(RenderSystem.getModelViewMatrix());
		PROJECTION.set(event.getProjectionMatrix());
		camera = event.getCamera().getPosition();
		captured = true;
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		captured = false;
		release();
		REDIRECTS.clear();
		CreatureMark.clearClientMarked();
		ClientTargetMarks.clear();
	}

	private static boolean anyMarked() {
		return CreatureMark.hasClientMarked() || ClientTargetMarks.any();
	}

	/**
	 * The local player's marked creatures in his level and the beings marked for him, by colour, and the disguised
	 * creatures; drops stale entries.
	 */
	private static Map<Integer, List<Entity>> outlinedByColour(Minecraft minecraft, List<Entity> disguised) {
		Map<Integer, List<Entity>> byColour = new LinkedHashMap<>();
		UUID self = minecraft.player.getUUID();
		Vec3 eyes = minecraft.player.getEyePosition();
		for (Entity entity : CreatureMark.clientMarked()) {
			CreatureMark mark = entity.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK);
			if (mark == null || entity.isRemoved()) {
				CreatureMark.forgetClientMarked(entity);
				continue;
			}
			if (!self.equals(mark.owner()) || entity.level() != minecraft.level
					|| entity.position().distanceToSqr(eyes) > MAX_DISTANCE * MAX_DISTANCE) {
				continue;
			}
			if (mark.disguised()) {
				disguised.add(entity);
			}
			else {
				byColour.computeIfAbsent(mark.rgb(), rgb -> new ArrayList<>()).add(entity);
			}
		}
		ClientTargetMarks.forEach(minecraft, (entity, rgb) -> {
			if (entity != minecraft.player && entity.position().distanceToSqr(eyes) <= MAX_DISTANCE * MAX_DISTANCE) {
				byColour.computeIfAbsent(rgb, colour -> new ArrayList<>()).add(entity);
			}
		});
		return byColour;
	}

	private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean draw = captured && minecraft.level != null && minecraft.player != null;
		captured = false;
		if (!draw) {
			if (!anyMarked()) {
				release();
			}
			return;
		}
		List<Entity> disguised = new ArrayList<>();
		Map<Integer, List<Entity>> byColour = outlinedByColour(minecraft, disguised);
		if (!byColour.isEmpty() && shader != null) {
			drawOutlines(graphics, minecraft, byColour, deltaTracker);
		}
		if (!disguised.isEmpty()) {
			drawHidingIcons(graphics, minecraft, disguised, deltaTracker);
		}
	}

	private static void drawOutlines(GuiGraphics graphics, Minecraft minecraft, Map<Integer, List<Entity>> byColour,
			DeltaTracker deltaTracker) {
		graphics.flush();
		RenderTarget main = minecraft.getMainRenderTarget();
		GlStateBackup state = new GlStateBackup();
		RenderSystem.backupGlState(state);
		Matrix4f guiProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
		VertexSorting guiSorting = RenderSystem.getVertexSorting();
		Matrix4fStack modelView = RenderSystem.getModelViewStack();
		modelView.pushMatrix();
		try {
			TextureTarget target = silhouettes(main.width, main.height);
			for (Map.Entry<Integer, List<Entity>> group : byColour.entrySet()) {
				ScreenRect rect = drawSilhouettes(minecraft, target, group.getValue(), deltaTracker, modelView);
				if (!rect.isEmpty()) {
					composite(main, target, rect, modelView, group.getKey());
				}
			}
		}
		catch (RuntimeException exception) {
			if (!failureLogged) {
				failureLogged = true;
				LOGGER.error("The creature outline failed; the frame is drawn without it.", exception);
			}
		}
		finally {
			modelView.popMatrix();
			RenderSystem.applyModelViewMatrix();
			RenderSystem.setProjectionMatrix(guiProjection, guiSorting);
			main.bindWrite(true);
			RenderSystem.restoreGlState(state);
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
		}
	}

	// the creature's spawn egg (an eye for a kind without one) in a frame of its colour, over its hiding place
	private static void drawHidingIcons(GuiGraphics graphics, Minecraft minecraft, List<Entity> disguised,
			DeltaTracker deltaTracker) {
		int guiWidth = graphics.guiWidth();
		int guiHeight = graphics.guiHeight();
		for (Entity entity : disguised) {
			CreatureMark mark = entity.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK);
			if (mark == null) {
				continue;
			}
			Vec3 over = iconPoint(minecraft, entity, mark, deltaTracker);
			Vector4f projected = new Vector4f((float) (over.x - camera.x), (float) (over.y - camera.y),
					(float) (over.z - camera.z), 1.0F);
			VIEW.transform(projected);
			PROJECTION.transform(projected);
			if (projected.w <= 1.0E-4F) {
				continue;
			}
			float u = projected.x / projected.w * 0.5F + 0.5F;
			float v = projected.y / projected.w * 0.5F + 0.5F;
			if (u < 0.0F || u > 1.0F || v < 0.0F || v > 1.0F) {
				continue;
			}
			int x = Math.round(u * guiWidth) - 8;
			int y = Math.round((1.0F - v) * guiHeight) - 8;
			int frame = 0xFF000000 | mark.rgb();
			graphics.fill(x - 2, y - 2, x + 18, y - 1, frame);
			graphics.fill(x - 2, y + 17, x + 18, y + 18, frame);
			graphics.fill(x - 2, y - 1, x - 1, y + 17, frame);
			graphics.fill(x + 17, y - 1, x + 18, y + 17, frame);
			graphics.fill(x - 1, y - 1, x + 17, y + 17, 0x80000000);
			graphics.renderItem(icon(entity), x, y);
		}
	}

	private static Vec3 iconPoint(Minecraft minecraft, Entity entity, CreatureMark mark, DeltaTracker deltaTracker) {
		if (mark.hidingEntity() >= 0) {
			Entity place = minecraft.level.getEntity(mark.hidingEntity());
			if (place != null) {
				float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
				return place.getPosition(partialTick).add(0.0D, place.getBbHeight() + 0.6D, 0.0D);
			}
		}
		if (mark.hidingBlock() != null) {
			return Vec3.atBottomCenterOf(mark.hidingBlock()).add(0.0D, 1.6D, 0.0D);
		}
		return entity.position().add(0.0D, entity.getBbHeight() + 0.6D, 0.0D);
	}

	private static ItemStack icon(Entity entity) {
		SpawnEggItem egg = SpawnEggItem.byId(entity.getType());
		return new ItemStack(egg != null ? egg : Items.ENDER_EYE);
	}

	private static TextureTarget silhouettes(int width, int height) {
		if (silhouettes != null && (silhouettes.width != width || silhouettes.height != height)) {
			release();
		}
		if (silhouettes == null) {
			silhouettes = new TextureTarget(width, height, true, Minecraft.ON_OSX);
		}
		return silhouettes;
	}

	private static void release() {
		if (silhouettes != null) {
			silhouettes.destroyBuffers();
			silhouettes = null;
		}
	}

	private static ScreenRect drawSilhouettes(Minecraft minecraft, TextureTarget target, List<Entity> outlined,
			DeltaTracker deltaTracker, Matrix4fStack modelView) {
		target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
		target.clear(Minecraft.ON_OSX);
		target.bindWrite(true);
		modelView.set(VIEW);
		RenderSystem.applyModelViewMatrix();
		RenderSystem.setProjectionMatrix(PROJECTION, VertexSorting.DISTANCE_TO_ORIGIN);
		ScreenRect rect = new ScreenRect();
		PoseStack pose = new PoseStack();
		try (ByteBufferBuilder storage = new ByteBufferBuilder(BUFFER_BYTES)) {
			MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(storage);
			MultiBufferSource silhouette = type -> silhouetteBuffer(buffers, type);
			for (Entity entity : outlined) {
				float partialTick = deltaTracker.getGameTimeDeltaPartialTick(
						!entity.level().tickRateManager().isEntityFrozen(entity));
				double x = Mth.lerp(partialTick, entity.xOld, entity.getX());
				double y = Mth.lerp(partialTick, entity.yOld, entity.getY());
				double z = Mth.lerp(partialTick, entity.zOld, entity.getZ());
				EntityRenderer<? super Entity> renderer = minecraft.getEntityRenderDispatcher().getRenderer(entity);
				Vec3 offset = renderer.getRenderOffset(entity, partialTick);
				pose.pushPose();
				try {
					pose.translate(x - camera.x + offset.x, y - camera.y + offset.y, z - camera.z + offset.z);
					renderer.render(entity, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()), partialTick, pose,
							silhouette, LightTexture.FULL_BRIGHT);
				}
				finally {
					pose.popPose();
				}
				AABB box = entity.getBoundingBox().move(x - entity.getX() + offset.x, y - entity.getY() + offset.y,
						z - entity.getZ() + offset.z).inflate(0.25D);
				rect.include(box, camera, VIEW, PROJECTION);
			}
			buffers.endBatch();
		}
		return rect;
	}

	// model and block geometry only: a name tag, a leash or a line has no part in the silhouette
	private static VertexConsumer silhouetteBuffer(MultiBufferSource.BufferSource buffers, RenderType type) {
		VertexFormat format = type.format();
		if (format != DefaultVertexFormat.NEW_ENTITY && format != DefaultVertexFormat.BLOCK) {
			return NoVertices.INSTANCE;
		}
		return buffers.getBuffer(REDIRECTS.computeIfAbsent(type, SilhouetteType::new));
	}

	private static void composite(RenderTarget main, TextureTarget target, ScreenRect rect, Matrix4fStack modelView,
			int rgb) {
		ShaderInstance outline = shader;
		if (outline == null) {
			return;
		}
		main.bindWrite(true);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		int pixels = outlinePixels(main.height);
		outline.safeGetUniform("TexelSize").set(1.0F / target.width, 1.0F / target.height);
		outline.safeGetUniform("Radius").set((float) pixels);
		outline.safeGetUniform("OutlineColor").set((rgb >> 16 & 0xFF) / 255.0F, (rgb >> 8 & 0xFF) / 255.0F,
				(rgb & 0xFF) / 255.0F, 1.0F);
		RenderSystem.setShader(() -> outline);
		RenderSystem.setShaderTexture(0, target.getColorTextureId());
		modelView.identity();
		RenderSystem.applyModelViewMatrix();
		RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
		float padU = (pixels + 1.0F) / target.width;
		float padV = (pixels + 1.0F) / target.height;
		float minU = Mth.clamp(rect.minU - padU, 0.0F, 1.0F);
		float minV = Mth.clamp(rect.minV - padV, 0.0F, 1.0F);
		float maxU = Mth.clamp(rect.maxU + padU, 0.0F, 1.0F);
		float maxV = Mth.clamp(rect.maxV + padV, 0.0F, 1.0F);
		BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
		builder.addVertex(minU * 2.0F - 1.0F, minV * 2.0F - 1.0F, 0.0F).setUv(minU, minV);
		builder.addVertex(maxU * 2.0F - 1.0F, minV * 2.0F - 1.0F, 0.0F).setUv(maxU, minV);
		builder.addVertex(maxU * 2.0F - 1.0F, maxV * 2.0F - 1.0F, 0.0F).setUv(maxU, maxV);
		builder.addVertex(minU * 2.0F - 1.0F, maxV * 2.0F - 1.0F, 0.0F).setUv(minU, maxV);
		BufferUploader.drawWithShader(builder.buildOrThrow());
	}

	static int outlinePixels(int framebufferHeight) {
		int pixels = Math.round(OUTLINE_PIXELS_AT_1080 * Math.max(framebufferHeight, 1) / 1080.0F);
		return Math.max(MIN_OUTLINE_PIXELS, Math.min(MAX_OUTLINE_PIXELS, pixels));
	}

	/** The screen rectangle, in framebuffer UV, the outlined creatures' boxes project to. */
	private static final class ScreenRect {
		private float minU = Float.POSITIVE_INFINITY;
		private float minV = Float.POSITIVE_INFINITY;
		private float maxU = Float.NEGATIVE_INFINITY;
		private float maxV = Float.NEGATIVE_INFINITY;

		private boolean isEmpty() {
			return !(maxU > minU && maxV > minV) || maxU <= 0.0F || maxV <= 0.0F || minU >= 1.0F || minV >= 1.0F;
		}

		private void include(AABB box, Vec3 camera, Matrix4f view, Matrix4f projection) {
			Vector4f corner = new Vector4f();
			for (int i = 0; i < 8; i++) {
				corner.set((float) ((i & 1) == 0 ? box.minX : box.maxX) - (float) camera.x,
						(float) ((i & 2) == 0 ? box.minY : box.maxY) - (float) camera.y,
						(float) ((i & 4) == 0 ? box.minZ : box.maxZ) - (float) camera.z, 1.0F);
				view.transform(corner);
				projection.transform(corner);
				if (corner.w <= 1.0E-4F) {
					// a corner behind the camera: the box can cover any part of the screen
					minU = 0.0F;
					minV = 0.0F;
					maxU = 1.0F;
					maxV = 1.0F;
					return;
				}
				float u = corner.x / corner.w * 0.5F + 0.5F;
				float v = corner.y / corner.w * 0.5F + 0.5F;
				minU = Math.min(minU, u);
				minV = Math.min(minV, v);
				maxU = Math.max(maxU, u);
				maxV = Math.max(maxV, v);
			}
		}
	}

	/** A render type that draws as its source does, into the silhouette target. */
	private static final class SilhouetteType extends RenderType {
		private SilhouetteType(RenderType source) {
			super("jojo_ripples_creature_silhouette", source.format(), source.mode(), source.bufferSize(),
					source.affectsCrumbling(), source.sortOnUpload(),
					() -> {
						source.setupRenderState();
						if (silhouettes != null) {
							silhouettes.bindWrite(false);
						}
					},
					source::clearRenderState);
		}
	}

	/** Iris leaves the caller's target bound for this shader. */
	private static final class OutlineShader extends ShaderInstance {
		private OutlineShader(ResourceProvider provider, ResourceLocation path) throws IOException {
			super(provider, path, DefaultVertexFormat.POSITION_TEX);
		}

		@SuppressWarnings("unused")
		public boolean iris$skipDraw() {
			return true;
		}
	}

	private static final class NoVertices implements VertexConsumer {
		private static final NoVertices INSTANCE = new NoVertices();

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
			return this;
		}
	}
}
