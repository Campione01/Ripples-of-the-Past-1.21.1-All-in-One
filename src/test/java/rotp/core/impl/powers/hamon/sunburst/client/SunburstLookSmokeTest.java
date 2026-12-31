package rotp.core.impl.powers.hamon.sunburst.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Blow;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Cover;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Look;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Piece;

import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.entity.LivingEntity;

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
		Path assets = Path.of(System.getProperty("rotp.projectDir"), "src/main/resources/assets");
		ResourceProvider resources = location -> Optional.of(new Resource(null,
				() -> Files.newInputStream(assets.resolve(location.getNamespace()).resolve(location.getPath()))));
		for (boolean slim : new boolean[] { false, true }) {
			SunburstPlan plan = SunburstPlan.load(resources, slim);
			pieces(plan);
			CrackField skin = CrackField.ofSkin(plan);
			check(slim || skin.count == SKIN_TEXELS * PIXELS_PER_TEXEL, "the skin's field has " + skin.count + " pixels");
			skin(plan, skin);
			flash(plan, skin);
			armour(plan, skin);
		}
		limbs();
		System.out.println("Sunburst look smoke test passed: plans, cracks, flash, armour, pieces and limbs.");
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
