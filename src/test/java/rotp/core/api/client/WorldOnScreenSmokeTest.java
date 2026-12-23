package rotp.core.api.client;

import org.joml.Matrix4f;

import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.api.client.WorldOnScreen.Spot;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The projection behind {@link WorldOnScreen}: a camera that looks north with the usual field of view, 640 x 400. */
public final class WorldOnScreenSmokeTest {
	private static final double WIDTH = 640;
	private static final double HEIGHT = 400;
	private static final Matrix4f CAMERA = new Matrix4f().perspective((float) Math.toRadians(70), (float) (WIDTH / HEIGHT),
			0.05F, 1024.0F);
	/** GUI pixels a block is wide at one block's distance. */
	private static final double BLOCK = HEIGHT / 2 / Math.tan(Math.toRadians(35));

	private WorldOnScreenSmokeTest() {}

	public static void main(String[] args) {
		aBeingInFront();
		farFromTheMiddleOfTheWorld();
		behindTheCamera();
		halfBehindTheCamera();
		besideThePicture();
		System.out.println("WorldOnScreen projection passed");
	}

	/** A zombie's box four blocks ahead of the eyes. */
	private static AABB zombie(Vec3 eyes) {
		return new AABB(-0.3, -1.62, -4.3, 0.3, 0.33, -3.7).move(eyes);
	}

	private static void aBeingInFront() {
		Area area = WorldOnScreen.project(zombie(Vec3.ZERO), Vec3.ZERO, CAMERA, WIDTH, HEIGHT);
		check(area != null && !area.cut() && area.within(WIDTH, HEIGHT), "a being in front is seen whole");
		near(area.left(), WIDTH / 2 - 0.3 / 3.7 * BLOCK, "its left edge");
		near(area.right(), WIDTH / 2 + 0.3 / 3.7 * BLOCK, "its right edge");
		near(area.top(), HEIGHT / 2 - 0.33 / 3.7 * BLOCK, "its head, y running down");
		near(area.bottom(), HEIGHT / 2 + 1.62 / 3.7 * BLOCK, "its feet");
		Spot spot = WorldOnScreen.project(new Vec3(1, 1, -4), Vec3.ZERO, CAMERA, WIDTH, HEIGHT);
		near(spot.x(), WIDTH / 2 + BLOCK / 4, "a point's x");
		near(spot.y(), HEIGHT / 2 - BLOCK / 4, "a point's y");
	}

	private static void farFromTheMiddleOfTheWorld() {
		Vec3 eyes = new Vec3(29_999_900.3, 64.62, -29_999_900.7);
		Area here = WorldOnScreen.project(zombie(Vec3.ZERO), Vec3.ZERO, CAMERA, WIDTH, HEIGHT);
		Area there = WorldOnScreen.project(zombie(eyes), eyes, CAMERA, WIDTH, HEIGHT);
		near(there.left(), here.left(), "the same left edge at the end of the world");
		near(there.bottom(), here.bottom(), "the same feet at the end of the world");
	}

	private static void behindTheCamera() {
		check(WorldOnScreen.project(zombie(new Vec3(0, 0, 8)), Vec3.ZERO, CAMERA, WIDTH, HEIGHT) == null,
				"a being behind the camera has no place on the screen");
		check(WorldOnScreen.project(new Vec3(0, 0, 1), Vec3.ZERO, CAMERA, WIDTH, HEIGHT) == null,
				"nor has a point behind it");
	}

	/** A floor that runs from in front of the camera to behind it. */
	private static void halfBehindTheCamera() {
		Area area = WorldOnScreen.project(new AABB(-1, -2, -4, 1, -1, 4), Vec3.ZERO, CAMERA, WIDTH, HEIGHT);
		check(area != null && area.cut(), "a box around the camera is told to be cut");
		near(area.top(), HEIGHT / 2 + BLOCK / 4, "its far edge stays where it is seen");
		check(area.bottom() > HEIGHT * 4 && area.left() < 0 && area.right() > WIDTH, "its near part reaches out of the picture");
	}

	private static void besideThePicture() {
		Area area = WorldOnScreen.project(zombie(new Vec3(9, 0, 0)), Vec3.ZERO, CAMERA, WIDTH, HEIGHT);
		check(area != null && !area.within(WIDTH, HEIGHT), "a being far to the right is in front, outside the picture");
	}

	private static void near(double is, double expected, String what) {
		check(Math.abs(is - expected) < 0.01, what + ": " + is + ", not " + expected);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
