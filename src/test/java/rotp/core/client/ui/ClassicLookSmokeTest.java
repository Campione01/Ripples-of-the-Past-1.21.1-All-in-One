package rotp.core.client.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;

import org.lwjgl.glfw.GLFW;

import rotp.core.client.standskin.StandSkinColors;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrameState;
import rotp.core.client.ui.screen_widgets.FilterList;
import rotp.core.client.ui.screen_widgets.ToggleButton;
import rotp.core.client.ui.screen_widgets.ToggleSwitch;
import rotp.core.config.client.ResolveHudLayout;
import rotp.core.util.enums.Direction2D;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractButton;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/**
 * The classic look (ClientModSettings.uiStyle CLASSIC, owner 12-16): a core screen the official Ripples of the Past for
 * NeoForge 1.21.1 also has is drawn as its version 0.4 draws it (commit 47ca1ce1), the behaviour fixes kept. Checks the
 * official skin colour format, the official textures taken, and that each screen takes the official look only in the
 * classic one.
 */
public final class ClassicLookSmokeTest {
	private ClassicLookSmokeTest() {}

	public static void main(String[] args) {
		verifySwitch();
		verifySkinColors();
		verifyOfficialTextures();
		verifyStandSkinsTab();
		verifyStandInfoPage();
		verifyClothes();
		verifyStandToggles();
		verifyKeyCapture();
		verifyToggleKeys();
		verifyMenuFrame();
		verifyCreativeSections();
		verifyPoseColumn();
		verifyArrowSpritesInAnyLocale();
		verifyResolvePips();
		verifyOfficialSpeedBar();
		verifySoulTimerOf116();
		verifyOfficialStandExpBar();
		verifyExerciseBarOf116();
		verifyPuppetGrip();
		System.out.println("Classic look smoke test passed (switch, skin colours, official textures, skins tab, "
				+ "Stand info page, clothes screens and item, Stand toggles, menu frame, creative sections, pose column, Resolve pips, speed bar, "
				+ "1.16's soul timer, Stand exp bar, 1.16's exercise bar, puppet grip).");
	}

	// the official port has no Hamon exercise HUD, so the classic look draws 1.16.5's (HamonStatsTabGui): the 92 x 7 strip at
	// (0, 249) of its Hamon window sheet over the fill at (93, 250), 90 px long when done
	private static void verifyExerciseBarOf116() {
		String hamon = compact(source("impl/powers/hamon/client/HamonTrainingHudFeedback.java"));
		int start = hamon.indexOf("privatestaticvoidrenderExerciseBar(");
		require(start >= 0, "HamonTrainingHudFeedback.renderExerciseBar is gone");
		String bar = hamon.substring(start, hamon.indexOf("privatestaticvoid", start + 1));
		require(hamon.contains("CLASSIC_FILL_WIDTH=90;")
						&& bar.contains("if(UiLook.classic()){intfillWidth=Math.min(CLASSIC_FILL_WIDTH,CLASSIC_FILL_WIDTH*ticks/maxTicks);"
								+ "if(fillWidth>0){blit(guiGraphics,mc,x+1,y+1,fillWidth,5,93,250,fillWidth,5,tint);}"
								+ "blit(guiGraphics,mc,x,y,EXERCISE_BAR_WIDTH,EXERCISE_BAR_HEIGHT,0,249,EXERCISE_BAR_WIDTH,EXERCISE_BAR_HEIGHT,tint);}"
								+ "else{intfillWidth=Math.min(EXERCISE_FILL_WIDTH,EXERCISE_FILL_WIDTH*ticks/maxTicks);"
								+ "BlitFloat.blit(guiGraphics.pose(),mc,EXERCISE_GAUGE,x,y,EXERCISE_BAR_WIDTH,EXERCISE_BAR_HEIGHT,1,")
						&& bar.contains("blit(guiGraphics,mc,x-3,y-1,8,8,230,92+exercise.ordinal()*16,16,16,tint);")
						&& bar.contains("if(ticks>=maxTicks){blit(guiGraphics,mc,x+85,y-1,8,8,230,188,16,16,tint);}")
						&& hamon.contains("HAMON_WINDOW=JojoMod.resLoc(\"textures/gui/hamon_window.png\");"),
				"the classic look does not draw 1.16's exercise strip, or the R775 look its own bar, both with 1.16's icons");
	}

	// ours, with no original: the classic look draws it as vanilla draws the experience bar, in the gauge's green
	private static void verifyPuppetGrip() {
		String grip = compact(source("impl/stands/hierophant/client/PuppetGripHud.java"));
		require(grip.contains("CLASSIC_BACKGROUND=ResourceLocation.withDefaultNamespace(\"hud/experience_bar_background\");")
						&& grip.contains("CLASSIC_PROGRESS=ResourceLocation.withDefaultNamespace(\"hud/experience_bar_progress\");")
						&& grip.contains("if(!UiLook.classic()){LongGauge.render(guiGraphics,Minecraft.getInstance(),LongGauge.PUPPET_GRIP,"
								+ "box.x(),box.y(),filled,BlitFloat.NO_TINT);return;}"
								+ "guiGraphics.blitSprite(CLASSIC_BACKGROUND,box.x(),box.y(),box.w(),box.h());")
						&& grip.contains("guiGraphics.blitSprite(CLASSIC_PROGRESS,box.w(),box.h(),0,0,box.x(),box.y(),filled,box.h());")
						&& grip.contains("finally{guiGraphics.setColor(1,1,1,1);}")
						&& grip.contains("CoreHudLayout.puppetGrip(HudLayout.frame(),UiLook.classic());")
						&& compact(source("client/ui/hud_power/CoreHudSpecs.java"))
								.contains(".box(frame->CoreHudLayout.puppetGrip(frame,UiLook.classic()))"),
				"the classic look does not draw the puppet's grip on vanilla's experience bar, in the box the layout keeps");
	}

	// the official port's Stand exp bar (RotpXpBarReplacement and ChangeXpBar at 47ca1ce1): its two files, 182 px in vanilla's
	// place, the green fill untinted, the number in the skills screen's green over a black outline; the R775 look keeps its gauge
	private static void verifyOfficialStandExpBar() {
		String root = "src/main/resources/assets/jojo_ripples/textures/";
		checkPng(root + "gui/experience_bar_stand_background.png", 182, 5,
				"f81e0883cdbcde6e19094f143a56f66ce15a420fe0f02368a15b9cbf480be658");
		checkPng(root + "gui/experience_bar_stand_progress.png", 182, 5,
				"e7fab109c23bb9701cf7b7c4ec15374ebc9e24d6f691cc17ddb0579da90f3087");
		require(read("ASSET_SOURCES.md").contains("`textures/gui/experience_bar_stand_{background,progress}.png` | official files")
				&& read("NOTICE.md").contains("The classic Stand exp bar's two textures"),
				"the official Stand exp bar is missing from ASSET_SOURCES.md or NOTICE.md");
		for (String file : new String[] {"stand_exp_bar_background.png", "stand_exp_bar_progress.png"}) {
			require(!Files.exists(Path.of(System.getProperty("user.dir")).resolve(root + "hud/bars/" + file)),
					"the 12-03 " + file + " is still shipped, which nothing draws");
		}
		String exp = compact(source("client/ui/hud_misc/StandExpBar.java"));
		require(exp.contains("publicstaticfinalintCLASSIC_WIDTH=182;")
						&& exp.contains("CLASSIC_BACKGROUND=JojoMod.resLoc(\"textures/gui/experience_bar_stand_background.png\");")
						&& exp.contains("CLASSIC_PROGRESS=JojoMod.resLoc(\"textures/gui/experience_bar_stand_progress.png\");")
						&& exp.contains("inty=guiGraphics.guiHeight()-29;if(!UiLook.classic()){")
						&& exp.contains("intclassicX=(guiGraphics.guiWidth()-CLASSIC_WIDTH)/2;")
						&& exp.contains("CLASSIC_BACKGROUND,classicX,y,CLASSIC_WIDTH,HEIGHT,0,BlitFloat.NO_TINT);if(classicFilled>0){")
						&& exp.contains("CLASSIC_PROGRESS,classicX,y,classicFilled,HEIGHT,0,0,0,classicFilled,HEIGHT,CLASSIC_WIDTH,HEIGHT,BlitFloat.NO_TINT);")
						&& exp.contains("returnMath.min((int)(progress*CLASSIC_WIDTH+1),CLASSIC_WIDTH);")
						&& exp.contains("CoreHudLayout.standExp(HudLayout.frame(),UiLook.classic())")
						&& !exp.contains("textures/hud/bars/"),
				"the classic Stand exp bar is not the official one: its files, 182 px at ((width - 182) / 2, height - 29), its fill, untinted");
		require(exp.contains("intcolor=UiLook.classic()?StandSkillsScreen.STAND_EXP_NUMBER_COLOR:skinColor;"
						+ "intx=(guiGraphics.guiWidth()-font.width(number))/2;inty=guiGraphics.guiHeight()-35;"
						+ "guiGraphics.drawString(font,number,x+1,y,0,false);guiGraphics.drawString(font,number,x-1,y,0,false);"
						+ "guiGraphics.drawString(font,number,x,y+1,0,false);guiGraphics.drawString(font,number,x,y-1,0,false);"
						+ "guiGraphics.drawString(font,number,x,y,color,false);")
						&& compact(source("powersystem/standpower/client_screens/StandSkillsScreen.java"))
								.contains("publicstaticfinalintSTAND_EXP_NUMBER_COLOR=0x00A000;"),
				"the classic Stand exp number is not the official green (0x00A000) over its black outline, 6 px over the bar");
		String specs = compact(source("client/ui/hud_power/CoreHudSpecs.java"));
		String layout = compact(source("client/ui/hud_layout/CoreHudLayout.java"));
		require(specs.contains(".box(frame->CoreHudLayout.standExp(frame,UiLook.classic()))")
						&& layout.contains("returnclassic?newHudBox(frame.width()/2-91,frame.height()-36,182,12):standExp(frame);"),
				"the classic Stand exp bar's layout box is not the official bar's 182 px with the number over it");
	}

	// official PowerHud.Resolve draws its four pips under the kanji and nothing else there: the level strip is this port's own
	private static void verifyResolvePips() {
		require(ResolveHudLayout.STRIP.drawn(true) == ResolveHudLayout.PIPS && ResolveHudLayout.PIPS.drawn(true) == ResolveHudLayout.PIPS,
				"the classic look draws the Resolve strip, which the official version does not have");
		require(ResolveHudLayout.STRIP.drawn(false) == ResolveHudLayout.STRIP && ResolveHudLayout.PIPS.drawn(false) == ResolveHudLayout.PIPS,
				"the R775 look does not draw the Resolve layout the player chose");
		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		String resolve = hud.substring(hud.indexOf("publicstaticclassResolveextendsHudElement{"));
		require(resolve.contains("ClientModSettings.getSettingsReadOnly().resolveHudLayout.drawn(UiLook.classic())==ResolveHudLayout.PIPS;")
				&& resolve.contains("returnCoreHudLayout.resolve(pipsLayout(),UiLook.classic());")
				&& resolve.contains("ResolvePips.Shownpips=pipsLayout()?ResolvePips.of(2,3,ResolvePips.PIPS,-1):null;")
				&& resolve.contains("ResolvePips.Shownpips=pipsLayout()?ResolvePips.of(standPower.getResolveLevel(),")
				&& resolve.contains("booleanclassic=UiLook.classic();")
				&& resolve.contains("if(pips==null&&classic){pips=ResolvePips.NONE;}if(pips!=null){renderPips("),
				"the classic Resolve bar does not always take the official pips");
		require(resolve.contains("inttextY=classic?y-8:pips!=null?")
				&& resolve.contains("drawCenteredString(mc.font,multiplierText,x+width/2,textY,"),
				"the classic Resolve multiplier is not over the kanji at y - 8, the official place");
	}

	// the official port draws no soul timer, so the classic look draws 1.16.5's (ControllerSoul.renderSoulTimer): the strip at
	// v 208 of its additional.png, 182 x 5, the fill at v 213; the soul bar files this port drew on 12-03 stay gone
	private static void verifySoulTimerOf116() {
		String soul = compact(source("subsystems/soul/client/ControllerSoul.java"));
		require(soul.contains("if(soulOnCamera==null||mc.options.hideGui||!HudLayout.shown(CoreHudLayout.SOUL_TIMER)")
						&& soul.contains("returnownSoulOnCamera(mc)!=null&&!mc.options.hideGui;")
						&& soul.contains("CLASSIC_SOUL_BAR=JojoMod.resLoc(\"textures/gui/additional.png\");")
						&& soul.contains("intfill=Mth.clamp((int)(left*(box.w()+1)),0,box.w());if(!UiLook.classic()){"
								+ "LongGauge.render(guiGraphics,Minecraft.getInstance(),LongGauge.SOUL,box.x(),box.y(),fill,BlitFloat.NO_TINT);return;}"
								+ "guiGraphics.blit(CLASSIC_SOUL_BAR,box.x(),box.y(),0,208,box.w(),box.h(),256,256);"
								+ "if(fill>0){guiGraphics.blit(CLASSIC_SOUL_BAR,box.x(),box.y(),0,213,fill,box.h(),256,256);}")
						&& !soul.contains("soul_bar_"),
				"the classic look does not draw 1.16's soul strip, or the R775 look its own gauge");
		HudFrameState frame = HudFrameState.plain(640, 360, 2, text -> 0);
		require(CoreHudLayout.soulTimer(frame, true).equals(new HudBox(640 / 2 - 91, 360 - 32 + 3, 182, 5))
						&& CoreHudLayout.puppetGrip(frame, true).equals(CoreHudLayout.soulTimer(frame, true))
						&& soul.contains("HudBoxbox=CoreHudLayout.soulTimer(HudLayout.frame(),UiLook.classic());")
						&& compact(source("client/ui/hud_power/CoreHudSpecs.java"))
								.contains(".box(frame->CoreHudLayout.soulTimer(frame,UiLook.classic()))"),
				"the classic soul timer is not in 1.16's place, 182 x 5 at (width / 2 - 91, height - 29), in the layout's box too");
		for (String file : new String[] {"soul_bar_background.png", "soul_bar_progress.png"}) {
			require(!Files.exists(Path.of(System.getProperty("user.dir")).resolve("src/main/resources/assets/jojo_ripples/textures/hud/" + file)),
					"the 12-03 " + file + " is still shipped, which nothing draws");
		}
	}

	// the official port's remote speed bar (47ca1ce1), drawn there with its inverted blend; the R775 look has its own gauge
	private static void verifyOfficialSpeedBar() {
		checkPng("src/main/resources/assets/jojo_ripples/textures/hud/stand_movement_speed_0.png", 16, 16,
				"24d8c640ab9b0017b8b501165dd57df274ba94bb190e0f0d9fc4fcc1325f5833");
		checkPng("src/main/resources/assets/jojo_ripples/textures/hud/stand_movement_speed_1.png", 16, 16,
				"49ec050dedb55dca1bb6c05a982e026c6a46c46154504db0667a92a05a6f59ec");
	}

	// R775 UI review: the sewing machine's list arrows are named in ASCII where the locale is Turkish, which lowercases the I of
	// RIGHT to a dotless i, a name a ResourceLocation refuses
	private static void verifyArrowSpritesInAnyLocale() {
		Locale locale = Locale.getDefault();
		Locale display = Locale.getDefault(Locale.Category.DISPLAY);
		Locale format = Locale.getDefault(Locale.Category.FORMAT);
		Locale.setDefault(Locale.forLanguageTag("tr-TR"));
		try {
			require("RIGHT".toLowerCase().equals("r\u0131ght"), "the Turkish locale lowercases I to a dotless i");
			for (FilterList.ScrollButtonState state : FilterList.ScrollButtonState.values()) {
				for (Direction2D dir : Direction2D.values()) {
					require(state.sprites.get(dir).getPath().startsWith("textures/gui/sprites/arrow/" + dir.name().toLowerCase(Locale.ROOT)),
							"the " + dir + " arrow's sprite is " + state.sprites.get(dir));
				}
			}
			require(FilterList.ScrollButtonState.sprite(Direction2D.RIGHT, "_hovered").getPath()
					.equals("textures/gui/sprites/arrow/right_hovered.png"), "an arrow's sprite is not named in ASCII");
		}
		finally {
			Locale.setDefault(locale);
			Locale.setDefault(Locale.Category.DISPLAY, display);
			Locale.setDefault(Locale.Category.FORMAT, format);
		}
	}

	private static void verifySwitch() {
		String look = compact(source("client/ui/ClassicLook.java"));
		require(look.contains("returnClientModSettings.getInstance()!=null&&ClientModSettings.getSettingsReadOnly().uiStyle==UiStyle.CLASSIC;"),
				"the classic look is not the player's CLASSIC setting");
	}

	// official StandSkinColor: one colour for all, or "primary" with "text" after it and "text_white_bg" after "text"
	private static void verifySkinColors() {
		StandSkinColors one = StandSkinColors.from(new JsonPrimitive("#4BEDE6"));
		require(one.primary() == 0xFF4BEDE6 && one.textOnWhite() == 0xFF4BEDE6, "one colour is not every colour: " + one);
		JsonObject world = JsonParser.parseString(read("src/main/resources/assets/jojo_ripples/stand_skins/the_world/skin.json"))
				.getAsJsonObject();
		StandSkinColors theWorld = StandSkinColors.from(world.get("color"));
		require(theWorld.primary() == 0xFFFFD800 && theWorld.textOnWhite() == 0xFFD8B100,
				"The World's skin does not carry the official colours: " + theWorld);
		JsonObject text = JsonParser.parseString("{\"primary\": \"#102030\", \"text\": \"#405060\"}").getAsJsonObject();
		require(StandSkinColors.from(text).textOnWhite() == 0xFF405060, "a name on white does not fall back to \"text\"");
		JsonObject primary = JsonParser.parseString("{\"primary\": \"#102030\"}").getAsJsonObject();
		require(StandSkinColors.from(primary).textOnWhite() == 0xFF102030, "a name on white does not fall back to \"primary\"");
		boolean refused = false;
		try {
			StandSkinColors.from(JsonParser.parseString("{\"text\": \"#405060\"}"));
		}
		catch (JsonParseException expected) {
			refused = true;
		}
		require(refused, "a colour object without \"primary\" was taken");
		require(StandSkinColors.NONE.primary() == 0xFFFFFFFF && StandSkinColors.NONE.textOnWhite() == 0xFF000000,
				"a skin with no colour is not white with a black name, as the official FALLBACK");
		String loader = compact(source("client/standskin/StandSkinsLoader.java"));
		require(loader.contains("StandSkinColorscolors=StandSkinColors.from(skinInfoJson.get(\"color\"));")
				&& loader.contains("builder.uiColor=OptionalInt.of(colors.primary());")
				&& loader.contains("builder.textOnWhite=OptionalInt.of(colors.textOnWhite());")
				&& loader.contains("skin.withTextOnWhite(textOnWhite);"), "the loader does not read the official colour format");
		String skin = compact(source("client/standskin/StandSkin.java"));
		require(skin.contains("returnStandSkinColors.NONE.textOnWhite();")
				&& skin.contains("defaultSkin.textOnWhite.getAsInt()")
				&& skin.contains("getOwnTranslation(\"stand_skin.desc\")"),
				"a skin's name colour or description does not follow the official skin");
	}

	// taken unchanged from the official 0.4 resources (ASSET_SOURCES.md, "Classic look (official 0.4)")
	private static void verifyOfficialTextures() {
		String root = "src/main/resources/assets/jojo_ripples/textures/gui/classic/";
		checkPng(root + "container/clothes/clothes_button.png", 16, 16,
				"4c52a4d27f5719e8e6d3d6a427468756d77b471d399336e1dae612ef7325ffca");
		checkPng(root + "container/clothes/clothes_button_hovered.png", 16, 16,
				"463b454a0acbe533d1a71a2592deb864da8e4adc867bba8d0184ef2a168f047c");
		String sources = read("ASSET_SOURCES.md");
		require(sources.contains("`textures/gui/classic/container/clothes/clothes_button.png`")
				&& sources.contains("`textures/gui/classic/container/clothes/clothes_button_hovered.png`"),
				"a classic texture is missing from ASSET_SOURCES.md");
		String[][] batch2 = {
				{ "sprites/widget/toggle_switch_h_on.png", "32", "16", "6a3c9353f6d367e2d3f734fa5f39943d2d58a255cd0e1d240bdfc4cc7db7ae41" },
				{ "sprites/widget/toggle_switch_h_off.png", "32", "16", "836a8389dbfac704272e26230f5c40c43fed042d72011af84e4a4b7d7b8f6f1c" },
				{ "sprites/widget/toggle_switch_h_on_hovered.png", "32", "16", "34d8af1b4db540860481b45f1c0eab5586bb02a1617df92d23f1b8685777cc0c" },
				{ "sprites/widget/toggle_switch_h_off_hovered.png", "32", "16", "ca0f7b6f2d1ee0d7138844ef125b888052c0d07970f45d3534831cedce133ab2" },
				{ "sprites/widget/toggle_switch_h_on_inactive.png", "32", "16", "ec6fd62a5d4ec441200c3f9d9a552f2fc30795111b35bdd1330905c96fdbdd45" },
				{ "sprites/widget/toggle_switch_h_off_inactive.png", "32", "16", "be5d3cb90e92c538a17095cd83ce2f7dd763518e195908e221b4c9186ff419f4" },
				{ "sprites/widget/visibility_toggle_on.png", "10", "10", "902740bd351ff7a5f8450edc2c7f5c79d1dfc867500c71ac3456eec51f19f8d1" },
				{ "sprites/widget/visibility_toggle_off.png", "10", "10", "f19279d912f84015ec79c243a64576d30640614115336fdd3ef838fa43d6c3f8" },
				{ "sprites/widget/visibility_toggle_on_hovered.png", "10", "10", "c724f5731e0d1dad8412237e2c34884f628c52ba927a95f502a47276602774ec" },
				{ "sprites/widget/visibility_toggle_off_hovered.png", "10", "10", "2fb927450125c40df683615b5f97711b7c67ebc3fdf2b42d398989253de9ab65" },
				{ "sprites/settings/stands_break_blocks.png", "16", "16", "ccca871153d58b9f09bc306742b05be3e07716d18f3f4e92b4d3d35b4f7d7792" },
				{ "sprites/settings/stand_pick_up_items.png", "16", "16", "8419d396068f613a648d604e752935ede548afb8a44e2f4503517ad4a6018fd8" },
				{ "sprites/settings/stand_range_max.png", "16", "16", "23b38019224468b3dc5e2baaeebd20bd562dab7d01b7f0e689035907eddf5c77" },
				{ "sprites/settings/stand_range_effective.png", "16", "16", "a516da45dba9d7ea7a3305e4e5e0e269dcf4e1917fac46601ce3023c59937a9a" },
				{ "sprites/hud_switch_disabled.png", "20", "20", "c0950c7d21fffe6bb71084c7c6c6addb8c2a3f1170320e1436bcb5edcd33130a" },
				{ "stand_toggles.png", "16", "16", "cbdc5b2e79ecb3c17bb9313920c118fe09eb67f7530eeee3a22b16374ab36281" },
				{ "stand_skills.png", "16", "16", "2d04eeffb277f103f716c2ea2985f07378370f5c8a3bbdc12ae59c112bf555fa" },
				{ "container/creative_stands.png", "256", "32", "530088f5fb6658c4c838adb64d8d43235e0f4aced42e134878ca22b6d8f5b3c4" },
				{ "container/creative_clothes.png", "256", "32", "530088f5fb6658c4c838adb64d8d43235e0f4aced42e134878ca22b6d8f5b3c4" } };
		for (String[] texture : batch2) {
			checkPng(root + texture[0], Integer.parseInt(texture[1]), Integer.parseInt(texture[2]), texture[3]);
			require(sources.contains("`textures/gui/classic/" + texture[0] + "`"), texture[0] + " is missing from ASSET_SOURCES.md");
		}
		require(read("NOTICE.md").contains("## The classic look from the official 0.4 sources"), "NOTICE.md does not name the classic look");
	}

	private static void verifyStandSkinsTab() {
		String screen = compact(source("client/standskin/StandSkinsScreen.java"));
		require(screen.contains("privatestaticfinalintCLASSIC_INSIDE_Y=24;")
				&& screen.contains("returnClassicLook.on()?CLASSIC_INSIDE_Y:WINDOW_INSIDE_Y;")
				&& screen.contains("returnClassicLook.on()?WINDOW_HEIGHT-CLASSIC_INSIDE_Y-7:WINDOW_INSIDE_HEIGHT;"),
				"the classic skins tab's boxes do not start 24 below the window's top, as the official tab's");
		require(screen.contains("inty=getWindowY()+insideY();") && screen.contains("inty=mouseY-(getWindowY()+insideY());")
				&& screen.contains("y<insideHeight();") && screen.contains("-8-insideHeight(),0);"),
				"the skins tab draws or hit-tests the boxes off the look's inside");
		require(screen.contains("if(classic||browsesAnother()){renderSkinNameLine(gui);}renderTabTooltip(gui,this,mouseX,mouseY);"),
				"the classic skins tab does not name the worn skin above the boxes");
		String nameLine = screen.substring(screen.indexOf("privatevoidrenderSkinNameLine("),
				screen.indexOf("privatestaticList<FormattedCharSequence>classicTooltip("));
		require(nameLine.contains("skinFullView!=null?skinFullView.skin:StandSkinsLoader.getCurSkin();")
				&& nameLine.contains("curSkin.displayName().copy().withColor(curSkin.textOnWhite());")
				&& nameLine.contains("if(skinFullView==null){skinName=Component.translatable(\"jojo_ripples.current_skin\",skinName);}")
				&& nameLine.contains("CjkText.split(minecraft.font,PaperInk.ink(skinName,PaperInk.WINDOW),width-10);")
				&& nameLine.contains("intyStart=y+12-(int)(split.size()*4.5);")
				&& nameLine.contains("gui.drawString(minecraft.font,line,x-lineWidth/2+width/2,yStart+i*9,0xFF000000,false);"),
				"the classic name line is not the official one with its colour inked for the paper");
		String tooltip = screen.substring(screen.indexOf("privatestaticList<FormattedCharSequence>classicTooltip("));
		require(tooltip.contains("Componentname=PaperInk.ink(skin.displayName().copy().withColor(skin.textOnWhite()),PaperInk.TOOLTIP);")
				&& tooltip.contains("Component.translatable(\"jojo_ripples.asset_credits\",String.join(\",\",skin.getAuthors()))")
				&& tooltip.contains("tooltip=newMultiLineScreenTooltip(name,Component.literal(\"\"),authors);")
				&& tooltip.contains("tooltip=newMultiLineScreenTooltip(name,desc);")
				&& tooltip.contains("tooltip=newMultiLineScreenTooltip(name,desc,Component.literal(\"\"),authors);")
				&& tooltip.contains("tooltip=Tooltip.create(name);"),
				"the classic hover box is not the official name (inked for the paper), description and credits");
		require(screen.contains("List<FormattedCharSequence>lines=classic?classicTooltip(view.skin):newArrayList<>();"),
				"the skins tab does not take the official hover box in the classic look");
		require(screen.contains("if(skinFullView==null&&!ClassicLook.on()){"),
				"the classic skins tab draws this port's paper bar");
		String full = screen.substring(screen.indexOf("publicvoidrender(GuiGraphicsgui,intmouseX,intmouseY,floatticks){booleanclassic"));
		require(full.contains("if(!classic){renderSkinIcon(gui,skin,12,12,16);}")
				&& full.contains("if(!classic){skin.authorsLine().ifPresent("),
				"the classic full view draws this port's corner icon or credit line");
		require(full.contains("if(!drawn){renderSkinIcon(gui,skin,WINDOW_WIDTH/2-15,100,64);}"),
				"a Stand with no model lost its icon in the full view (a fix both looks keep)");
	}

	private static void verifyStandInfoPage() {
		String skins = compact(source("client/standskin/StandSkinsScreen.java"));
		String extract = skins.substring(skins.indexOf("privatevoidextractInfo("), skins.indexOf("privateSampledClipinfoIdle(){"));
		require(extract.contains("standType.getId(),classic?0:infoTicks,0xFFB0B0B0,")
				&& extract.contains("SampledClipidle=classic?null:infoIdle();"),
				"the classic Stand info page does not hold the model still, as the official page");
		String page = compact(source("powersystem/standpower/client_screens/StandInfoScreen.java"));
		require(page.contains("StandInfoBlocks.modelLeft(x,width,ClassicLook.on()||!shownBlocks.isEmpty()||ejectButton.visible),y,35);"),
				"the classic Stand info page moves the model off the official place");
	}

	private static void verifyClothes() {
		String sewing = compact(source("mechanics/clothes/sewing/client/SewingMachineScreen.java"));
		require(sewing.contains("Tooltipcredits=classic?clothes.getAuthors().map(authors->Tooltip.create("
				+ "Component.translatable(\"jojo_ripples.asset_credits\",authors))).orElse(null):null;")
				&& sewing.contains("},credits,clothes);"),
				"the classic sewing machine does not credit a set's authors over its button");
		String item = compact(source("mechanics/clothes/ClothesItem.java"));
		int notClassic = item.indexOf("if(!FMLEnvironment.dist.isClient()||!ClassicLook.on()){");
		int next = item.indexOf("varsplitPieces=", notClassic);
		require(notClassic >= 0 && next > notClassic, "the clothes item does not ask for the classic look before its hover's own lines");
		for (String line : new String[] {"tooltipComponents.add(clothesSet.getName()", "clothesSet.getAuthors().ifPresent("}) {
			int at = item.indexOf(line);
			require(at > notClassic && at < next && item.indexOf(line, at + 1) < 0,
					"the classic clothes item shows more in its hover than the official one: " + line);
		}
		String screen = compact(source("mechanics/clothes/client/ui/PlayerClothesScreen.java"));
		require(screen.contains("super.init();if(ClassicLook.on()){this.topPos=(this.height-(this.imageHeight-PlayerClothesMenu.TOP_MARGIN))/2"
				+ "-PlayerClothesMenu.TOP_MARGIN;}"), "the classic clothes screen does not sit where the official one does");
		for (int height = 240; height <= 481; height++) {
			int official = (height - 166) / 2 - 12;
			int classic = (height - (178 - 12)) / 2 - 12;
			int ours = (height - 178) / 2;
			require(classic == official && ours - classic == 6, "the clothes screen's top at height " + height);
		}
		String button = compact(source("mechanics/clothes/client/ui/AddClothesButton.java"));
		require(button.contains("GuiIconbutton=classic?CLASSIC_BUTTON:BUTTON;")
				&& button.contains("GuiIconhovered=classic?CLASSIC_BUTTON_HOVERED:BUTTON_HOVERED;")
				&& button.contains("\"textures/gui/classic/container/clothes/clothes_button.png\"")
				&& button.split("button,button,hovered,hovered,", -1).length == 4,
				"the clothes buttons do not take the official icons in the classic look");
	}

	// official StandTogglesScreen and ClientStandToggle: a row every 24 from the window's top + 8, switch, icon, name, key, eye
	private static void verifyStandToggles() {
		String screen = compact(source("powersystem/standpower/client_screens/StandTogglesScreen.java"));
		require(screen.contains("classic=ClassicLook.on();if(classic){initClassic();return;}"),
				"the classic Stand toggles screen does not lay out the official rows");
		String init = screen.substring(screen.indexOf("privatevoidinitClassic(){"), screen.indexOf("publicbooleankeyPressed("));
		require(init.contains("intx=getWindowX(this);inty=getWindowY(this)+8;")
				&& init.contains("newClassicStandToggleRow(toggle,x,y,keybinds,keyOf(toggle),openedAt);")
				&& init.contains("addWidget(row.toggleSwitch);") && init.contains("addWidget(row.visibilityToggle);")
				&& init.contains("addRenderableOnly(row);") && init.contains("y+=ClassicStandToggleRow.ROW_STEP;")
				&& init.contains("keybinds.refresh();"), "the classic rows are not the official ones");
		require(screen.contains("returnclassic&&keybinds.keyPressed(keyCode,scanCode,modifiers)||super.keyPressed(keyCode,scanCode,modifiers);")
				&& screen.contains("returnclassic&&keybinds.keyReleased(keyCode,scanCode,modifiers)||super.keyReleased(keyCode,scanCode,modifiers);"),
				"the classic key buttons do not take the keys pressed");
		require(screen.contains("super.render(guiGraphics,mouseX,mouseY,partialTick);if(classic){renderTabs(guiGraphics,this);"
				+ "renderTabTooltip(guiGraphics,this,mouseX,mouseY);return;}"), "the classic toggles screen draws this port's title or icons");

		String row = compact(source("powersystem/standpower/client_screens/ClassicStandToggleRow.java"));
		require(row.contains("staticfinalintROW_STEP=24;") && row.contains("staticfinalintICON_BOX=24;"), "the official row step and icon box");
		require(row.contains("keybinds.addKeybind(key,x+155,y,50,20).button") && row.contains("newToggleSwitch(x+4,y+2,")
				&& row.contains("newToggleButton(x+211,y+5,") && row.contains("renderIcon(guiGraphics,x+28,y-4,on);")
				&& row.contains("renderScrollingString(guiGraphics,font,Component.translatable(nameKey(toggle)),x+52,y,x+150,y+16,0xFF000000,openedAt);"),
				"a classic row's parts are off the official places");
		require(row.contains("on->ClientModSettings.edit(settings->toggle.flip(settings.broadcasted),true)")
				&& row.contains("shown->ClientModSettings.edit(settings->toggle.setAlwaysShown(settings,shown),false)"),
				"the classic switch or eye does not change this port's toggle setting");
		require(row.contains("caseBREAK_BLOCKS->\"jojo_ripples.stand_toggles.destroy_blocks\";")
				&& row.contains("casePICK_UP_ITEMS->\"jojo_ripples.stand_toggles.stand_pick_up_items\";")
				&& row.contains("caseBEYOND_EFFECTIVE_RANGE->\"jojo_ripples.stand_toggles.stand_move_beyond_eff_range\";"),
				"the classic rows do not say the official names");
		require(row.contains("caseBREAK_BLOCKS->\"stands_break_blocks\";") && row.contains("casePICK_UP_ITEMS->\"stand_pick_up_items\";")
				&& row.contains("caseBEYOND_EFFECTIVE_RANGE->on?\"stand_range_max\":\"stand_range_effective\";")
				&& row.contains("renderCentred(ownOffIcon?icon(iconName(toggle,false)):SWITCH_DISABLED,guiGraphics,x,y);"),
				"the classic icons are not the official ones, or an off toggle is not crossed out");
		require(row.contains("Tooltip.create(CommonComponents.optionStatus(on).copy().withStyle(ChatFormatting.BLACK))")
				&& row.contains("Component.translatable(\"jojo_ripples.toggle.show_in_hud\"),visibilityToggle.getState())")
				&& row.contains("if(toggleSwitch.isHovered()||visibilityToggle.isHovered()){TooltipParams.set(TooltipParams.paperStyle());}"),
				"the classic hover boxes are not the official ones");
		require(row.contains("guiGraphics.drawString(font,text,minX-(int)shift,y,color,false);")
				&& row.contains("guiGraphics.drawString(font,text,minX,y,color,false);")
				&& row.contains("doubleperiod=Math.max(overflow*0.5,3.0);"), "the classic name does not scroll as the official one");

		String toggleSwitch = compact(source("client/ui/screen_widgets/ToggleSwitch.java"));
		require(toggleSwitch.contains("SPRITES={ON,OFF,ON_HOVERED,OFF_HOVERED,ON_INACTIVE,OFF_INACTIVE};")
				&& toggleSwitch.contains("if(!isActive)index+=4;elseif(isHovered)index+=2;if(!state)index+=1;")
				&& toggleSwitch.contains("\"textures/gui/classic/sprites/widget/\"+name+\".png\""),
				"the switch does not take the official sprite for its state");
		String eye = compact(source("client/ui/screen_widgets/ToggleButton.java"));
		require(eye.contains("returnstate?VISIBILITY_ON_HOVERED:VISIBILITY_OFF_HOVERED;")
				&& eye.contains("returnstate?VISIBILITY_ON:VISIBILITY_OFF;") && eye.contains("getSprite(isActive()&&isHovered(),getState())"),
				"the eye does not take the official sprite for its state");
		String keys = compact(source("client/ui/KeybindsEditingUI.java"));
		require(keys.contains("minecraft.options.setKey(keyBinding,input);"),
				"a key bound on the toggles screen is not saved with the game's options");
		require(keys.contains("if(keyCode==GLFW.GLFW_KEY_ESCAPE){selectedKey.setKeyModifierAndCode(KeyModifier.NONE,InputConstants.UNKNOWN);"),
				"Escape does not unbind the selected key");
	}

	// the toggles screen's key buttons: only a key pressed after its button was pressed binds it
	private static void verifyKeyCapture() {
		KeyMapping first = new KeyMapping("test.classic_key_first", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_G, "test.controls");
		KeyMapping second = new KeyMapping("test.classic_key_second", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_J, "test.controls");
		List<String> saved = new ArrayList<>();
		KeybindsEditingUI keys = new KeybindsEditingUI() {
			@Override
			void save(KeyMapping keyBinding, InputConstants.Key input) {
				saved.add(keyBinding.getName() + "=" + input.getValue());
			}
		};
		int enter = GLFW.GLFW_KEY_ENTER;
		int h = GLFW.GLFW_KEY_H;
		// Tab to the button, Enter: the button is pressed on Enter's press, so only its release reaches the selected key
		keys.select(first);
		require(keys.keyReleased(enter, 28, 0) && keys.selectedKey == first && first.getKey().getValue() == GLFW.GLFW_KEY_G
						&& saved.isEmpty(),
				"the Enter that pressed a key's button unbinds the key instead of waiting for one: " + first.getKey() + " " + saved);
		require(keys.keyPressed(h, 35, 0) && keys.keyReleased(h, 35, 0) && keys.selectedKey == null
						&& first.getKey().getValue() == h && saved.equals(List.of("test.classic_key_first=" + h)),
				"the key pressed after does not bind it: " + first.getKey() + " " + saved);
		// a key pressed for one button, then another button pressed before it is let go
		keys.select(first);
		keys.keyPressed(GLFW.GLFW_KEY_K, 37, 0);
		keys.select(second);
		require(keys.keyReleased(GLFW.GLFW_KEY_K, 37, 0) && keys.selectedKey == second
						&& second.getKey().getValue() == GLFW.GLFW_KEY_J && first.getKey().getValue() == h && saved.size() == 1,
				"a key pressed for the first button binds the second: " + second.getKey() + " " + saved);
		String source = compact(source("client/ui/KeybindsEditingUI.java"));
		require(source.contains("Button.builder(CommonComponents.EMPTY,b->parent.select(keybind))"),
				"a key's button selects its key without starting a fresh capture");
	}

	// R775 UI review 2, 15: the switch and the eye are buttons, so Enter and Space flip them once Tab has brought the keys there
	private static void verifyToggleKeys() {
		boolean[] state = { false, true };
		AbstractButton toggleSwitch = new ToggleSwitch(0, 0, () -> state[0], on -> state[0] = on);
		AbstractButton eye = new ToggleButton(0, 0, () -> state[1], shown -> state[1] = shown);
		toggleSwitch.onPress();
		eye.onPress();
		require(state[0] && !state[1], "pressing the switch or the eye does not flip it");
		require(!toggleSwitch.keyPressed(GLFW.GLFW_KEY_A, 30, 0) && state[0], "a key other than Enter or Space flips the switch");
		toggleSwitch.active = false;
		require(!toggleSwitch.keyPressed(GLFW.GLFW_KEY_ENTER, 28, 0) && state[0], "an inactive switch takes Enter");
	}

	private static void verifyMenuFrame() {
		String tab = compact(source("client/ui/screen_jojomenu/Tab.java"));
		require(tab.contains("returnclassicIcon!=null&&ClassicLook.on()?classicIcon:icon;"), "a tab does not take its official icon in the classic look");
		String tabs = compact(source("client/ui/screen_jojomenu/JojoMenuTabs.java"));
		require(tabs.contains(".withClassicIcon(newGuiIcon(JojoMod.resLoc(\"textures/gui/classic/stand_skills.png\"),16,16));")
				&& tabs.contains(".withClassicIcon(newGuiIcon(JojoMod.resLoc(\"textures/gui/classic/stand_toggles.png\"),16,16));"),
				"the Stand skills or toggles tab lacks its official icon");
		String frame = compact(source("client/ui/screen_jojomenu/IJojoMenuScreen.java"));
		require(frame.contains("List<Component>extraLines=paper&&ClassicLook.on()?List.of():tab.getTooltipExtraLines();"),
				"the classic tab tooltip says more than the tab's name");
	}

	// official ModItemsCreativeTab: a 162 x 18 band from a 256 x 32 texture over the section's row, its name at (x, y + 5)
	private static void verifyCreativeSections() {
		String labels = compact(source("client/ui/CreativeTabSectionLabels.java"));
		require(labels.contains("if(classic){BlitFloat.blit(graphics.pose(),Minecraft.getInstance(),classicBand(header.name()),"
				+ "GRID_X,y,right-GRID_X,CELL,0,0,0,right-GRID_X,CELL,256,32,BlitFloat.NO_TINT);"
				+ "graphics.drawString(Minecraft.getInstance().font,header.name(),GRID_X,y+5,tab.getLabelColor(),false);continue;}"),
				"the classic section header is not the official band and name");
		require(labels.contains("privatestaticfinalintGRID_X=8;") && labels.contains("privatestaticfinalintGRID_Y=17;")
				&& labels.contains("privatestaticfinalintCELL=18;") && 9 * 18 == 162, "the band is not 162 x 18 at the official place");
		require(labels.contains("STAND_DISCS.equals(contents.getKey())?CLASSIC_STANDS:CLASSIC_CLOTHES;")
				&& labels.contains("\"textures/gui/classic/container/creative_stands.png\"")
				&& labels.contains("\"textures/gui/classic/container/creative_clothes.png\""),
				"the Stand discs and the other sections do not take their official bands");
	}

	// official ClientJojoPoseChatUI: 74 wide at the right edge, a pose every 68, hanging from the bottom when they fit
	private static void verifyPoseColumn() {
		String chat = compact(source("mechanics/jojopose/client/JojoPoseChatUI.java"));
		require(chat.contains("if(ClassicLook.on()){ClassicColumnclassic=ClassicColumn.of(mc,screen,poses,afterPress);"
				+ "event.addListener(classic);CLASSIC_COLUMNS.put(screen,classic);return;}"),
				"the classic chat screen does not take the official pose list");
		require(chat.contains("staticfinalintWIDTH=74;") && chat.contains("staticfinalintROW_HEIGHT=68;")
				&& chat.contains("newClassicColumn(mc,screen.width-WIDTH,screen.height);")
				&& chat.contains("intlistHeight=column.getMaxPosition()+4;if(listHeight<column.getHeight()){"
						+ "column.setY(screen.height-listHeight);column.setHeight(listHeight);}")
				&& chat.contains("returngetX()+getRowWidth()-6;") && chat.contains("publicintgetRowWidth(){returnwidth;}"),
				"the classic pose list is off the official size or place");
		require(chat.contains("protectedvoidrenderListBackground(GuiGraphicsguiGraphics){}")
				&& chat.contains("protectedvoidrenderListSeparators(GuiGraphicsguiGraphics){}")
				&& chat.contains("publicComponentPathnextFocusPath(FocusNavigationEventevent){returnnull;}"),
				"the classic pose list draws a background or takes the arrow keys");
		String wheel = chat.substring(chat.indexOf("publicstaticvoidscrollPoseList("), chat.indexOf("staticbooleansuggestionsTakeWheel("));
		int suggestionsFirst = wheel.indexOf("event.setCanceled(true);if(suggestionsTakeWheel(event.getScreen(),event.getScrollDeltaY())){return;}");
		require(wheel.contains("booleanoverClassic=classic!=null&&classic.isMouseOver(event.getMouseX(),event.getMouseY());")
				&& wheel.contains("if(overClassic){classic.mouseScrolled(event.getMouseX(),event.getMouseY(),event.getScrollDeltaX(),event.getScrollDeltaY());}"
						+ "else{column.scroll(event.getScrollDeltaY());}"),
				"the wheel does not scroll the pose list under it");
		// both looks, the official order (vanilla ChatScreen#mouseScrolled): open command suggestions take the wheel first
		require(suggestionsFirst >= 0 && suggestionsFirst < wheel.indexOf("classic.mouseScrolled(")
				&& suggestionsFirst < wheel.indexOf("column.scroll("),
				"the pose list takes the wheel before the chat's command suggestions");
		require(chat.contains("CommandSuggestionssuggestions=((ChatScreenSuggestionsAccessor)chat).jojo_ripples$commandSuggestions();"
				+ "returnsuggestions!=null&&suggestions.mouseScrolled(scrollY);"), "the suggestions are not asked to take the wheel");
		String accessor = compact(source("mixin/client/screen/ChatScreenSuggestionsAccessor.java"));
		require(accessor.contains("@Mixin(ChatScreen.class)") && accessor.contains("@Accessor(\"commandSuggestions\")")
				&& read("src/main/resources/jojo_ripples.mixins.json").contains("\"client.screen.ChatScreenSuggestionsAccessor\","),
				"the chat screen's command suggestions cannot be reached");
		// vanilla rows: left = x + width / 2 - rowWidth / 2 + 2, top of row i = y + 4 + i * itemHeight
		int screenWidth = 427;
		int screenHeight = 240;
		for (int poses = 1; poses <= 3; poses++) {
			int listHeight = poses * 68 + 4;
			int y = screenHeight - listHeight;
			int left = screenWidth - 74 + 74 / 2 - 74 / 2 + 2;
			int lastBottom = y + 4 + (poses - 1) * 68 + 64;
			require(left == screenWidth - 72 && lastBottom == screenHeight - 4 && y + 4 == screenHeight - poses * 68,
					"the official list's poses with " + poses);
		}
	}

	private static void checkPng(String file, int width, int height, String sha256) {
		byte[] bytes;
		try {
			bytes = Files.readAllBytes(Path.of(System.getProperty("user.dir")).resolve(file));
		}
		catch (IOException e) {
			throw new AssertionError(file, e);
		}
		require(bytes.length > 24 && (bytes[1] & 0xFF) == 'P' && (bytes[2] & 0xFF) == 'N' && (bytes[3] & 0xFF) == 'G',
				file + " is no PNG");
		int w = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16) | ((bytes[18] & 0xFF) << 8) | (bytes[19] & 0xFF);
		int h = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16) | ((bytes[22] & 0xFF) << 8) | (bytes[23] & 0xFF);
		require(w == width && h == height, file + " is " + w + " x " + h);
		try {
			String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
			require(digest.equals(sha256), file + " is not the official file: " + digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new AssertionError(e);
		}
	}

	private static String source(String file) {
		return read("src/main/java/rotp/core/" + file);
	}

	private static String read(String file) {
		try {
			return Files.readString(Path.of(System.getProperty("user.dir")).resolve(file));
		}
		catch (IOException e) {
			throw new AssertionError(file, e);
		}
	}

	private static String compact(String text) {
		return text.replaceAll("(?m)//.*$", "").replaceAll("\\s+", "");
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
