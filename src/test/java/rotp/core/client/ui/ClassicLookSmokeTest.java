package rotp.core.client.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import rotp.core.client.standskin.StandSkinColors;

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
		System.out.println("Classic look smoke test passed (switch, skin colours, official textures, skins tab, "
				+ "Stand info page, clothes screens and item).");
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
		require(screen.contains("if(classic){renderSkinNameLine(gui);}renderTabTooltip(gui,this,mouseX,mouseY);"),
				"the classic skins tab does not name the worn skin above the boxes");
		String nameLine = screen.substring(screen.indexOf("privatevoidrenderSkinNameLine("),
				screen.indexOf("privatestaticList<FormattedCharSequence>classicTooltip("));
		require(nameLine.contains("skinFullView!=null?skinFullView.skin:StandSkinsLoader.getCurSkin();")
				&& nameLine.contains("curSkin.displayName().copy().withColor(curSkin.textOnWhite());")
				&& nameLine.contains("if(skinFullView==null){skinName=Component.translatable(\"jojo_ripples.current_skin\",skinName);}")
				&& nameLine.contains("minecraft.font.split(skinName,width-10);")
				&& nameLine.contains("intyStart=y+12-(int)(split.size()*4.5);")
				&& nameLine.contains("gui.drawString(minecraft.font,line,x-lineWidth/2+width/2,yStart+i*9,0xFF000000,false);"),
				"the classic name line is not the official one");
		String tooltip = screen.substring(screen.indexOf("privatestaticList<FormattedCharSequence>classicTooltip("));
		require(tooltip.contains("Componentname=skin.displayName().copy().withColor(skin.textOnWhite());")
				&& tooltip.contains("Component.translatable(\"jojo_ripples.asset_credits\",String.join(\",\",skin.getAuthors()))")
				&& tooltip.contains("tooltip=newMultiLineScreenTooltip(name,Component.literal(\"\"),authors);")
				&& tooltip.contains("tooltip=newMultiLineScreenTooltip(name,desc);")
				&& tooltip.contains("tooltip=newMultiLineScreenTooltip(name,desc,Component.literal(\"\"),authors);")
				&& tooltip.contains("tooltip=Tooltip.create(name);"),
				"the classic hover box is not the official name, description and credits");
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
		require(page.contains("StandInfoBlocks.modelLeft(x,width,ClassicLook.on()||!shownBlocks.isEmpty()),y,35);"),
				"the classic Stand info page moves the model off the official place");
	}

	private static void verifyClothes() {
		String sewing = compact(source("mechanics/clothes/sewing/client/SewingMachineScreen.java"));
		require(sewing.contains("Tooltipcredits=classic?clothes.getAuthors().map(authors->Tooltip.create("
				+ "Component.translatable(\"jojo_ripples.asset_credits\",authors))).orElse(null):null;")
				&& sewing.contains("},credits,clothes);"),
				"the classic sewing machine does not credit a set's authors over its button");
		String item = compact(source("mechanics/clothes/ClothesItem.java"));
		require(item.contains("if(!FMLEnvironment.dist.isClient()||!ClassicLook.on()){clothesSet.getAuthors().ifPresent("),
				"the classic clothes item still credits the set's authors in its hover");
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
