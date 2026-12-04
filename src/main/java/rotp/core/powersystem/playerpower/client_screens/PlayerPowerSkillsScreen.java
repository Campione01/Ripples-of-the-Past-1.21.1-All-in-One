package rotp.core.powersystem.playerpower.client_screens;

import rotp.core.client.ui.utils.CjkText;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.screen_jojomenu.PaperButton;
import rotp.core.client.ui.screen_jojomenu.PlaceholderScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.ScrollingText;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.unlockableskill.ClLearnSkillPacket;
import rotp.core.powersystem.unlockableskill.UnlockableSkill;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The skills of a player power (Vampirism, Pillar Man) on the JoJo menu's paper: the skills, or with none the abilities, as a
 * paper list with each one's icon at the left, and what is selected at the right under a line, in the paper's ink. The window
 * is the plain paper of the Stand pages (empty3); the list and the buttons are drawn after it, as the window would cover them.
 */
public class PlayerPowerSkillsScreen extends PlaceholderScreen {
	public static final ResourceLocation WINDOW = JojoMod.resLoc("textures/gui/paper_style/empty3.png");
	private static final int LIST_X = 10;
	private static final int LIST_Y = 32;
	private static final int LIST_WIDTH = 100;
	private static final int LIST_HEIGHT = 164;
	private static final int ROW_HEIGHT = 20;
	private static final int DIVIDER_X = 112;
	private static final int DETAIL_X = 116;
	private static final int DETAIL_WIDTH = 102;

	private final Supplier<? extends PlayerPowerType<?>> powerTypeSupplier;
	private final List<UnlockableSkill> skills = new ArrayList<>();
	private final List<Ability> abilities = new ArrayList<>();
	@Nullable private UnlockableSkill selectedSkill;
	@Nullable private Ability selectedAbility;
	private boolean abilityOverview;
	private Button learnSkillButton;
	private Button resetSkillsButton;
	private Button learnAllSkillsButton;
	private SkillList list;
	private ScrollingText details;
	private ScrollGrip detailsGrip;
	@Nullable private String detailsShown;
	@Nullable private PlayerPower shownPower;

	public PlayerPowerSkillsScreen(Component title, TabCategory category, Tab tab,
			Supplier<? extends PlayerPowerType<?>> powerTypeSupplier) {
		super(title, category, tab, WINDOW);
		this.powerTypeSupplier = powerTypeSupplier;
	}

	@Override
	protected void init() {
		int x = getWindowX(this);
		int y = getWindowY(this);
		// input only: the window is drawn over the widgets, so they are drawn again after it
		learnSkillButton = addWidget(new PaperButton(x + 144, y + 201, 80, 20,
				Component.translatable("jojo_ripples.stand_skills.learn"),
				button -> {
					PlayerPowerType<?> powerType = powerTypeSupplier.get();
					if (!abilityOverview && selectedSkill != null && powerType != null) {
						PacketDistributor.sendToServer(ClLearnSkillPacket.learnSkill(
								PowerClass.PLAYER_POWER, powerType.getId(), selectedSkill.skillName));
					}
				}));
		resetSkillsButton = addWidget(new PaperButton(x + 154, y + 201, 70, 20,
				Component.translatable("jojo_ripples.stand_skills.reset"),
				button -> {
					PlayerPowerType<?> powerType = powerTypeSupplier.get();
					if (!abilityOverview && powerType != null) {
						PacketDistributor.sendToServer(ClLearnSkillPacket.resetAll(
								PowerClass.PLAYER_POWER, powerType.getId()));
					}
				}));
		resetSkillsButton.setTooltip(Tooltip.create(Component.translatable("jojo_ripples.note.creative_only")));
		learnAllSkillsButton = addWidget(new PaperButton(x + 80, y + 201, 70, 20,
				Component.translatable("jojo_ripples.stand_skills.learn_all"),
				button -> {
					PlayerPowerType<?> powerType = powerTypeSupplier.get();
					if (!abilityOverview && powerType != null) {
						PacketDistributor.sendToServer(ClLearnSkillPacket.learnAll(
								PowerClass.PLAYER_POWER, powerType.getId()));
					}
				}));
		learnAllSkillsButton.setTooltip(Tooltip.create(Component.translatable("jojo_ripples.note.creative_only")));
		list = addWidget(new SkillList(Minecraft.getInstance(), x + LIST_X, y + LIST_Y, LIST_WIDTH, LIST_HEIGHT));
		details = new ScrollingText(x + DETAIL_X, y + LIST_Y, DETAIL_WIDTH, LIST_HEIGHT);
		details.xOffset = 2;
		detailsGrip = new ScrollGrip(details.scrolling, 6)
				.bar(details.x + details.width - 3, details.y, 1, details.height)
				.area(details.x, details.y, details.x + details.width, details.y + details.height);
		detailsShown = null;
		shownPower = null;
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		super.render(gui, mouseX, mouseY, partialTick);
		int x = getWindowX(this);
		int y = getWindowY(this);

		Player player = Minecraft.getInstance().player;
		PlayerPower playerPower = player != null ? PlayerPower.get(player) : null;
		PlayerPowerType<?> powerType = powerTypeSupplier.get();
		PlayerPowerData data = playerPower != null && powerType != null && playerPower.getPowerType() == powerType
				? (PlayerPowerData) playerPower.getCurTypeData() : null;
		PaperKit.text(gui, font, Component.translatable("jojo_ripples.player_power.skills.title",
				powerType != null ? powerType.getName(playerPower) : Component.empty()), x + 14, y + 16, PaperKit.INK);

		if (data == null || playerPower == null) {
			setButtonsVisible(false);
			drawWrapped(gui, Component.translatable("jojo_ripples.hamon.stats.unavailable"),
					x + 14, y + LIST_Y + 4, getWindowWidth() - 28, PaperKit.INK_SOFT);
			renderTabTooltip(gui, this, mouseX, mouseY);
			return;
		}

		refreshSkills(data, playerPower);
		updateButtons(data, playerPower, player);
		gui.fill(x + DIVIDER_X, y + LIST_Y, x + DIVIDER_X + 1, y + LIST_Y + LIST_HEIGHT, PaperKit.LINE_SOFT);
		list.render(gui, mouseX, mouseY, partialTick);
		if (list.children().isEmpty()) {
			drawWrapped(gui, Component.translatable(abilityOverview ? "jojo_ripples.player_power.skills.ability_overview.none"
					: "jojo_ripples.player_power.skills.none"), x + LIST_X + 4, y + LIST_Y + 4, LIST_WIDTH - 12, PaperKit.INK_SOFT);
		}
		renderDetails(gui, data, playerPower, player);
		for (Button button : List.of(learnSkillButton, resetSkillsButton, learnAllSkillsButton)) {
			button.render(gui, mouseX, mouseY, partialTick);
		}
		renderTabTooltip(gui, this, mouseX, mouseY);
	}

	private void setButtonsVisible(boolean visible) {
		learnSkillButton.visible = visible;
		resetSkillsButton.visible = visible;
		learnAllSkillsButton.visible = visible;
	}

	private void refreshSkills(PlayerPowerData data, PlayerPower playerPower) {
		boolean showAbilityOverview = data.getAllSkills().isEmpty();
		List<Object> before = new ArrayList<>(abilityOverview ? abilities : skills);
		boolean overviewBefore = abilityOverview;
		abilityOverview = showAbilityOverview;
		skills.clear();
		abilities.clear();
		if (abilityOverview) {
			selectedSkill = null;
			abilities.addAll(playerPower.getMoveset().abilities.values().stream()
					.filter(Ability::addToControlSchemeEditing)
					.toList());
			if (!abilities.contains(selectedAbility)) {
				selectedAbility = null;
			}
		}
		else {
			selectedAbility = null;
			for (UnlockableSkill skill : data.getAllSkills().values()) {
				if (!skill.hidden) {
					skills.add(skill);
				}
			}
		}
		List<Object> now = new ArrayList<>(abilityOverview ? abilities : skills);
		if (overviewBefore != abilityOverview || !before.equals(now) || shownPower != playerPower) {
			shownPower = playerPower;
			list.fill(now, playerPower);
			if (overviewBefore != abilityOverview) {
				list.setScrollAmount(0);
			}
		}
	}

	private void updateButtons(PlayerPowerData data, PlayerPower playerPower, Player player) {
		if (abilityOverview) {
			setButtonsVisible(false);
			return;
		}
		boolean creative = player != null && player.isCreative();
		boolean selectedLearned = selectedSkill != null && data.isSkillUnlocked(selectedSkill.skillName);
		ConditionCheck canLearn = selectedSkill != null ? selectedSkill.canUnlockFromMenu(playerPower, data) : ConditionCheck.NEGATIVE;
		learnSkillButton.visible = selectedSkill != null && !selectedLearned;
		learnSkillButton.active = selectedSkill != null && (creative || canLearn.isPositive());
		if (creative && selectedSkill != null && !selectedLearned) {
			learnSkillButton.setTooltip(Tooltip.create(Component.translatable("jojo_ripples.player_power.skills.creative_unlock")));
		}
		else {
			Component warning = canLearn.getWarning();
			learnSkillButton.setTooltip(warning != null ? Tooltip.create(warning.plainCopy().withStyle(ChatFormatting.RED)) : null);
		}
		resetSkillsButton.visible = selectedSkill == null && creative && !skills.isEmpty();
		learnAllSkillsButton.visible = selectedSkill == null && creative && !skills.isEmpty();
	}

	// the right column: the selected one's name and what it says, scrolled in a box with the small bar of the Stand skills page
	private void renderDetails(GuiGraphics gui, PlayerPowerData data, PlayerPower playerPower, Player player) {
		MutableComponent text = Component.empty();
		if (abilityOverview) {
			if (selectedAbility != null) {
				text.append(selectedAbility.getName(playerPower).copy().withStyle(ChatFormatting.BOLD)).append("\n\n");
			}
			text.append(Component.translatable("jojo_ripples.player_power.skills.ability_overview").withStyle(ChatFormatting.DARK_GRAY));
		}
		else if (selectedSkill == null) {
			text.append(Component.translatable("jojo_ripples.player_power.skills.not_selected").withStyle(ChatFormatting.DARK_GRAY));
			if (player != null && player.isCreative() && !skills.isEmpty()) {
				text.append("\n\n").append(Component.translatable("jojo_ripples.player_power.skills.creative_hint").withStyle(ChatFormatting.DARK_GRAY));
			}
		}
		else {
			boolean learned = data.isSkillUnlocked(selectedSkill.skillName);
			ConditionCheck canLearn = selectedSkill.canUnlockFromMenu(playerPower, data);
			text.append(selectedSkill.textName.copy().withStyle(ChatFormatting.BOLD)).append("\n");
			text.append(learned ? Component.translatable("jojo_ripples.hamon.skills.learned").withStyle(ChatFormatting.DARK_GREEN)
					: canLearn.isPositive() ? Component.translatable("jojo_ripples.stand_skills.learn")
							: Component.translatable("jojo_ripples.hamon.skills.locked").withStyle(ChatFormatting.DARK_RED));
			text.append("\n\n").append(selectedSkill.textDesc);
			if (!selectedSkill.unlocksAbilities.isEmpty()) {
				text.append("\n\n").append(Component.translatable("jojo_ripples.hamon.skills.unlocks",
						String.join(", ", selectedSkill.unlocksAbilities)).withStyle(ChatFormatting.DARK_GRAY));
			}
			if (selectedSkill.textControls != null) {
				text.append("\n\n").append(Component.translatable("jojo_ripples.player_power.skills.controls",
						selectedSkill.textControls).withStyle(ChatFormatting.DARK_GRAY));
			}
			Component warning = canLearn.getWarning();
			if (!learned && warning != null && (player == null || !player.isCreative())) {
				text.append("\n\n").append(warning.plainCopy().withStyle(ChatFormatting.DARK_RED));
			}
		}
		String shown = text.getString();
		if (!shown.equals(detailsShown)) {
			detailsShown = shown;
			details.setText(CjkText.split(font, text, DETAIL_WIDTH - 8));
		}
		details.draw(details.xOffset, details.yOffset, gui, font, PaperKit.INK, false);
		details.drawSmallScrollBar(gui);
	}

	private int drawWrapped(GuiGraphics gui, Component text, int x, int y, int width, int color) {
		for (FormattedCharSequence line : CjkText.split(font, text, width)) {
			gui.drawString(font, line, x, y, color, false);
			y += 10;
		}
		return y;
	}

	private void select(Object value) {
		if (value instanceof UnlockableSkill skill) {
			selectedSkill = skill;
		}
		else if (value instanceof Ability ability) {
			selectedAbility = ability;
		}
		details.scrolling.setScrollOffset(0);
	}

	private boolean isSelected(Object value) {
		return Objects.equals(value, selectedSkill) || Objects.equals(value, selectedAbility);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (clickTab(mouseX, mouseY, button, this)) {
			return true;
		}
		if (detailsGrip.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		return detailsGrip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		boolean released = detailsGrip.mouseReleased(button);
		return super.mouseReleased(mouseX, mouseY, button) || released;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (details.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
			return true;
		}
		return list.isMouseOver(mouseX, mouseY) && list.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
				|| super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		// the text under the mouse takes the paging keys, else the list
		return ScrollGrip.keyPressed(keyCode, null, detailsGrip) || list.pageKey(keyCode, getFocused())
				|| super.keyPressed(keyCode, scanCode, modifiers);
	}

	/** The skills, or the abilities, as rows of the paper list: the icon, the name, a light row under the mouse, an ink frame round the selected one. */
	private final class SkillList extends PaperKit.PaperListBase<SkillList.Row> {
		SkillList(Minecraft minecraft, int x, int y, int width, int height) {
			super(minecraft, x, y, width, height, ROW_HEIGHT);
		}

		void fill(List<Object> values, PlayerPower power) {
			double scroll = getScrollAmount();
			replaceEntries(values.stream().map(value -> new Row(value, power)).toList());
			setScrollAmount(scroll);
		}

		final class Row extends ContainerObjectSelectionList.Entry<Row> {
			private final Object value;
			private final PlayerPower power;

			Row(Object value, PlayerPower power) {
				this.value = value;
				this.power = power;
			}

			@Nullable
			private Ability ability() {
				if (value instanceof Ability ability) {
					return ability;
				}
				UnlockableSkill skill = (UnlockableSkill) value;
				Ability own = power.getMoveset().getAbility(skill.skillName);
				if (own != null || skill.unlocksAbilities.isEmpty()) {
					return own;
				}
				return power.getMoveset().getAbility(skill.unlocksAbilities.getFirst());
			}

			private Component name() {
				return value instanceof Ability ability ? ability.getName(power) : ((UnlockableSkill) value).textName;
			}

			@Override
			public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
					int mouseX, int mouseY, boolean hovering, float partialTick) {
				if (hovering) {
					graphics.fill(left - 2, top, left + width + 2, top + ROW_HEIGHT - 1, PaperKit.HOVER);
				}
				int textX = left + 2;
				Ability ability = ability();
				if (ability != null) {
					TextureAtlasSprite icon = StandSkinsLoader.getInstance().abilityIcons.getAbilityIcon(ability, power, null);
					RenderSystem.enableBlend();
					BlitFloat.blit(graphics.pose(), Minecraft.getInstance(), icon, left + 1, top + 1, 16, 16, 0, BlitFloat.NO_TINT);
					textX = left + 21;
				}
				boolean learned = value instanceof UnlockableSkill skill && power.getCurTypeData() instanceof PlayerPowerData data
						&& data.isSkillUnlocked(skill.skillName);
				String shown = PaperKit.oneLine(font, name().getString(), left + width - textX - 2);
				boolean unfinished = value instanceof UnlockableSkill skill && skill.implemented == UnlockableSkill.DevStatus.NYI;
				PaperKit.text(graphics, font, Component.literal(shown), textX, top + 5,
						learned ? PaperKit.ON : unfinished ? PaperKit.INK_FAINT : PaperKit.INK);
				if (isSelected(value)) {
					graphics.renderOutline(left - 2, top, width + 4, ROW_HEIGHT - 1, PaperKit.INK);
				}
			}

			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int button) {
				if (button == 0) {
					select(value);
					return true;
				}
				return false;
			}

			@Override
			public List<? extends GuiEventListener> children() {
				return List.of();
			}

			@Override
			public List<? extends NarratableEntry> narratables() {
				return List.of();
			}
		}
	}
}
