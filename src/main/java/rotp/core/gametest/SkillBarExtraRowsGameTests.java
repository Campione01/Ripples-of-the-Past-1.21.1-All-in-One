package rotp.core.gametest;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.api.skillbar.SkillBarExtraRows;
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
 * R773 ADDENDUM-61 section 3: the add-ons' rows of the skill bar. A provider answers while its condition holds, the highest
 * priority wins (then the owner ID), one that fails is left out, and a slot is used only while it is usable.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SkillBarExtraRowsGameTests {
	private static final ResourceLocation ICON = ResourceLocation.withDefaultNamespace("textures/item/fire_charge.png");
	private static final String FORM_TAG = "jojo_gametest_skill_bar_form";

	private SkillBarExtraRowsGameTests() {}

	private static ResourceLocation owner(String name) {
		return JojoMod.resLoc("gametest_skill_bar_" + name);
	}

	private static SkillBarExtraRow row(String title, Runnable onPress) {
		return SkillBarExtraRow.of(Component.literal(title), new SkillBarExtraRow.Slot(ICON, Component.literal(title), 0.0F, true, onPress));
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRowShowsOnlyWhileItsConditionHolds(GameTestHelper helper) {
		ResourceLocation form = owner("form");
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		SkillBarExtraRow formRow = row("form", () -> {});
		SkillBarExtraRows.register(form, p -> p.getTags().contains(FORM_TAG) ? formRow : null);
		try {
			helper.assertTrue(SkillBarExtraRows.registeredOwners().contains(form), "the provider is registered");
			SkillBarExtraRows.Active before = SkillBarExtraRows.resolve(player);
			helper.assertTrue(before == null || !before.owner().equals(form), "no form, no row: " + before);
			player.addTag(FORM_TAG);
			SkillBarExtraRows.Active during = SkillBarExtraRows.resolve(player);
			helper.assertTrue(during != null && during.owner().equals(form) && during.row() == formRow,
					"the form gives its row: " + during);
			player.removeTag(FORM_TAG);
			SkillBarExtraRows.Active after = SkillBarExtraRows.resolve(player);
			helper.assertTrue(after == null || !after.owner().equals(form), "the form gone, its row goes: " + after);
			helper.assertTrue(SkillBarExtraRows.resolve(null) == null, "no player, no row");
		}
		finally {
			SkillBarExtraRows.unregister(form);
		}
		helper.assertTrue(!SkillBarExtraRows.registeredOwners().contains(form), "the test's provider is gone again");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theHighestPriorityAnswersAndAFailingProviderIsLeftOut(GameTestHelper helper) {
		ResourceLocation failing = owner("failing");
		ResourceLocation first = owner("a");
		ResourceLocation second = owner("b");
		ResourceLocation higher = owner("c");
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		SkillBarExtraRow rowA = row("a", () -> {});
		SkillBarExtraRow rowB = row("b", () -> {});
		SkillBarExtraRow rowC = row("c", () -> {});
		SkillBarExtraRows.register(second, 5, p -> rowB);
		SkillBarExtraRows.register(failing, 10, p -> {
			throw new IllegalStateException("gametest: a provider that fails");
		});
		SkillBarExtraRows.register(first, 5, p -> rowA);
		try {
			SkillBarExtraRows.Active active = SkillBarExtraRows.resolve(player);
			helper.assertTrue(active != null && active.owner().equals(first) && active.row() == rowA,
					"the failing provider is left out; of equal priorities the first owner ID answers: " + active);
			SkillBarExtraRows.register(higher, 7, p -> rowC);
			active = SkillBarExtraRows.resolve(player);
			helper.assertTrue(active != null && active.owner().equals(higher), "a higher priority answers first: " + active);
			boolean duplicate = false;
			try {
				SkillBarExtraRows.register(higher, p -> rowC);
			}
			catch (IllegalStateException expected) {
				duplicate = true;
			}
			helper.assertTrue(duplicate, "an owner registers once");
		}
		finally {
			SkillBarExtraRows.unregister(failing);
			SkillBarExtraRows.unregister(first);
			SkillBarExtraRows.unregister(second);
			SkillBarExtraRows.unregister(higher);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aPressUsesOnlyAUsableSlot(GameTestHelper helper) {
		AtomicInteger usable = new AtomicInteger();
		AtomicInteger unusable = new AtomicInteger();
		SkillBarExtraRow row = SkillBarExtraRow.of(Component.literal("form"),
				new SkillBarExtraRow.Slot(ICON, Component.literal("ignite"), 0.0F, true, usable::incrementAndGet),
				new SkillBarExtraRow.Slot(ICON, Component.literal("fireball"), 0.5F, false, unusable::incrementAndGet));
		SkillBarExtraRows.Active active = new SkillBarExtraRows.Active(owner("press"), row);
		helper.assertTrue(SkillBarExtraRows.press(active, 0) && usable.get() == 1, "a usable slot runs its callback");
		helper.assertTrue(!SkillBarExtraRows.press(active, 1) && unusable.get() == 0, "an unusable slot sends nothing");
		helper.assertTrue(!SkillBarExtraRows.press(active, 2) && !SkillBarExtraRows.press(active, -1), "no slot, no press");
		SkillBarExtraRows.Active broken = new SkillBarExtraRows.Active(owner("press_broken"), row("broken", () -> {
			throw new IllegalStateException("gametest: a callback that fails");
		}));
		helper.assertTrue(!SkillBarExtraRows.press(broken, 0), "a callback that fails is caught and counts as not used");
		helper.succeed();
	}

	/** The four slots a lent sword has while its power is in the blade, joined to the Stand's bar; the row of a form as it was. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void fourSlotsMayJoinTheStandsBar(GameTestHelper helper) {
		AtomicInteger presses = new AtomicInteger();
		SkillBarExtraRow.Slot goesOn = new SkillBarExtraRow.Slot(ICON, Component.literal("charge"), 0.0F, false, presses::incrementAndGet, 0.75F);
		SkillBarExtraRow.Slot stroke = new SkillBarExtraRow.Slot(ICON, Component.literal("stroke"), 0.0F, true, presses::incrementAndGet);
		SkillBarExtraRow joined = new SkillBarExtraRow(Component.literal("sword"), List.of(goesOn, stroke, stroke, stroke), true);
		SkillBarExtraRows.Active active = new SkillBarExtraRows.Active(owner("joined"), joined);
		helper.assertTrue(joined.joined() && joined.slots().size() == 4 && goesOn.timeLeft() == 0.75F, "four slots, joined, the first goes on");
		helper.assertTrue(!SkillBarExtraRows.press(active, 0) && presses.get() == 0, "a press on what goes on does nothing");
		helper.assertTrue(SkillBarExtraRows.press(active, 3) && presses.get() == 1, "the fourth slot is used like any other");
		helper.assertTrue(new SkillBarExtraRow.Slot(ICON, Component.literal("s"), 0.0F, true, () -> {}, 3.0F).timeLeft() == 1.0F
				&& new SkillBarExtraRow.Slot(ICON, Component.literal("s"), 0.0F, true, () -> {}, Float.NaN).timeLeft() == 0.0F,
				"the share of the time stays between 0 and 1");
		SkillBarExtraRow form = SkillBarExtraRow.of(Component.literal("form"), stroke, stroke);
		helper.assertTrue(!form.joined() && !new SkillBarExtraRow(Component.literal("form"), List.of(stroke)).joined() && stroke.timeLeft() == 0.0F,
				"a row that says nothing of it stays a row of its own, its slots do not go on");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRowHasOneToFourSlotsAndACooldownShare(GameTestHelper helper) {
		SkillBarExtraRow.Slot slot = new SkillBarExtraRow.Slot(ICON, Component.literal("s"), 0.25F, true, () -> {});
		boolean five = false;
		try {
			SkillBarExtraRow.of(Component.literal("form"), slot, slot, slot, slot, slot);
		}
		catch (IllegalArgumentException expected) {
			five = true;
		}
		boolean none = false;
		try {
			SkillBarExtraRow.of(Component.literal("form"));
		}
		catch (IllegalArgumentException expected) {
			none = true;
		}
		helper.assertTrue(five && none, "a row has 1 to 4 slots (" + SkillBarExtraRow.MAX_SLOTS + ")");
		helper.assertTrue(SkillBarExtraRow.of(Component.literal("form"), slot, slot).slots().size() == 2, "two slots fit");
		helper.assertTrue(new SkillBarExtraRow.Slot(ICON, Component.literal("s"), 3.0F, true, () -> {}).cooldown() == 1.0F
				&& new SkillBarExtraRow.Slot(ICON, Component.literal("s"), -1.0F, true, () -> {}).cooldown() == 0.0F
				&& new SkillBarExtraRow.Slot(ICON, Component.literal("s"), Float.NaN, true, () -> {}).cooldown() == 0.0F
				&& slot.cooldown() == 0.25F, "the cooldown share stays between 0 and 1");
		helper.succeed();
	}
}
