package rotp.core.client.entityrender.stand;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.client.shader.ModShaders;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Silver Chariot's burning blade as real fire: tongues of flame rising from the blade whichever way it points, and a glow
 * round it (the owner, 12-13: a realistic look). The rapier layer marks where the blade is while the Stand is drawn; the
 * flames are drawn with the particles, after the Stands have joined the world, so the body hides the flames behind it and
 * not those before it. Where that cannot hold (an Iris shader pack, the shader missing, a Stand drawn outside the world
 * pass such as its arms in its own view) the layer keeps Minecraft's fire sprites on the blade.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class RapierFlames {
	static final ResourceLocation SHADER = JojoMod.resLoc("rapier_flame");
	/** Where the flames stand along the blade in the rapier's model space, in pixels: past the guard to the tip. */
	static final float BLADE_FROM = -4.0F;
	static final float BLADE_TO = -18.5F;
	static final int POINTS = 7;
	static final float BLADE_BLOCKS = (BLADE_FROM - BLADE_TO) / 16.0F;
	static final float FLAME_WIDTH = 0.24F;
	static final float FLAME_HEIGHT = 0.58F;
	/** How much shorter the flame at the tip is than the one by the guard. */
	static final float TIP_TAPER = 0.25F;
	/** The share of a flame's height below the blade, so that the fire wraps it. */
	static final float FOOT = 0.2F;
	static final float GLOW_SIZE = 0.68F;
	static final int MAX_BLADES = 32;
	static final int GLOW = 255;
	/** Below this length of the world's up as seen across the view, the camera's own up takes over. */
	static final float STEEP_FROM = 0.1F;
	static final float STEEP_TO = 0.35F;

	private static final float[] POINT_DATA = new float[MAX_BLADES * POINTS * 3];
	private static final float[] STRENGTH = new float[MAX_BLADES];
	private static final float[] SCALE = new float[MAX_BLADES];
	private static final float[] FLARE = new float[MAX_BLADES];
	private static final int[] SEED = new int[MAX_BLADES];
	private static final int[] ORDER = new int[MAX_BLADES * POINTS];
	private static final float[] DISTANCE = new float[MAX_BLADES * POINTS];
	private static final float[] AXES = new float[6];
	private static final Vector3f SCRATCH = new Vector3f();
	private static int blades;
	private static boolean levelPass;
	private static ShaderInstance shader;

	private RapierFlames() {}

	static boolean loaded() {
		return shader != null;
	}

	/**
	 * True while the world is drawn, up to its particles: a pose then has the camera at the origin, and a blade added now is
	 * drawn with this frame's particles.
	 */
	static boolean inWorldPass() {
		return levelPass;
	}

	/**
	 * The points along the blade into {@code out} from {@code offset}, as the pose places them: with the camera at the
	 * origin while the world is drawn. Returns the blade's scale, its length over the model's.
	 */
	static float bladePoints(Matrix4f pose, float[] out, int offset) {
		for (int i = 0; i < POINTS; i++) {
			float z = Mth.lerp(i / (float) (POINTS - 1), BLADE_FROM, BLADE_TO) / 16.0F;
			pose.transformPosition(0.0F, 0.0F, z, SCRATCH);
			out[offset + i * 3] = SCRATCH.x;
			out[offset + i * 3 + 1] = SCRATCH.y;
			out[offset + i * 3 + 2] = SCRATCH.z;
		}
		int last = offset + (POINTS - 1) * 3;
		float dx = out[last] - out[offset];
		float dy = out[last + 1] - out[offset + 1];
		float dz = out[last + 2] - out[offset + 2];
		return Mth.sqrt(dx * dx + dy * dy + dz * dz) / BLADE_BLOCKS;
	}

	/** A burning blade for this frame; false when the frame holds as many as it can. */
	static boolean add(Matrix4f pose, int entityId, float strength, float flare) {
		if (blades >= MAX_BLADES) {
			return false;
		}
		if (strength <= 0.0F) {
			return true;
		}
		float scale = bladePoints(pose, POINT_DATA, blades * POINTS * 3);
		STRENGTH[blades] = Mth.clamp(strength, 0.0F, 1.0F);
		SCALE[blades] = Mth.clamp(scale, 0.25F, 4.0F);
		FLARE[blades] = flare;
		SEED[blades] = (entityId * 0x9E3779B1) >>> 24;
		blades++;
		return true;
	}

	static int bladesForTest() {
		return blades;
	}

	static void clearForTest() {
		blades = 0;
	}

	/**
	 * The quad's right and up for a flame at {@code (x, y, z)} with the camera at the origin: it faces the camera, and its
	 * up is the world's up as the camera sees it, turning to the camera's own up as the camera looks steeply down or up at
	 * it. {@code out}: right, then up, both unit length.
	 */
	static void axes(float x, float y, float z, float cameraUpX, float cameraUpY, float cameraUpZ, float[] out) {
		float length = Mth.sqrt(x * x + y * y + z * z);
		float nx = length > 1.0E-4F ? x / length : 0.0F;
		float ny = length > 1.0E-4F ? y / length : 0.0F;
		float nz = length > 1.0E-4F ? z / length : -1.0F;
		float wx = -ny * nx;
		float wy = 1.0F - ny * ny;
		float wz = -ny * nz;
		float worldLength = Mth.sqrt(wx * wx + wy * wy + wz * wz);
		float camera = cameraUpX * nx + cameraUpY * ny + cameraUpZ * nz;
		float cx = cameraUpX - camera * nx;
		float cy = cameraUpY - camera * ny;
		float cz = cameraUpZ - camera * nz;
		float cameraLength = Mth.sqrt(cx * cx + cy * cy + cz * cz);
		float world = smoothstep(STEEP_FROM, STEEP_TO, worldLength);
		float ux = (worldLength > 1.0E-6F ? wx / worldLength * world : 0.0F)
				+ (cameraLength > 1.0E-6F ? cx / cameraLength * (1.0F - world) : 0.0F);
		float uy = (worldLength > 1.0E-6F ? wy / worldLength * world : 0.0F)
				+ (cameraLength > 1.0E-6F ? cy / cameraLength * (1.0F - world) : 0.0F);
		float uz = (worldLength > 1.0E-6F ? wz / worldLength * world : 0.0F)
				+ (cameraLength > 1.0E-6F ? cz / cameraLength * (1.0F - world) : 0.0F);
		float upLength = Mth.sqrt(ux * ux + uy * uy + uz * uz);
		if (upLength < 1.0E-6F) {
			// the camera's up lies along the view: no up across it to keep, any will do
			ux = Math.abs(ny) < 0.9F ? 0.0F : 1.0F;
			uy = Math.abs(ny) < 0.9F ? 1.0F : 0.0F;
			uz = 0.0F;
			float along = ux * nx + uy * ny;
			ux -= along * nx;
			uy -= along * ny;
			uz -= along * nz;
			upLength = Mth.sqrt(ux * ux + uy * uy + uz * uz);
		}
		ux /= upLength;
		uy /= upLength;
		uz /= upLength;
		out[0] = uy * nz - uz * ny;
		out[1] = uz * nx - ux * nz;
		out[2] = ux * ny - uy * nx;
		out[3] = ux;
		out[4] = uy;
		out[5] = uz;
	}

	private static float smoothstep(float from, float to, float value) {
		float t = Mth.clamp((value - from) / (to - from), 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** A flame's height in blocks: the blade's scale, its place along the blade, how strongly it burns and its leap. */
	static float flameHeight(float scale, int point, float strength, float flare) {
		float taper = 1.0F - TIP_TAPER * point / (POINTS - 1);
		return FLAME_HEIGHT * scale * taper * (0.45F + 0.55F * strength) * flare;
	}

	static float flameWidth(float scale, float strength) {
		return FLAME_WIDTH * scale * (0.7F + 0.3F * strength);
	}

	/**
	 * The four corners of a flame quad into {@code out} (twelve floats): foot left, foot right, tip right, tip left. Its
	 * foot lies {@link #FOOT} of its height below the point along the up of {@code axes}.
	 */
	static void flameCorners(float x, float y, float z, float width, float height, float[] axes, float[] out) {
		float halfWidth = width * 0.5F;
		float down = height * FOOT;
		float up = height - down;
		float rx = axes[0] * halfWidth;
		float ry = axes[1] * halfWidth;
		float rz = axes[2] * halfWidth;
		float footX = x - axes[3] * down;
		float footY = y - axes[4] * down;
		float footZ = z - axes[5] * down;
		float tipX = x + axes[3] * up;
		float tipY = y + axes[4] * up;
		float tipZ = z + axes[5] * up;
		set(out, 0, footX - rx, footY - ry, footZ - rz);
		set(out, 1, footX + rx, footY + ry, footZ + rz);
		set(out, 2, tipX + rx, tipY + ry, tipZ + rz);
		set(out, 3, tipX - rx, tipY - ry, tipZ - rz);
	}

	private static void set(float[] out, int corner, float x, float y, float z) {
		out[corner * 3] = x;
		out[corner * 3 + 1] = y;
		out[corner * 3 + 2] = z;
	}

	/** The flames' draw order into {@code order}: farthest first, so that each blends over the ones behind it. */
	static void sortFarToNear(float[] points, int count, int[] order, float[] distance) {
		for (int i = 0; i < count; i++) {
			float x = points[i * 3];
			float y = points[i * 3 + 1];
			float z = points[i * 3 + 2];
			float d = x * x + y * y + z * z;
			int j = i;
			while (j > 0 && distance[j - 1] < d) {
				distance[j] = distance[j - 1];
				order[j] = order[j - 1];
				j--;
			}
			distance[j] = d;
			order[j] = i;
		}
	}

	@SubscribeEvent
	public static void onRenderStage(RenderLevelStageEvent event) {
		RenderLevelStageEvent.Stage stage = event.getStage();
		if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
			blades = 0;
			levelPass = true;
		}
		else if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
			levelPass = false;
			try {
				if (blades > 0 && shader != null) {
					draw(event.getCamera());
				}
			}
			finally {
				blades = 0;
			}
		}
	}

	private static final float[] CORNERS = new float[12];

	private static void draw(Camera camera) {
		Vector3f cameraUp = camera.getUpVector();
		BufferBuilder glow = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int blade = 0; blade < blades; blade++) {
			int alpha = Mth.clamp((int) (STRENGTH[blade] * 255.0F), 0, 255);
			float size = GLOW_SIZE * SCALE[blade] * (0.6F + 0.4F * STRENGTH[blade]) * 0.5F;
			for (int point = 1; point < POINTS; point += 2) {
				int at = (blade * POINTS + point) * 3;
				float x = POINT_DATA[at];
				float y = POINT_DATA[at + 1];
				float z = POINT_DATA[at + 2];
				axes(x, y, z, cameraUp.x(), cameraUp.y(), cameraUp.z(), AXES);
				float rx = AXES[0] * size;
				float ry = AXES[1] * size;
				float rz = AXES[2] * size;
				float ux = AXES[3] * size;
				float uy = AXES[4] * size;
				float uz = AXES[5] * size;
				int seed = (SEED[blade] + point * 37) & 255;
				glow.addVertex(x - rx - ux, y - ry - uy, z - rz - uz).setUv(-1.0F, -1.0F).setColor(seed, GLOW, 255, alpha);
				glow.addVertex(x + rx - ux, y + ry - uy, z + rz - uz).setUv(1.0F, -1.0F).setColor(seed, GLOW, 255, alpha);
				glow.addVertex(x + rx + ux, y + ry + uy, z + rz + uz).setUv(1.0F, 1.0F).setColor(seed, GLOW, 255, alpha);
				glow.addVertex(x - rx + ux, y - ry + uy, z - rz + uz).setUv(-1.0F, 1.0F).setColor(seed, GLOW, 255, alpha);
			}
		}
		MeshData glowMesh = glow.build();
		if (glowMesh != null) {
			Types.GLOW.draw(glowMesh);
		}
		int flames = blades * POINTS;
		sortFarToNear(POINT_DATA, flames, ORDER, DISTANCE);
		BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int k = 0; k < flames; k++) {
			int flame = ORDER[k];
			int blade = flame / POINTS;
			int point = flame % POINTS;
			float x = POINT_DATA[flame * 3];
			float y = POINT_DATA[flame * 3 + 1];
			float z = POINT_DATA[flame * 3 + 2];
			axes(x, y, z, cameraUp.x(), cameraUp.y(), cameraUp.z(), AXES);
			flameCorners(x, y, z, flameWidth(SCALE[blade], STRENGTH[blade]),
					flameHeight(SCALE[blade], point, STRENGTH[blade], FLARE[blade]), AXES, CORNERS);
			int alpha = Mth.clamp((int) (STRENGTH[blade] * 255.0F), 0, 255);
			int seed = (SEED[blade] + point * 37) & 255;
			builder.addVertex(CORNERS[0], CORNERS[1], CORNERS[2]).setUv(-1.0F, 0.0F).setColor(seed, 0, 255, alpha);
			builder.addVertex(CORNERS[3], CORNERS[4], CORNERS[5]).setUv(1.0F, 0.0F).setColor(seed, 0, 255, alpha);
			builder.addVertex(CORNERS[6], CORNERS[7], CORNERS[8]).setUv(1.0F, 1.0F).setColor(seed, 0, 255, alpha);
			builder.addVertex(CORNERS[9], CORNERS[10], CORNERS[11]).setUv(-1.0F, 1.0F).setColor(seed, 0, 255, alpha);
		}
		MeshData flameMesh = builder.build();
		if (flameMesh != null) {
			// Fabulous sorts the particle layer against the others by its depth: the flames must leave theirs.
			(Minecraft.useShaderTransparency() ? Types.FLAMES_FABULOUS : Types.FLAMES).draw(flameMesh);
		}
	}

	/** Registered from the mod bus: the shader is reloaded with the resources, and a failed load leaves the sprites. */
	@OnlyIn(Dist.CLIENT)
	@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
	public static final class Shader {
		private Shader() {}

		@SubscribeEvent
		public static void onRegisterShaders(RegisterShadersEvent event) {
			shader = null;
			ModShaders.loadCoreShader(event, SHADER, DefaultVertexFormat.POSITION_TEX_COLOR, loaded -> shader = loaded);
		}
	}

	private static final class Types extends RenderType {
		private static final TransparencyStateShard PREMULTIPLIED = new TransparencyStateShard(
				JojoMod.MOD_ID + ":rapier_flame_premultiplied", () -> {
					RenderSystem.enableBlend();
					RenderSystem.blendFuncSeparate(
							GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
							GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
				}, () -> {
					RenderSystem.disableBlend();
					RenderSystem.defaultBlendFunc();
				});
		private static final ShaderStateShard FLAME_SHADER = new ShaderStateShard(() -> shader);
		static final RenderType GLOW = flames("rapier_glow", COLOR_WRITE);
		static final RenderType FLAMES = flames("rapier_flames", COLOR_WRITE);
		static final RenderType FLAMES_FABULOUS = flames("rapier_flames_fabulous", COLOR_DEPTH_WRITE);

		@Deprecated
		private Types(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
				boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
			super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
		}

		private static RenderType flames(String name, WriteMaskStateShard writeMask) {
			return create(JojoMod.MOD_ID + ":" + name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS,
					1536, false, false, CompositeState.builder()
							.setShaderState(FLAME_SHADER)
							.setTransparencyState(PREMULTIPLIED)
							.setCullState(NO_CULL)
							.setDepthTestState(LEQUAL_DEPTH_TEST)
							.setWriteMaskState(writeMask)
							.createCompositeState(false));
		}
	}
}
