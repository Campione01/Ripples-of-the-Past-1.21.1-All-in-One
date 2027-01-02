package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import javax.annotation.Nullable;

import org.lwjgl.opengl.GL11;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Cover;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Look;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The pictures of one burning body: its cracks (dark) and their light on the skin and on whatever is worn, and the outside of
 * its pieces. They are painted beside the render thread, which only uploads them, at most once a tick, and only those that
 * were drawn since the last time. All calls on the render thread.
 */
final class CrackSheets implements AutoCloseable {
	/** Numbers of the bodies that have pictures now; used again, as render types are kept by a picture's name for ever. */
	private static final BitSet NUMBERS = new BitSet();
	private static boolean failureLogged;

	/** Two pictures laid over each other: blended, then added. */
	static final class Pair {
		final ResourceLocation dark;
		final ResourceLocation light;
		private final DynamicTexture darkTexture;
		private final DynamicTexture lightTexture;
		private final int width;

		private Pair(String name, CrackField.Size size) {
			dark = JojoMod.resLoc("sunburst/" + name + "_dark");
			light = JojoMod.resLoc("sunburst/" + name + "_light");
			darkTexture = register(dark, size);
			lightTexture = register(light, size);
			width = size.width();
		}

		private void paint(CrackField field, SunburstPlan plan, int[] colours, Look look) {
			NativeImage darkImage = darkTexture.getPixels();
			NativeImage lightImage = lightTexture.getPixels();
			CrackPainter.paint(field, plan.sites, colours, look, (at, abgr) -> darkImage.setPixelRGBA(at % width, at / width, abgr),
					(at, abgr) -> lightImage.setPixelRGBA(at % width, at / width, abgr));
		}

		private void upload() {
			darkTexture.upload();
			lightTexture.upload();
		}

		private void release() {
			Minecraft.getInstance().getTextureManager().release(dark);
			Minecraft.getInstance().getTextureManager().release(light);
		}
	}

	/** One surface with pictures: the skin, a piece of armour, a piece of clothes. */
	private final class Surface {
		private final CompletableFuture<CrackField> field;
		private final int[] colours;
		private final Pair pictures;
		private boolean uploaded;
		private int askedForInRound;

		private Surface(CompletableFuture<CrackField> field, CrackField.Size size, List<ResourceLocation> textures) {
			this.field = field;
			colours = read(textures, size);
			pictures = new Pair("body_" + number + "_" + surfaces, size);
			surfaces++;
		}

		@Nullable
		private Pair askFor() {
			askedForInRound = round;
			return uploaded ? pictures : null;
		}

		private boolean isInUse() {
			return askedForInRound >= round - 1;
		}

		private CrackField field() {
			return field.join();
		}
	}

	/** A model is known by its parts: some mods make a new one round the same parts for every draw. */
	record Worn(HumanoidModel<?> model, List<ResourceLocation> textures) {
		@Override
		public boolean equals(Object other) {
			return other instanceof Worn worn && worn.textures.equals(textures)
					&& worn.model.head == model.head && worn.model.hat == model.hat && worn.model.body == model.body
					&& worn.model.rightArm == model.rightArm && worn.model.leftArm == model.leftArm
					&& worn.model.rightLeg == model.rightLeg && worn.model.leftLeg == model.leftLeg;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(model.body) * 31 + textures.hashCode();
		}
	}

	private final SunburstPlan plan;
	private final int number;
	private final Surface skin;
	private final Map<Worn, Surface> worn = new LinkedHashMap<>();
	private int surfaces;
	/** Counts the paintings begun. */
	private int round;
	@Nullable
	private CompletableFuture<Void> painting;
	private List<Surface> beingPainted = List.of();
	@Nullable
	private CompletableFuture<int[]> paintingPieces;
	@Nullable
	private ResourceLocation pieces;
	private boolean failed;

	CrackSheets(SunburstPlan plan, ResourceLocation skinTexture) {
		this.plan = plan;
		number = NUMBERS.nextClearBit(0);
		NUMBERS.set(number);
		skin = new Surface(plan.skinField(), new CrackField.Size(SunburstPlan.SIZE, SunburstPlan.SIZE), List.of(skinTexture));
	}

	/** Whether nothing was ever painted. */
	boolean isNew() {
		return round == 0;
	}

	/** The skin's pictures, null before the first are there. */
	@Nullable
	Pair skin() {
		return skin.askFor();
	}

	/**
	 * The pictures for a model worn on the body, null before the first are there, and for a model without boxes.
	 *
	 * @param textures what it is drawn with, one over the other
	 */
	@Nullable
	Pair worn(HumanoidModel<?> model, List<ResourceLocation> textures) {
		Surface surface = worn.computeIfAbsent(new Worn(model, textures), key -> {
			CrackField.Size size = CrackField.Size.of(model);
			return size != null ? new Surface(plan.wornField(model, size), size, textures) : null;
		});
		return surface != null ? surface.askFor() : null;
	}

	/** Has the pictures painted anew that are in use, unless the last ones are still at work; they show from the next frame on. */
	void paint(Look look) {
		if (failed || painting != null && !painting.isDone()) {
			return;
		}
		if (painting != null) {
			// nobody has looked since
			succeeded(painting);
		}
		round++;
		List<Surface> now = inUse();
		beingPainted = now;
		painting = whenFieldsAreThere(now).thenRunAsync(
				() -> now.forEach(surface -> surface.pictures.paint(surface.field(), plan, surface.colours, look)), Util.backgroundExecutor());
	}

	private List<Surface> inUse() {
		List<Surface> out = new ArrayList<>();
		if (skin.isInUse()) {
			out.add(skin);
		}
		for (Surface surface : worn.values()) {
			if (surface.isInUse()) {
				out.add(surface);
			}
		}
		return out;
	}

	private static CompletableFuture<Void> whenFieldsAreThere(List<Surface> surfaces) {
		return CompletableFuture.allOf(surfaces.stream().map(surface -> surface.field).toArray(CompletableFuture[]::new));
	}

	private boolean succeeded(CompletableFuture<?> work) {
		try {
			work.join();
			return true;
		}
		catch (CompletionException failure) {
			failed = true;
			if (!failureLogged) {
				failureLogged = true;
				JojoMod.LOGGER.error("Could not paint the cracks of a burnt open body; it is drawn without them.", failure);
			}
			return false;
		}
	}

	/** Uploads what is painted; once a frame, before the body is drawn. */
	void update() {
		if (painting == null || !painting.isDone()) {
			return;
		}
		boolean painted = succeeded(painting);
		painting = null;
		if (painted) {
			for (Surface surface : beingPainted) {
				surface.pictures.upload();
				surface.uploaded = true;
			}
		}
	}

	/** Begins with the picture of the pieces, of the body as it looks now. */
	void preparePieces() {
		if (paintingPieces != null || failed) {
			return;
		}
		List<Surface> covers = new ArrayList<>(inUse());
		covers.remove(skin);
		List<Surface> all = new ArrayList<>(covers);
		all.add(skin);
		paintingPieces = whenFieldsAreThere(all).thenApplyAsync(done -> CrackPainter.paintPieces(plan, skin.field(), skin.colours,
				covers.stream().map(surface -> new Cover(surface.field(), surface.colours)).toList()), Util.backgroundExecutor());
	}

	/** The picture of the pieces: their outside in the skin's layout, and in a free corner of it what they are inside; null for none. */
	@Nullable
	ResourceLocation pieces() {
		if (pieces == null) {
			preparePieces();
			if (paintingPieces == null || !succeeded(paintingPieces)) {
				return null;
			}
			int[] outside = paintingPieces.join();
			pieces = JojoMod.resLoc("sunburst/body_" + number + "_pieces");
			DynamicTexture texture = register(pieces, new CrackField.Size(SunburstPlan.SIZE, SunburstPlan.SIZE));
			NativeImage image = texture.getPixels();
			for (int at = 0; at < outside.length; at++) {
				image.setPixelRGBA(at % SunburstPlan.SIZE, at / SunburstPlan.SIZE, outside[at]);
			}
			SunburstPieces.paintInsides(image);
			texture.upload();
		}
		return pieces;
	}

	/** The body is whole again: the next pieces are those of the body as it looks then. */
	void forgetPieces() {
		if (pieces != null) {
			Minecraft.getInstance().getTextureManager().release(pieces);
			pieces = null;
		}
		paintingPieces = null;
	}

	/** Once; afterwards nothing may be asked of it. */
	@Override
	public void close() {
		if (painting != null) {
			// the painter writes into the pictures' own memory
			succeeded(painting);
			painting = null;
		}
		failed = true;
		forgetPieces();
		skin.pictures.release();
		worn.values().forEach(surface -> surface.pictures.release());
		NUMBERS.clear(number);
	}

	private static DynamicTexture register(ResourceLocation name, CrackField.Size size) {
		DynamicTexture texture = new DynamicTexture(size.width(), size.height(), true);
		Minecraft.getInstance().getTextureManager().register(name, texture);
		return texture;
	}

	/**
	 * What textures laid over each other show at every pixel of ours, whatever their own size. Read back from the graphics
	 * card: skins are often downloaded and have no file.
	 */
	private static int[] read(List<ResourceLocation> textures, CrackField.Size size) {
		RenderSystem.assertOnRenderThread();
		int[] out = new int[size.width() * size.height()];
		for (ResourceLocation location : textures) {
			RenderSystem.bindTexture(Minecraft.getInstance().getTextureManager().getTexture(location).getId());
			int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
			int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
			if (width <= 0 || height <= 0) {
				// not there yet: cracked all over rather than nowhere
				Arrays.fill(out, 0xFFFFFFFF);
				continue;
			}
			try (NativeImage image = new NativeImage(width, height, false)) {
				image.downloadTexture(0, false);
				for (int y = 0; y < size.height(); y++) {
					for (int x = 0; x < size.width(); x++) {
						int colour = image.getPixelRGBA(x * width / size.width(), y * height / size.height());
						int at = y * size.width() + x;
						if (colour >>> 24 > out[at] >>> 24 || colour >>> 24 >= 128) {
							out[at] = colour;
						}
					}
				}
			}
		}
		return out;
	}
}
