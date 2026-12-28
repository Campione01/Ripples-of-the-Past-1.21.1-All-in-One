package rotp.core.client.input;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.api.skillbar.SelectionWheelRing.Entry;
import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.client.input.controlscheme.ExtraRowRules;
import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.input.controlscheme.WheelRingRules.Band;
import rotp.core.client.input.controlscheme.WheelRingSelection;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * An add-on's ring of the ability wheel (SelectionWheelRings): the pointer picks a place by distance and angle and never the
 * extra row's arc, the wheel holds on to the entry and not to the place, the scroll runs on from the abilities, and the ring
 * takes its keys and the release before the bar does. Run by SkillBarExtraRowSmokeTest.
 */
public final class WheelRingSmokeTest {
	private static final ResourceLocation ICON = ResourceLocation.withDefaultNamespace("textures/item/clock_00.png");
	private static final Band[] BANDS = { WheelRingRules.CLASSIC, WheelRingRules.R775 };
	private static int checks;

	private WheelRingSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Wheel ring smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		verifyPlaces();
		verifyPlacesBesideTheArc();
		verifySelection();
		verifyScroll();
		verifyWiring();
	}

	private static Entry entry(String name) {
		return Entry.of(ResourceLocation.fromNamespaceAndPath("test", name), ICON, Component.literal(name));
	}

	private static SelectionWheelRing ring(Entry... places) {
		return new SelectionWheelRing(List.of(places), entry -> {});
	}

	private static void verifyPlaces() {
		for (Band band : BANDS) {
			for (int places = 1; places <= SelectionWheelRing.MAX_PLACES; places++) {
				for (int rowSlots = 0; rowSlots <= SkillBarExtraRow.MAX_SLOTS; rowSlots++) {
					for (int place = 0; place < places; place++) {
						double[] at = WheelRingRules.placePoint(place, places, rowSlots, band, band.icons());
						require(WheelRingRules.placeAt(at[0], at[1], places, rowSlots, band) == place,
								"the pointer on an icon is on its place: " + place + " of " + places + ", row " + rowSlots + ", " + band);
					}
				}
			}
			require(WheelRingRules.placeAt(0, 1 - band.reach(), 8, 0, band) == -1, "nearer the centre the pointer is the abilities'");
			require(WheelRingRules.placeAt(0, -400, 8, 0, band) >= 0, "far out the pointer still has the ring");
		}
		require(WheelRingRules.overHub(3, 3, WheelRingRules.R775) && !WheelRingRules.overHub(0, 0, WheelRingRules.CLASSIC),
				"only the R775 look has a middle that picks nothing");
		for (Band band : BANDS) {
			for (int places = 3; places <= SelectionWheelRing.MAX_PLACES; places++) {
				for (int rowSlots = 0; rowSlots <= SkillBarExtraRow.MAX_SLOTS; rowSlots++) {
					double[] first = WheelRingRules.placePoint(0, places, rowSlots, band, 100);
					double[] second = WheelRingRules.placePoint(1, places, rowSlots, band, 100);
					double[] last = WheelRingRules.placePoint(places - 1, places, rowSlots, band, 100);
					String where = " of " + places + ", row " + rowSlots + ", " + band;
					require(Math.abs(first[0]) < 1.0E-6 && first[1] < 0, "the first place is straight up: " + Arrays.toString(first) + where);
					require(second[0] < 0 && last[0] > 0, "the second place is left of the top, the last right of it" + where);
					double covered = 0;
					for (int place = 0; place < places; place++) {
						covered += WheelRingRules.sector(place, places, rowSlots, band).width();
					}
					require(Math.abs(covered + rowSlots * WheelExtraRowRules.SLOT_SPAN + (rowSlots > 0 ? 2 * band.arcAir() : 0) - 2 * Math.PI) < 1.0E-6,
							"the places take all that the extra row's arc leaves" + where);
				}
			}
		}
		require(WheelRingRules.abilitySector(0, 8).start() + WheelRingRules.abilitySector(0, 8).width() == 2 * Math.PI,
				"the first ability still ends at the top");
	}

	private static void verifyPlacesBesideTheArc() {
		for (Band band : BANDS) {
			for (int rowSlots = 1; rowSlots <= SkillBarExtraRow.MAX_SLOTS; rowSlots++) {
				for (int step = 0; step < 720; step++) {
					double angle = (step + 0.5) * Math.PI / 360;
					double x = Math.sin(angle) * band.icons();
					double y = -Math.cos(angle) * band.icons();
					boolean onArc = WheelExtraRowRules.slotAt(x, y, rowSlots, band.reach()) >= 0;
					require(WheelRingRules.placeAt(x, y, 8, rowSlots, band) >= 0 != onArc,
							"round the wheel the pointer is on the ring or on the extra row's arc, never on both or neither: " + angle);
				}
			}
		}
	}

	private static void verifySelection() {
		SelectionWheelRing ring = ring(entry("a"), Entry.empty(null), entry("b"));
		WheelRingSelection selection = new WheelRingSelection();
		selection.update(ring, false, 2);
		require(selection.place() == 2 && selection.id().getPath().equals("b"), "the pointer on a place has its entry");
		selection.update(ring(entry("b"), entry("a")), true, -1);
		require(selection.place() == 0 && selection.id().getPath().equals("b"), "a resting pointer follows the entry that moved");
		selection.update(ring(entry("a"), entry("c")), true, -1);
		require(selection.place() == -1 && selection.id() == null, "an entry that went is let go, not replaced by another");
		selection.pointAt(ring, 1);
		require(selection.place() == 1 && selection.id() == null, "an empty place has the pointer but no entry");
		selection.update(ring(entry("a"), entry("c")), true, -1);
		require(selection.place() == -1, "an entry that came under a resting pointer is not picked for the player");
		selection.pointAt(ring, 0);
		selection.update(null, true, -1);
		require(selection.place() == -1, "no ring, no place");
	}

	private static void verifyScroll() {
		SelectionWheelRing ring = ring(entry("a"), Entry.empty(null), entry("b").withLockedReason(Component.literal("locked")), entry("c"),
				entry("d").withTimeLeft(-0.2F));
		boolean[] stops = WheelRingRules.scrollStops(new boolean[] { true, false, true }, 2, ring);
		List<Integer> round = new ArrayList<>();
		for (int at = 0, step = 0; step < 6; step++) {
			at = ExtraRowRules.cycle(at, stops, 0, false);
			round.add(at);
		}
		require(round.equals(Arrays.asList(2, 3, 4, 5, 8, 0)),
				"the scroll goes through the abilities, the extra row and the entries that can be picked, and round: " + round);
	}

	private static void verifyWiring() {
		String input = SkillBarExtraRowSmokeTest.compact(SkillBarExtraRowSmokeTest.source("client/input/InputHandler.java"));
		String press = SkillBarExtraRowSmokeTest.between(input, "caseInputConstants.PRESS->{", "caseInputConstants.RELEASE->{");
		require(press.indexOf("WheelRingControls.onPress(") >= 0
				&& press.indexOf("WheelRingControls.onPress(") < press.indexOf("ExtraRowControls.onPress("),
				"a key the ring has is not the bar's as well");
		String release = SkillBarExtraRowSmokeTest.between(input, "publicvoidcheckStopHotbarSelection(", "privatevoiduseSelectedHotbarAbility(");
		require(release.contains("&&wheel.letGoOnRing()){releaseToUse=false;}")
				&& release.indexOf("letGoOnRing()") < release.indexOf("commitHoveredSelection()"),
				"the release over the ring takes its entry and uses no ability");
		for (String file : List.of("SelectionWheelRing.java", "SelectionWheelRingProvider.java", "SelectionWheelRings.java")) {
			String text = SkillBarExtraRowSmokeTest.source("api/skillbar/" + file);
			require(!text.contains("net.minecraft.client") && !text.contains("rotp.core.client") && !text.contains("@OnlyIn"),
					file + " stays loadable on a server");
		}
	}

	private static void require(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
