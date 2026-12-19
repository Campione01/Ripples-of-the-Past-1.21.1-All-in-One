package rotp.core.subsystems.soul.client.real;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.lwjgl.system.MemoryUtil;

import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.SoulRealLook;

import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The realistic soul clouds' GL objects: their programs (assets/jojo_ripples/shaders/soul_real), the noise and blue-noise
 * textures, the crown's peak table, the two grids round the souls and the targets of one frame size. Made at frame start
 * or on a resource reload, never inside the level's drawing; every failure throws. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class SoulRealGpu {
	static final String ROOT = "soul_real";
	static final List<String> PROGRAMS = List.of("shape", "light", "volume", "resolve", "prefilter", "blur", "composite");
	static final int BLOOM_LEVELS = 3;

	private final Map<String, PostFxProgram> programs = new LinkedHashMap<>();
	int noise;
	int blue;
	int peaks;
	int shape;
	int shapeFbo;
	int light;
	int lightFbo;
	int vao;
	float erosionMean;
	private final float[] peakSeeds = {Float.NaN, Float.NaN};

	// the targets of one frame size: the frame's copy, the march (light, air, stop), the time blend's two pairs, the bloom
	int width;
	int height;
	int divisor;
	int volumeWidth;
	int volumeHeight;
	int copy;
	int copyFbo;
	final int[] march = new int[3];
	int marchFbo;
	final int[][] blend = new int[2][2];
	final int[] blendFbo = new int[2];
	final int[][] bloom = new int[BLOOM_LEVELS][2];
	final int[][] bloomFbo = new int[BLOOM_LEVELS][2];
	final int[][] bloomSize = new int[BLOOM_LEVELS][2];

	boolean built() {
		return programs.size() == PROGRAMS.size();
	}

	boolean hasTextures() {
		return noise != 0;
	}

	boolean hasTargets() {
		return copyFbo != 0;
	}

	PostFxProgram program(String name) {
		PostFxProgram p = programs.get(name);
		if (p == null) {
			throw new IllegalStateException("no program " + name);
		}
		return p;
	}

	/** Builds every program from {@code read} (a file's text by its path under the shader root); all or none. */
	void build(Function<String, String> read) {
		deletePrograms();
		programs.putAll(SoulRealState.allOrNone(PROGRAMS,
				name -> PostFxProgram.build(name, "fullscreen.vsh", name + ".fsh", List.of(), read), PostFxProgram::delete));
	}

	/** The reader of this mod's soul_real shaders from the game's resources. */
	static Function<String, String> resources(ResourceManager resources) {
		return PostFxProgram.resources(resources, JojoMod.MOD_ID, ROOT);
	}

	/**
	 * The textures that do not depend on the frame: the noise volume (SoulRealNoise.bakeVolume), the blue-noise tile
	 * (ranks), the peak table and the grids' atlases with their framebuffers, the empty vertex array.
	 */
	void makeTextures(byte[] volume, short[] blueRanks, float meanOfErosion) {
		deleteTextures();
		int n = SoulRealNoise.N;
		ByteBuffer v = MemoryUtil.memAlloc(volume.length);
		try {
			v.put(volume).flip();
			noise = glGenTextures();
			glBindTexture(GL_TEXTURE_3D, noise);
			glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, n, n, n, 0, GL_RGBA, GL_UNSIGNED_BYTE, v);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAX_LEVEL, 0);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_REPEAT);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_REPEAT);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_REPEAT);
		}
		finally {
			MemoryUtil.memFree(v);
		}
		FloatBuffer b = MemoryUtil.memAllocFloat(blueRanks.length);
		try {
			for (short rank : blueRanks) {
				b.put((rank + 0.5F) / blueRanks.length);
			}
			b.flip();
			blue = PostFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, n, n, false, 1);
			glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, n, n, GL_RED, GL_FLOAT, b);
		}
		finally {
			MemoryUtil.memFree(b);
		}
		peaks = PostFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, SoulRealLook.PEAK_TABLE, SoulRealLook.MAX_VOLUMES, true, 1);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
		peakSeeds[0] = Float.NaN;
		peakSeeds[1] = Float.NaN;
		int atlasHeight = SoulRealLook.GRID_SOUL_ROWS * SoulRealLook.MAX_VOLUMES;
		shape = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, SoulRealLook.GRID_ATLAS_WIDTH, atlasHeight, true, 1);
		shapeFbo = PostFxGl.framebuffer(shape);
		light = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, SoulRealLook.GRID_ATLAS_WIDTH, atlasHeight, true, 1);
		lightFbo = PostFxGl.framebuffer(light);
		vao = glGenVertexArrays();
		erosionMean = meanOfErosion;
	}

	/** Soul slot {@code row}'s line of the peak table, for its seed (uploaded only when the seed changed). */
	void peakRow(int row, float seed) {
		if (Float.compare(peakSeeds[row], seed) == 0) {
			return;
		}
		float[] table = SoulRealLook.peakTable(seed);
		FloatBuffer b = MemoryUtil.memAllocFloat(table.length);
		try {
			b.put(table).flip();
			glBindTexture(GL_TEXTURE_2D, peaks);
			glTexSubImage2D(GL_TEXTURE_2D, 0, 0, row, table.length, 1, GL_RED, GL_FLOAT, b);
		}
		finally {
			MemoryUtil.memFree(b);
		}
		peakSeeds[row] = seed;
	}

	/** Whether the targets are made for a frame of {@code w} x {@code h} marched {@code div} times coarser. */
	boolean sized(int w, int h, int div) {
		return hasTargets() && w == width && h == height && div == divisor;
	}

	/** The targets for a frame of {@code w} x {@code h} marched {@code div} times coarser; true when made anew. */
	boolean size(int w, int h, int div) {
		if (sized(w, h, div)) {
			return false;
		}
		deleteTargets();
		width = w;
		height = h;
		divisor = div;
		volumeWidth = Math.ceilDiv(w, div);
		volumeHeight = Math.ceilDiv(h, div);
		copy = PostFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, false, 1);
		copyFbo = PostFxGl.framebuffer(copy);
		march[0] = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, volumeWidth, volumeHeight, false, 1);
		march[1] = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, volumeWidth, volumeHeight, false, 1);
		march[2] = PostFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, volumeWidth, volumeHeight, false, 1);
		marchFbo = PostFxGl.framebuffer(march);
		for (int i = 0; i < 2; i++) {
			blend[i][0] = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, volumeWidth, volumeHeight, true, 1);
			blend[i][1] = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, volumeWidth, volumeHeight, true, 1);
			blendFbo[i] = PostFxGl.framebuffer(blend[i]);
		}
		int bw = Math.ceilDiv(w, 4);
		int bh = Math.ceilDiv(h, 4);
		for (int l = 0; l < BLOOM_LEVELS; l++) {
			bloomSize[l][0] = bw;
			bloomSize[l][1] = bh;
			for (int k = 0; k < 2; k++) {
				bloom[l][k] = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, bw, bh, true, 1);
				bloomFbo[l][k] = PostFxGl.framebuffer(bloom[l][k]);
			}
			bw = Math.ceilDiv(bw, 2);
			bh = Math.ceilDiv(bh, 2);
		}
		return true;
	}

	void deleteTargets() {
		PostFxGl.deleteFramebuffer(copyFbo);
		PostFxGl.deleteTexture(copy);
		PostFxGl.deleteFramebuffer(marchFbo);
		for (int t : march) {
			PostFxGl.deleteTexture(t);
		}
		for (int i = 0; i < 2; i++) {
			PostFxGl.deleteFramebuffer(blendFbo[i]);
			PostFxGl.deleteTexture(blend[i][0]);
			PostFxGl.deleteTexture(blend[i][1]);
		}
		for (int l = 0; l < BLOOM_LEVELS; l++) {
			for (int k = 0; k < 2; k++) {
				PostFxGl.deleteFramebuffer(bloomFbo[l][k]);
				PostFxGl.deleteTexture(bloom[l][k]);
			}
		}
		copy = copyFbo = marchFbo = 0;
		Arrays.fill(march, 0);
		Arrays.fill(blendFbo, 0);
		for (int i = 0; i < 2; i++) {
			Arrays.fill(blend[i], 0);
		}
		for (int l = 0; l < BLOOM_LEVELS; l++) {
			Arrays.fill(bloom[l], 0);
			Arrays.fill(bloomFbo[l], 0);
		}
		width = height = divisor = 0;
	}

	void deleteTextures() {
		PostFxGl.deleteTexture(noise);
		PostFxGl.deleteTexture(blue);
		PostFxGl.deleteTexture(peaks);
		PostFxGl.deleteFramebuffer(shapeFbo);
		PostFxGl.deleteTexture(shape);
		PostFxGl.deleteFramebuffer(lightFbo);
		PostFxGl.deleteTexture(light);
		if (vao != 0) {
			glDeleteVertexArrays(vao);
		}
		noise = blue = peaks = shape = shapeFbo = light = lightFbo = vao = 0;
	}

	void deletePrograms() {
		programs.values().forEach(PostFxProgram::delete);
		programs.clear();
	}

	/** Everything, as on a reload or a failure. */
	void release() {
		deleteTargets();
		deleteTextures();
		deletePrograms();
	}
}
