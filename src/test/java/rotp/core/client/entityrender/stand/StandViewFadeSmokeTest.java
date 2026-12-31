package rotp.core.client.entityrender.stand;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandInView;

import net.minecraft.world.phys.Vec3;

/** How a Stand fades in its user's view: whether it does at all, the easing, the fade at the camera, and the opacities left. */
final class StandViewFadeSmokeTest {
	private static final float USUAL_OPACITY = 0.75F;
	private static final float TICKS_PER_FRAME = 0.3F;

	private StandViewFadeSmokeTest() {}

	static void runChecks() {
		onlyOnThePlayersWish();
		easesInAndOut();
		beginsAnewAfterAReset();
		armsThatFillTheViewGoDownToo();
		fadesAtTheCamera();
		withoutAShareThePlainOpacity();
	}

	private static void onlyOnThePlayersWish() {
		ClientModSettings.Settings settings = new ClientModSettings.Settings();
		check(!StandViewFade.wantedInTheWay(settings), "by default a Stand does not fade in the way");
		check(StandViewFade.wantedAtTheCamera(settings), "by default it does right at the camera");
		settings.standFadeInView = true;
		for (StandInView view : StandInView.values()) {
			settings.standInView = view;
			check(StandViewFade.wantedInTheWay(settings) == (view == StandInView.TRANSLUCENT), "the fade in the way with " + view);
			check(StandViewFade.wantedAtTheCamera(settings), "the fade at the camera with " + view);
		}
		settings.standFadeAtCamera = false;
		check(!StandViewFade.wantedAtTheCamera(settings), "the old switch does not bring the other with it");
	}

	private static void easesInAndOut() {
		StandViewFade fade = new StandViewFade();
		fade.advance(100.0F, false, false, StandViewFade.FAR_AWAY);
		check(fade.bodyShare() == 1.0F && fade.armsShare() == 1.0F, "a Stand that is in nobody's way keeps its opacity");
		float age = passes(fade, 100.0F, true);
		check(Math.abs(age - 100.0F - StandViewFade.EASING_TICKS) <= 2 * TICKS_PER_FRAME, "in after " + (age - 100.0F) + " ticks");
		check(fade.bodyShare() == StandViewFade.BODY_SHARE && fade.armsShare() == 1.0F && fade.armsThroughBody() == 1.0F,
				"in the way: the body at a quarter, the arms as usual");
		float again = fade.bodyShare();
		fade.advance(age, false, false, StandViewFade.FAR_AWAY);
		check(fade.bodyShare() == again, "a second drawing in one frame moves nothing");
		// a Stand whose time stands still: the partial tick begins again and its age does not
		age -= 0.9F;
		fade.advance(age, false, false, StandViewFade.FAR_AWAY);
		check(fade.bodyShare() == again, "a Stand whose time stands still does not flicker");
		float out = passes(fade, age, false);
		check(Math.abs(out - age - StandViewFade.EASING_TICKS) <= 2 * TICKS_PER_FRAME && fade.bodyShare() == 1.0F, "and out again");
	}

	/** Advances frame by frame until nothing changes any more; no frame may jump. */
	private static float passes(StandViewFade fade, float ageTicks, boolean inTheWay) {
		float greatestStep = 1.6F * (1.0F - StandViewFade.BODY_SHARE) * TICKS_PER_FRAME / StandViewFade.EASING_TICKS;
		float end = inTheWay ? StandViewFade.BODY_SHARE : 1.0F;
		for (int frame = 0; frame < 100 && fade.bodyShare() != end; frame++) {
			float before = fade.bodyShare();
			ageTicks += TICKS_PER_FRAME;
			fade.advance(ageTicks, inTheWay, false, StandViewFade.FAR_AWAY);
			float step = Math.abs(fade.bodyShare() - before);
			check(step <= greatestStep, "a frame jumped by " + step);
		}
		return ageTicks;
	}

	private static void beginsAnewAfterAReset() {
		StandViewFade fade = new StandViewFade();
		fade.advance(3.0F, true, false, StandViewFade.FAR_AWAY);
		check(fade.bodyShare() == StandViewFade.BODY_SHARE, "a Stand first seen in the way is already faded");
		fade.reset();
		fade.advance(3.5F, false, false, StandViewFade.FAR_AWAY);
		check(fade.bodyShare() == 1.0F, "the first look after another view does not show the old state");
	}

	private static void armsThatFillTheViewGoDownToo() {
		StandViewFade fade = new StandViewFade();
		fade.advance(0.0F, true, true, StandViewFade.FAR_AWAY);
		check(fade.armsShare() == fade.bodyShare() && fade.armsThroughBody() == 0.0F, "then the Stand fades as one");
		fade.advance(0.0F, true, true, 0.7D);
		check(fade.armsShare() == fade.bodyShare() && fade.bodyShare() < StandViewFade.BODY_SHARE, "at the camera too");
	}

	private static void fadesAtTheCamera() {
		check(StandViewFade.nearShare(StandViewFade.NEAR_FADE_BEGINS_BLOCKS) == 1.0F && StandViewFade.nearShare(5.0D) == 1.0F,
				"nothing fades a block away");
		check(StandViewFade.nearShare(StandViewFade.NEAR_FADE_ENDS_BLOCKS) == 0.0F && StandViewFade.nearShare(0.0D) == 0.0F,
				"nothing is left at the camera");
		float before = 0.0F;
		for (double distance = 0.4D; distance <= 1.0D; distance += 0.01D) {
			float share = StandViewFade.nearShare(distance);
			check(share >= before && share - before < 0.03F, "a jump at " + distance + " blocks");
			before = share;
		}
		Vec3 feet = new Vec3(10.0D, 64.0D, -3.0D);
		check(Math.abs(StandViewFade.distanceBlocks(new Vec3(10.6D, 65.5D, -3.0D), feet, 2.0D) - 0.6D) < 1.0E-6D, "beside the body");
		check(Math.abs(StandViewFade.distanceBlocks(new Vec3(10.0D, 67.0D, -3.0D), feet, 2.0D) - 1.0D) < 1.0E-6D, "over the head");
	}

	private static void withoutAShareThePlainOpacity() {
		StandVisualContext plain = new StandVisualContext(1.0F, USUAL_OPACITY, USUAL_OPACITY, true, false, false);
		check(plain.withShare(1.0F) == plain, "without the fade the opacity is the plain one");
		StandVisualContext body = plain.withShare(StandViewFade.BODY_SHARE);
		check(body.effectiveAlpha() == USUAL_OPACITY * StandViewFade.BODY_SHARE && body.lifecycleAlpha() == 1.0F, "a quarter of the usual");
		check(body.withShare(1.0F / StandViewFade.BODY_SHARE).effectiveAlpha() == USUAL_OPACITY, "and the arms' whole one from it");
		check(StandViewFade.times(StandViewFade.times(1.0F, 0.3F), 1.0F / 0.3F) == 1.0F, "an opaque arm stays opaque");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("Stand fade in the view: " + message);
		}
	}
}
