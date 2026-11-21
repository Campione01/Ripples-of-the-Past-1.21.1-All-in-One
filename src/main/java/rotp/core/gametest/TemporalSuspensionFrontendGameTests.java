package rotp.core.gametest;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import rotp.core.api.temporal.TemporalSuspensionInput.SlotIcons;
import rotp.core.client.shader.FrozenViewCover;
import rotp.core.client.ui.hud_power.TemporalSlotProgress;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R773 TS-SUSPEND frontend: the slot's opener fill and hold border, the frozen still's cover, and the art they name. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TemporalSuspensionFrontendGameTests {
	private TemporalSuspensionFrontendGameTests() {}

	@GameTest(template = "empty")
	public static void theOpenerFillsAndTheHoldBorderDrainsFromTheServersTicks(GameTestHelper helper) {
		check(TemporalSlotProgress.openerShare(0, 35) == 0.0F, "no opener played at its start");
		check(TemporalSlotProgress.openerShare(35, 35) == 1.0F, "the opener is full at its last tick");
		check(Math.abs(TemporalSlotProgress.openerShare(14, 35) - 0.4F) < 1e-6F, "14 of 35 opener ticks fill 0.4");
		check(TemporalSlotProgress.openerShare(5, 0) == 1.0F, "no opener total counts as played");
		check(TemporalSlotProgress.holdShare(100, 100) == 1.0F, "a fresh hold is whole");
		check(Math.abs(TemporalSlotProgress.holdShare(25, 100) - 0.25F) < 1e-6F, "25 of 100 hold ticks leave a quarter");
		check(TemporalSlotProgress.holdShare(-3, 60) == 0.0F && TemporalSlotProgress.holdShare(5, 0) == 0.0F,
				"a spent or missing hold is gone");

		// a 20 pixel slot, a 2 pixel border: 80 pixels of border at 1, clockwise from the top middle
		check(length(TemporalSlotProgress.drainBorder(1.0F, 0, 0, 20, 2)) == 80, "the whole border at a full hold");
		check(TemporalSlotProgress.drainBorder(0.0F, 0, 0, 20, 2).isEmpty(), "no border at a spent hold");
		List<int[]> eighth = TemporalSlotProgress.drainBorder(0.125F, 0, 0, 20, 2);
		check(eighth.size() == 1 && same(eighth.get(0), 10, 0, 20, 2), "an eighth is the top's right half");
		List<int[]> half = TemporalSlotProgress.drainBorder(0.5F, 0, 0, 20, 2);
		check(half.size() == 3 && same(half.get(1), 18, 0, 20, 20) && same(half.get(2), 10, 18, 20, 20),
				"a half runs down the right side to the bottom middle");
		List<int[]> most = TemporalSlotProgress.drainBorder(0.95F, 4, 6, 20, 2);
		check(most.size() == 5 && same(most.get(4), 4, 6, 10, 8), "the last of the border is the top's left half, short of the middle");
		check(length(most) == TemporalSlotProgress.drainLength(0.95F, 20), "the border drawn is the share left");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void theFrozenStillCoversAnyScreenWithoutBars(GameTestHelper helper) {
		check(same(FrozenViewCover.scale(1920, 1080, 1920, 1080), 1.0F, 1.0F), "the same screen shows the whole still");
		// a narrower window: the still's sides are cut, its height kept
		float[] narrow = FrozenViewCover.scale(1080, 1080, 1920, 1080);
		check(same(narrow, 1080F / 1920F, 1.0F), "a square window shows the still's middle 9/16 across");
		// a wider window: its top and bottom are cut, its width kept
		float[] wide = FrozenViewCover.scale(2560, 1080, 1920, 1080);
		check(same(wide, 1.0F, (1920F / 1080F) / (2560F / 1080F)), "a wider window shows the still's middle 3/4 down");
		for (int[] size : new int[][] { { 800, 600 }, { 600, 800 }, { 1, 4000 }, { 0, 0 } }) {
			float[] scale = FrozenViewCover.scale(size[0], size[1], 1920, 1080);
			check(scale[0] > 0 && scale[0] <= 1 && scale[1] > 0 && scale[1] <= 1 && (scale[0] == 1 || scale[1] == 1),
					"the still always reaches two edges and never leaves a bar, at " + size[0] + "x" + size[1]);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void theSlotArtAndTheStillShaderAreShipped(GameTestHelper helper) {
		SlotIcons icons = SlotIcons.TIME_STOP;
		for (ResourceLocation id : List.of(icons.temporaryCancel(), icons.temporaryCancelLocked(), icons.swift())) {
			String path = "/assets/" + id.getNamespace() + "/textures/ability/" + id.getPath() + ".png";
			check(pngSize(path) == 32 * 65536 + 32, path + " is a 32x32 icon");
		}
		check(!icons.temporaryCancel().equals(icons.temporaryCancelLocked()), "the locked Temporary Cancel has art of its own");
		String program = text("/assets/jojo_ripples/shaders/core/frozen_view.json");
		check(program.contains("\"StillSampler\"") && program.contains("\"UvScale\"")
				&& program.contains("jojo_ripples:frozen_view"), "the still's program names its own shaders, sampler and scale");
		String fragment = text("/assets/jojo_ripples/shaders/core/frozen_view.fsh");
		check(fragment.contains("UvScale") && fragment.contains("0.299"), "the still is drawn cropped and in greyscale");
		helper.succeed();
	}

	private static int length(List<int[]> parts) {
		int sum = 0;
		for (int[] part : parts) {
			sum += Math.max(part[2] - part[0], part[3] - part[1]);
		}
		return sum;
	}

	private static boolean same(int[] part, int x0, int y0, int x1, int y1) {
		return part[0] == x0 && part[1] == y0 && part[2] == x1 && part[3] == y1;
	}

	private static boolean same(float[] scale, float x, float y) {
		return Math.abs(scale[0] - x) < 1e-5F && Math.abs(scale[1] - y) < 1e-5F;
	}

	private static int pngSize(String path) {
		try (InputStream in = TemporalSuspensionFrontendGameTests.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new GameTestAssertException("missing " + path);
			}
			DataInputStream data = new DataInputStream(in);
			data.skipNBytes(16);
			return data.readInt() * 65536 + data.readInt();
		}
		catch (IOException e) {
			throw new GameTestAssertException("unreadable " + path + ": " + e);
		}
	}

	private static String text(String path) {
		try (InputStream in = TemporalSuspensionFrontendGameTests.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new GameTestAssertException("missing " + path);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new GameTestAssertException("unreadable " + path + ": " + e);
		}
	}

	private static void check(boolean condition, String what) {
		if (!condition) {
			throw new GameTestAssertException(what);
		}
	}
}
