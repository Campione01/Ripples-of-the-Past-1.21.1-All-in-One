package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.api.skillbar.SelectionWheelRing.Entry;
import rotp.core.api.skillbar.SelectionWheelRings;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The add-ons' rings of the ability wheel: the highest priority that answers gives the ring, a provider that fails is left
 * out, and only an entry the player can pick runs the add-on's callback.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SelectionWheelRingsGameTests {
	private static final ResourceLocation ICON = ResourceLocation.withDefaultNamespace("textures/item/clock_00.png");

	private SelectionWheelRingsGameTests() {}

	private static ResourceLocation id(String name) {
		return JojoMod.resLoc("gametest_wheel_ring_" + name);
	}

	private static Entry entry(String name) {
		return Entry.of(id(name), ICON, Component.literal(name));
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theHighestPriorityThatAnswersGivesTheRing(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		SelectionWheelRing ring = new SelectionWheelRing(List.of(entry("a")), picked -> {});
		SelectionWheelRings.register(id("low"), 5, (asked, power) -> ring);
		SelectionWheelRings.register(id("silent"), 7, (asked, power) -> null);
		SelectionWheelRings.register(id("failing"), 9, (asked, power) -> {
			throw new IllegalStateException("gametest: a provider that fails");
		});
		try {
			SelectionWheelRings.Active active = SelectionWheelRings.resolve(player, null);
			helper.assertTrue(active != null && active.owner().equals(id("low")) && active.ring() == ring,
					"a provider that fails or has nothing to show leaves the wheel to the next: " + active);
			helper.assertTrue(SelectionWheelRings.resolve(null, null) == null, "no player, no ring");
			helper.assertTrue(SelectionWheelRings.pointedAt() == null, "without an open wheel nothing on a ring is pointed at");
		}
		finally {
			SelectionWheelRings.unregister(id("low"));
			SelectionWheelRings.unregister(id("silent"));
			SelectionWheelRings.unregister(id("failing"));
		}
		helper.assertTrue(!SelectionWheelRings.registeredOwners().contains(id("low")), "the test's provider is gone again");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void onlyAnEntryThatCanBePickedIsTaken(GameTestHelper helper) {
		List<ResourceLocation> taken = new ArrayList<>();
		SelectionWheelRings.Active active = new SelectionWheelRings.Active(id("owner"), new SelectionWheelRing(List.of(
				entry("free").withNumber(1),
				entry("locked").withNumber(2).withLockedReason(Component.literal("why")),
				entry("late").withTimeLeft(-0.5F),
				entry("running").withTimeLeft(0.5F),
				Entry.empty(null).withNumber(3)), picked -> taken.add(picked.id())));
		helper.assertTrue(SelectionWheelRings.pick(active, id("free")) && SelectionWheelRings.pick(active, id("running"))
				&& taken.equals(List.of(id("free"), id("running"))), "a free entry runs the callback with itself: " + taken);
		helper.assertTrue(!SelectionWheelRings.pick(active, id("locked")) && !SelectionWheelRings.pick(active, id("late"))
				&& !SelectionWheelRings.pick(active, id("gone")) && !SelectionWheelRings.pick(active, null) && taken.size() == 2,
				"a locked, expired, missing or empty one runs nothing: " + taken);
		helper.assertTrue(active.ring().placeOfNumber(3) == 4 && active.ring().placeOfNumber(4) == -1,
				"an empty place keeps its number");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRingWithTwoEntriesOfOneNameOrNumberIsRefused(GameTestHelper helper) {
		for (List<Entry> places : List.of(List.<Entry>of(), List.of(entry("a"), entry("a")),
				List.of(entry("a").withNumber(1), entry("b").withNumber(1)))) {
			boolean refused = false;
			try {
				new SelectionWheelRing(places, picked -> {});
			}
			catch (IllegalArgumentException expected) {
				refused = true;
			}
			helper.assertTrue(refused, "the ring was taken with " + places);
		}
		helper.succeed();
	}
}
