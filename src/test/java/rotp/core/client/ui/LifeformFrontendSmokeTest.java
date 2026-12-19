package rotp.core.client.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.lwjgl.glfw.GLFW;

import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGene;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.render.creature.CreatureHidingMarker;
import rotp.core.client.render.creature.CreatureOutlineRenderer;
import rotp.core.client.ui.hud_power.BarSlices;
import rotp.core.client.ui.marker.ActionBarClearance;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.impl.stands.goldexperience.LifeformWarnings;
import rotp.core.network.s2c.TrGELifeformGenesPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformsScreen;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView.Fit;
import rotp.core.impl.stands.goldexperience.client.LifeformChoiceIcon;
import rotp.core.impl.stands.goldexperience.client.LifeformFrame;
import rotp.core.impl.stands.goldexperience.client.LifeformPointsMeter;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.subsystems.creature.CreatureMark;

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
		CHECKS.put("verifyOverlaysUnderTooltip", LifeformFrontendSmokeTest::verifyOverlaysUnderTooltip);
		CHECKS.put("verifyMarkersClearTheActionBar", LifeformFrontendSmokeTest::verifyMarkersClearTheActionBar);
		CHECKS.put("verifySharedSpecialText", LifeformFrontendSmokeTest::verifySharedSpecialText);
		CHECKS.put("verifySkillBarWarnings", LifeformFrontendSmokeTest::verifySkillBarWarnings);
		CHECKS.put("verifyHidingMarker", LifeformFrontendSmokeTest::verifyHidingMarker);
		CHECKS.put("verifyBudgetFit", LifeformFrontendSmokeTest::verifyBudgetFit);
		CHECKS.put("verifyMeter", LifeformFrontendSmokeTest::verifyMeter);
		CHECKS.put("verifyMeterText", LifeformFrontendSmokeTest::verifyMeterText);
		CHECKS.put("verifyChoiceIcon", LifeformFrontendSmokeTest::verifyChoiceIcon);
		CHECKS.put("verifyLifeformMenu", LifeformFrontendSmokeTest::verifyLifeformMenu);
		CHECKS.put("verifyMenuBudget", LifeformFrontendSmokeTest::verifyMenuBudget);
		CHECKS.put("verifyGeneIcon", LifeformFrontendSmokeTest::verifyGeneIcon);
		CHECKS.put("verifyNameOnceAndOwnStandIcon", LifeformFrontendSmokeTest::verifyNameOnceAndOwnStandIcon);
		CHECKS.put("verifyMenuScancodeKey", LifeformFrontendSmokeTest::verifyMenuScancodeKey);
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

	// G5-D6: what a tile draws over its portrait (the count, the lock, the star, a humanoid's two lines) stays behind the
	// tooltip. A shadowed string's letters lie 0.03 in front of its z, so on the tooltip's own plane they showed through.
	private static void verifyOverlaysUnderTooltip() {
		check(LifeformFrame.TOOLTIP_Z == 400, "vanilla draws a screen's tooltip at 400");
		check(LifeformFrame.OVERLAY_Z > LifeformFrame.OVER_PORTRAIT, "the overlays go over the faded portrait");
		check(LifeformFrame.OVERLAY_Z + 1 <= LifeformFrame.TOOLTIP_Z,
				"the overlays and their shadowed letters stay behind the tooltip: " + LifeformFrame.OVERLAY_Z);
		String frame = source("impl/stands/goldexperience/client/LifeformFrame.java");
		check(frame.split("translate\\(0,0,OVERLAY_Z\\)", -1).length - 1 == 3 && !frame.contains("translate(0,0,4"),
				"the count, the lock and the star are drawn at OVERLAY_Z");
		String picker = source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java");
		check(picker.contains("privatestaticfinalfloatMARKS_Z=300F;") && picker.contains("graphics.pose().translate(0,0,MARKS_Z);"),
				"Choose Lifeform's marks and Stand heads go over the models at 300");
		check(!picker.matches("(?s).*translate\\(0,0,[4-9]\\d\\d.*"), "nothing in Choose Lifeform reaches the tooltip's plane");
	}

	// G5-D7 (design 7.12): while a creating skill is the selected slot of a bar, the warning row beside the bar says what
	// its press would be told (4.5), worked out from what the client was sent; the rest keep the mouse buttons' rule.
	private static void verifySkillBarWarnings() {
		Component bear = Component.literal("Polar Bear");
		LifeformBudget oneUsed = new LifeformBudget(1, 12);
		check(LifeformBudgets.choiceRefusal(oneUsed, 11, false, false, false, bear) == null, "11 points with 11 left fit");
		warns(LifeformBudgets.choiceRefusal(oneUsed, 12, false, false, false, bear), "ge_points_insufficient", bear, 12, 11);
		warns(LifeformBudgets.choiceRefusal(oneUsed, 13, false, false, false, bear), "ge_points_above_cap", bear, 13, 12);
		warns(LifeformBudgets.choiceRefusal(new LifeformBudget(14, 12), 1, false, false, false, bear), "ge_points_over", 14, 12);
		warns(LifeformBudgets.choiceRefusal(oneUsed, 20, true, false, false, bear), "ge_lifeform_humanoid", bear);
		check(LifeformBudgets.choiceRefusal(oneUsed, 3, true, true, false, bear) == null, "Requiem creates a humanoid that fits");
		warns(LifeformBudgets.choiceRefusal(oneUsed, 1, false, true, true, bear), "ge_points_boss_empty");
		check(LifeformBudgets.choiceRefusal(new LifeformBudget(0, 90), 90, false, true, true, bear) == null,
				"a boss is made with every point free");
		check(LifeformWarnings.kind(oneUsed, null, false, bear) == null, "a kind whose points were not sent yet warns of nothing");
		warns(LifeformWarnings.kind(oneUsed, new TrGELifeformStatePacket.KindCost(12, false), false, bear),
				"ge_points_insufficient", bear, 12, 11);
		java.util.UUID chosen = new java.util.UUID(7, 7);
		LifeformCopies.Weakening same = new LifeformCopies.Weakening(1, 1, 1, false);
		Component wolf = Component.literal("Wolf");
		LifeformGene gene = new LifeformGene(chosen, "minecraft:wolf", wolf, null, 0, new net.minecraft.nbt.CompoundTag(), 0L);
		LifeformGene other = new LifeformGene(new java.util.UUID(8, 8), "minecraft:cow", Component.literal("Cow"), null, 0,
				new net.minecraft.nbt.CompoundTag(), 0L);
		List<TrGELifeformGenesPacket.GeneRow> rows = List.of(new TrGELifeformGenesPacket.GeneRow(other, 1, 420, false, false, same),
				new TrGELifeformGenesPacket.GeneRow(gene, 12, 420, false, false, same));
		warns(LifeformWarnings.gene(oneUsed, rows, chosen, false, false, null), "ge_points_insufficient", wolf, 12, 11);
		warns(LifeformWarnings.gene(oneUsed, rows, chosen, false, false, "ge_gene_needs_resolve"), "ge_gene_needs_resolve");
		check(LifeformWarnings.gene(oneUsed, rows, new java.util.UUID(9, 9), false, false, null) == null,
				"a gene the client was not sent warns of nothing");
		check(LifeformWarnings.gene(oneUsed, List.of(new TrGELifeformGenesPacket.GeneRow(gene, 0, 0, false, false, same)), chosen,
				false, false, null) == null, "a gene without a plan is refused by the server alone");
		List<TrGELifeformGenesPacket.GeneRow> boss = List.of(new TrGELifeformGenesPacket.GeneRow(gene, 90, 420, false, true, same));
		warns(LifeformWarnings.gene(oneUsed, boss, chosen, true, false, null), "ge_gene_boss");
		warns(LifeformWarnings.gene(oneUsed, boss, chosen, true, true, null), "ge_points_boss_empty");
		warns(LifeformWarnings.gene(oneUsed, List.of(new TrGELifeformGenesPacket.GeneRow(gene, 3, 420, true, false, same)), chosen,
				false, false, null), "ge_lifeform_humanoid", wolf);

		check(source("powersystem/ability/Ability.java").contains("publicbooleanwarnsWhileSelected(){returnfalse;}"),
				"an ability does not warn from a key's bar unless it asks to");
		String hud = source("client/ui/hud_power/PowerHudControlsElement.java");
		String update = between(hud, "privatevoidupdateWarnings(", "privatestaticbooleanisPrimaryClick(");
		check(update.contains("hotbar.selected.abilities.values()){appendWarnings(ability,player,seenWarnings,true);")
				&& update.contains("bind.abilities.values()){appendWarnings(ability,player,seenWarnings,false);")
				&& update.contains("if(!isPrimaryClick(abilityUi.key)&&!(selectedOnBar&&ability.warnsWhileSelected()))return;"),
				"a bar's selected slot warns when its ability asks to; a key's own binds only on the mouse buttons");
		for (String[] ability : new String[][] {{"GoldExperienceCreateLifeformAbility", "LifeformWarnings.forCreation("},
				{"GoldExperienceToothLifeformAbility", "LifeformWarnings.forKind("},
				{"GoldExperienceExtractGeneAbility", "LifeformWarnings.forGenes("}}) {
			String text = source("impl/stands/goldexperience/" + ability[0] + ".java");
			check(text.contains("publicbooleanwarnsWhileSelected(){returntrue;}")
					&& between(text, "publicvoidappendWarnings(", "publicbooleanwarnsWhileSelected(").contains(ability[1]),
					ability[0] + " warns from the bar with " + ability[1]);
		}
		check(source("impl/stands/goldexperience/GoldExperienceLifeforms.java")
				.contains("returnConditionCheck.createNegative(LifeformBudgets.humanoidMessage(name));"),
				"the press and the warning row say a humanoid's refusal in the same words");
	}

	private static void warns(Component warning, String key, Object... args) {
		check(warning != null && warning.getContents() instanceof TranslatableContents text
				&& text.getKey().equals("jojo.message.action_condition." + key)
				&& java.util.Arrays.equals(text.getArgs(), args), "expected " + key + " " + java.util.Arrays.toString(args)
						+ ", got " + warning);
	}

	// G5-D8: a world marker under the action bar's message fades while the message shows. Markers are drawn with the
	// world, so the message is on top; but it fades out over its last second, unbacked, and a bright badge hid its letters.
	private static void verifyMarkersClearTheActionBar() {
		ActionBarClearance.Box line = ActionBarClearance.messageBox(640, 400, 39, 39, 200);
		check(line.equals(new ActionBarClearance.Box(218, 326, 422, 339)), "the message 68 above the bottom, centred, backed by 2: " + line);
		check(ActionBarClearance.messageBox(640, 400, 59, 49, 200).top() == 326, "hearts and armour of two rows leave it at 68");
		check(ActionBarClearance.messageBox(640, 400, 49, 69, 200).top() == 316, "a taller row lifts it, as NeoForge does");
		check(ActionBarClearance.messageBox(641, 400, 39, 39, 201).left() == 218, "odd widths round as vanilla's ints");
		check(ActionBarClearance.messageStrength(60, 0) == 1 && ActionBarClearance.messageStrength(20, 0) == 1,
				"the message is at full strength till its last second");
		check(near(ActionBarClearance.messageStrength(10, 0), 127 / 255F), "half way through its last second, half");
		check(ActionBarClearance.messageStrength(1, 0.5F) == 0 && ActionBarClearance.messageStrength(0, 0) == 0,
				"gone below 9 of 255, as vanilla stops drawing it");
		ActionBarClearance.Box badge = new ActionBarClearance.Box(300, 310, 330, 340);
		check(near(ActionBarClearance.markerAlpha(badge, line, 1), ActionBarClearance.UNDER_MESSAGE),
				"a badge under the full message shows a quarter of itself");
		check(near(ActionBarClearance.markerAlpha(badge, line, 0.5F), 0.625F), "and comes back as the message fades");
		check(ActionBarClearance.markerAlpha(badge, null, 1) == 1 && ActionBarClearance.markerAlpha(null, line, 1) == 1,
				"no message, or a marker off the screen: nothing to clear");
		check(ActionBarClearance.markerAlpha(new ActionBarClearance.Box(300, 280, 330, 326), line, 1) == 1
				&& ActionBarClearance.markerAlpha(new ActionBarClearance.Box(422, 330, 450, 360), line, 1) == 1,
				"a badge that only touches the message's box is left alone");
		check(ActionBarClearance.UNDER_MESSAGE > 0 && ActionBarClearance.UNDER_MESSAGE < 0.5F,
				"the marker gives way but does not vanish");
		float[] middle = ActionBarClearance.toGui(0, 0, 2, 640, 400);
		float[] corner = ActionBarClearance.toGui(3, 3, 3, 640, 400);
		check(middle[0] == 320 && middle[1] == 200 && corner[0] == 640 && corner[1] == 0,
				"clip space to GUI pixels: the centre is the screen's, x right and y up");
		check(ActionBarClearance.toGui(1, 1, -1, 640, 400) == null && ActionBarClearance.around(middle, null) == null,
				"a point behind the camera puts the marker under nothing");
		check(ActionBarClearance.around(new float[] {5, 9}, new float[] {1, 20}).equals(new ActionBarClearance.Box(1, 9, 5, 20)),
				"the box round the badge's corners");
		String marker = source("client/ui/marker/MarkerRenderer.java");
		String draw = between(marker, "protectedvoidrender(PoseStackposeStack,", "protectedvoidrenderAt(");
		check(draw.contains("floatalpha=Handler.clearance(poseStack,diff);")
				&& draw.indexOf("RenderSystem.setShaderColor(1.0F,1.0F,1.0F,alpha);") < draw.indexOf("renderAt(poseStack,marker,")
				&& draw.indexOf("renderAt(poseStack,marker,") < draw.indexOf("RenderSystem.setShaderColor(1.0F,1.0F,1.0F,1.0F);"),
				"each marker is drawn at its clearance and the colour put back after it");
		check(between(marker, "protectedvoidrenderAt(", "protectedvoidrenderIcon(").contains("floatscale=markerScale(distance);")
				&& marker.contains("floatscale=markerScale(distance)*0.8F;"),
				"the box is measured at the size renderAt draws the marker");
		check(between(marker, "publicstaticvoidrenderMarkers(", "RENDERERS.forEach(").contains("noteActionBar("),
				"the message is read before the markers are drawn");
		String gui = source("mixin/entity_like_player/puppetcontrol/client/GuiAccessor.java");
		check(gui.contains("@Accessor(\"overlayMessageString\")") && gui.contains("@Accessor(\"overlayMessageTime\")"),
				"the action bar's message and its time are read from the Gui");
	}

	// G5-D9: the settings Gold Experience and Requiem both show on the Stands page share one text: it names neither Stand.
	private static void verifySharedSpecialText() {
		for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String special : List.of("orderCooldownScale", "orderStaminaScale", "ordersPerIssue", "geneLibrary")) {
				String key = "jojo_ripples.config.stand.special." + special + ".tooltip";
				String text = lang.has(key) ? lang.get(key).getAsString() : "";
				check(!text.isEmpty() && !text.contains("Gold Experience") && !text.contains("黄金体验") && !text.contains("黃金體驗"),
						locale + " " + key + " is Requiem's too: " + text);
			}
		}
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
		List<Component> idle = LifeformPointsMeter.tooltip(LifeformBudgetView.NONE, 0);
		check(idle.size() == 2 && key(idle.get(1)).endsWith("tooltip.release"),
				"no record held: the title and how points are freed, no line saying none is held: " + idle.size());
		texts.addAll(idle);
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
	// the paging keys reach the list from the search, whose letters never close the menu; the Hamon window and its slots.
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
		check(list.contains("HamonWindow.slot(graphics,theme,left,slotY,revertible?HamonWindow.Slot.OPEN:HamonWindow.Slot.CLOSED);")
				&& list.contains("extendsHamonList<GoldExperienceLifeformList.Entry>") && !list.contains("PaperKit.slotFrame")
				&& !list.contains("PaperKit.ACCENT_FILL") && !list.contains("TILE"),
				"rows in Hamon slots, open while they can be reverted; no paper frame, flat tag or tile");
		check(list.contains("Button.builder(Component.empty(),pressed->act())") && !list.contains("PaperKit.Action"),
				"Revert and Remove are vanilla buttons that act");
		check(screen.contains("HamonWindow.frame(graphics,theme,window);") && screen.contains("renderTabs(graphics,this,theme);")
				&& screen.contains("renderTabTooltip(graphics,this,mouseX,mouseY,false);") && screen.contains("newHamonSearchField(")
				&& !screen.contains("PaperKit.WINDOW") && !screen.contains("TooltipParams") && !screen.contains("LifeformClearButton"),
				"the menu in the Hamon window: the theme's tabs, vanilla tooltips, the kit's search box");

		// P-GE-02: picking a row never reverts or forgets it; a revertible row has its own Revert button, a permanent row
		// its own Remove button, which only takes it off the panel
		check(list.contains("publicvoidonPress(){}") && !list.contains("screen.variationHeld()")
				&& !screen.contains("variationHeld(") && !list.contains("hasShiftDown") && !screen.contains("hasShiftDown"),
				"a pick on the row still reverts or forgets it");
		check(list.contains("caseREVERT->screen.requestRevert(row);") && list.contains("caseFORGET->screen.requestForget(row);")
				&& list.contains("returnrevertible?REVERT:permanent?FORGET:NONE;"), "the row's own button does not revert or remove");
		check(list.contains("returnaction.visible?List.of(action,button):List.of(button);"),
				"a click on the row's button is taken by the row first");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String key : List.of("menu.counting", "menu.copy", "menu.permanent")) {
				check(lang.has(LifeformPointsMeter.TEXT + key), locale + " misses " + key);
			}
			for (String key : List.of("action.revert", "action.forget", "tooltip.permanent")) {
				check(lang.has("jojo_ripples.lifeforms." + key), locale + " misses " + key);
			}
			check(!lang.has("jojo_ripples.lifeforms.tooltip.revert") && !lang.has("jojo_ripples.lifeforms.tooltip.permanent.forget"),
					locale + " still tells to click the row or hold a key");
			check(lang.get(LifeformPointsMeter.TEXT + "menu.counting").getAsString().contains("%s")
					&& lang.get(LifeformPointsMeter.TEXT + "menu.copy").getAsString().contains("%s"), locale + " takes the time");
		}
	}

	// P-GE-05: a lifeform named as its kind reads its name once, as on the Followers rows; the discovery toast wears the
	// user's own lifeform Stand (Requiem's too) in its active skin
	private static void verifyNameOnceAndOwnStandIcon() {
		String list = source("impl/stands/goldexperience/client/GoldExperienceLifeformList.java");
		check(list.split(java.util.regex.Pattern.quote("FollowerRosterList.title(row.name(),this::kind)"), -1).length == 3
				&& !list.contains(".append(row.name()).append(\"\").append(kind())"), "the row and its narration repeat a name");
		String toast = source("impl/stands/goldexperience/client/MetEntityTypeToast.java");
		check(toast.contains("power.hasPower()&&GoldExperienceLifeformRoster.revertAbility(power)!=null")
				&& !toast.contains("power.getPowerType()==ModStands.GOLD_EXPERIENCE.get()"),
				"the discovery toast shows Gold Experience whatever lifeform Stand the user has");
	}

	// The lifeform menu's meter from the roster packet: its budget, and as records the rows still holding points (a
	// counting one until it turns permanent, a gene copy until it turns back); a copy's time counts on from the rows.
	// R775 UI review: a key GLFW knows only by its scancode (a JIS conversion key) opens the menu like any other: down while
	// the input handler holds its press, so its repeats never close the menu, let go when its release comes to the menu
	private static void verifyMenuScancodeKey() {
		ClientKey conversion = ClientKey.make(InputConstants.Type.SCANCODE, 121);
		check(GoldExperienceLifeformsScreen.releasesOpeningScancode(conversion, GLFW.GLFW_KEY_UNKNOWN, 121),
				"the opening key's release does not let go of it");
		check(!GoldExperienceLifeformsScreen.releasesOpeningScancode(conversion, GLFW.GLFW_KEY_UNKNOWN, 123)
				&& !GoldExperienceLifeformsScreen.releasesOpeningScancode(ClientKey.make(InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G),
						GLFW.GLFW_KEY_G, 34)
				&& !GoldExperienceLifeformsScreen.releasesOpeningScancode(null, GLFW.GLFW_KEY_UNKNOWN, 121),
				"another key's release lets go of the opening key");
		String screen = source("impl/stands/goldexperience/client/GoldExperienceLifeformsScreen.java");
		check(screen.contains("caseSCANCODE->!scancodeLetGo&&minecraft.isWindowActive()&&InputHandler.getInstance().isHeld(key,null);"),
				"a scancode key is let go at once, so its repeats close the menu it opened");
		check(screen.contains("publicbooleankeyReleased(intkeyCode,intscanCode,intmodifiers){if(releasesOpeningScancode(openedBy,"
				+ "keyCode,scanCode)){scancodeLetGo=true;}returnsuper.keyReleased(keyCode,scanCode,modifiers);}"),
				"the menu misses the opening key's release");
	}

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
