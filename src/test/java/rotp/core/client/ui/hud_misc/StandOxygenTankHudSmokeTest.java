package rotp.core.client.ui.hud_misc;

import java.util.List;
import java.util.OptionalInt;

import rotp.core.api.stand.StandOxygenTanks;
import rotp.core.client.ui.hud_misc.StandOxygenTankHudLayout.Bubble;

import net.minecraft.resources.ResourceLocation;

/**
 * The oxygen reserve's row off screen: when it shows, that it sits right above the vanilla air row (and goes up with the
 * vehicle hearts as that row does), that it counts and bursts its ten bubbles as vanilla counts its own, that its bubble
 * keeps the vanilla bubble's light and shade in the registered colour, and the registry of Stand types with a reserve.
 * How it looks in the game can only be seen there.
 */
public final class StandOxygenTankHudSmokeTest {
	private static final int W = 427;
	private static final int H = 240;
	// the vanilla bubble's pixels
	private static final int BLUE = 0xFF0094FF;
	private static final int LIGHT_BLUE = 0xFF56B8FF;
	private static final int PALE_BLUE = 0xFFD1EBFF;
	private static final int OUTLINE = 0xFF000000;

	private StandOxygenTankHudSmokeTest() {}

	public static void main(String[] args) {
		check(!StandOxygenTankHudLayout.shows(false, true, 100, 300, 100, 300), "no reserve, no row");
		check(!StandOxygenTankHudLayout.shows(true, true, 100, 300, 0, 0), "a reserve of size 0 has no row");
		check(StandOxygenTankHudLayout.shows(true, true, 300, 300, 300, 300), "under water the row shows, all full");
		check(StandOxygenTankHudLayout.shows(true, false, 299, 300, 300, 300), "out of the water short of air it shows");
		check(StandOxygenTankHudLayout.shows(true, false, 300, 300, 299, 300), "out of the water while it refills it shows");
		check(!StandOxygenTankHudLayout.shows(true, false, 300, 300, 300, 300), "dry, air and reserve full: no row");

		// the vanilla air row of a player with no vehicle stands at the right column's height 49 (health 39 + food 10)
		int vanillaRowY = H - 49;
		List<Bubble> full = StandOxygenTankHudLayout.bubbles(W, H, 49 + 10, 300, 300);
		check(full.size() == 10 && full.stream().noneMatch(Bubble::bursting), "a full reserve is ten whole bubbles: " + full);
		for (int i = 0; i < full.size(); i++) {
			Bubble bubble = full.get(i);
			check(bubble.x() == W / 2 + 91 - i * 8 - 9 && bubble.y() == vanillaRowY - 10,
					"bubble " + i + " must sit right above the vanilla air bubble " + i + ": " + bubble);
		}
		// a vehicle's two rows of hearts push the vanilla air row up 20, and the reserve with it
		check(StandOxygenTankHudLayout.bubbles(W, H, 49 + 20 + 10, 300, 300).getFirst().y() == vanillaRowY - 20 - 10,
				"vehicle hearts must push the reserve up as they push the air");
		check(StandOxygenTankHudLayout.bubbles(W, H, 59, 0, 300).isEmpty(), "an empty reserve draws nothing, no frame");
		check(StandOxygenTankHudLayout.bubbles(W, H, 59, 300, 0).isEmpty(), "no size, nothing");
		for (int tank = 0; tank <= 300; tank++) {
			int wholeVanilla = (int) Math.ceil((tank - 2) * 10.0D / 300);
			int burstingVanilla = (int) Math.ceil(tank * 10.0D / 300) - wholeVanilla;
			List<Bubble> row = StandOxygenTankHudLayout.bubbles(W, H, 59, tank, 300);
			long bursting = row.stream().filter(Bubble::bursting).count();
			check(row.size() == wholeVanilla + burstingVanilla && bursting == burstingVanilla
					&& (bursting == 0 || row.getLast().bursting()),
					"at " + tank + " the reserve must count and burst as vanilla's air: " + row);
		}

		int gold = StandOxygenTanks.THE_WORLD_GOLD;
		check(near(StandOxygenTankHudLayout.recolor(BLUE, gold), 0xFFFFD800), "the bubble's blue becomes The World's gold");
		check(near(StandOxygenTankHudLayout.recolor(LIGHT_BLUE, gold), 0xFFFFE556), "its light blue a light gold");
		check(near(StandOxygenTankHudLayout.recolor(PALE_BLUE, gold), 0xFFFFF8D1), "its highlight a pale gold");
		check(StandOxygenTankHudLayout.recolor(OUTLINE, gold) == OUTLINE, "the black outline stays");
		check(StandOxygenTankHudLayout.recolor(BLUE & 0x00FFFFFF, gold) >>> 24 == 0, "a clear pixel stays clear");
		for (int pixel : new int[] { BLUE, LIGHT_BLUE, PALE_BLUE, OUTLINE }) {
			for (int theme : new int[] { gold, 0xFFF44F, 0x7F3FBF, 0x20E0A0 }) {
				int out = StandOxygenTankHudLayout.recolor(pixel, theme);
				check(Math.abs(lightness(out) - lightness(pixel)) <= 1, "the light and shade of "
						+ Integer.toHexString(pixel) + " must stay in " + Integer.toHexString(theme) + ": " + Integer.toHexString(out));
			}
		}

		ResourceLocation probe = ResourceLocation.fromNamespaceAndPath("rotp_smoke", "tank_stand");
		check(!StandOxygenTanks.has(probe) && StandOxygenTanks.bubbleColor(probe).isEmpty(), "an unregistered type has none");
		StandOxygenTanks.register(probe, 0xAAF44F11);
		check(StandOxygenTanks.has(probe) && StandOxygenTanks.bubbleColor(probe).equals(OptionalInt.of(0xF44F11)),
				"a registered type has its colour, alpha left out");
		StandOxygenTanks.register(probe, 0x101010);
		check(StandOxygenTanks.bubbleColor(probe).equals(OptionalInt.of(0x101010)), "registering again replaces the colour");
		check(StandOxygenTanks.unregister(probe) && !StandOxygenTanks.has(probe) && !StandOxygenTanks.unregister(probe),
				"unregistering takes it away once");
		check(!StandOxygenTanks.has(null), "no id, no reserve");
		System.out.println("StandOxygenTankHudSmokeTest passed");
	}

	// within 1 a channel, alpha equal
	private static boolean near(int argb, int expected) {
		for (int shift = 0; shift <= 16; shift += 8) {
			if (Math.abs(((argb >> shift) & 0xFF) - ((expected >> shift) & 0xFF)) > 1) {
				return false;
			}
		}
		return argb >>> 24 == expected >>> 24;
	}

	// HSL lightness out of 255
	private static int lightness(int argb) {
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		return Math.round((Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 2.0F);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
