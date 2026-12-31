package rotp.core.client.ui.screen_jojomenu;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.ClientProxy;
import rotp.core.client.ClientTickHandler;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.standskin.StandSkinsScreen;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.screen.follower.FollowerRosterScreen;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.screen.HudLayoutScreen;
import rotp.core.config.client.screen.ModConfigScreen;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.client_screens.PlayerPowerSkillsScreen;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.client_screens.StandDisplaySettingsScreen;
import rotp.core.powersystem.standpower.client_screens.StandInfoScreen;
import rotp.core.powersystem.standpower.client_screens.StandSkillsScreen;
import rotp.core.powersystem.standpower.client_screens.StandTogglesScreen;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.impl.powers.hamon.ClHamonWindowOpenedPacket;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.client.HamonIntroScreen;
import rotp.core.impl.powers.hamon.client.HamonSkillsScreen;
import rotp.core.impl.powers.vampirism.client.VampirismStatsScreen;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformsScreen;
import rotp.core.powersystem.ability.Ability;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.PacketDistributor;

public class JojoMenuTabs {
	public static Map<TabCategory, Tab> curTabs = new IdentityHashMap<>();
	public static TabCategory curCategory;
	private static final boolean[] DIRECT_POWER_FALLBACK_LOGGED =
			new boolean[PowerClass.values().length];
	private static boolean controlsFallbackLogged;
	
	public static Tab getTabToOpenOnMenuKey() {
		List<TabCategory> active = TabCategory.getActiveCategories();
		TabCategory category = getPowerCategoryToOpenOnMenuKey(active);
		Tab tab = category != null ? getTabToOpen(category) : null;
		if (tab != null) {
			controlsFallbackLogged = false;
			return tab;
		}

		if (category != null) {
			JojoMod.getLogger().warn(
					"JoJo menu had no active tab for player {}; opening the "
							+ "controls fallback.",
					Minecraft.getInstance().player != null
							? Minecraft.getInstance().player.getScoreboardName()
							: "<no player>");
		}
		logControlsFallback(active);
		return EDIT_CONTROL_SCHEMES;
	}

	// the Stand category shows with no Stand too (its skins tab browses every Stand's): the key asks for a power held
	private static TabCategory getPowerCategoryToOpenOnMenuKey(
			List<TabCategory> active) {
		if (curCategory != null && curCategory.powerClass != null
				&& active.contains(curCategory) && curCategory.hasItsPower()) {
			return curCategory;
		}
		if (active.contains(CATEGORY_STAND) && CATEGORY_STAND.hasItsPower()) {
			return CATEGORY_STAND;
		}
		List<TabCategory> ofPowers = active.stream()
				.filter(category -> category.powerClass != null && category.hasItsPower())
				.toList();
		return ofPowers.stream()
				.filter(category -> category.powerType != null
						&& getPowerForMenu(category.powerClass).getPowerType() == category.powerType.get())
				.findFirst()
				.orElse(ofPowers.isEmpty() ? null : ofPowers.getFirst());
	}
	
	public static Tab getTabToOpen(TabCategory category) {
		Tab tab = curTabs.get(category);
		if (tab != null && category.getActiveTabs().contains(tab)) {
			return tab;
		}
		List<Tab> active = category.getActiveTabs();
		return !active.isEmpty() ? active.get(0) : null;
	}

	public static boolean openHamonTeacherScreen() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && CATEGORY_HAMON.isActive()
				&& CATEGORY_HAMON.onClick(mc, mc.screen);
	}

	public static <P extends Power<P>> P getPowerForMenu(
			PowerClass<P> powerClass) {
		P cached = ClientPowerCache.getPower(powerClass);
		int index = powerClass.ordinal();
		if (cached != null) {
			DIRECT_POWER_FALLBACK_LOGGED[index] = false;
			return cached;
		}

		Player player = Minecraft.getInstance().player;
		P direct = powerClass.get(player);
		if (direct != null && direct.hasPower()
				&& !DIRECT_POWER_FALLBACK_LOGGED[index]) {
			DIRECT_POWER_FALLBACK_LOGGED[index] = true;
			JojoMod.getLogger().warn(
					"JoJo menu recovered {} directly from player {} because "
							+ "ClientPowerCache was empty.",
					powerClass,
					player.getScoreboardName());
		}
		return direct;
	}

	/** What the player has of this class: the Stand, or each power beside it by itself, in the order they were got. */
	static List<Power<?>> powersForMenu(PowerClass<?> powerClass) {
		Power<?> power = getPowerForMenu(powerClass);
		if (power == null || !power.hasPower()) {
			return List.of();
		}
		return power instanceof PlayerPower several
				? several.heldTypes().stream().<Power<?>>map(several::heldPower).toList() : List.of(power);
	}

	/** Whether the player has a power of this class, and of this type unless that is null. */
	static boolean hasPowerForMenu(PowerClass<?> powerClass, @Nullable Supplier<? extends PowerType> powerType) {
		return powersForMenu(powerClass).stream()
				.anyMatch(power -> powerType == null || power.getPowerType() == powerType.get());
	}

	private static void logControlsFallback(List<TabCategory> active) {
		boolean onlyGlobalCategories = active.stream()
				.noneMatch(TabCategory::hasItsPower);
		if (onlyGlobalCategories) {
			if (!controlsFallbackLogged) {
				controlsFallbackLogged = true;
				JojoMod.getLogger().info(
						"JoJo menu opened the controls fallback because no "
								+ "power-backed category is currently active.");
			}
		}
		else {
			controlsFallbackLogged = false;
		}
	}
	
	public static boolean isSameTabOpened(Tab tab) {
		TabCategory category = tab.getCategory();
		return category == curCategory && curTabs.get(category) == tab;
	}
	
	public static void onTabOpened(Tab tab) {
		if (tab != null) {
			curCategory = tab.getCategory();
			curTabs.put(curCategory, tab);
			if (curCategory == CATEGORY_HAMON) {
				PacketDistributor.sendToServer(new ClHamonWindowOpenedPacket());
			}
		}
	}
	
	public static void initDefaults() {}
	
	// Story tabs
	
	public static final TabCategory CATEGORY_STORY = new TabCategory() {}
			.withName(Component.translatable("jojo_ripples.ui.story"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/story.png"), 16, 16));
	
	static {
		if (JojoMod.disableDevStuff()) {
			TabCategory.ALL_CATEGORIES.remove(CATEGORY_STORY);
		}
	}
	
	public static final Tab PLAYER_PROFILE = new Tab(CATEGORY_STORY) {
		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			ClientUtil.renderPlayerFace(guiGraphics.pose(), x, y, Minecraft.getInstance().player);
		}
		
		@Override
		public Component getName() {
			Entity curCharacter = Minecraft.getInstance().player;
			Component curCharacterName = curCharacter != null ? curCharacter.getDisplayName() : CommonComponents.EMPTY;
			return Component.translatable(JojoMod.MOD_ID + ".menu.player.profile", curCharacterName);
		}
	};
	
	public static final Tab GROUP = new Tab(CATEGORY_STORY)
			.withName(Component.translatable(JojoMod.MOD_ID + ".menu.player.group"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/group.png"), 16, 16));
	
	public static final Tab STORY_ARCS = new Tab(CATEGORY_STORY)
			.withName(Component.translatable(JojoMod.MOD_ID + ".menu.player.story_arcs"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/arcs.png"), 16, 16));
	
	public static final Tab STORYTELLING = new Tab(CATEGORY_STORY) {
		@Override
		public boolean isActive() {
			if (super.isActive()) {
				Minecraft mc = Minecraft.getInstance();
				Player player = mc.player;
				if (player != null && player.hasPermissions(2)) {
					GameType gameMode = JojoModUtil.getActualGameModeWhilePossessing(player)
							.orElse(mc.gameMode.getPlayerMode());
					return gameMode == GameType.CREATIVE || gameMode == GameType.SPECTATOR;
				}
			}
			return false;
		}
	}
			.withName(Component.translatable(JojoMod.MOD_ID + ".menu.player.storytelling"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/storytelling.png"), 16, 16));
	
	// Stand
	
	public static final TabCategory CATEGORY_STAND = new TabCategory(PowerClass.STAND, null) {
		// with no Stand the category stays, holding its skins tab alone, to browse every Stand's skins
		@Override
		public boolean isActive() {
			return true;
		}

		@Override
		public List<Tab> getActiveTabs() {
			return hasItsPower() ? super.getActiveTabs() : List.of(STAND_SKINS);
		}

		@Override
		public Component getName() {
			if (!hasItsPower()) {
				return STAND_SKINS.getName();
			}
			StandPower standPower =
					getPowerForMenu(PowerClass.STAND);
			return Component.translatable(
					"jojo_ripples.class.stand",
					standPower != null
							? standPower.getName()
							: CommonComponents.EMPTY);
		}
		
		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			StandSkin skin = StandSkinsLoader.getCurSkin();
			this.icon = skin != null ? skin.getStandIcon() : StandSkinsScreen.browseIcon();
			if (icon != null) {
				super.renderIcon(guiGraphics, x, y);
			}
		}
	};
	
	public static final Tab STAND_INFO = new Tab(CATEGORY_STAND) {
		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			PowerHud.renderClientStandIcon(guiGraphics.pose(), x, y);
		}
	}
			.withScreen(JojoMenuTabs::createStandInfoScreen)
			.withName(Component.translatable(JojoMod.MOD_ID + ".menu.stand.info"));
	
	public static final Tab STAND_SKILLS = new Tab(CATEGORY_STAND)
			.withName(Component.translatable(JojoMod.MOD_ID + ".menu.stand.skills"))
			.withScreen(JojoMenuTabs::createStandSkillsScreen)
			.withIcon(new GuiIcon(ResourceLocation.withDefaultNamespace("textures/item/book.png"), 16, 16))
			.withClassicIcon(new GuiIcon(JojoMod.resLoc("textures/gui/classic/stand_skills.png"), 16, 16));
	
	public static final Tab STAND_SKINS = new Tab(CATEGORY_STAND) {
		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			icon = null;
			StandPower standPower =
					getPowerForMenu(PowerClass.STAND);
			if (standPower != null && standPower.hasPower()) {
				ResourceLocation standId = standPower.getPowerType().getId();
				List<StandSkin> allSkins = StandSkinsLoader.getInstance().getStandSkinsView(standId);
				if (!allSkins.isEmpty()) {
					float ticks = ClientTickHandler.tickCount + ClientUtil.partialTick(Minecraft.getInstance().getTimer(), true);
					StandSkin cycledSkin = allSkins.get((int) (ticks / 20) % allSkins.size());
					icon = cycledSkin.getStandIcon();
				}
			}
			else {
				icon = StandSkinsScreen.browseIcon();
			}
			super.renderIcon(guiGraphics, x, y);
		}
	}
			.withName(Component.translatable(JojoMod.MOD_ID + ".menu.stand.skins"))
			// with no Stand, the skins of every Stand, to pick one ahead for each
			.withScreen(tab -> {
				StandPower playerStand = PowerClass.STAND.getOptional(ClientProxy.getClientPlayer()).orElse(null);
				return playerStand != null && playerStand.hasPower() ? new StandSkinsScreen(playerStand)
						: StandSkinsScreen.browse(playerStand, tab, null);
			});

	public static final Tab STAND_DISPLAY_SETTINGS = new Tab(CATEGORY_STAND)
			.withName(Component.translatable("jojo_ripples.menu.stand.display_settings"))
			.withScreen(tab -> new StandDisplaySettingsScreen(tab.getCategory(), tab))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/visibility.png"), 16, 16));

	public static final Tab STAND_TOGGLES = new Tab(CATEGORY_STAND)
			.withName(Component.translatable("jojo_ripples.menu.stand.toggles"))
			.withScreen(tab -> new StandTogglesScreen(tab.getCategory(), tab))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/stand_toggles.png"), 16, 16))
			.withClassicIcon(new GuiIcon(JojoMod.resLoc("textures/gui/classic/stand_toggles.png"), 16, 16));

	// the lifeforms a Gold Experience user made, which Revert also opens; its icon is his Stand's Revert
	public static final Tab STAND_LIFEFORMS = new Tab(CATEGORY_STAND) {
		@Override
		public boolean isActive() {
			return super.isActive() && GoldExperienceLifeformsScreen.hasMenu(getPowerForMenu(PowerClass.STAND));
		}

		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			StandPower standPower = getPowerForMenu(PowerClass.STAND);
			Ability revert = standPower != null ? GoldExperienceLifeformRoster.revertAbility(standPower) : null;
			if (revert != null) {
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				guiGraphics.blit(x, y, 0, 16, 16, StandSkinsLoader.getInstance().abilityIcons
						.getAbilityIcon(revert, standPower, StandSkinsLoader.getCurSkin()));
				RenderSystem.disableBlend();
			}
		}
	}
			.withName(Component.translatable("jojo_ripples.menu.stand.lifeforms"))
			.withScreen(tab -> new GoldExperienceLifeformsScreen(tab, null));

	// the overall follower panel of a Stand that commands creatures (CreaturePanels#registerCommandingStand)
	public static final Tab STAND_FOLLOWERS = new Tab(CATEGORY_STAND) {
		@Override
		public boolean isActive() {
			return super.isActive() && FollowerRosterScreen.hasPage(getPowerForMenu(PowerClass.STAND));
		}
	}
			.withName(Component.translatable("jojo_ripples.menu.stand.followers"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/group.png"), 16, 16))
			.withScreen(FollowerRosterScreen::new);

	private static StandInfoScreen createStandInfoScreen(Tab tab) {
		StandPower standPower = getPowerForMenu(PowerClass.STAND);
		return standPower != null && standPower.hasPower()
				? new StandInfoScreen(tab.category, tab, standPower)
				: null;
	}

	private static StandSkillsScreen createStandSkillsScreen(Tab tab) {
		StandPower standPower = getPowerForMenu(PowerClass.STAND);
		return standPower != null && standPower.hasPower()
				? new StandSkillsScreen(
						Component.empty(), tab.category, tab, standPower)
				: null;
	}
	
	// Hamon
	
	public static final TabCategory CATEGORY_HAMON = new TabCategory(PowerClass.PLAYER_POWER, ModPlayerPowers.HAMON)
			.withName(Component.translatable("power." + JojoMod.MOD_ID + ".hamon"))
			.withIcon(PowerHud.getPowerIcon(ModPlayerPowers.HAMON));
	
	public static final Tab HAMON_INTRO = new Tab(CATEGORY_HAMON)
			.withName(Component.translatable("hamon.intro.tab"))
			.withScreen(tab -> new HamonIntroScreen(Component.empty(), tab.getCategory(), tab))
			.withIcon(PowerHud.getPowerIcon(ModPlayerPowers.HAMON));
	
	public static final Tab HAMON_STATS = new Tab(CATEGORY_HAMON) {
		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			renderHamonStatsIcon(guiGraphics, x, y);
		}
	}
			.withName(Component.translatable("hamon.stats.tab"))
			.withScreen(tab -> new rotp.core.impl.powers.hamon.client.HamonStatsScreen(net.minecraft.network.chat.Component.empty(), tab.getCategory(), tab));
	
	public static final Tab HAMON_STRENGTH_SKILLS = new Tab(CATEGORY_HAMON)
			.withName(Component.translatable("hamon.strength_skills.tab"))
			.withScreen(tab -> new HamonSkillsScreen(Component.empty(), tab.getCategory(), tab, HamonSkillsScreen.View.STRENGTH))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/hamon/skills_combat.png"), 16, 16));
	
	public static final Tab HAMON_CONTROL_SKILLS = new Tab(CATEGORY_HAMON)
			.withName(Component.translatable("hamon.control_skills.tab"))
			.withScreen(tab -> new HamonSkillsScreen(Component.empty(), tab.getCategory(), tab, HamonSkillsScreen.View.CONTROL))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/hamon/skills_support.png"), 16, 16));
	
	public static final Tab HAMON_TECHNIQUES = new Tab(CATEGORY_HAMON) {
		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			renderHamonTechniqueIcon(guiGraphics, x, y);
		}

		// 1.16 HamonTechniqueTabGui.additionalTabNameTooltipInfo
		@Override
		public List<Component> getTooltipExtraLines() {
			return JojoMenuTabTooltips.hamonTechniqueLines(clientHamonData());
		}
	}
			.withName(Component.translatable("hamon.techniques.tab"))
			.withScreen(tab -> new HamonSkillsScreen(Component.empty(), tab.getCategory(), tab, HamonSkillsScreen.View.TECHNIQUE));

	private static final ResourceLocation HAMON_WINDOW = JojoMod.resLoc("textures/gui/hamon_window.png");
	private static final ResourceLocation HAMON_SKILLS = JojoMod.resLoc("textures/gui/hamon_window_2.png");

	private static void renderHamonStatsIcon(GuiGraphics gui, int x, int y) {
		Player player = Minecraft.getInstance().player;
		HamonData data = player != null
				? PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElse(null)
				: null;
		if (data == null) {
			return;
		}

		int strengthWidth = (int) (11.0F * data.getHamonStrengthLevel() / HamonData.MAX_STAT_LEVEL);
		int controlWidth = (int) (11.0F * data.getHamonControlLevel() / HamonData.MAX_STAT_LEVEL);
		int breathingWidth = (int) (11.0F * data.getBreathingLevel() / HamonData.MAX_BREATHING_LEVEL);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		blitHamonIcon(gui, HAMON_SKILLS, x + 3, y, strengthWidth, 16, 229, 0, 22, 32);
		blitHamonIcon(gui, HAMON_SKILLS, x + 3, y, controlWidth, 16, 229, 32, 22, 32);
		blitHamonIcon(gui, HAMON_SKILLS, x + 3, y, breathingWidth, 16, 229, 64, 22, 32);
		blitHamonIcon(gui, HAMON_SKILLS, x, y, 16, 16, 192, 0, 32, 32);
		RenderSystem.disableBlend();
	}

	private static void renderHamonTechniqueIcon(GuiGraphics gui, int x, int y) {
		if (JojoMenuTabTooltips.canLearnNewTechniqueSkill(clientHamonData())) {
			blitHamonIcon(gui, HAMON_WINDOW, x - 6, y - 3, 8, 8, 248, 206, 8, 8);
		}
	}

	@Nullable
	private static HamonData clientHamonData() {
		Player player = Minecraft.getInstance().player;
		return player != null
				? PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElse(null)
				: null;
	}

	private static void blitHamonIcon(GuiGraphics gui, ResourceLocation texture,
			int x, int y, int width, int height, int u, int v, int uWidth, int vHeight) {
		if (width <= 0 || height <= 0) {
			return;
		}
		BlitFloat.blit(gui.pose(), Minecraft.getInstance(), texture,
				x, y, width, height, 0,
				u, v, uWidth, vHeight, 256, 256,
				BlitFloat.NO_TINT);
	}
	
	// Vampirism

	public static final TabCategory CATEGORY_VAMPIRISM = new TabCategory(PowerClass.PLAYER_POWER, ModPlayerPowers.VAMPIRISM)
			.withName(Component.translatable("power." + JojoMod.MOD_ID + ".vampirism"))
			.withIcon(PowerHud.getPowerIcon(ModPlayerPowers.VAMPIRISM));

	public static final Tab VAMPIRISM_SKILLS = new Tab(CATEGORY_VAMPIRISM)
			.withName(Component.translatable(JojoMod.MOD_ID + ".vampirism.skills"))
			.withScreen(tab -> new PlayerPowerSkillsScreen(Component.empty(), tab.getCategory(), tab, ModPlayerPowers.VAMPIRISM))
			.withIcon(PowerHud.getPowerIcon(ModPlayerPowers.VAMPIRISM));

	public static final Tab VAMPIRISM_STATS = new Tab(CATEGORY_VAMPIRISM)
			.withName(Component.translatable("jojo_ripples.vampirism.stats.tab"))
			.withScreen(tab -> new VampirismStatsScreen(Component.empty(), tab.getCategory(), tab))
			.withIcon(PowerHud.getPowerIcon(ModPlayerPowers.VAMPIRISM));

	// Pillarman

	public static final TabCategory CATEGORY_PILLAR_MAN = new TabCategory(PowerClass.PLAYER_POWER, ModPlayerPowers.PILLAR_MAN)
			.withName(Component.translatable("power." + JojoMod.MOD_ID + ".pillarman"))
			.withIcon(PowerHud.getPowerIcon(ModPlayerPowers.PILLAR_MAN));

	public static final Tab PILLAR_MAN_SKILLS = new Tab(CATEGORY_PILLAR_MAN)
			.withName(Component.translatable(JojoMod.MOD_ID + ".pillarman.skills"))
			.withScreen(tab -> new PlayerPowerSkillsScreen(Component.empty(), tab.getCategory(), tab, ModPlayerPowers.PILLAR_MAN))
			.withIcon(PowerHud.getPowerIcon(ModPlayerPowers.PILLAR_MAN));
	
	// Controls
	
	public static final TabCategory CATEGORY_CONTROLS = new TabCategory()
			.withName(Component.translatable("jojo_ripples.screen.edit_hud_layout"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/controls.png"), 16, 16));
	
	public static final Tab EDIT_CONTROL_SCHEMES =
			new Tab(CATEGORY_CONTROLS, null, null)
			.withScreen(tab -> new ControlSchemeScreen(CommonComponents.EMPTY, tab.getCategory(), tab))
			.withName(Component.translatable("jojo_ripples.screen.edit_hud_layout"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/controls.png"), 16, 16));

	// Settings

	public static final TabCategory CATEGORY_SETTINGS = new TabCategory()
			.withName(Component.translatable("jojo_ripples.config.screen.category"))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/settings/category.png"), 16, 16));

	public static final Tab SETTINGS_CLIENT = new Tab(CATEGORY_SETTINGS)
			.withName(Component.translatable("jojo_ripples.config.screen.page.client"))
			.withScreen(tab -> new ModConfigScreen(null, ModConfigScreen.Page.CLIENT))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/settings/client.png"), 16, 16));

	public static final Tab SETTINGS_GAMEPLAY = new Tab(CATEGORY_SETTINGS)
			.withName(Component.translatable("jojo_ripples.config.screen.page.gameplay"))
			.withScreen(tab -> new ModConfigScreen(null, ModConfigScreen.Page.GAMEPLAY))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/settings/gameplay.png"), 16, 16));

	public static final Tab SETTINGS_STANDS = new Tab(CATEGORY_SETTINGS)
			.withName(Component.translatable("jojo_ripples.config.screen.page.stands"))
			.withScreen(tab -> new ModConfigScreen(null, ModConfigScreen.Page.STANDS))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/settings/stands.png"), 16, 16));

	public static final Tab SETTINGS_HUD_LAYOUT = new Tab(CATEGORY_SETTINGS)
			.withName(Component.translatable("jojo_ripples.hud_layout.title"))
			.withScreen(tab -> new HudLayoutScreen(null))
			.withIcon(new GuiIcon(JojoMod.resLoc("textures/gui/settings/hud_layout.png"), 16, 16));

	// the skins of every Stand, to pick one ahead for each (StandSkinPresets); the title screen's settings too
	public static final Tab SETTINGS_STAND_SKINS = new Tab(CATEGORY_SETTINGS) {
		@Override
		public void renderIcon(GuiGraphics guiGraphics, int x, int y) {
			icon = StandSkinsScreen.browseIcon();
			super.renderIcon(guiGraphics, x, y);
		}
	}
			.withName(StandSkinsScreen.presetsTitle())
			.withScreen(tab -> StandSkinsScreen.browse(
					PowerClass.STAND.getOptional(ClientProxy.getClientPlayer()).orElse(null), tab, null));

}
