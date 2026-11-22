package rotp.core.api.temporal;

import java.util.List;

import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Settings;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;

public final class TemporalSuspensionSmokeTest {
	private static final Settings DEFAULTS = new Settings(2, 7, List.of(100, 60), List.of(30, 30));

	private TemporalSuspensionSmokeTest() {}

	public static void main(String[] args) {
		openingAndActionRouting();
		twoSuspensionsPreserveDurationAndCount();
		bothWindowsHaveExclusiveDeadlines();
		cooldownSurchargeIsFlatAndOnlySettlesOnce();
	}

	private static void openingAndActionRouting() {
		TemporalSuspension session = new TemporalSuspension(DEFAULTS, 40);
		Snapshot opening = session.snapshot(46, 80);
		expect(opening.phase() == Phase.OPENING && opening.openerTotalTicks() == 7
				&& opening.openerTicksRemaining() == 1 && opening.serverGameTick() == 46,
				"D01 opening runs for the configured server ticks");
		expect(opening.normalAction() == Action.FINAL_CANCEL && !opening.isOpeningLocked(opening.normalAction())
				&& opening.variationAction() == Action.TEMP_CANCEL && opening.isOpeningLocked(opening.variationAction())
				&& !session.canSuspend(46) && !session.suspend(46, 6, 80),
				"The opener locks Variation's Temporary Cancel while the original Cancel stays available");
		expect(opening.revision() == session.snapshot(46, 80).revision(), "Rejected input leaves the revision alone");
		Snapshot active = session.snapshot(47, 79);
		expect(active.phase() == Phase.ACTIVE && active.normalAction() == Action.FINAL_CANCEL
				&& active.variationAction() == Action.TEMP_CANCEL && session.canSuspend(47),
				"The opener unlocks Temporary Cancel on Variation");
		expect(session.suspend(47, 7, 79), "D03 first fresh Temporary Cancel is admitted");
		Snapshot held = session.snapshot(47, 0);
		expect(held.normalAction() == Action.SWIFT && held.variationAction() == Action.FINAL_CANCEL,
				"D02 Variation selects Final Cancel on the suspended slot");
	}

	private static void twoSuspensionsPreserveDurationAndCount() {
		Settings settings = new Settings(2, 0, List.of(21, 12), List.of(7, 11));
		TemporalSuspension session = new TemporalSuspension(settings, 60);
		Snapshot initial = session.snapshot(60, 90);
		expect(session.suspend(75, 15, 75), "First suspension is accepted");
		Snapshot first = session.snapshot(75, 0);
		expect(first.phase() == Phase.SUSPENDED && first.suspensionsUsed() == 1 && first.maxSuspensions() == 2
				&& first.holdWindowTotalTicks() == 21 && first.holdTicksRemaining() == 21
				&& first.storedDurationTicks() == 75 && first.activeDurationTicksRemaining() == 0,
				"Suspension exposes the first custom hold window and exact remaining budget");
		expect(first.sessionId() == initial.sessionId() && first.revision() > initial.revision(),
				"Suspension advances revision within the same session");
		expect(!session.suspend(76, 19, 11) && session.usedTicks() == 15
				&& session.storedDurationTicks() == 75 && session.surchargeTicks() == 7,
				"Repeated Temp Cancel cannot overwrite the stored duration or count cost twice");
		Snapshot elapsed = session.snapshot(95, 0);
		expect(elapsed.holdTicksRemaining() == 1 && elapsed.storedDurationTicks() == 75,
				"Waiting spends the hold window without spending active duration");
		expect(session.resume(95) && !session.resume(95), "Swift resumes once from a live hold");
		Snapshot swift = session.snapshot(95, 75);
		expect(swift.phase() == Phase.ACTIVE && swift.activeDurationTicksRemaining() == 75
				&& swift.segmentOrdinal() == first.segmentOrdinal() + 1 && swift.revision() > first.revision()
				&& swift.sessionId() == first.sessionId() && swift.openerTicksRemaining() == 0
				&& swift.normalAction() == Action.FINAL_CANCEL && swift.variationAction() == Action.TEMP_CANCEL
				&& swift.suspensionsUsed() == 1,
				"Swift keeps the session and budget, advances the segment, and skips the opener");
		expect(session.suspend(117, 22, 53), "The second suspension is accepted");
		Snapshot second = session.snapshot(117, 0);
		expect(second.suspensionsUsed() == 2 && second.holdTicksRemaining() == 12
				&& second.storedDurationTicks() == 53 && session.usedTicks() == 37 && session.surchargeTicks() == 18,
				"The second custom window and surcharge apply without resetting prior segment use");
		expect(session.resume(128), "The final valid tick of the second hold still allows Swift");
		Snapshot exhausted = session.snapshot(128, 53);
		expect(exhausted.normalAction() == Action.FINAL_CANCEL && exhausted.variationAction() == Action.FINAL_CANCEL
				&& !session.canSuspend(128)
				&& !session.suspend(128, 0, 53), "After the limit the only action is original Cancel");
		expect(session.beginEnding() && session.phase(128) == Phase.ENDING && !session.canResume(128),
				"Original Cancel can enter its ending tail exactly once");
		expect(session.finish(13) && session.usedTicks() == 50 && session.phase(130) == Phase.IDLE
				&& !session.finish(13) && session.usedTicks() == 50 && !session.resume(130),
				"Settlement adds the final segment once and makes the session terminal");
	}

	private static void bothWindowsHaveExclusiveDeadlines() {
		for (int count = 1; count <= 2; count++) {
			for (boolean tickFirst : List.of(false, true)) {
				for (int offset = -1; offset <= 1; offset++) {
					TemporalSuspension session = new TemporalSuspension(DEFAULTS, 0);
					long heldAt = 20;
					expect(session.suspend(heldAt, 20, 70), "Prepare the first hold");
					if (count == 2) {
						expect(session.resume(heldAt + 99), "Prepare the second segment at deadline minus one");
						heldAt += 121;
						expect(session.suspend(heldAt, 22, 48), "Prepare the second hold");
					}
					long now = heldAt + (count == 1 ? 100 : 60) + offset;
					if (tickFirst && session.expired(now)) {
						expect(session.finish(0), "An expired hold may be settled before input");
					}
					expect(session.canResume(now) == (offset < 0) && session.resume(now) == (offset < 0),
							"Swift deadline: hold " + count + ", offset " + offset + ", tick first " + tickFirst);
					if (!tickFirst && offset >= 0) {
						expect(session.expired(now) && session.finish(0), "Deadlines still settle after refused Swift");
					}
				}
			}
		}
	}

	private static void cooldownSurchargeIsFlatAndOnlySettlesOnce() {
		TemporalSuspension disabled = new TemporalSuspension(new Settings(0, 0, List.of(), List.of()), 0);
		expect(!disabled.canSuspend(10) && disabled.snapshot(10, 40).normalAction() == Action.FINAL_CANCEL,
				"Max zero uses original Cancel without a suspension");
		expect(disabled.finish(50) && disabled.surchargeTicks() == 0, "Legacy settlement carries no surcharge");
		for (int i = 0; i <= 2; i++) {
			expect(TemporalSuspension.settledCooldown(150, i * 30, true) == 150 + i * 30,
					"Flat base-cooldown surcharge for " + i + " suspensions");
			expect(TemporalSuspension.settledCooldown(50, i * 30, true) == 50 + i * 30,
					"Already-tuned cooldown adds the same real-time surcharge");
			expect(TemporalSuspension.settledCooldown(0, i * 30, false) == 0,
					"Creative and cooldown-off settlement carries no surcharge");
		}
	}

	private static void expect(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
