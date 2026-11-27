package rotp.core.client.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.core.client.render.creature.CreatureHidingMarker;
import rotp.core.client.render.creature.CreatureOutlineRenderer;
import rotp.core.client.ui.hud_power.BarSlices;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformsScreen;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView.Fit;
import rotp.core.impl.stands.goldexperience.client.LifeformChoiceIcon;
import rotp.core.impl.stands.goldexperience.client.LifeformFrame;
import rotp.core.impl.stands.goldexperience.client.LifeformPointsMeter;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.subsystems.creature.CreatureMark;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

/**
 * The creature layer's screens without a game: the stretched HUD bar, the life points meter and the states the picker,
 * the lifeform menu and the follower panel draw. Pass check names to run only those (the mutant run does).
 */
public final class LifeformFrontendSmokeTest {
	private static final Map<String, Runnable> CHECKS = new LinkedHashMap<>();

	static {
		CHECKS.put("verifyStretchedBar", LifeformFrontendSmokeTest::verifyStretchedBar);
		CHECKS.put("verifyPortraitStandIn", LifeformFrontendSmokeTest::verifyPortraitStandIn);
		CHECKS.put("verifyFrame", LifeformFrontendSmokeTest::verifyFrame);
		CHECKS.put("verifyHidingMarker", LifeformFrontendSmokeTest::verifyHidingMarker);
		CHECKS.put("verifyBudgetFit", LifeformFrontendSmokeTest::verifyBudgetFit);
		CHECKS.put("verifyMeter", LifeformFrontendSmokeTest::verifyMeter);
		CHECKS.put("verifyMeterText", LifeformFrontendSmokeTest::verifyMeterText);
		CHECKS.put("verifyChoiceIcon", LifeformFrontendSmokeTest::verifyChoiceIcon);
		CHECKS.put("verifyLifeformMenu", LifeformFrontendSmokeTest::verifyLifeformMenu);
		CHECKS.put("verifyMenuBudget", LifeformFrontendSmokeTest::verifyMenuBudget);
		CHECKS.put("verifyGeneIcon", LifeformFrontendSmokeTest::verifyGeneIcon);
	}

	private LifeformFrontendSmokeTest() {}

	public static void main(String[] args) {
		List<String> names = args.length == 0 ? List.copyOf(CHECKS.keySet()) : List.of(args);
		for (String name : names) {
			Runnable check = CHECKS.get(name);
			if (check == null) {
				throw new IllegalArgumentException("no check " + name);
			}
			check.run();
		}
		System.out.println("LifeformFrontendSmokeTest: " + names.size() + " checks passed");
	}

	// The mini bar drawn at another length than its 152-pixel texture keeps the texture's shaded ends.
	private static void verifyStretchedBar() {
		float texture = 152;
		float end = 6;
		for (BarSlices.Slice slice : BarSlices.of(texture, texture, end, 0, texture)) {
			check(slice.u() == slice.x() && slice.uWidth() == slice.width(), "a bar as long as its texture must not stretch");
		}
		List<BarSlices.Slice> meter = BarSlices.of(72, texture, end, 0, 72);
		check(meter.size() == 3, "a full 72-pixel bar is its two ends and the middle: " + meter);
		check(meter.get(0).x() == 0 && meter.get(0).width() == 6 && meter.get(0).u() == 0 && meter.get(0).uWidth() == 6,
				"the left end must keep its 6 texels: " + meter.get(0));
		check(meter.get(1).x() == 6 && meter.get(1).width() == 60 && meter.get(1).u() == 6 && meter.get(1).uWidth() == 140,
				"the middle must stretch texels 6..146 over 60 pixels: " + meter.get(1));
		check(meter.get(2).x() == 66 && meter.get(2).width() == 6 && meter.get(2).u() == 146 && meter.get(2).uWidth() == 6,
				"the right end must keep its 6 texels: " + meter.get(2));
		check(covers(meter, 0, 72), "the slices must cover the bar without a gap");
		List<BarSlices.Slice> wide = BarSlices.of(300, texture, end, 0, 300);
		check(wide.get(0).uWidth() == 6 && wide.get(2).u() == 146 && covers(wide, 0, 300),
				"a bar longer than its texture keeps its ends too: " + wide);
		List<BarSlices.Slice> start = BarSlices.of(72, texture, end, 0, 3);
		check(start.size() == 1 && start.get(0).u() == 0 && start.get(0).uWidth() == 3,
				"a fill ending inside the left end shows that end's own texels: " + start);
		List<BarSlices.Slice> tiny = BarSlices.of(10, texture, end, 0, 10);
		check(tiny.size() == 1 && tiny.get(0).u() == 0 && tiny.get(0).uWidth() == texture,
				"a bar shorter than its two ends shrinks the whole texture: " + tiny);
		check(BarSlices.of(72, texture, end, 30, 30).isEmpty() && BarSlices.of(72, texture, end, 40, 20).isEmpty(),
				"an empty part draws nothing");
		// fills: as the HUD's own bars, between the one-pixel ends
		check(BarSlices.fillEnd(72, 0) == 0 && BarSlices.fillEnd(72, 1) == 72 && BarSlices.fillEnd(72, 0.5F) == 36,
				"fill ends: " + BarSlices.fillEnd(72, 0.5F));
		check(BarSlices.fillEnd(152, 0.25F) == 1 + 150 * 0.25F, "the fill must end where the fixed-length mini bar's does");
		List<BarSlices.Slice> solid = BarSlices.of(72, texture, end, 0, BarSlices.fillEnd(72, 0.25F));
		List<BarSlices.Slice> next = BarSlices.of(72, texture, end, BarSlices.fillEnd(72, 0.25F), BarSlices.fillEnd(72, 0.5F));
		BarSlices.Slice lastSolid = solid.get(solid.size() - 1);
		check(lastSolid.x() + lastSolid.width() == next.get(0).x()
				&& Math.abs(lastSolid.u() + lastSolid.uWidth() - next.get(0).u()) < 1e-4F,
				"two parts of a fill must meet without a gap in pixels or texels");
	}

	// A kind the portrait cannot draw: its egg; with a world its head icon; on the title screen its letters (the icon
	// cache would keep a world-less miss for good); an id this game does not know: "?".
	private static void verifyPortraitStandIn() {
		check(LifeformPortrait.standIn(true, true, true) == LifeformPortrait.StandIn.EGG
				&& LifeformPortrait.standIn(true, true, false) == LifeformPortrait.StandIn.EGG, "a kind with an egg shows its egg");
		check(LifeformPortrait.standIn(true, false, true) == LifeformPortrait.StandIn.TYPE_ICON,
				"in a world a kind without an egg shows its head icon");
		check(LifeformPortrait.standIn(true, false, false) == LifeformPortrait.StandIn.LETTERS,
				"on the title screen a kind without an egg shows its letters, never the icon cache");
		check(LifeformPortrait.standIn(false, false, true) == LifeformPortrait.StandIn.UNKNOWN
				&& LifeformPortrait.standIn(false, false, false) == LifeformPortrait.StandIn.UNKNOWN,
				"a kind this game does not know shows a question mark");
		// the default font: 6 pixels a Latin letter, 9 a CJK one
		java.util.function.ToIntFunction<String> width = text -> text.codePoints().map(c -> c < 0x2E80 ? 6 : 9).sum();
		check(LifeformPortrait.initials("Zombie", width).equals("Zo"), "two letters fit in 12 pixels: "
				+ LifeformPortrait.initials("Zombie", width));
		check(LifeformPortrait.initials("苦力怕", width).equals("苦"), "one CJK letter at least");
		check(LifeformPortrait.initials("W", width).equals("W"), "a one-letter name stays whole");
		check(LifeformPortrait.initials("", width).equals("?"), "a nameless kind shows a question mark");
		check(LifeformPortrait.initials("🐝bee", s -> 20).equals("🐝"),
				"the first letter is never cut in half, even when it is wider than the room");
	}

	// The 1.16 frames: a faded portrait keeps 35% of itself under the well's own texture; counts sit inside the rim.
	private static void verifyFrame() {
		float alpha = LifeformFrame.wellAlpha(LifeformFrame.FADED_SHOWS);
		float shows = 1 - LifeformFrame.WELL_OPACITY * alpha;
		check(Math.abs(shows - 0.35F) < 1e-4F, "a faded portrait must still show 35% of itself: " + shows);
		check(LifeformFrame.wellAlpha(0) == 1 && LifeformFrame.wellAlpha(1) == 0, "the well's alpha stays in 0..1");
		check(LifeformFrame.RIM == 3, "the 1.16 frames' rim is 3 pixels (texels 0..2)");
		// a tile's frame is 44x36 at (100, 50): a two-digit count's shadow ends on the rim's inner edge
		int x = LifeformFrame.countX(100, 44, 12);
		int y = LifeformFrame.countY(50, 36);
		check(x + 12 - 1 == 100 + 44 - LifeformFrame.RIM - 1, "the count's shadow must end inside the rim: " + x);
		check(y + 7 == 50 + 36 - LifeformFrame.RIM - 1, "the count's shadow row must end inside the rim: " + y);
		check(x >= 100 + LifeformFrame.RIM && y >= 50 + LifeformFrame.RIM, "the count starts inside the rim");
	}

	// A hiding creature's place is marked by the core's marker for its own owner only, near him, in its colour; the GUI
	// layer's dark box with a thin frame is gone.
	private static void verifyHidingMarker() {
		java.util.UUID me = new java.util.UUID(1, 1);
		java.util.UUID other = new java.util.UUID(2, 2);
		CreatureMark hiding = new CreatureMark(me, 0x3C9A55, true, null, 7);
		double near = 10 * 10;
		check(CreatureHidingMarker.shows(hiding, me, true, near), "my hiding creature's place is marked");
		check(!CreatureHidingMarker.shows(new CreatureMark(other, 0x3C9A55, true, null, 7), me, true, near),
				"another player's hiding creature is not marked for me");
		check(!CreatureHidingMarker.shows(new CreatureMark(me, 0x3C9A55, false, null, -1), me, true, near),
				"a creature that does not hide has its outline, not a marker");
		check(!CreatureHidingMarker.shows(hiding, me, false, near), "a creature in another level is not marked");
		check(CreatureHidingMarker.shows(hiding, me, true, 96 * 96)
				&& !CreatureHidingMarker.shows(hiding, me, true, 96.1 * 96.1), "marked up to 96 blocks away, as the outline");
		check(!CreatureHidingMarker.shows(null, me, true, near), "an entity without a mark is not marked");
		check(CreatureHidingMarker.anchor(hiding, true) == CreatureHidingMarker.Anchor.PLACE_ENTITY,
				"a creature hiding in an entity is marked over that entity");
		CreatureMark inBlock = new CreatureMark(me, 0x3C9A55, true, new net.minecraft.core.BlockPos(4, 64, -9), -1);
		check(CreatureHidingMarker.anchor(inBlock, false) == CreatureHidingMarker.Anchor.PLACE_BLOCK,
				"a creature hiding in a block is marked over that block");
		check(CreatureHidingMarker.anchor(hiding, false) == CreatureHidingMarker.Anchor.CREATURE,
				"a creature whose hiding entity this client does not have is marked over itself");
		check(CreatureHidingMarker.color(hiding) == 0xFF3C9A55, "the marker takes the mark's colour, opaque");
		check(CreatureHidingMarker.color(new CreatureMark(me, 0x12345678, true, null, -1)) == 0xFF345678,
				"the marker's alpha is always opaque");
		for (java.lang.reflect.Method method : CreatureOutlineRenderer.class.getDeclaredMethods()) {
			check(!method.getName().equals("drawHidingIcons") && !method.getName().equals("iconPoint"),
					"the outline renderer must not draw hiding icons in the GUI layer any more: " + method.getName());
		}
	}

	// How a creature of some points stands: fits, waits for points, too big for the cap, the budget already over, or a
	// humanoid that only Requiem makes; and the colours the tiles and the chosen line give each.
	private static void verifyBudgetFit() {
		LifeformBudgetView nine = new LifeformBudgetView(9, 12, List.of(), 0);
		check(nine.fit(3, false) == Fit.FITS, "3 points fit when 3 are left");
		check(nine.fit(4, false) == Fit.WAITS, "4 points wait when 3 are left");
		check(nine.fit(13, false) == Fit.TOO_BIG, "13 points are more than the cap of 12");
		check(nine.fit(12, false) == Fit.WAITS, "a creature as large as the cap waits, it is not too big");
		check(nine.fit(1, true) == Fit.HUMANOID && nine.fit(13, true) == Fit.HUMANOID,
				"a humanoid Gold Experience cannot make says so whatever its points");
		LifeformBudgetView empty = new LifeformBudgetView(0, 12, List.of(), 0);
		check(empty.fit(12, false) == Fit.FITS, "a horse (12) fills Gold Experience's 12 exactly: it fits");
		LifeformBudgetView over = new LifeformBudgetView(14, 12, List.of(), 0);
		check(over.over() && over.fit(1, false) == Fit.OVER && over.left() == 0,
				"an old save over the cap refuses everything until it is below");
		check(over.fit(13, false) == Fit.TOO_BIG, "too big says so even over the cap: it needs more than waiting");
		check(nine.left() == 3 && !nine.over(), "points left");
		check(!LifeformBudgetView.NONE.known() && nine.known(), "a cap of 0 is no budget");
		check(LifeformBudgetView.humanoidLocked(true, false), "Gold Experience cannot make a humanoid");
		check(!LifeformBudgetView.humanoidLocked(true, true), "Requiem can make a humanoid: no Requiem words for it");
		check(!LifeformBudgetView.humanoidLocked(false, false), "a creature that is not a humanoid is never locked as one");
		check(Fit.FITS.countColor() == 0xFFFFFFFF && Fit.WAITS.countColor() == 0xFFFFAA00 && Fit.OVER.countColor() == 0xFFFFAA00
				&& Fit.TOO_BIG.countColor() == 0xFFAAAAAA && Fit.HUMANOID.countColor() == 0, "tile count colours");
		check(Fit.FITS.statusColor() == PaperKit.ON && Fit.WAITS.statusColor() == PaperKit.PENDING
				&& Fit.TOO_BIG.statusColor() == PaperKit.ERROR && Fit.OVER.statusColor() == PaperKit.ERROR
				&& Fit.HUMANOID.statusColor() == PaperKit.ACCENT, "status colours: green, amber, red, red, purple");
		for (Fit fit : Fit.values()) {
			check(fit.outOfReach() == (fit == Fit.TOO_BIG || fit == Fit.HUMANOID),
					"only a creature no freed point helps fades and gets a lock: " + fit);
		}
	}

	// The meter: held points solid, the chosen creature's after them at 40% (red when they do not fit, cut at the cap),
	// all red over the cap; a mark per point up to 16, per ten above.
	private static void verifyMeter() {
		LifeformBudgetView view = new LifeformBudgetView(3, 12, List.of(), 0);
		LifeformBudgetView.Meter fits = view.meter(2, view.fit(2, false));
		check(near(fits.solid(), 0.25F) && near(fits.pendingFrom(), 0.25F) && near(fits.pendingTo(), 5F / 12)
				&& !fits.pendingRed() && !fits.allRed(), "a fitting choice adds its points at 40% in the Stand's colour");
		LifeformBudgetView.Meter waits = view.meter(12, view.fit(12, false));
		check(near(waits.pendingTo(), 1) && waits.pendingRed(), "a choice that does not fit is red, cut at the cap");
		LifeformBudgetView.Meter tooBig = view.meter(20, view.fit(20, false));
		check(near(tooBig.pendingTo(), 1) && tooBig.pendingRed(), "a choice larger than the cap is red to the cap");
		check(!view.meter(3, Fit.HUMANOID).hasPending(), "a humanoid Gold Experience cannot make adds no points");
		check(!view.meter(0, Fit.FITS).hasPending() && near(view.meter(0, Fit.FITS).solid(), 0.25F), "nothing chosen");
		LifeformBudgetView over = new LifeformBudgetView(14, 12, List.of(), 0);
		LifeformBudgetView.Meter red = over.meter(1, over.fit(1, false));
		check(red.allRed() && near(red.solid(), 1) && !red.hasPending(), "over the cap the whole bar is red");
		check(!LifeformBudgetView.NONE.meter(3, Fit.FITS).hasPending() && LifeformBudgetView.NONE.meter(3, Fit.FITS).solid() == 0,
				"no budget, no fill");
		check(java.util.Arrays.equals(LifeformBudgetView.ticks(12), new int[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}),
				"Gold Experience's 12: a mark per point");
		check(LifeformBudgetView.ticks(16).length == 15 && LifeformBudgetView.ticks(4).length == 3, "a mark per point up to 16");
		check(java.util.Arrays.equals(LifeformBudgetView.ticks(90), new int[] {10, 20, 30, 40, 50, 60, 70, 80}),
				"Requiem's 90: a mark per ten");
		check(java.util.Arrays.equals(LifeformBudgetView.ticks(17), new int[] {10}) && LifeformBudgetView.ticks(10).length == 9
				&& LifeformBudgetView.ticks(0).length == 0 && LifeformBudgetView.ticks(1).length == 0, "marks at the edges");
		check(LifeformBudgetView.tickColumn(72, 6, 12) == 36, "half of 12 marks the bar's middle");
		for (int cap = 1; cap <= 256; cap++) {
			int previous = 0;
			for (int point : LifeformBudgetView.ticks(cap)) {
				int column = LifeformBudgetView.tickColumn(LifeformPointsMeter.LENGTH, point, cap);
				check(column > previous && column >= 1 && column <= LifeformPointsMeter.LENGTH - 2,
						"marks inside the bar, one column each, for a cap of " + cap);
				previous = column;
			}
		}
		LifeformPointsMeter.Layout layout = LifeformPointsMeter.layout(300, 40, 30, 72, true);
		check(layout.amountX() == 270 && layout.barX() == 194 && layout.labelX() == 150 && layout.left() == 150,
				"label, bar and amount end at the right edge: " + layout);
		LifeformPointsMeter.Layout bare = LifeformPointsMeter.layout(300, 40, 30, 72, false);
		check(bare.left() == bare.barX(), "without its label the meter starts at its bar");
		// the time a record has left is counted on by the client from when it was heard of
		LifeformBudgetView.Held cat = new LifeformBudgetView.Held("Cat", 2, 8000, false);
		check(cat.ticksLeftAt(100, 300) == 7800 && cat.ticksLeftAt(100, 9000) == 0 && cat.ticksLeftAt(100, 50) == 8000,
				"ticks left: counted down from when heard of, never below 0, never up");
		LifeformBudgetView.Held wolf = new LifeformBudgetView.Held("Wolf", 3, 840, true);
		LifeformBudgetView.Held pig = new LifeformBudgetView.Held("Pig", 2, 840, false);
		check(LifeformPointsMeter.soonestFirst(List.of(cat, wolf, pig), 0, 0).equals(List.of(pig, wolf, cat)),
				"the meter's tooltip lists the soonest freed first, equal ones by name");
	}

	// The meter's and the status's words: every key in the three written languages, with as many numbers as given.
	private static void verifyMeterText() {
		LifeformBudgetView view = new LifeformBudgetView(9, 12, List.of(), 0);
		List<Component> texts = new java.util.ArrayList<>();
		texts.add(LifeformPointsMeter.label());
		texts.add(LifeformPointsMeter.amount(view));
		texts.add(LifeformPointsMeter.points(1));
		texts.add(LifeformPointsMeter.points(12));
		for (Fit fit : Fit.values()) {
			texts.add(LifeformPointsMeter.status(view, fit));
			texts.add(LifeformPointsMeter.statusTooltip(view, fit, 2));
		}
		List<LifeformBudgetView.Held> many = new java.util.ArrayList<>();
		for (int i = 0; i < LifeformPointsMeter.TOOLTIP_RECORDS + 2; i++) {
			many.add(new LifeformBudgetView.Held("Cow " + i, 3, 20 * 60 * (i + 1), i == 0));
		}
		List<Component> tooltip = LifeformPointsMeter.tooltip(new LifeformBudgetView(30, 12, many, 0), 0);
		check(tooltip.size() == 1 + 1 + 1 + LifeformPointsMeter.TOOLTIP_RECORDS + 1 + 1,
				"title, over, held, 8 records, more, release: " + tooltip.size());
		texts.addAll(tooltip);
		texts.addAll(LifeformPointsMeter.tooltip(LifeformBudgetView.NONE, 0));
		check(key(LifeformPointsMeter.points(1)).endsWith("points.one") && key(LifeformPointsMeter.points(2)).endsWith("points"),
				"one point and many points");
		check(args(LifeformPointsMeter.statusTooltip(view, Fit.FITS, 2))[0].equals(1),
				"fits: what is left after it (3 - 2)");
		check(java.util.Arrays.equals(args(LifeformPointsMeter.statusTooltip(view, Fit.WAITS, 12)), new Object[] {12, 3}),
				"waits: needs 12, 3 left");
		check(args(LifeformPointsMeter.status(view, Fit.TOO_BIG))[0].equals(12), "too big: the cap");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (Component text : texts) {
				for (TranslatableContents contents : translatables(text)) {
					check(lang.has(contents.getKey()), locale + " misses " + contents.getKey());
					String value = lang.get(contents.getKey()).getAsString();
					int placeholders = value.split("%s", -1).length - 1;
					check(placeholders == contents.getArgs().length,
							locale + " " + contents.getKey() + " takes " + placeholders + " numbers, given " + contents.getArgs().length);
				}
			}
		}
	}

	private static List<TranslatableContents> translatables(Component text) {
		List<TranslatableContents> found = new java.util.ArrayList<>();
		if (text.getContents() instanceof TranslatableContents contents) {
			found.add(contents);
			for (Object arg : contents.getArgs()) {
				if (arg instanceof Component inner) {
					found.addAll(translatables(inner));
				}
			}
		}
		for (Component sibling : text.getSiblings()) {
			found.addAll(translatables(sibling));
		}
		return found;
	}

	private static String key(Component text) {
		return ((TranslatableContents) text.getContents()).getKey();
	}

	// The settings' lists draw a creature (IconKind.ENTITY, the lifeform exceptions) by the renderer the client setup
	// registers: the portrait of the type its id names.
	private static void verifyChoiceIcon() {
		check(ResourceLocation.withDefaultNamespace("wolf").equals(LifeformChoiceIcon.typeOf("minecraft:wolf"))
				&& ResourceLocation.withDefaultNamespace("wolf").equals(LifeformChoiceIcon.typeOf("wolf")),
				"an id with or without its namespace names the type");
		check(ResourceLocation.withDefaultNamespace("cow").equals(LifeformChoiceIcon.typeOf(" minecraft:cow ")),
				"a hand-written id's spaces are dropped");
		check(LifeformChoiceIcon.typeOf("Not An Id") == null && LifeformChoiceIcon.typeOf("") == null,
				"what is no id names no type (the portrait then shows \"?\")");
		net.neoforged.fml.common.EventBusSubscriber subscriber = LifeformChoiceIcon.class
				.getAnnotation(net.neoforged.fml.common.EventBusSubscriber.class);
		check(subscriber != null && "jojo_ripples".equals(subscriber.modid())
				&& List.of(subscriber.value()).equals(List.of(net.neoforged.api.distmarker.Dist.CLIENT)),
				"the icon is registered by the client setup, on the client only");
		try {
			java.lang.reflect.Method setup = LifeformChoiceIcon.class.getMethod("onClientSetup",
					net.neoforged.fml.event.lifecycle.FMLClientSetupEvent.class);
			check(setup.isAnnotationPresent(net.neoforged.bus.api.SubscribeEvent.class), "onClientSetup must subscribe");
			java.lang.reflect.Field renderers = rotp.core.config.client.screen.ConfigChoiceIcons.class.getDeclaredField("RENDERERS");
			renderers.setAccessible(true);
			Map<?, ?> registered = (Map<?, ?>) renderers.get(null);
			Object stand = registered.get(rotp.core.config.editor.ConfigChoices.IconKind.STAND);
			check(!registered.containsKey(rotp.core.config.editor.ConfigChoices.IconKind.ENTITY),
					"nothing draws a creature before the client setup");
			setup.invoke(null, (Object) null);
			Object entity = registered.get(rotp.core.config.editor.ConfigChoices.IconKind.ENTITY);
			check(entity != null, "after the client setup a creature has its renderer");
			check(registered.get(rotp.core.config.editor.ConfigChoices.IconKind.STAND) == stand,
					"the Stand heads keep the core's renderer");
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError(exception);
		}
	}

	// The lifeform menu: "[time] counts 6:41 · 2 points" in place of the flat "counted" tag (a narrow row: the time and
	// the points); the meter keeps its label beside the whole title; the search by name, kind, mod: and a copy's Stand;
	// the paging keys reach the list from the search, whose letters never close the menu; the slot frame.
	private static void verifyLifeformMenu() {
		Component counting = GoldExperienceLifeformsScreen.holdsText("menu.counting", "6:41", 2, true);
		check(literal(counting).startsWith(rotp.core.client.textsymbols.IconSymbols.TIME + " "), "the time icon first");
		List<TranslatableContents> parts = translatables(counting);
		check(parts.size() == 2 && parts.get(0).getKey().equals(LifeformPointsMeter.TEXT + "menu.counting")
				&& "6:41".equals(parts.get(0).getArgs()[0]) && parts.get(1).getKey().equals(LifeformPointsMeter.TEXT + "points")
				&& Integer.valueOf(2).equals(parts.get(1).getArgs()[0]), "counts 6:41 · 2 points: " + parts);
		check(translatables(GoldExperienceLifeformsScreen.holdsText("menu.counting", "6:41", 0, true)).size() == 1,
				"no points while none are known");
		Component narrow = GoldExperienceLifeformsScreen.holdsText("menu.copy", "0:42", 8, false);
		List<TranslatableContents> narrowParts = translatables(narrow);
		check(narrowParts.size() == 1 && narrowParts.get(0).getKey().equals(LifeformPointsMeter.TEXT + "points")
				&& literal(narrow).contains("0:42"), "a narrow row: the time and the points only");
		check(GoldExperienceLifeformsScreen.meterLabel(181, 27, 146) && !GoldExperienceLifeformsScreen.meterLabel(180, 27, 146),
				"the meter keeps its label while the title and a gap of 8 still fit");
		rotp.core.client.ui.utils.SearchQuery president = rotp.core.client.ui.utils.SearchQuery.parse("president");
		check(GoldExperienceLifeformsScreen.rowMatches(president, "Coco Jumbo", "Coco Jumbo Turtle", "jojo_ripples:coco_jumbo",
				"Mr. President") && !GoldExperienceLifeformsScreen.rowMatches(president, "Cow", "Cow", "minecraft:cow", null),
				"a copy by its Stand's name");
		check(GoldExperienceLifeformsScreen.rowMatches(rotp.core.client.ui.utils.SearchQuery.parse("bubbles mod:mine"), "Bubbles",
				"Wolf", "minecraft:wolf", null), "by its own name, in its mod");
		String screen = source("impl/stands/goldexperience/client/GoldExperienceLifeformsScreen.java");
		String keys = between(screen, "publicbooleankeyPressed(", "returnsuper.keyPressed(keyCode,scanCode,modifiers);");
		check(keys.contains("if(!(getFocused()instanceofEditBox)&&isOpeningKey(pressed)){onClose();returntrue;}"),
				"a letter typed into the search never closes the menu");
		check(keys.contains("if(list!=null&&list.pageKey(keyCode,getFocused())){returntrue;}"), "Page Up / Page Down reach the list");
		check(!screen.contains("maxCounted(") && screen.contains("query=SearchQuery.parse(value);"),
				"the old counted cap is gone; the search is the shared one");
		String list = source("impl/stands/goldexperience/client/GoldExperienceLifeformList.java");
		check(list.contains("PaperKit.slotFrame(graphics,left,frameY);") && !list.contains("PaperKit.ACCENT_FILL")
				&& !list.contains("TILE"), "rows in ROTP's slot frame, no flat tag or tile");

		// a permanent row leaves the panel by a click with the core's variation key (rebindable), never a fixed Shift
		check(list.contains("elseif(permanent()&&screen.variationHeld()){screen.requestForget(row);}")
				&& !list.contains("hasShiftDown") && !screen.contains("hasShiftDown"), "forget by the variation key, not Shift");
		check(list.contains("lines.add(GoldExperienceLifeformsScreen.forgetHint());"), "the row's tooltip names the bound key");
		InputConstants.Key leftCtrl = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_CONTROL);
		InputConstants.Key rightCtrl = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_RIGHT_CONTROL);
		InputConstants.Key leftShift = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_SHIFT);
		InputConstants.Key leftAlt = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_ALT);
		InputConstants.Key v = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_V);
		check(GoldExperienceLifeformsScreen.variationHeld(leftCtrl, leftCtrl::equals), "Ctrl held as bound");
		check(GoldExperienceLifeformsScreen.variationHeld(leftCtrl, rightCtrl::equals),
				"the other Ctrl counts too, as the HUD counts it");
		check(!GoldExperienceLifeformsScreen.variationHeld(leftCtrl, leftShift::equals)
				&& !GoldExperienceLifeformsScreen.variationHeld(leftCtrl, key -> false), "Shift, or nothing, is not the variation key");
		check(GoldExperienceLifeformsScreen.variationHeld(v, v::equals)
				&& !GoldExperienceLifeformsScreen.variationHeld(v, leftAlt::equals),
				"rebound to V: V counts, Alt (which V borrows for the HUD's binds) does not");
		check(GoldExperienceLifeformsScreen.variationHeld(leftAlt, InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_RIGHT_ALT)::equals),
				"rebound to Alt: either Alt counts");
		InputConstants.Key unbound = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_UNKNOWN);
		check(!GoldExperienceLifeformsScreen.variationHeld(unbound, key -> true), "an unbound key is never held");
		Component forget = GoldExperienceLifeformsScreen.forgetHint();
		check(forget.getContents() instanceof TranslatableContents contents
				&& contents.getKey().equals("jojo_ripples.lifeforms.tooltip.permanent.forget") && contents.getArgs().length == 1
				&& contents.getArgs()[0] instanceof Component key
				&& key.equals(rotp.core.client.input.controlscheme.VariationKeyName.get()),
				"the hint names the variation key as it is bound now");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String key : List.of("menu.counting", "menu.copy", "menu.permanent")) {
				check(lang.has(LifeformPointsMeter.TEXT + key), locale + " misses " + key);
			}
			String forgetKey = "jojo_ripples.lifeforms.tooltip.permanent.forget";
			check(lang.has(forgetKey) && lang.get(forgetKey).getAsString().split("%s", -1).length == 2
					&& !lang.get(forgetKey).getAsString().contains("Shift"), locale + " names the variation key once, no Shift");
			check(lang.get(LifeformPointsMeter.TEXT + "menu.counting").getAsString().contains("%s")
					&& lang.get(LifeformPointsMeter.TEXT + "menu.copy").getAsString().contains("%s"), locale + " takes the time");
		}
	}

	// The lifeform menu's meter from the roster packet: its budget, and as records the rows still holding points (a
	// counting one until it turns permanent, a gene copy until it turns back); a copy's time counts on from the rows.
	private static void verifyMenuBudget() {
		java.util.function.Function<Object[], GoldExperienceLifeformRoster.Row> row = values -> new GoldExperienceLifeformRoster.Row(
				(java.util.UUID) values[0], ResourceLocation.withDefaultNamespace((String) values[1]), Component.literal((String) values[1]),
				Component.literal("GE"),
				ResourceLocation.withDefaultNamespace("overworld"), net.minecraft.world.phys.Vec3.ZERO, 5, (Long) values[2],
				(Boolean) values[3], GoldExperienceLifeformRoster.Place.HERE, (ResourceLocation) values[4], 0, (Integer) values[5],
				(Integer) values[6]);
		ResourceLocation president = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "mr_president");
		GoldExperienceLifeformRoster.Row cat = row.apply(new Object[] {new java.util.UUID(1, 1), "cat", 1200L, true, null, -1, 2});
		GoldExperienceLifeformRoster.Row turtle = row.apply(
				new Object[] {new java.util.UUID(2, 2), "turtle", 300L, true, president, 840, 8});
		GoldExperienceLifeformRoster.Row cow = row.apply(new Object[] {new java.util.UUID(3, 3), "cow", 9000L, false, null, -1, 0});
		check(GoldExperienceLifeformsScreen.budgetView(null, List.of(cat), 0) == LifeformBudgetView.NONE,
				"no budget told yet: no meter");
		LifeformBudgetView view = GoldExperienceLifeformsScreen.budgetView(new rotp.core.api.creature.LifeformBudget(10, 12),
				List.of(cat, turtle, cow), 500L);
		check(view.used() == 10 && view.cap() == 12 && view.heardAt() == 500L, "the packet's budget, heard at the rows' time");
		check(view.held().size() == 2, "a permanent lifeform holds no points: " + view.held());
		LifeformBudgetView.Held catHeld = view.held().get(0);
		check(catHeld.points() == 2 && !catHeld.geneCopy() && catHeld.ticksLeft() == 7 * 60 * 20 - 1200,
				"a counting lifeform holds its points until it turns permanent: " + catHeld);
		check(catHeld.name().equals("cat"), "a record goes by its creature's name");
		LifeformBudgetView.Held copyHeld = view.held().get(1);
		check(copyHeld.points() == 8 && copyHeld.geneCopy() && copyHeld.ticksLeft() == 840,
				"a gene copy holds its points until it turns back: " + copyHeld);
		check(GoldExperienceLifeformsScreen.copyTicksLeft(turtle, 40) == 800 && GoldExperienceLifeformsScreen.copyTicksLeft(turtle, 9000) == 0
				&& GoldExperienceLifeformsScreen.copyTicksLeft(cat, 40) == -1, "a copy's time counts on from its row, never below 0");

		// a row's tooltip on points (the old "limit of 16" lines are gone): a copy until it turns back, any other until it
		// turns permanent, then none
		TranslatableContents copyLine = (TranslatableContents) GoldExperienceLifeformsScreen.holdsLine(840, true, 6000, 9).getContents();
		check(copyLine.getKey().equals("jojo_ripples.lifeforms.tooltip.holds_copy") && "0:42".equals(copyLine.getArgs()[1]),
				"a gene copy holds its points until it turns back: " + copyLine);
		TranslatableContents countLine = (TranslatableContents) GoldExperienceLifeformsScreen.holdsLine(-1, true, 7200, 2).getContents();
		check(countLine.getKey().equals("jojo_ripples.lifeforms.tooltip.holds") && "6:00".equals(countLine.getArgs()[1])
				&& countLine.getArgs()[0] instanceof Component points && points.getContents() instanceof TranslatableContents p
				&& Integer.valueOf(2).equals(p.getArgs()[0]), "a counting lifeform holds its points until permanence: " + countLine);
		check(key(GoldExperienceLifeformsScreen.holdsLine(-1, false, -5, 0)).equals("jojo_ripples.lifeforms.tooltip.holds_none")
				&& key(GoldExperienceLifeformsScreen.holdsLine(-1, true, 100, 0)).equals("jojo_ripples.lifeforms.tooltip.holds_none"),
				"a lifeform holding no points says so");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String holds : List.of("holds", "holds_copy", "holds_none")) {
				String text = lang.has("jojo_ripples.lifeforms.tooltip." + holds) ? lang.get("jojo_ripples.lifeforms.tooltip." + holds).getAsString() : null;
				check(text != null && text.split("%s", -1).length - 1 == (holds.equals("holds_none") ? 0 : 2) && !text.contains("16"),
						locale + " tooltip." + holds + ": " + text);
			}
		}
	}

	// Gold Experience's Extract Gene has its own icon on the hotbar (the ability's id names it): 64x64 like Create
	// Lifeform's, with that icon's arrow and a gold helix (no missing texture).
	private static void verifyGeneIcon() {
		String path = "/assets/jojo_ripples/stand_skins/gold_experience/assets/jojo_ripples/textures/ability/gene_extract.png";
		try (java.io.InputStream in = LifeformFrontendSmokeTest.class.getResourceAsStream(path)) {
			check(in != null, "no icon at " + path);
			java.awt.image.BufferedImage icon = javax.imageio.ImageIO.read(in);
			check(icon.getWidth() == 64 && icon.getHeight() == 64, "64x64 like Create Lifeform's: " + icon.getWidth());
			java.util.Set<Integer> colours = new java.util.HashSet<>();
			for (int y = 0; y < 64; y++) {
				for (int x = 0; x < 64; x++) {
					colours.add(icon.getRGB(x, y));
				}
			}
			check(colours.contains(0xFFD88F1F) && colours.contains(0xFFF6D35B), "the helix in Gold Experience's gold");
			check(icon.getRGB(0, 0) >>> 24 == 0 && icon.getRGB(63, 0) >>> 24 == 0, "a transparent ground, as every icon");
		}
		catch (java.io.IOException exception) {
			throw new java.io.UncheckedIOException(exception);
		}
	}

	// the literal words of a text without asking the game's language, which the core's smoke test tasks do not load
	private static String literal(Component text) {
		StringBuilder words = new StringBuilder();
		if (text.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain) {
			words.append(plain.text());
		}
		text.getSiblings().forEach(sibling -> words.append(literal(sibling)));
		return words.toString();
	}

	// the stage's copies while the work is staged, compacted; the core's own files once ported
	private static String source(String relative) {
		String stage = System.getProperty("lifeform.stage");
		java.nio.file.Path path = java.nio.file.Path.of(stage != null ? stage : ".", "src", "main", "java", "rotp", "core")
				.resolve(relative);
		try {
			return java.nio.file.Files.readString(path).replaceAll("\\s+", "");
		}
		catch (java.io.IOException exception) {
			throw new java.io.UncheckedIOException(exception);
		}
	}

	private static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start < 0 ? -1 : text.indexOf(to, start);
		check(start >= 0 && end > start, "no " + from + " ... " + to);
		return text.substring(start, end);
	}

	private static Object[] args(Component text) {
		return ((TranslatableContents) text.getContents()).getArgs();
	}

	// the stage's lang fragments while the work is staged; the core's own lang files once ported
	private static com.google.gson.JsonObject langFile(String locale) {
		try {
			String stage = System.getProperty("lifeform.stage");
			java.io.Reader reader = stage != null
					? java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(stage, "lang", locale + ".json"))
					: new java.io.InputStreamReader(LifeformFrontendSmokeTest.class.getClassLoader()
							.getResourceAsStream("assets/jojo_ripples/lang/" + locale + ".json"), java.nio.charset.StandardCharsets.UTF_8);
			try (reader) {
				return com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
			}
		}
		catch (java.io.IOException exception) {
			throw new java.io.UncheckedIOException(exception);
		}
	}

	private static boolean near(float value, float expected) {
		return Math.abs(value - expected) < 1e-4F;
	}

	private static boolean covers(List<BarSlices.Slice> slices, float from, float to) {
		float at = from;
		for (BarSlices.Slice slice : slices) {
			if (slice.x() != at) {
				return false;
			}
			at += slice.width();
		}
		return at == to;
	}

	static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
