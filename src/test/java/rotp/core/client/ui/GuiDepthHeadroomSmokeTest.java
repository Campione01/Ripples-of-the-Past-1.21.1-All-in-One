package rotp.core.client.ui;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import rotp.core.client.itemrender.standdisc.StandDiscRenderer;

public final class GuiDepthHeadroomSmokeTest {
	/** Room the top HUD layer must keep above its base, whatever the layer count. */
	private static final float REQUIRED_TOP_ROOM = 10_000.0F;
	/** Layers counted in the owner's pack (25 vanilla, 189 modded registrations). */
	private static final int OWNER_PACK_LAYERS = 214;
	/** {@code Font.SHADOW_OFFSET}: the smallest depth step the vanilla GUI relies on. */
	private static final float FONT_SHADOW_OFFSET = 0.03F;
	private static int checks;

	private GuiDepthHeadroomSmokeTest() {}

	public static void main(String[] args) throws Exception {
		verifyOwnerPack();
		verifyEveryCount();
		verifyNothingMoves();
		verifyPrecision();
		verifyWiring(Path.of(""));
		System.out.println("GUI depth headroom smoke test passed (" + checks + " checks).");
	}

	/** NeoForge 21.1.197-21.1.257 {@code ClientHooks.getGuiFarPlane()}, read from its bytecode. */
	private static float neoForgeFarPlane(int layeredScreens, int hudLayers, boolean level) {
		float depth = 10_000.0F * (1 + layeredScreens);
		if (level) {
			depth = Math.max(depth, 200.0F * hudLayers);
		}
		return 11_000.0F + depth;
	}

	private static void verifyOwnerPack() {
		float neoForge = neoForgeFarPlane(0, OWNER_PACK_LAYERS, true);
		check(neoForge == 53_800.0F, "NeoForge's far plane for 214 layers is 53800, got " + neoForge);
		check(GuiDepthHeadroom.roomAboveLayer(neoForge, OWNER_PACK_LAYERS - 1) == 200.0F,
				"without headroom the top of 214 layers keeps 200");
		float far = GuiDepthHeadroom.farPlane(neoForge);
		float room = GuiDepthHeadroom.roomAboveLayer(far, OWNER_PACK_LAYERS - 1);
		check(room >= REQUIRED_TOP_ROOM, "the top of " + OWNER_PACK_LAYERS + " layers keeps " + room
				+ " above its base, needs " + REQUIRED_TOP_ROOM);
	}

	private static void verifyEveryCount() {
		for (int screens = 0; screens <= 3; screens++) {
			for (int layers = 0; layers <= 1000; layers++) {
				for (boolean level : new boolean[] {false, true}) {
					float neoForge = neoForgeFarPlane(screens, layers, level);
					float far = GuiDepthHeadroom.farPlane(neoForge);
					check(far >= neoForge, "the far plane shrank: " + neoForge + " -> " + far);
					if (level && layers > 0) {
						float room = GuiDepthHeadroom.roomAboveLayer(far, layers - 1);
						check(room >= REQUIRED_TOP_ROOM,
								"the top of " + layers + " layers keeps " + room + ", needs " + REQUIRED_TOP_ROOM);
					}
				}
			}
		}
	}

	/** Everything visible under NeoForge's far plane stays visible, at the same depth order. */
	private static void verifyNothingMoves() {
		for (int layers : new int[] {0, 25, 57, 214, 500}) {
			float neoForge = neoForgeFarPlane(0, layers, layers > 0);
			float far = GuiDepthHeadroom.farPlane(neoForge);
			check(GuiDepthHeadroom.topVisibleZ(far) >= GuiDepthHeadroom.topVisibleZ(neoForge),
					"the visible top came down at " + layers + " layers");
			check(Math.abs(GuiDepthHeadroom.windowDepth(GuiDepthHeadroom.bottomVisibleZ(), neoForge) - 1.0) < 1.0E-9
					&& Math.abs(GuiDepthHeadroom.windowDepth(GuiDepthHeadroom.bottomVisibleZ(), far) - 1.0) < 1.0E-9,
					"the visible bottom moved at " + layers + " layers");
			float bottom = GuiDepthHeadroom.bottomVisibleZ();
			float top = GuiDepthHeadroom.topVisibleZ(neoForge);
			double previousOld = 2.0;
			double previousNew = 2.0;
			for (int step = 0; step <= 400; step++) {
				float z = bottom + (top - bottom) * step / 400.0F;
				double before = GuiDepthHeadroom.windowDepth(z, neoForge);
				double after = GuiDepthHeadroom.windowDepth(z, far);
				check(before >= -1.0E-9 && before <= 1.0 + 1.0E-9, "z " + z + " was not visible before");
				check(after >= -1.0E-9 && after <= 1.0 + 1.0E-9, "z " + z + " is clipped with the headroom");
				check(before < previousOld && after < previousNew, "depth order changed at z " + z);
				previousOld = before;
				previousNew = after;
			}
		}
	}

	private static void verifyPrecision() {
		float far = GuiDepthHeadroom.farPlane(neoForgeFarPlane(0, OWNER_PACK_LAYERS, true));
		double depthStep = (far - GuiDepthHeadroom.NEAR_PLANE) / (double) (1 << 24);
		check(depthStep <= FONT_SHADOW_OFFSET / 3.0, "24-bit depth step " + depthStep + " at 214 layers");
		check(Math.ulp(far) <= FONT_SHADOW_OFFSET / 3.0, "float spacing " + Math.ulp(far) + " at 214 layers");
		for (int layers = 0; layers <= 1000; layers++) {
			float neoForge = neoForgeFarPlane(0, layers, true);
			check(Math.ulp(GuiDepthHeadroom.farPlane(neoForge)) <= 2.0F * Math.ulp(neoForge),
					"the headroom costs more than one bit of precision at " + layers + " layers");
			double step = (GuiDepthHeadroom.farPlane(neoForge) - GuiDepthHeadroom.NEAR_PLANE) / (double) (1 << 24);
			check(StandDiscRenderer.ICON_OFFSET >= 3.0 * step,
					"a Stand disc covers its icon at " + layers + " layers, a depth step is " + step);
		}
	}

	private static void verifyWiring(Path projectDir) throws Exception {
		String config = Files.readString(projectDir.resolve("src/main/resources/jojo_ripples.mixins.json"),
				StandardCharsets.UTF_8);
		int client = config.indexOf("\"client\"");
		int entry = config.indexOf("\"client.gui.ClientHooksGuiDepthHeadroomMixin\"");
		check(client >= 0 && entry > client, "the headroom mixin must be registered in the client list");
		String mixin = Files.readString(projectDir.resolve(
				"src/main/java/rotp/core/mixin/client/gui/ClientHooksGuiDepthHeadroomMixin.java"),
				StandardCharsets.UTF_8).replaceAll("\\s+", "");
		check(mixin.contains("@Mixin(value=ClientHooks.class,remap=false)")
				&& mixin.contains("@ModifyReturnValue(method=\"getGuiFarPlane\",at=@At(\"RETURN\"),remap=false)")
				&& mixin.contains("floatextended=GuiDepthHeadroom.farPlane(farPlane);")
				&& mixin.contains("returnextended;"),
				"the mixin must return GuiDepthHeadroom.farPlane of NeoForge's far plane");
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
