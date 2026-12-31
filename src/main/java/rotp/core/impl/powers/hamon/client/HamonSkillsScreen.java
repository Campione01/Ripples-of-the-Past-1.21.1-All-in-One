package rotp.core.impl.powers.hamon.client;

import rotp.core.client.ui.utils.CjkText;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.screen_jojomenu.PaperButton;
import rotp.core.client.ui.screen_jojomenu.PlaceholderScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.Scrolling;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.unlockableskill.ClLearnSkillPacket;
import rotp.core.powersystem.unlockableskill.UnlockableSkill;
import rotp.core.impl.powers.hamon.ClHamonPickTechniquePacket;
import rotp.core.impl.powers.hamon.ClHamonResetSkillsButtonPacket;
import rotp.core.impl.powers.hamon.ClHamonResetSkillsButtonPacket.HamonSkillsTab;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonSkillDefinition;
import rotp.core.impl.powers.hamon.HamonSkillDefinition.HamonSkillBranch;
import rotp.core.impl.powers.hamon.HamonTechnique;
import rotp.core.impl.powers.hamon.HamonTechniqueDefinition;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.util.functions.OptionalText;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public class HamonSkillsScreen extends PlaceholderScreen {
	private static final ResourceLocation HAMON_WINDOW = JojoMod.resLoc("textures/gui/hamon_window.png");
	private static final ResourceLocation HAMON_SKILLS = JojoMod.resLoc("textures/gui/hamon_window_2.png");
	private static final int WINDOW_THIN_BORDER = 9;
	private static final int WINDOW_UPPER_BORDER = 18;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int DIM_TEXT_COLOR = 0xFFA7A7A7;
	private static final int LOCKED_COLOR = 0xFFFF6B6B;
	private static final int LEARNED_COLOR = 0xFF76FF76;
	// the faint track of the Hamon pages' thin bars (HamonStatsScreen, HamonIntroScreen)
	private static final int BAR_TRACK_COLOR = 0x33000000;
	// hamon_window_2.png: the 1.16 sunken description frame (a line of 1 round 200 x 46) and the dark panel under it
	private static final int CARD_FRAME_U = 54;
	private static final int CARD_FRAME_V = 158;
	private static final int CARD_FRAME_WIDTH = 200;
	private static final int CARD_FRAME_HEIGHT = 46;
	private static final int CARD_FRAME_EDGE = 1;
	private static final int CARD_PANEL_U = 55;
	private static final int CARD_PANEL_V = 209;
	private static final int CARD_PANEL_WIDTH = 198;
	private static final int CARD_PANEL_HEIGHT = 44;
	private static final int SKILL_ACTION_BUTTON_X = 144;
	private static final int TECHNIQUE_BUTTON_Y = 191;
	private static final int LIST_X = 16;
	private static final int LIST_Y = 48;
	private static final int LIST_WIDTH = 92;
	private static final int LIST_HEIGHT = TECHNIQUE_BUTTON_Y - LIST_Y - 7;
	private static final int DETAIL_X = 118;
	private static final int DETAIL_Y = 48;
	private static final int DETAIL_WIDTH = 96;
	private static final int SKILL_BOX_SIZE = 26;
	private static final int SKILL_ICON_SIZE = 16;
	private static final int SKILL_TREE_START_Y = 114;
	private static final int SKILL_TREE_BRANCH_WIDTH = 68;
	private static final int TECHNIQUE_CARD_ICON_SIZE = 18;
	private static final int TECHNIQUE_CARD_ICON_GAP = 2;
	private static final int TECHNIQUE_CARD_ICONS_PER_ROW = 4;
	private static final int TECHNIQUE_SLOT_SIZE = 28;
	private static final int TECHNIQUE_SLOT_GAP = 2;
	private static final int TECHNIQUE_SLOTS_PER_ROW = 3;
	private static final int TECHNIQUE_SLOTS_Y = DETAIL_Y + 27;
	private static final int TREE_TEXT_BOTTOM = 89;
	private static final int DOUBLE_CLICK_TICKS = 7;
	private static final DecimalFormat PERCENTAGE_FORMAT = new DecimalFormat("#.#", DecimalFormatSymbols.getInstance(Locale.ROOT));
	private static final Map<HamonSkillBranch, Integer> BRANCH_INDEX = new EnumMap<>(HamonSkillBranch.class);

	static {
		BRANCH_INDEX.put(HamonSkillBranch.OVERDRIVE, 0);
		BRANCH_INDEX.put(HamonSkillBranch.INFUSION, 1);
		BRANCH_INDEX.put(HamonSkillBranch.FLEXIBILITY, 2);
		BRANCH_INDEX.put(HamonSkillBranch.HEALING, 0);
		BRANCH_INDEX.put(HamonSkillBranch.ATTRACTANT_REPELLENT, 1);
		BRANCH_INDEX.put(HamonSkillBranch.BODY_MANIPULATION, 2);
	}

	private final View view;
	private final Scrolling listScrolling = new Scrolling(LIST_HEIGHT, 0);
	private final Scrolling detailScrolling = new Scrolling(40, 0);
	private final ScrollGrip listGrip = new ScrollGrip(listScrolling, 12);
	private final ScrollGrip detailGrip = new ScrollGrip(detailScrolling, 5);
	@Nullable private HamonSkillDefinition selectedSkill;
	@Nullable private HamonTechniqueDefinition selectedTechnique;
	private Button learnSkillButton;
	private Button resetSkillsButton;
	private Button learnAllSkillsButton;
	private Button pickTechniqueButton;
	@Nullable private HamonTechniqueDefinition pickTooltipTechnique;
	private int detailAreaTop = DETAIL_Y;
	private int generalHeaderBottom;
	private int screenTicks;
	private int lastSkillClickTick = -DOUBLE_CLICK_TICKS;
	@Nullable private HamonSkillDefinition lastClickedSkill;

	public HamonSkillsScreen(Component title, TabCategory category, Tab tab, View view) {
		super(title, category, tab, HAMON_WINDOW);
		this.view = view;
		if (view == View.TECHNIQUE) {
			// open on the picked technique; with none, the tab description shows first (1.16)
			HamonData data = currentHamonData();
			HamonTechnique current = data != null ? data.getCharacterTechnique() : null;
			this.selectedTechnique = current != null ? techniqueDefinition(current.getName()) : null;
		}
	}

	@Nullable
	private static HamonData currentHamonData() {
		Player player = Minecraft.getInstance().player;
		return player != null ? PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElse(null) : null;
	}

	@Override
	public void tick() {
		super.tick();
		screenTicks++;
	}

	@Override
	protected void init() {
		int x = getWindowX(this);
		int y = getWindowY(this);
		int skillsButtonY = view == View.TECHNIQUE ? y + TECHNIQUE_BUTTON_Y : y + 92;

		learnSkillButton = addRenderableWidget(new PaperButton(x + SKILL_ACTION_BUTTON_X, skillsButtonY, 72, 20,
				Component.translatable("hamon.learnButton"),
				button -> {
					if (selectedSkill != null) {
						PacketDistributor.sendToServer(ClLearnSkillPacket.learnSkill(
								PowerClass.PLAYER_POWER, ModPlayerPowers.HAMON.get().getId(), selectedSkill.name()));
					}
				}));
		resetSkillsButton = addRenderableWidget(new PaperButton(x + 16, skillsButtonY, 58, 20,
				Component.translatable("hamon.resetButton"),
				button -> {
					if (view.resetTab != null) {
						PacketDistributor.sendToServer(ClHamonResetSkillsButtonPacket.resetTab(view.resetTab));
					}
				}));
		resetSkillsButton.setTooltip(Tooltip.create(Component.translatable("hamon.reset_creative_only")));
		learnAllSkillsButton = addRenderableWidget(new PaperButton(x + 80, skillsButtonY, 60, 20,
				Component.translatable("jojo_ripples.stand_skills.learn_all"),
				button -> PacketDistributor.sendToServer(ClLearnSkillPacket.learnAll(
						PowerClass.PLAYER_POWER, ModPlayerPowers.HAMON.get().getId()))));
		learnAllSkillsButton.setTooltip(Tooltip.create(Component.translatable("jojo_ripples.note.creative_only")));
		pickTechniqueButton = addRenderableWidget(new PaperButton(x + SKILL_ACTION_BUTTON_X, y + TECHNIQUE_BUTTON_Y, 72, 20,
				Component.translatable("hamon.pick_technique"),
				button -> {
					if (selectedTechnique != null) {
						PacketDistributor.sendToServer(ClHamonPickTechniquePacket.pickTechnique(selectedTechnique.name()));
					}
				}));
		pickTooltipTechnique = null;
	}

	/** 1.16's tile under the page (its HamonTabGui): before the buttons, which are drawn before the frame. */
	@Override
	public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(gui, mouseX, mouseY, partialTick);
		HamonWindow.inside(gui, HamonThemes.neutral(),
				new Box(getWindowX(this), getWindowY(this), getWindowWidth(), getWindowHeight()).inside(), 0F);
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		super.render(gui, mouseX, mouseY, partialTick);
		// a bar not drawn this frame takes no clicks
		listGrip.bar(0, 0, 0, 0);
		detailGrip.bar(0, 0, 0, 0);

		Player player = Minecraft.getInstance().player;
		HamonData data = player != null ? PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElse(null) : null;
		PlayerPower held = player != null ? PlayerPower.get(player) : null;
		PlayerPower playerPower = held != null ? held.heldPower(ModPlayerPowers.HAMON.get()) : null;
		int x = getWindowX(this);
		int y = getWindowY(this);

		gui.drawString(font, view.title(), x + 16, y + 18, TEXT_COLOR, false);
		if (data == null || playerPower == null) {
			setButtonsVisible(false);
			return;
		}

		if (view.stat != null && selectedSkill == null) {
			renderGeneralHeader(gui, data, x, y);
		}

		updateButtons(data, playerPower, player);
		SkillNode hoveredNode = null;
		if (view == View.TECHNIQUE && HamonTechnique.techniquesLocked(data)) {
			// 1.16 HamonTechniqueTabGui.isLocked: the tab only shows the unlock level
			selectedSkill = null;
			renderTechniquesLocked(gui, data, x, y);
			renderTechniqueHeader(gui, data, x, y, mouseX, mouseY);
			renderTabTooltip(gui, this, mouseX, mouseY);
			return;
		}
		TechniqueCard hoveredCard = null;
		HamonSkillDefinition hoveredTechniqueSkill = null;
		if (view == View.TECHNIQUE) {
			List<TechniqueCard> cards = buildTechniqueCards();
			listScrolling.setContentsHeight(cards.stream().mapToInt(card -> card.y + card.height).max().orElse(0));
			hoveredCard = getHoveredTechniqueCard(cards, mouseX, mouseY);
			hoveredTechniqueSkill = getHoveredTechniqueCardSkill(hoveredCard, mouseX, mouseY);
			renderTechniqueCards(gui, cards, hoveredCard, data, playerPower, player);
			listGrip.bar(x + LIST_X + LIST_WIDTH + 1, y + LIST_Y, 2, LIST_HEIGHT)
					.area(x + LIST_X, y + LIST_Y, x + LIST_X + LIST_WIDTH, y + LIST_Y + LIST_HEIGHT)
					.renderThin(gui, BAR_TRACK_COLOR, DIM_TEXT_COLOR);
		}
		else {
			List<SkillNode> nodes = buildSkillNodes();
			hoveredNode = getHoveredSkillNode(nodes, mouseX, mouseY);
			renderGeneralSkillTree(gui, nodes, hoveredNode, data, playerPower, player);
		}
		renderDetails(gui, data, playerPower, player, mouseX, mouseY);
		if (view == View.TECHNIQUE) {
			renderTechniqueHeader(gui, data, x, y, mouseX, mouseY);
			renderTechniqueCardTooltip(gui, hoveredCard, hoveredTechniqueSkill, mouseX, mouseY);
		}
		renderGeneralGuidanceTooltips(gui, data, mouseX, mouseY, x, y);
		if (hoveredNode != null) {
			renderSkillNodeTooltip(gui, hoveredNode.skill, data, mouseX, mouseY);
		}
		else if (view.stat != null) {
			renderBranchDescTooltip(gui, mouseX, mouseY);
		}
		renderTabTooltip(gui, this, mouseX, mouseY);
	}

	private void renderTechniqueHeader(GuiGraphics gui, HamonData data, int x, int y, int mouseX, int mouseY) {
		String techniqueName = data.getCharacterTechniqueName();
		Component selected = techniqueName.isEmpty() ? Component.literal("-") : Component.translatable("hamon.technique." + techniqueName);
		Component header = Component.translatable("jojo_ripples.hamon.technique.selected", selected);
		int headerWidth = DETAIL_X + DETAIL_WIDTH - LIST_X;
		List<FormattedCharSequence> lines = CjkText.split(font, header, headerWidth);
		// Two lines fit between the tab title and the list without moving either.
		if (lines.size() == 2) {
			gui.drawString(font, lines.get(0), x + LIST_X, y + 28, TEXT_COLOR, false);
			gui.drawString(font, lines.get(1), x + LIST_X, y + 38, TEXT_COLOR, false);
		}
		else {
			gui.drawString(font, trimToWidth(header, headerWidth), x + LIST_X, y + 31, TEXT_COLOR, false);
		}
		if (lines.size() > 2 && mouseX >= x + LIST_X && mouseX < x + LIST_X + headerWidth
				&& mouseY >= y + 28 && mouseY < y + LIST_Y) {
			gui.renderTooltip(font, lines, mouseX, mouseY);
		}
	}

	private void renderTechniquesLocked(GuiGraphics gui, HamonData data, int x, int y) {
		int lineY = y + LIST_Y + 12;
		// techniques disabled by config: blank tab, not "level 2147483647"
		for (Component locked : HamonSkillsText.techniquesLockedLines(data.techniquesEnabled(), HamonData.techniqueSkillRequirement(0))) {
			for (FormattedCharSequence line : CjkText.split(font, locked, 200)) {
				gui.drawString(font, line, x + getWindowWidth() / 2 - font.width(line) / 2, lineY, TEXT_COLOR, false);
				lineY += 10;
			}
		}
	}

	// 1.16 HamonSkillElementLearnable tooltip: name, then the missing prerequisites in red
	private void renderSkillNodeTooltip(GuiGraphics gui, HamonSkillDefinition skill, HamonData data, int mouseX, int mouseY) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("hamonSkill." + skill.name() + ".name"));
		List<String> missing = skill.prerequisiteSkills().stream()
				.filter(prerequisite -> !data.isSkillUnlocked(prerequisite))
				.collect(Collectors.toList());
		if (!missing.isEmpty()) {
			lines.add(Component.translatable("hamon.skill.required_skills_list").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			for (String prerequisite : missing) {
				lines.add(Component.translatable("hamonSkill." + prerequisite + ".name").withStyle(ChatFormatting.RED));
			}
		}
		gui.renderComponentTooltip(font, lines, mouseX, mouseY);
	}

	// 1.16 HamonGeneralSkillsTabGui: the strip above each branch column shows the branch description
	private void renderBranchDescTooltip(GuiGraphics gui, int mouseX, int mouseY) {
		int originX = getWindowX(this) + WINDOW_THIN_BORDER;
		int originY = getWindowY(this) + WINDOW_UPPER_BORDER;
		int branchColumn = HamonSkillsText.hoveredBranchColumn(mouseX - originX, mouseY - originY, SKILL_TREE_START_Y, view.branches.length);
		if (branchColumn < 0) {
			return;
		}
		for (HamonSkillBranch branch : view.branches) {
			if (BRANCH_INDEX.getOrDefault(branch, 0) == branchColumn) {
				Component description = HamonSkillsText.branchDesc(branch);
				if (OptionalText.says(description)) {
					gui.renderTooltip(font, CjkText.split(font, description, HamonSkillsText.BRANCH_DESC_WRAP), mouseX, mouseY);
				}
				return;
			}
		}
	}

	private void renderGeneralHeader(GuiGraphics gui, HamonData data, int x, int y) {
		int statLevel = view.stat == HamonData.HamonStat.STRENGTH
				? data.getHamonStrengthLevel()
				: data.getHamonControlLevel();
		Component levelText = view.stat == HamonData.HamonStat.STRENGTH
				? Component.translatable("hamon.strength_level", statLevel, HamonData.MAX_STAT_LEVEL)
				: Component.translatable("hamon.control_level", statLevel, HamonData.MAX_STAT_LEVEL);
		gui.drawString(font, levelText, x + 16, y + 31, TEXT_COLOR, false);

		int points = data.getSkillPoints(view.stat);
		Component pointsText = Component.translatable("hamon.skill_points", points);
		int pointsX = x + 202 - font.width(pointsText);
		int pointsY = pointsX < x + 22 + font.width(levelText) ? y + 42 : y + 31;
		generalHeaderBottom = pointsY + 11;
		gui.drawString(font, pointsText, pointsX, pointsY, points > 0 ? LEARNED_COLOR : LOCKED_COLOR, false);
		gui.drawString(font, Component.literal("?"), x + 207, pointsY, DIM_TEXT_COLOR, false);

		if (points > 0) {
			boolean teacherNearby = data.getTeacherSkills() != null;
			BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_WINDOW,
					x + 205, y + 19, 8, 8, 1,
					teacherNearby ? 248 : 239, 206, 8, 8, 256, 256,
					BlitFloat.NO_TINT);
		}
	}

	private void renderGeneralGuidanceTooltips(GuiGraphics gui, HamonData data,
			int mouseX, int mouseY, int x, int y) {
		if (view.stat == null) {
			return;
		}
		if (selectedSkill == null && mouseX >= x + 204 && mouseX < x + 215
				&& mouseY >= y + 29 && mouseY < y + 53) {
			gui.renderComponentTooltip(font, List.of(nextSkillPointHint(data)), mouseX, mouseY);
			return;
		}
		// with a teacher near, the lit mark says enough; without one, why the points wait
		if (selectedSkill == null && data.getSkillPoints(view.stat) > 0 && data.getTeacherSkills() == null
				&& mouseX >= x + 203 && mouseX < x + 215 && mouseY >= y + 17 && mouseY < y + 29) {
			gui.renderComponentTooltip(font, List.of(Component.translatable("hamon.unspent_points_no_teacher")), mouseX, mouseY);
		}
	}

	private Component nextSkillPointHint(HamonData data) {
		int statLevel = view.stat == HamonData.HamonStat.STRENGTH
				? data.getHamonStrengthLevel()
				: data.getHamonControlLevel();
		if (statLevel >= HamonData.MAX_STAT_LEVEL) {
			return Component.translatable("hamon.max_skill_points");
		}
		String key = view.stat == HamonData.HamonStat.STRENGTH
				? "hamon.next_point.strength"
				: "hamon.next_point.control";
		return Component.translatable(key, data.nextSkillPointLvl(view.stat));
	}

	private void setButtonsVisible(boolean visible) {
		learnSkillButton.visible = visible;
		resetSkillsButton.visible = visible;
		learnAllSkillsButton.visible = visible;
		pickTechniqueButton.visible = visible;
	}

	private void updateButtons(HamonData data, PlayerPower playerPower, Player player) {
		boolean creative = player != null && player.isCreative();
		UnlockableSkill unlockable = selectedSkill != null ? data.getAllSkills().get(selectedSkill.name()) : null;
		ConditionCheck canLearn = unlockable != null ? unlockable.canUnlockFromMenu(playerPower, data) : ConditionCheck.NEGATIVE;
		boolean selectedLearned = selectedSkill != null && data.isSkillUnlocked(selectedSkill.name());
		boolean noTechnique = view == View.TECHNIQUE && data.getCharacterTechnique() == null;
		// with the limit lifted a character's technique picks the character along
		boolean picksAlong = noTechnique && selectedTechnique != null && data.isTechniqueLimitLifted()
				&& selectedSkill != null && perkTechnique(selectedSkill) == null;
		boolean needsTechniquePick = noTechnique && !picksAlong;
		boolean automaticPerk = !creative && perkTechnique(selectedSkill) != null;
		boolean techniqueLocked = view == View.TECHNIQUE && HamonTechnique.techniquesLocked(data);
		learnSkillButton.visible = !techniqueLocked && selectedSkill != null && !selectedLearned && !needsTechniquePick && !automaticPerk;
		learnSkillButton.active = unlockable != null && (creative || canLearn.isPositive());
		Component warning = creative ? null : canLearn.getWarning();
		learnSkillButton.setTooltip(warning != null ? Tooltip.create(warning.plainCopy().withStyle(ChatFormatting.RED))
				: picksAlong ? Tooltip.create(pickTechniqueTooltip(selectedTechnique)) : null);

		resetSkillsButton.visible = !techniqueLocked && selectedSkill == null && view.resetTab != null && HamonData.canResetTab(player, view.resetTab);
		learnAllSkillsButton.visible = selectedSkill == null && creative;
		pickTechniqueButton.visible = !techniqueLocked && needsTechniquePick && selectedTechnique != null;
		HamonTechnique technique = selectedTechnique != null ? ModHamonSkills.techniqueByName(selectedTechnique.name()) : null;
		pickTechniqueButton.active = technique != null && technique.canPick(data);
		if (pickTechniqueButton.visible && pickTooltipTechnique != selectedTechnique) {
			pickTooltipTechnique = selectedTechnique;
			pickTechniqueButton.setTooltip(Tooltip.create(pickTechniqueTooltip(selectedTechnique)));
		}
	}

	// 1.16 HamonTechniqueTabGui pick tooltip: branch buffs, then the one-technique rule (once in the tab's description)
	// and the no-reset warning
	private Component pickTechniqueTooltip(HamonTechniqueDefinition technique) {
		List<Component> lines = new ArrayList<>();
		List<Map.Entry<HamonSkillBranch, Float>> buffs = sortedBranchBuffs(technique);
		if (!buffs.isEmpty()) {
			lines.add(Component.translatable("hamon.technique.skill_buff1").withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
			for (Map.Entry<HamonSkillBranch, Float> entry : buffs) {
				lines.add(Component.translatable("hamon.technique.skill_buff.branch", branchTitle(entry.getKey()),
						PERCENTAGE_FORMAT.format(entry.getValue() * 100.0F)).withStyle(ChatFormatting.GREEN));
			}
		}
		lines.add(Component.literal(" "));
		HamonData data = currentHamonData();
		if (!HamonData.mixHamonTechniques() && (data == null || !data.getForm().liftsTechniqueLimit())) {
			lines.add(Component.translatable("hamon.techniques.tab.desc.only_one").withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
		}
		lines.add(Component.translatable("hamon.technique.no_reset_warning").withStyle(ChatFormatting.ITALIC, ChatFormatting.RED));
		MutableComponent tooltip = Component.empty();
		for (int i = 0; i < lines.size(); i++) {
			if (i > 0) {
				tooltip.append("\n");
			}
			tooltip.append(lines.get(i));
		}
		return tooltip;
	}

	private static List<Map.Entry<HamonSkillBranch, Float>> sortedBranchBuffs(HamonTechniqueDefinition technique) {
		return technique.branchEfficiencies().entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.collect(Collectors.toList());
	}

	private List<TechniqueCard> buildTechniqueCards() {
		List<TechniqueCard> cards = new ArrayList<>();
		int y = 0;
		for (HamonTechniqueDefinition technique : ModHamonSkills.TECHNIQUE_DEFINITIONS) {
			int icons = techniqueCardSkills(technique).size() + (hasSoapHint(technique) ? 1 : 0);
			int iconRows = Math.max(1, (icons + TECHNIQUE_CARD_ICONS_PER_ROW - 1) / TECHNIQUE_CARD_ICONS_PER_ROW);
			int height = 22 + iconRows * (TECHNIQUE_CARD_ICON_SIZE + TECHNIQUE_CARD_ICON_GAP);
			cards.add(new TechniqueCard(technique, y, height));
			y += height + 4;
		}
		return cards;
	}

	private List<SkillNode> buildSkillNodes() {
		List<SkillNode> nodes = new ArrayList<>();
		int originX = getWindowX(this) + WINDOW_THIN_BORDER;
		int originY = getWindowY(this) + WINDOW_UPPER_BORDER;
		for (HamonSkillBranch branch : view.branches) {
			int branchIndex = BRANCH_INDEX.getOrDefault(branch, 0);
			List<HamonSkillDefinition> branchSkills = ModHamonSkills.SKILL_DEFINITIONS.stream()
					.filter(skill -> skill.branch() == branch)
					.collect(Collectors.toList());
			Map<String, Integer> tierCache = new HashMap<>();
			for (HamonSkillDefinition skill : branchSkills) {
				tierForSkill(skill, branch, tierCache);
			}
			for (int tier = 0; tier <= 2; tier++) {
				final int tierIndex = tier;
				List<HamonSkillDefinition> tierSkills = branchSkills.stream()
						.filter(skill -> tierCache.getOrDefault(skill.name(), 0) == tierIndex)
						.collect(Collectors.toList());
				int tierSize = tierSkills.size();
				for (int tierI = 0; tierI < tierSize; tierI++) {
					int gridX = tierSize == 1 ? 1 : tierI * (int) Math.ceil(3.0F / tierSize);
					int nodeX = originX + 9 + branchIndex * SKILL_TREE_BRANCH_WIDTH + 3 + gridX * 13;
					int nodeY = originY + SKILL_TREE_START_Y + tier * (tier < 2 ? 26 : 27);
					nodes.add(new SkillNode(tierSkills.get(tierI), nodeX, nodeY, tier == 2));
				}
			}
		}
		return nodes;
	}

	private int tierForSkill(HamonSkillDefinition skill, HamonSkillBranch branch, Map<String, Integer> tierCache) {
		Integer cached = tierCache.get(skill.name());
		if (cached != null) {
			return cached;
		}
		int tier = 0;
		for (String prerequisite : skill.prerequisiteSkills()) {
			HamonSkillDefinition prerequisiteSkill = ModHamonSkills.definitionFor(prerequisite);
			if (prerequisiteSkill != null && prerequisiteSkill.branch() == branch) {
				tier = Math.max(tier, tierForSkill(prerequisiteSkill, branch, tierCache) + 1);
			}
		}
		tier = Math.min(tier, 2);
		tierCache.put(skill.name(), tier);
		return tier;
	}

	private void renderGeneralSkillTree(GuiGraphics gui, List<SkillNode> nodes, @Nullable SkillNode hovered,
			HamonData data, PlayerPower playerPower, Player player) {
		int originX = getWindowX(this) + WINDOW_THIN_BORDER;
		int originY = getWindowY(this) + WINDOW_UPPER_BORDER;
		for (HamonSkillBranch branch : view.branches) {
			int branchIndex = BRANCH_INDEX.getOrDefault(branch, 0);
			int centerX = originX + 9 + branchIndex * SKILL_TREE_BRANCH_WIDTH + 3 + 13 + 13;
			// 1.16: full name wrapped at 75 px, one line per font line
			List<FormattedCharSequence> titleLines = HamonSkillsText.branchTitleLines(branch, (text, width) -> CjkText.split(font, text, width));
			for (int line = 0; line < titleLines.size(); line++) {
				gui.drawCenteredString(font, titleLines.get(line), centerX,
						originY + SKILL_TREE_START_Y - 18 + line * HamonSkillsText.BRANCH_TITLE_LINE_HEIGHT, TEXT_COLOR);
			}
		}

		SkillNode selectedNode = findSkillNode(nodes, selectedSkill);
		// the titles leave blending off, and the overlays and the icons are half-transparent
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		for (SkillNode node : nodes) {
			renderSkillSquare(gui, node, data, playerPower, player, false, false);
		}
		if (selectedNode != null) {
			renderSkillSquare(gui, selectedNode, data, playerPower, player, true, false);
		}
		SkillNode requirementSource = selectedNode != null ? selectedNode : hovered;
		if (requirementSource != null) {
			for (String prerequisite : requirementSource.skill.prerequisiteSkills()) {
				if (!data.isSkillUnlocked(prerequisite)) {
					SkillNode missing = findSkillNode(nodes, ModHamonSkills.definitionFor(prerequisite));
					if (missing != null) {
						renderSkillSquare(gui, missing, data, playerPower, player, false, true);
					}
				}
			}
		}
		for (SkillNode node : nodes) {
			BlitFloat.blit(gui.pose(), Minecraft.getInstance(), skillIconPath(node.skill.name()),
					node.x + 5, node.y + 5, SKILL_ICON_SIZE, SKILL_ICON_SIZE, 0, BlitFloat.NO_TINT);
		}
		RenderSystem.disableBlend();
	}

	private void renderSkillSquare(GuiGraphics gui, SkillNode node, HamonData data, PlayerPower playerPower, Player player,
			boolean selectedOverlay, boolean requirementOverlay) {
		float textureX = selectedOverlay || requirementOverlay ? SKILL_BOX_SIZE : 0;
		float textureY = selectedOverlay ? (node.finalSkill ? 78 : 0)
				: requirementOverlay ? (node.finalSkill ? 104 : 26)
				: stateTextureY(node, data, playerPower, player);
		BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
				node.x, node.y, SKILL_BOX_SIZE, SKILL_BOX_SIZE, 0,
				textureX, textureY, SKILL_BOX_SIZE, SKILL_BOX_SIZE, 256, 256,
				BlitFloat.NO_TINT);
	}

	private int stateTextureY(SkillNode node, HamonData data, PlayerPower playerPower, Player player) {
		boolean learned = data.isSkillUnlocked(node.skill.name());
		boolean canLearn = canLearn(node.skill, data, playerPower, player);
		int base = node.finalSkill ? 78 : 0;
		return base + (learned ? 52 : canLearn ? 26 : 0);
	}

	private boolean canLearn(HamonSkillDefinition skill, HamonData data, PlayerPower playerPower, Player player) {
		if (player != null && player.isCreative()) {
			return true;
		}
		HamonTechniqueDefinition perk = perkTechnique(skill);
		if (perk != null) {
			HamonTechnique technique = ModHamonSkills.techniqueByName(perk.name());
			return technique != null && technique.canPick(data);
		}
		UnlockableSkill unlockable = data.getAllSkills().get(skill.name());
		return unlockable != null && unlockable.canUnlockFromMenu(playerPower, data).isPositive();
	}

	@Nullable
	private HamonTechniqueDefinition perkTechnique(@Nullable HamonSkillDefinition skill) {
		if (skill != null) {
			for (HamonTechniqueDefinition technique : ModHamonSkills.TECHNIQUE_DEFINITIONS) {
				if (technique.isTechniquePerk(skill.name())) {
					return technique;
				}
			}
		}
		return null;
	}

	private ResourceLocation skillIconPath(String skillName) {
		return JojoMod.resLoc("textures/hamon/" + skillName + ".png");
	}

	@Nullable
	private SkillNode findSkillNode(List<SkillNode> nodes, @Nullable HamonSkillDefinition skill) {
		if (skill == null) {
			return null;
		}
		for (SkillNode node : nodes) {
			if (Objects.equals(node.skill, skill)) {
				return node;
			}
		}
		return null;
	}

	@Nullable
	private SkillNode getHoveredSkillNode(List<SkillNode> nodes, double mouseX, double mouseY) {
		for (SkillNode node : nodes) {
			if (mouseX >= node.x && mouseX < node.x + SKILL_BOX_SIZE
					&& mouseY >= node.y && mouseY < node.y + SKILL_BOX_SIZE) {
				return node;
			}
		}
		return null;
	}

	private void renderTechniqueCards(GuiGraphics gui, List<TechniqueCard> cards,
			@Nullable TechniqueCard hoveredCard, HamonData data, PlayerPower playerPower, Player player) {
		int x = getWindowX(this) + LIST_X;
		int y = getWindowY(this) + LIST_Y;
		listScrolling.pushOffsetScissor(gui, y, x, x + LIST_WIDTH);
		for (TechniqueCard card : cards) {
			int cardY = y + card.y;
			boolean selected = Objects.equals(selectedTechnique, card.technique);
			boolean current = card.technique.name().equals(data.getCharacterTechniqueName());
			renderTechniqueCardFrame(gui, x, cardY, x + LIST_WIDTH - 2, cardY + card.height - 1, selected, card == hoveredCard);
			gui.drawString(font, trimToWidth(Component.translatable("hamon.technique." + card.technique.name()), LIST_WIDTH - 8),
					x + 3, cardY + 4, current ? LEARNED_COLOR : TEXT_COLOR, false);

			List<HamonSkillDefinition> cardSkills = techniqueCardSkills(card.technique);
			for (int i = 0; i < cardSkills.size(); i++) {
				int iconX = x + 3 + (i % TECHNIQUE_CARD_ICONS_PER_ROW) * (TECHNIQUE_CARD_ICON_SIZE + TECHNIQUE_CARD_ICON_GAP);
				int iconY = cardY + 18 + (i / TECHNIQUE_CARD_ICONS_PER_ROW) * (TECHNIQUE_CARD_ICON_SIZE + TECHNIQUE_CARD_ICON_GAP);
				HamonSkillDefinition skill = cardSkills.get(i);
				renderTechniqueCardIcon(gui, skill, iconX, iconY, data, playerPower, player,
						card.technique.isTechniquePerk(skill.name()));
			}
			if (hasSoapHint(card.technique)) {
				int i = cardSkills.size();
				int iconX = x + 3 + (i % TECHNIQUE_CARD_ICONS_PER_ROW) * (TECHNIQUE_CARD_ICON_SIZE + TECHNIQUE_CARD_ICON_GAP);
				int iconY = cardY + 18 + (i / TECHNIQUE_CARD_ICONS_PER_ROW) * (TECHNIQUE_CARD_ICON_SIZE + TECHNIQUE_CARD_ICON_GAP);
				BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
						iconX, iconY, TECHNIQUE_CARD_ICON_SIZE, TECHNIQUE_CARD_ICON_SIZE, 0,
						0, 0, 26, 26, 256, 256, BlitFloat.NO_TINT);
				gui.renderItem(new ItemStack(ModItems.SOAP.get()), iconX + 1, iconY + 1);
			}
		}
		listScrolling.pop(gui);
	}

	/**
	 * A technique card in the 1.16 Hamon window's own pieces (hamon_window_2.png): its sunken frame, black above and left, white
	 * below and right, round the card; its dark panel fills the selected card, and half shows under the mouse.
	 */
	private static void renderTechniqueCardFrame(GuiGraphics gui, int x0, int y0, int x1, int y1, boolean selected, boolean hovered) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		if (selected || hovered) {
			gui.setColor(1F, 1F, 1F, selected ? 1F : 0.5F);
			gui.blit(HAMON_SKILLS, x0 + 1, y0 + 1, x1 - x0 - 2, y1 - y0 - 2, CARD_PANEL_U, CARD_PANEL_V, CARD_PANEL_WIDTH, CARD_PANEL_HEIGHT, 256, 256);
			gui.setColor(1F, 1F, 1F, 1F);
		}
		int width = x1 - x0;
		int height = y1 - y0;
		int edge = CARD_FRAME_EDGE;
		int innerW = CARD_FRAME_WIDTH - 2 * edge;
		int innerH = CARD_FRAME_HEIGHT - 2 * edge;
		int u = CARD_FRAME_U;
		int v = CARD_FRAME_V;
		// corners as they are, edges stretched along, the inside left clear
		gui.blit(HAMON_SKILLS, x0, y0, u, v, edge, edge);
		gui.blit(HAMON_SKILLS, x1 - edge, y0, u + CARD_FRAME_WIDTH - edge, v, edge, edge);
		gui.blit(HAMON_SKILLS, x0, y1 - edge, u, v + CARD_FRAME_HEIGHT - edge, edge, edge);
		gui.blit(HAMON_SKILLS, x1 - edge, y1 - edge, u + CARD_FRAME_WIDTH - edge, v + CARD_FRAME_HEIGHT - edge, edge, edge);
		gui.blit(HAMON_SKILLS, x0 + edge, y0, width - 2 * edge, edge, u + edge, v, innerW, edge, 256, 256);
		gui.blit(HAMON_SKILLS, x0 + edge, y1 - edge, width - 2 * edge, edge, u + edge, v + CARD_FRAME_HEIGHT - edge, innerW, edge, 256, 256);
		gui.blit(HAMON_SKILLS, x0, y0 + edge, edge, height - 2 * edge, u, v + edge, edge, innerH, 256, 256);
		gui.blit(HAMON_SKILLS, x1 - edge, y0 + edge, edge, height - 2 * edge, u + CARD_FRAME_WIDTH - edge, v + edge, edge, innerH, 256, 256);
	}

	private void renderTechniqueCardTooltip(GuiGraphics gui, @Nullable TechniqueCard hoveredCard,
			@Nullable HamonSkillDefinition hoveredSkill, int mouseX, int mouseY) {
		if (hoveredSkill != null) {
			gui.renderComponentTooltip(font, skillTooltip(hoveredSkill), mouseX, mouseY);
		}
		else if (hoveredCard != null && hasSoapHint(hoveredCard.technique)
				&& hoveredTechniqueCardIcon(hoveredCard, mouseX, mouseY) == techniqueCardSkills(hoveredCard.technique).size()) {
			// 1.16 HamonCharacterTechniqueBox: Caesar's soap resource hint
			List<FormattedCharSequence> lines = new ArrayList<>();
			lines.add(Component.translatable("hamon.caesar_soap_hint.name").getVisualOrderText());
			lines.addAll(CjkText.split(font, Component.translatable("hamon.caesar_soap_hint.desc").withStyle(ChatFormatting.ITALIC), 200));
			gui.renderTooltip(font, lines, mouseX, mouseY);
		}
	}

	private static boolean hasSoapHint(HamonTechniqueDefinition technique) {
		return technique == ModHamonSkills.CAESAR_TECHNIQUE_DEF;
	}

	private List<HamonSkillDefinition> techniqueCardSkills(HamonTechniqueDefinition technique) {
		List<HamonSkillDefinition> skills = new ArrayList<>();
		// 1.16: death perks hidden while the synced keepHamonOnDeath is on
		boolean keepHamon = rotp.core.JojoModConfig.getCommonConfigInstance(true).keepHamonOnDeath.get();
		for (String skillName : technique.perksOnPick()) {
			HamonSkillDefinition skill = ModHamonSkills.definitionFor(skillName);
			if (skill != null && rotp.core.impl.powers.hamon.HamonUtil.isTechniquePerkShown(skillName, keepHamon)) {
				skills.add(skill);
			}
		}
		for (String skillName : technique.skillIds()) {
			HamonSkillDefinition skill = ModHamonSkills.definitionFor(skillName);
			if (skill != null) {
				skills.add(skill);
			}
		}
		return skills;
	}

	private void renderTechniqueCardIcon(GuiGraphics gui, HamonSkillDefinition skill, int x, int y,
			HamonData data, PlayerPower playerPower, Player player, boolean perk) {
		boolean learned = data.isSkillUnlocked(skill.name());
		int textureY = learned ? 52 : canLearn(skill, data, playerPower, player) ? 26 : 0;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
				x, y, TECHNIQUE_CARD_ICON_SIZE, TECHNIQUE_CARD_ICON_SIZE, 0,
				0, textureY, 26, 26, 256, 256, BlitFloat.NO_TINT);
		if (Objects.equals(selectedSkill, skill)) {
			BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
					x, y, TECHNIQUE_CARD_ICON_SIZE, TECHNIQUE_CARD_ICON_SIZE, 0,
					26, 0, 26, 26, 256, 256, BlitFloat.NO_TINT);
		}
		BlitFloat.blit(gui.pose(), Minecraft.getInstance(), skillIconPath(skill.name()),
				x + 3, y + 3, 12, 12, 0, BlitFloat.NO_TINT);
		RenderSystem.disableBlend();
		if (perk) {
			gui.fill(x + 1, y + 1, x + 4, y + 3, 0xFFFFD86A);
		}
	}

	private void renderDetails(GuiGraphics gui, HamonData data, PlayerPower playerPower, Player player,
			int mouseX, int mouseY) {
		int x = getWindowX(this) + DETAIL_X;
		int y = getWindowY(this) + DETAIL_Y;
		if (selectedSkill == null) {
			if (view == View.TECHNIQUE && selectedTechnique != null) {
				renderTechniqueDetails(gui, data, x, y, mouseX, mouseY);
			}
			else if (view != View.TECHNIQUE) {
				renderTabDescription(gui);
			}
			return;
		}

		boolean creative = player != null && player.isCreative();
		UnlockableSkill unlockable = data.getAllSkills().get(selectedSkill.name());
		ConditionCheck canLearn = unlockable != null ? unlockable.canUnlockFromMenu(playerPower, data) : ConditionCheck.NEGATIVE;
		boolean learned = data.isSkillUnlocked(selectedSkill.name());
		HamonTechniqueDefinition perk = perkTechnique(selectedSkill);
		boolean automaticPerk = perk != null && !creative;
		boolean available = creative || (automaticPerk ? canLearn(selectedSkill, data, playerPower, player) : canLearn.isPositive());
		Component skillName = Component.translatable("hamonSkill." + selectedSkill.name() + ".name");
		Component status = learned ? Component.translatable("jojo_ripples.hamon.skills.learned")
				: automaticPerk ? Component.translatable("jojo_ripples.hamon.skills.perk")
				: available ? Component.translatable("hamon.learnButton")
						: Component.translatable("jojo_ripples.hamon.skills.locked");
		int statusColor = learned ? LEARNED_COLOR : available ? TEXT_COLOR : LOCKED_COLOR;
		boolean treeView = view != View.TECHNIQUE;
		int detailWidth = treeView ? 192 : DETAIL_WIDTH - 5;
		if (treeView) {
			x = getWindowX(this) + 16;
			int statusX = getWindowX(this) + 208 - font.width(status);
			gui.drawString(font, trimToWidth(skillName, statusX - x - 6), x, getWindowY(this) + 31, TEXT_COLOR, false);
			gui.drawString(font, status, statusX, getWindowY(this) + 31, statusColor, false);
			y = getWindowY(this) + DETAIL_Y;
		}
		// The general tree occupies the lower half; keep its description above the action row.
		detailScrolling.uiHeight = treeView ? 40 : LIST_HEIGHT;
		int contentY = y;
		detailAreaTop = contentY;
		detailScrolling.pushOffsetScissor(gui, contentY, x, x + detailWidth);
		if (!treeView) {
			y = drawWrapped(gui, skillName, x, y, detailWidth, TEXT_COLOR) + 3;
			gui.drawString(font, status, x, y, statusColor, false);
			y += 13;
		}
		for (Component descLine : HamonSkillsText.descLines(selectedSkill)) {
			y = drawWrapped(gui, descLine, x, y, detailWidth, TEXT_COLOR);
		}
		y += 4;
		// translated skill and ability names, not registry ids
		if (!selectedSkill.prerequisiteSkills().isEmpty()) {
			y = drawWrapped(gui, Component.translatable("jojo_ripples.hamon.skills.prerequisites",
					HamonSkillsText.prerequisiteNames(selectedSkill.prerequisiteSkills())), x, y, detailWidth, DIM_TEXT_COLOR) + 3;
		}
		if (!selectedSkill.unlocksAbilities().isEmpty()) {
			y = drawWrapped(gui, Component.translatable("jojo_ripples.hamon.skills.unlocks",
					HamonSkillsText.abilityNames(selectedSkill.unlocksAbilities(), id -> abilityTranslationKey(playerPower, id))),
					x, y, detailWidth, DIM_TEXT_COLOR) + 3;
		}
		Component warning = canLearn.getWarning();
		if (!learned && automaticPerk) {
			boolean otherTechnique = data.getCharacterTechnique() != null
					&& !perk.name().equals(data.getCharacterTechniqueName());
			y = drawWrapped(gui, Component.translatable(otherTechnique
					? "jojo_ripples.hamon.skills.perk.other_technique"
					: "jojo_ripples.hamon.skills.perk.on_pick",
					Component.translatable("hamon.technique." + perk.name())),
					x, y, detailWidth, otherTechnique ? LOCKED_COLOR : TEXT_COLOR, true);
		}
		else if (!learned && warning != null && !creative) {
			y = drawWrapped(gui, warning.plainCopy().withStyle(ChatFormatting.RED), x, y, detailWidth, LOCKED_COLOR);
		}
		detailScrolling.pop(gui);
		detailScrolling.setContentsHeight(y - contentY);
		int[] bar = detailScrolling.getScrollBarBounds(0, 5);
		if (bar != null) {
			gui.fill(x + detailWidth + 1, contentY + bar[0], x + detailWidth + 3, contentY + bar[1], 0xFFA7A7A7);
		}
		detailGrip.bar(x + detailWidth + 1, contentY, 2, detailScrolling.uiHeight)
				.area(x, contentY, x + detailWidth, contentY + detailScrolling.uiHeight);
	}

	// 1.16 HamonTabGui: a skill tree's '<tab>.desc' while nothing is selected; the techniques' tab stays blank
	private void renderTabDescription(GuiGraphics gui) {
		int x = getWindowX(this) + 16;
		int top = Math.max(getWindowY(this) + DETAIL_Y, generalHeaderBottom);
		int width = 192;
		detailScrolling.uiHeight = getWindowY(this) + TREE_TEXT_BOTTOM - top;
		detailAreaTop = top;
		detailScrolling.pushOffsetScissor(gui, top, x, x + width);
		Component description = Component.translatable(view.titleKey + ".desc");
		int bottom = OptionalText.says(description) ? drawWrapped(gui, description, x, top, width, TEXT_COLOR) : top;
		detailScrolling.pop(gui);
		detailScrolling.setContentsHeight(bottom - top);
		int[] bar = detailScrolling.getScrollBarBounds(0, 5);
		if (bar != null) {
			gui.fill(x + width + 1, top + bar[0], x + width + 3, top + bar[1], 0xFFA7A7A7);
		}
		detailGrip.bar(x + width + 1, top, 2, detailScrolling.uiHeight).area(x, top, x + width, top + detailScrolling.uiHeight);
	}

	private boolean tabDescriptionShown() {
		return selectedSkill == null && view != View.TECHNIQUE;
	}

	private void renderTechniqueDetails(GuiGraphics gui, HamonData data, int x, int y, int mouseX, int mouseY) {
		gui.drawString(font, trimToWidth(Component.translatable("hamon.technique." + selectedTechnique.name()), DETAIL_WIDTH), x, y, TEXT_COLOR, false);
		y += 14;
		HamonTechnique current = data.getCharacterTechnique();
		if (current != null && current.getName().equals(selectedTechnique.name())) {
			gui.drawString(font, Component.translatable("jojo_ripples.hamon.skills.learned"), x, y, LEARNED_COLOR, false);
		}

		int slotsY = getWindowY(this) + TECHNIQUE_SLOTS_Y;
		renderTechniqueSlots(gui, data, x, slotsY, mouseX, mouseY);
		int slotRows = (HamonData.techniqueSlotsCount() + TECHNIQUE_SLOTS_PER_ROW - 1) / TECHNIQUE_SLOTS_PER_ROW;
		y = slotsY + slotRows * (TECHNIQUE_SLOT_SIZE + TECHNIQUE_SLOT_GAP) + 3;
		if (!selectedTechnique.branchEfficiencies().isEmpty()) {
			for (var entry : sortedBranchBuffs(selectedTechnique)) {
				Component line = Component.literal("+" + Math.round(entry.getValue() * 100.0F) + "% ")
						.append(branchTitle(entry.getKey()));
				y = drawWrapped(gui, line, x, y, DETAIL_WIDTH, TEXT_COLOR) + 1;
			}
		}
	}

	private void renderTechniqueSlots(GuiGraphics gui, HamonData data, int x, int y, int mouseX, int mouseY) {
		boolean nextFreeSlot = true;
		int hoveredIndex = -1;
		TechniqueSlotState hoveredState = null;
		HamonSkillDefinition hoveredSkill = null;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		for (int i = 0; i < HamonData.techniqueSlotsCount(); i++) {
			int slotX = x + (i % TECHNIQUE_SLOTS_PER_ROW) * (TECHNIQUE_SLOT_SIZE + TECHNIQUE_SLOT_GAP);
			int slotY = y + (i / TECHNIQUE_SLOTS_PER_ROW) * (TECHNIQUE_SLOT_SIZE + TECHNIQUE_SLOT_GAP);
			HamonSkillDefinition skill = techniqueSlotSkill(data, i);
			TechniqueSlotState state;
			if (!data.hasTechniqueLevel(i)) {
				state = TechniqueSlotState.LOCKED;
			}
			else if (skill != null) {
				state = TechniqueSlotState.HAS_SKILL;
			}
			else if (nextFreeSlot) {
				state = TechniqueSlotState.EMPTY_NEXT;
				nextFreeSlot = false;
			}
			else {
				state = TechniqueSlotState.EMPTY;
			}

			BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
					slotX, slotY, 28, 28, 0,
					0, 156, 28, 28, 256, 256, BlitFloat.NO_TINT);
			switch (state) {
			case LOCKED -> BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
					slotX + 1, slotY + 1, 26, 26, 0,
					52, 0, 26, 26, 256, 256, BlitFloat.NO_TINT);
			case EMPTY_NEXT -> BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
					slotX + 1, slotY + 1, 26, 26, 0,
					0, 26, 26, 26, 256, 256, BlitFloat.NO_TINT);
			case EMPTY -> BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
					slotX + 1, slotY + 1, 26, 26, 0,
					0, 0, 26, 26, 256, 256, BlitFloat.NO_TINT);
			case HAS_SKILL -> {
				BlitFloat.blit(gui.pose(), Minecraft.getInstance(), HAMON_SKILLS,
						slotX + 1, slotY + 1, 26, 26, 0,
						0, 52, 26, 26, 256, 256, BlitFloat.NO_TINT);
				BlitFloat.blit(gui.pose(), Minecraft.getInstance(), skillIconPath(skill.name()),
						slotX + 6, slotY + 6, SKILL_ICON_SIZE, SKILL_ICON_SIZE, 0, BlitFloat.NO_TINT);
			}
			}

			if (mouseX >= slotX && mouseX < slotX + TECHNIQUE_SLOT_SIZE
					&& mouseY >= slotY && mouseY < slotY + TECHNIQUE_SLOT_SIZE) {
				hoveredIndex = i;
				hoveredState = state;
				hoveredSkill = skill;
			}
		}
		RenderSystem.disableBlend();

		if (hoveredState == TechniqueSlotState.LOCKED) {
			gui.renderComponentTooltip(font, List.of(Component.translatable("hamon.technique_slot.locked",
					HamonData.techniqueSkillRequirement(hoveredIndex))), mouseX, mouseY);
		}
		else if (hoveredState == TechniqueSlotState.HAS_SKILL && hoveredSkill != null) {
			gui.renderComponentTooltip(font, skillTooltip(hoveredSkill), mouseX, mouseY);
		}
	}

	// the picked character's techniques; those of the selected card while a form lets the player learn from every character
	@Nullable
	private HamonTechniqueDefinition slotsTechnique(HamonData data) {
		HamonTechnique current = data.getCharacterTechnique();
		return data.isTechniqueLimitLifted() && selectedTechnique != null ? selectedTechnique
				: current != null ? techniqueDefinition(current.getName()) : null;
	}

	@Nullable
	private HamonSkillDefinition techniqueSlotSkill(HamonData data, int slotIndex) {
		HamonTechniqueDefinition shown = slotsTechnique(data);
		if (shown == null) {
			return null;
		}
		int learnedIndex = 0;
		for (String skillName : shown.skillIds()) {
			if (data.isSkillUnlocked(skillName)) {
				if (learnedIndex == slotIndex) {
					return ModHamonSkills.definitionFor(skillName);
				}
				learnedIndex++;
			}
		}
		return null;
	}

	private int drawWrapped(GuiGraphics gui, Component text, int x, int y, int width, int color) {
		return drawWrapped(gui, text, x, y, width, color, false);
	}

	private int drawWrapped(GuiGraphics gui, Component text, int x, int y, int width, int color, boolean shadow) {
		for (FormattedCharSequence line : CjkText.split(font, text, width)) {
			gui.drawString(font, line, x, y, color, shadow);
			y += 10;
		}
		return y;
	}

	private Component trimToWidth(Component text, int width) {
		if (font.width(text) <= width) {
			return text;
		}
		String value = text.getString();
		String trimmed = font.plainSubstrByWidth(value, Math.max(0, width - font.width("...")));
		return Component.literal(trimmed + "...");
	}

	@Nullable
	private TechniqueCard getHoveredTechniqueCard(List<TechniqueCard> cards, double mouseX, double mouseY) {
		int x = getWindowX(this) + LIST_X;
		int y = getWindowY(this) + LIST_Y;
		if (mouseX < x || mouseX > x + LIST_WIDTH) {
			return null;
		}
		int rowY = listScrolling.getYHovered(y, (int) mouseY);
		if (rowY < 0) {
			return null;
		}
		for (TechniqueCard card : cards) {
			if (rowY >= card.y && rowY < card.y + card.height) {
				return card;
			}
		}
		return null;
	}

	@Nullable
	private HamonSkillDefinition getHoveredTechniqueCardSkill(@Nullable TechniqueCard card,
			double mouseX, double mouseY) {
		if (card == null) {
			return null;
		}
		int index = hoveredTechniqueCardIcon(card, mouseX, mouseY);
		List<HamonSkillDefinition> skills = techniqueCardSkills(card.technique);
		return index >= 0 && index < skills.size() ? skills.get(index) : null;
	}

	private int hoveredTechniqueCardIcon(TechniqueCard card, double mouseX, double mouseY) {
		int listX = getWindowX(this) + LIST_X;
		int listY = getWindowY(this) + LIST_Y;
		int contentY = listScrolling.getYHovered(listY, (int) mouseY);
		int localX = (int) mouseX - listX - 3;
		int localY = contentY - card.y - 18;
		int stride = TECHNIQUE_CARD_ICON_SIZE + TECHNIQUE_CARD_ICON_GAP;
		if (localX < 0 || localY < 0) {
			return -1;
		}
		int column = localX / stride;
		int row = localY / stride;
		if (column >= TECHNIQUE_CARD_ICONS_PER_ROW
				|| localX % stride >= TECHNIQUE_CARD_ICON_SIZE
				|| localY % stride >= TECHNIQUE_CARD_ICON_SIZE) {
			return -1;
		}
		return row * TECHNIQUE_CARD_ICONS_PER_ROW + column;
	}

	private int getHoveredTechniqueSlot(double mouseX, double mouseY) {
		int x = getWindowX(this) + DETAIL_X;
		int y = getWindowY(this) + TECHNIQUE_SLOTS_Y;
		int stride = TECHNIQUE_SLOT_SIZE + TECHNIQUE_SLOT_GAP;
		int localX = (int) mouseX - x;
		int localY = (int) mouseY - y;
		if (localX < 0 || localY < 0
				|| localX % stride >= TECHNIQUE_SLOT_SIZE
				|| localY % stride >= TECHNIQUE_SLOT_SIZE) {
			return -1;
		}
		int column = localX / stride;
		int row = localY / stride;
		if (column >= TECHNIQUE_SLOTS_PER_ROW) {
			return -1;
		}
		int index = row * TECHNIQUE_SLOTS_PER_ROW + column;
		return index < HamonData.techniqueSlotsCount() ? index : -1;
	}

	@Nullable
	private HamonTechniqueDefinition techniqueDefinition(String name) {
		for (HamonTechniqueDefinition technique : ModHamonSkills.TECHNIQUE_DEFINITIONS) {
			if (technique.name().equals(name)) {
				return technique;
			}
		}
		return null;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (clickTab(mouseX, mouseY, button, this)) {
			return true;
		}
		if (ScrollGrip.clicked(mouseX, mouseY, button, listGrip, detailGrip)) {
			return true;
		}
		HamonData data = currentHamonData();
		boolean techniqueLocked = view == View.TECHNIQUE && HamonTechnique.techniquesLocked(data);
		if (button == 0 && !techniqueLocked) {
			if (data != null) {
				if (view != View.TECHNIQUE) {
					SkillNode node = getHoveredSkillNode(buildSkillNodes(), mouseX, mouseY);
					if (node != null) {
						clickSkill(node.skill);
						selectedTechnique = null;
						return true;
					}
				}
				else {
					int slotIndex = getHoveredTechniqueSlot(mouseX, mouseY);
					HamonSkillDefinition slotSkill = slotIndex >= 0 ? techniqueSlotSkill(data, slotIndex) : null;
					if (slotSkill != null) {
						selectSkill(slotSkill);
						selectedTechnique = slotsTechnique(data);
						return true;
					}

					List<TechniqueCard> cards = buildTechniqueCards();
					TechniqueCard card = getHoveredTechniqueCard(cards, mouseX, mouseY);
					if (card != null) {
						selectedTechnique = card.technique;
						HamonSkillDefinition cardSkill = getHoveredTechniqueCardSkill(card, mouseX, mouseY);
						if (cardSkill != null) {
							clickSkill(cardSkill);
						}
						else {
							selectSkill(null);
						}
						return true;
					}
				}
			}
		}
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		// 1.16 HamonSkillsTabGui.mouseReleased: a right click or an empty left click clears the selection
		if (data != null && !techniqueLocked && isInsideWindow(mouseX, mouseY)
				&& (button == 1 || button == 0 && !isOverDetailText(mouseX, mouseY)
						&& !isOverVisibleButton(learnSkillButton, mouseX, mouseY)
						&& !isOverVisibleButton(pickTechniqueButton, mouseX, mouseY))) {
			if (button == 1 && selectedSkill == null && view == View.TECHNIQUE) {
				selectedTechnique = null;
			}
			selectSkill(null);
			return true;
		}
		return false;
	}

	// 1.16 HamonSkillsTabGui: a second click on the same skill within 7 ticks presses Learn
	private void clickSkill(HamonSkillDefinition skill) {
		boolean secondClick = Objects.equals(lastClickedSkill, skill)
				&& screenTicks - lastSkillClickTick < DOUBLE_CLICK_TICKS;
		selectSkill(skill);
		if (secondClick && learnSkillButton.visible && learnSkillButton.active) {
			learnSkillButton.onPress();
		}
		lastClickedSkill = skill;
		lastSkillClickTick = screenTicks;
	}

	private boolean isInsideWindow(double mouseX, double mouseY) {
		int x = getWindowX(this);
		int y = getWindowY(this);
		return mouseX >= x && mouseX < x + getWindowWidth() && mouseY >= y && mouseY < y + getWindowHeight();
	}

	private boolean isOverDetailText(double mouseX, double mouseY) {
		int x = getWindowX(this) + (view == View.TECHNIQUE ? DETAIL_X : 16);
		int width = view == View.TECHNIQUE ? DETAIL_WIDTH : 198;
		int height = view == View.TECHNIQUE ? LIST_HEIGHT : detailScrolling.uiHeight;
		int top = view == View.TECHNIQUE ? getWindowY(this) + DETAIL_Y : detailAreaTop;
		return mouseX >= x && mouseX < x + width && mouseY >= top && mouseY < top + height;
	}

	private static boolean isOverVisibleButton(Button button, double mouseX, double mouseY) {
		return button.visible && mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
				&& mouseY >= button.getY() && mouseY < button.getY() + button.getHeight();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		boolean techniqueLocked = view == View.TECHNIQUE && HamonTechnique.techniquesLocked(currentHamonData());
		if (!techniqueLocked && (selectedSkill != null || tabDescriptionShown())
				&& isOverDetailText(mouseX, mouseY)) {
			detailScrolling.scroll(scrollY);
			return true;
		}
		if (view == View.TECHNIQUE) {
			if (!techniqueLocked) {
				listScrolling.scroll(scrollY);
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		return ScrollGrip.dragged(mouseY, button, listGrip, detailGrip) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		boolean released = ScrollGrip.released(button, listGrip, detailGrip);
		return super.mouseReleased(mouseX, mouseY, button) || released;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		return ScrollGrip.keyPressed(keyCode, view == View.TECHNIQUE ? listGrip : detailGrip, detailGrip)
				|| super.keyPressed(keyCode, scanCode, modifiers);
	}

	private void selectSkill(@Nullable HamonSkillDefinition skill) {
		if (!Objects.equals(selectedSkill, skill)) {
			detailScrolling.setScrollOffset(0);
		}
		selectedSkill = skill;
	}

	private static Component branchTitle(HamonSkillBranch branch) {
		return HamonSkillsText.branchTitle(branch);
	}

	// name, then the description lines (1.16 AbstractHamonSkill.getDescTranslated)
	private static List<Component> skillTooltip(HamonSkillDefinition skill) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("hamonSkill." + skill.name() + ".name"));
		lines.addAll(HamonSkillsText.descLines(skill));
		return lines;
	}

	// the moveset ability's own key (add-on namespaces), or null for the core key
	@Nullable
	private static String abilityTranslationKey(@Nullable PlayerPower playerPower, String abilityId) {
		if (playerPower == null || !playerPower.hasPower()) {
			return null;
		}
		Ability ability = playerPower.getMoveset().getAbility(abilityId);
		return ability != null ? ability.getTranslationKey() : null;
	}

	public enum View {
		STRENGTH("hamon.strength_skills.tab", HamonData.HamonStat.STRENGTH, HamonSkillsTab.STRENGTH,
				HamonSkillBranch.OVERDRIVE, HamonSkillBranch.INFUSION, HamonSkillBranch.FLEXIBILITY),
		CONTROL("hamon.control_skills.tab", HamonData.HamonStat.CONTROL, HamonSkillsTab.CONTROL,
				HamonSkillBranch.HEALING, HamonSkillBranch.ATTRACTANT_REPELLENT, HamonSkillBranch.BODY_MANIPULATION),
		TECHNIQUE("hamon.techniques.tab", null, HamonSkillsTab.TECHNIQUE,
				HamonSkillBranch.CHARACTER_TECHNIQUE);

		private final String titleKey;
		private final Component title;
		@Nullable private final HamonData.HamonStat stat;
		@Nullable private final HamonSkillsTab resetTab;
		private final HamonSkillBranch[] branches;

		private View(String titleKey, @Nullable HamonData.HamonStat stat, @Nullable HamonSkillsTab resetTab, HamonSkillBranch... branches) {
			this.titleKey = titleKey;
			this.title = Component.translatable(titleKey);
			this.stat = stat;
			this.resetTab = resetTab;
			this.branches = branches;
		}

		private Component title() {
			return title;
		}
	}

	private static enum TechniqueSlotState {
		LOCKED,
		EMPTY_NEXT,
		EMPTY,
		HAS_SKILL
	}

	private static final class SkillNode {
		private final HamonSkillDefinition skill;
		private final int x;
		private final int y;
		private final boolean finalSkill;

		private SkillNode(HamonSkillDefinition skill, int x, int y, boolean finalSkill) {
			this.skill = skill;
			this.x = x;
			this.y = y;
			this.finalSkill = finalSkill;
		}
	}

	private static final class TechniqueCard {
		private final HamonTechniqueDefinition technique;
		private final int y;
		private final int height;

		private TechniqueCard(HamonTechniqueDefinition technique, int y, int height) {
			this.technique = technique;
			this.y = y;
			this.height = height;
		}
	}
}
