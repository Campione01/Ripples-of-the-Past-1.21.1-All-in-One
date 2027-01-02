package rotp.core.impl.powers.hamon.sunburst.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Blow;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Cover;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Look;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Piece;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.loading.LoadingModList;

/**
 * The cracks, the light and the pieces of an undead body burnt open by its own Hamon, as far as they are reckoned without
 * the graphics card: the shipped plans, the pictures over skin and armour at several stages, a move's flash, and where the
 * parts of a body are.
 */
public final class SunburstLookSmokeTest {
	// 0xAABBGGRR
	private static final int PALE_SKIN = 0xFF9FB9D9;
	private static final int DARK_HAIR = 0xFF0C1218;
	private static final int SKIN_TEXELS = 1632;
	private static final int PIXELS_PER_TEXEL = SunburstPlan.SUB * SunburstPlan.SUB;

	private SunburstLookSmokeTest() {}

	public static void main(String[] args) throws IOException {
		// the render types' own classes ask for the game's items
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Path assets = Path.of(System.getProperty("rotp.projectDir"), "src/main/resources/assets");
		ResourceProvider resources = location -> Optional.of(new Resource(null,
				() -> Files.newInputStream(assets.resolve(location.getNamespace()).resolve(location.getPath()))));
		for (boolean slim : new boolean[] { false, true }) {
			SunburstPlan plan = SunburstPlan.load(resources, slim);
			pieces(plan);
			light(plan);
			CrackField skin = CrackField.ofSkin(plan);
			check(slim || skin.count == SKIN_TEXELS * PIXELS_PER_TEXEL, "the skin's field has " + skin.count + " pixels");
			skin(plan, skin);
			flash(plan, skin);
			armour(plan, skin);
		}
		limbs();
		ground();
		newModelRoundTheSameParts();
		System.out.println("Sunburst look smoke test passed: plans, cracks, flash, armour, pieces and limbs.");
	}

	/** Armour whose mod makes its model anew for every draw has one pair of pictures, not one for each frame. */
	private static void newModelRoundTheSameParts() {
		LayerDefinition layer = LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 32);
		ModelPart parts = layer.bakeRoot();
		List<ResourceLocation> iron = List.of(ResourceLocation.withDefaultNamespace("iron"));
		CrackSheets.Worn worn = new CrackSheets.Worn(new HumanoidModel<>(parts), iron);
		CrackSheets.Worn again = new CrackSheets.Worn(new HumanoidModel<>(parts), iron);
		check(worn.equals(again) && worn.hashCode() == again.hashCode(), "a new model round the same parts is taken for another");
		check(!worn.equals(new CrackSheets.Worn(new HumanoidModel<>(layer.bakeRoot()), iron)), "other parts are taken for the same");
		check(!worn.equals(new CrackSheets.Worn(worn.model(), List.of(ResourceLocation.withDefaultNamespace("gold")))),
				"another texture is taken for the same");
	}

	private static void pieces(SunburstPlan plan) {
		int large = 0;
		for (Piece piece : plan.pieces) {
			large += piece.large() ? 1 : 0;
			check(piece.sheets().stream().allMatch(sheet -> plan.boxes[piece.part().ordinal()].faces().contains(sheet.face())
					&& sheet.count() >= 3 && sheet.corners().length == sheet.count() * 2), "a piece of the " + piece.part() + " is broken");
		}
		check(plan.pieces.size() >= 50 && plan.pieces.size() <= 80, "50 to 80 pieces, not " + plan.pieces.size());
		check(large >= 10 && large <= 15, "10 to 15 large pieces, not " + large);
	}

	/**
	 * A flat ground that runs askew through a broad beam finds nothing left of it, nor does it cut the light lying there.
	 * {@code 1 / until} changes evenly from one edge of such a beam to the other.
	 */
	private static void ground() {
		for (float[] edges : new float[][] { { 1.8F, 0.6F }, { 0.3F, 3.0F }, { 4.0F, 0.2F }, { 2.4F, 2.4F } }) {
			float[] across = new float[9];
			for (int place = 0; place < across.length; place++) {
				across[place] = Math.min(1.0F / (edges[0] + (edges[1] - edges[0]) * place / 8.0F), 1.0F);
			}
			LightBrush.Ends ends = new LightBrush.Ends(across, new Vector3f(0.0F, 1.0F, 0.0F));
			check(ends.light(0, 0.1F) > 0.9F, "a beam is dark before the ground");
			for (float place = 0.0F; place < 8.0F; place += 0.125F) {
				float until = 1.0F / (edges[0] + (edges[1] - edges[0]) * place / 8.0F);
				int left = (int) place;
				float light = until >= 1.0F ? 0.0F : CrackPainter.lerp(ends.light(left, until), ends.light(left + 1, until), place - left);
				check(light < 0.01F, "the ground cuts a beam that still has " + light + " of its light");
			}
		}
		Vector3f pool = new Vector3f(-1.4F, -1.62F, -2.6F);
		float radius = 0.58F;
		float nearer = LightBrush.uncut(pool, radius, new Vector3f(0.0F, 1.0F, 0.0F));
		Vector3f ahead = new Vector3f(pool).normalize();
		Vector3f down = new Vector3f(0.0F, -1.0F, 0.0F).fma(ahead.y, ahead).normalize();
		float lowest = new Vector3f(pool).fma(radius, down).mul(nearer).y;
		check(nearer > 0.6F && Math.abs(lowest + 1.62F) < 1.0E-3F, "the light on the ground reaches " + (lowest + 1.62F) + " from it");
	}

	private record Corner(float u, float v, float[] rgba, int blockLight) {
		private boolean isInside() {
			return u * SunburstPlan.SKIN >= 56.0F;
		}

		/** Of what has no picture but its corners' colour: the cut edge. */
		private boolean isRim() {
			return isInside() && v * SunburstPlan.SKIN > 32.0F;
		}
	}

	/** Keeps the corners it is given. */
	private static final class Corners implements VertexConsumer {
		private final List<Corner> all = new ArrayList<>();
		private float u;
		private float v;
		private float[] rgba;
		private int blockLight;

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			rgba = new float[] { r / 255.0F, g / 255.0F, b / 255.0F, a / 255.0F };
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			this.u = u;
			this.v = v;
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			blockLight = u;
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			all.add(new Corner(u, v, rgba, blockLight));
			return this;
		}

		private float least(Predicate<Corner> which, ToDoubleFunction<Corner> of) {
			return (float) all.stream().filter(which).mapToDouble(of).min().orElseThrow();
		}

		private float most(Predicate<Corner> which, ToDoubleFunction<Corner> of) {
			return (float) all.stream().filter(which).mapToDouble(of).max().orElseThrow();
		}
	}

	/** The pieces' own quads and the light laid over them, four blocks before the eye, so many ticks after the lock. */
	private static Corners[] fly(SunburstPlan plan, float lockedTicks, float darkness) {
		Corners stones = new Corners();
		Corners shine = new Corners();
		Limbs limbs = Limbs.standing(1.0F, 0.0F).then(new Matrix4f().translation(0.0F, -1.62F, -4.0F));
		int openSkyAtNight = LightTexture.pack(0, 15);
		SunburstPieces.draw(plan.pieces, part -> true, new SunburstPieces.Flight(limbs, SunburstLights.middle(limbs), -1.6F, new Vector3f(),
				new Vector3f(), false), lockedTicks / 20.0F - 0.12F, openSkyAtNight, darkness, true, stones, shine, LightBrush.inScene());
		return new Corners[] { stones, shine };
	}

	/**
	 * At night the outside of the pieces is pale to about the twelfth tick, whatever a shader pack makes of an entity's light, and
	 * their cut edge no bright line round a dark piece; the break keeps its red. By day they are the place's to light.
	 */
	private static void light(SunburstPlan plan) {
		// the green of the outside's palest pixel
		float bleached = 0xE2 / 255.0F;
		for (float ticks : new float[] { 6.0F, 12.0F, 17.0F }) {
			Corners[] night = fly(plan, ticks, 1.0F);
			check(night[0].most(corner -> true, Corner::blockLight) <= 14 * 16, "a piece is a lamp for a shader pack");
			check(night[1].least(corner -> corner.isInside() && !corner.isRim(), corner -> corner.rgba[3]) > (ticks < 17.0F ? 0.6F : 0.0F),
					"the break is dark at " + ticks);
			boolean outsideLit = night[1].all.stream().anyMatch(corner -> !corner.isInside());
			check(outsideLit == ticks < 17.0F, "the outside is " + (outsideLit ? "lit" : "dark") + " at " + ticks);
			boolean rimLit = night[1].all.stream().anyMatch(Corner::isRim);
			check(rimLit == outsideLit, "the cut edge does not go dark with the outside at " + ticks);
			if (outsideLit) {
				float outside = night[1].least(corner -> !corner.isInside(), corner -> corner.rgba[3]);
				check(outside > 0.6F, "the outside has " + outside + " of the burst's light at " + ticks);
				// in the stills without a pack the outside has 0.32 to 0.90 of its pale colour at the sixth tick
				float darkest = night[1].least(corner -> !corner.isInside(), corner -> corner.rgba[1] / corner.rgba[3]);
				float brightest = night[1].most(corner -> !corner.isInside(), corner -> corner.rgba[1] / corner.rgba[3]);
				check(darkest > 0.3F && darkest < 0.5F && brightest > 0.8F && brightest < 0.95F, "the outside is lit from " + darkest + " to " + brightest);
				float beside = 0.0F;
				for (Corner corner : night[1].all) {
					if (!corner.isInside()) {
						beside = corner.rgba[1];
					}
					else if (corner.isRim()) {
						check(corner.rgba[1] < 1.7F * bleached * beside, "the cut edge is " + corner.rgba[1] / (bleached * beside)
								+ " times as bright as the outside beside it at " + ticks);
					}
				}
			}
		}
		check(fly(plan, 6.0F, 0.0F)[1].all.stream().allMatch(Corner::isInside), "the burst's light is seen on the outside by day");
	}

	/** Both pictures, painted over one colour everywhere. */
	private record Pictures(CrackField field, int[] dark, int[] light) {
		private static Pictures of(SunburstPlan plan, CrackField field, int[] colours, float openness, Blow blow) {
			int[] dark = new int[colours.length];
			int[] light = new int[colours.length];
			CrackPainter.paint(field, plan.sites, colours, new Look(openness, 7, blow, 0.0F), (at, abgr) -> dark[at] = abgr, (at, abgr) -> light[at] = abgr);
			return new Pictures(field, dark, light);
		}

		private float mean(IntPredicate pixels, boolean ofLight) {
			double sum = 0.0;
			int many = 0;
			for (int i = 0; i < field.count; i++) {
				if (pixels.test(i)) {
					int colour = ofLight ? light[field.at[i]] : dark[field.at[i]];
					sum += ofLight ? ((colour & 0xFF) + (colour >> 8 & 0xFF) + (colour >> 16 & 0xFF)) / 765.0 : (colour >>> 24) / 255.0;
					many++;
				}
			}
			return (float) (sum / many);
		}

		private float lit(Part... parts) {
			return mean(i -> parts.length == 0 || Arrays.stream(parts).anyMatch(part -> field.isFor(i, part)), true);
		}

		private float shareStillDark(Part part) {
			int dark = 0;
			int all = 0;
			for (int i = 0; i < field.count; i++) {
				if (field.isFor(i, part)) {
					// by the design a dark pixel has 0.19 on the head and 0.52 on the body then
					dark += (light[field.at[i]] & 0xFF) < 80 ? 1 : 0;
					all++;
				}
			}
			return (float) dark / all;
		}

		private float cracked() {
			return mean(i -> true, false);
		}
	}

	private static int[] one(int colour, int size) {
		int[] colours = new int[size];
		Arrays.fill(colours, colour);
		return colours;
	}

	private static void skin(SunburstPlan plan, CrackField field) {
		int[] colours = one(PALE_SKIN, SunburstPlan.SIZE * SunburstPlan.SIZE);
		Pictures whole = Pictures.of(plan, field, colours, 0.0F, Blow.NONE);
		check(whole.cracked() == 0.0F && whole.lit() == 0.0F, "a whole body shows something");
		float before = 0.0F;
		for (float openness : new float[] { 0.1F, 0.3F, 0.6F, 0.85F, 1.0F }) {
			Pictures pictures = Pictures.of(plan, field, colours, openness, Blow.NONE);
			float light = pictures.lit();
			check(light > before, "the light does not grow at " + openness);
			before = light;
			if (openness == 0.1F) {
				check(pictures.cracked() > 0.01F && pictures.cracked() < 0.25F, "cracks at once, but not everywhere: " + pictures.cracked());
			}
		}
		check(before > 0.85F, "the open body is not white: " + before);
		// hair and eyes are the last to turn white
		Pictures dark = Pictures.of(plan, field, one(DARK_HAIR, colours.length), 0.9F, Blow.NONE);
		check(dark.shareStillDark(Part.HEAD) > 0.5F && dark.shareStillDark(Part.BODY) < 0.1F, "still dark at 90 %: of the head "
				+ dark.shareStillDark(Part.HEAD) + ", of the body " + dark.shareStillDark(Part.BODY));
		int[] empty = new int[colours.length];
		Pictures nothing = Pictures.of(plan, field, empty, 0.9F, Blow.NONE);
		check(nothing.cracked() == 0.0F && nothing.lit() == 0.0F, "cracks where the skin is empty");
	}

	private static void flash(SunburstPlan plan, CrackField field) {
		int[] colours = one(PALE_SKIN, SunburstPlan.SIZE * SunburstPlan.SIZE);
		Pictures right = Pictures.of(plan, field, colours, 0.0F, Blow.at(0.1F, 1.0F, Limb.MAIN_ARM, false));
		Pictures left = Pictures.of(plan, field, colours, 0.0F, Blow.at(0.1F, 1.0F, Limb.MAIN_ARM, true));
		check(right.lit(Part.RIGHT_ARM) > 3.0F * right.lit(Part.LEFT_ARM), "the striking arm does not stand out");
		check(left.lit(Part.LEFT_ARM) > 3.0F * left.lit(Part.RIGHT_ARM), "a left-handed user strikes with the right arm");
		check(right.lit(Part.HEAD) == 0.0F, "a move's flash covers the face");
		check(Blow.at(0.55F, 1.0F, Limb.BODY, false).isOver(), "a move's flash does not end");
	}

	private static void armour(SunburstPlan plan, CrackField skin) {
		HumanoidArmorModel<LivingEntity> model = new HumanoidArmorModel<>(
				LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(1.0F)), 64, 32).bakeRoot());
		CrackField.Size size = CrackField.Size.of(model);
		check(size != null && size.width() == 64 * SunburstPlan.SUB && size.height() == 32 * SunburstPlan.SUB, "armour is laid out as " + size);
		CrackField field = CrackField.ofWorn(plan, model, size);
		int shared = 0;
		for (int i = 0; i < field.count; i++) {
			shared += field.isFor(i, Part.RIGHT_ARM) && field.isFor(i, Part.LEFT_ARM) ? 1 : 0;
		}
		check(shared > 0, "both arms of armour share their texels");
		int[] steel = one(0xFFC0C0C0, size.width() * size.height());
		check(Pictures.of(plan, field, steel, 0.95F, Blow.NONE).lit() > 0.5F, "armour does not burn");
		int[] red = one(0xFF0000FF, size.width() * size.height());
		int[] bare = CrackPainter.paintPieces(plan, skin, one(PALE_SKIN, SunburstPlan.SIZE * SunburstPlan.SIZE), List.of());
		int[] clad = CrackPainter.paintPieces(plan, skin, one(PALE_SKIN, SunburstPlan.SIZE * SunburstPlan.SIZE), List.of(new Cover(field, red)));
		int changed = 0;
		for (int i = 0; i < skin.count; i++) {
			check(bare[skin.at[i]] >>> 24 == 0xFF, "a hole in the pieces' outside");
			changed += bare[skin.at[i]] != clad[skin.at[i]] ? 1 : 0;
		}
		check(changed > 0.95F * skin.count, "the pieces of a body in full armour are bare: " + changed + " of " + skin.count);
	}

	private static void limbs() {
		// a player at yaw 0 looks to +z, his right hand at -x
		Limbs standing = Limbs.standing(1.0F, 0.0F);
		near(standing.place(Part.HEAD, new Vector3f(0.0F, 32.0F, 0.0F)), 0.0F, 1.875F, 0.0F);
		near(standing.place(Part.LEFT_LEG, new Vector3f(2.0F, 0.0F, 0.0F)), 2.0F / 16.0F * 0.9375F, 0.0F, 0.0F);
		near(standing.place(Part.RIGHT_ARM, new Vector3f(-6.0F, 12.0F, 0.0F)), -6.0F / 16.0F * 0.9375F, 0.703F, 0.0F);
		near(standing.direction(Part.BODY, new Vector3f(0.0F, 18.0F, 2.0F), new Vector3f(0.0F, 0.0F, 1.0F)), 0.0F, 0.0F, 1.0F);
		near(standing.direction(Part.RIGHT_ARM, new Vector3f(-8.0F, 14.0F, 0.0F), new Vector3f(-1.0F, 0.0F, 0.0F)), -1.0F, 0.0F, 0.0F);
		near(standing.then(new Matrix4f().translation(3.0F, 4.0F, 5.0F)).place(Part.HEAD, new Vector3f(0.0F, 32.0F, 0.0F)), 3.0F, 5.875F, 5.0F);
	}

	private static void near(Vector3f found, float x, float y, float z) {
		check(found.distance(x, y, z) < 0.01F, "found " + found + " instead of " + x + ", " + y + ", " + z);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
