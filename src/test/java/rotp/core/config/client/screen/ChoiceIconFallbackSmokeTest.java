package rotp.core.config.client.screen;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import rotp.core.config.editor.ConfigChoices.IconKind;

/**
 * R773: an offered item whose icon cannot be drawn shows the core's question mark (entity_icon/unknown.png), for an item, a
 * Stand and a creature alike, and that picture is one to see, not the see-through square it was.
 */
public final class ChoiceIconFallbackSmokeTest {
	private static final IconKind[] DRAWN_KINDS = { IconKind.ITEM, IconKind.STAND, IconKind.ENTITY };

	private ChoiceIconFallbackSmokeTest() {}

	public static void main(String[] args) {
		verifyQuestionMarkImage();
		verifyBuiltInsFallBack();
		verifyEveryKindFallsBack();
		verifyRenderWiring();
		System.out.println("Choice icon fallback smoke test passed");
	}

	private static void verifyQuestionMarkImage() {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/resources/assets")
				.resolve(ConfigChoiceIcons.UNKNOWN.getNamespace()).resolve(ConfigChoiceIcons.UNKNOWN.getPath());
		BufferedImage image;
		try {
			image = ImageIO.read(path.toFile());
		}
		catch (IOException e) {
			throw new IllegalStateException("ChoiceIconFallbackSmokeTest: cannot read " + path, e);
		}
		require(image != null, "the question mark is a picture: " + path);
		require(image.getWidth() == 16 && image.getHeight() == 16,
				"the question mark is drawn 16 square: " + image.getWidth() + "x" + image.getHeight());
		int shown = 0;
		boolean ink = false;
		boolean paper = false;
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				int argb = image.getRGB(x, y);
				int alpha = argb >>> 24;
				if (alpha == 0) {
					continue;
				}
				shown++;
				int luma = (299 * ((argb >> 16) & 0xFF) + 587 * ((argb >> 8) & 0xFF) + 114 * (argb & 0xFF)) / 1000;
				ink |= alpha == 0xFF && luma < 0x60;
				paper |= alpha == 0xFF && luma > 0xC0;
			}
		}
		require(shown >= 64, "the question mark is not see-through: " + shown + " of 256 pixels show");
		require(ink && paper, "the question mark has dark ink on light paper, to read in the dark slot and on the page");
	}

	// the core's own renderers say they have nothing for an id they do not know, so the question mark is drawn
	private static void verifyBuiltInsFallBack() {
		require(ConfigChoiceIcons.renderer(IconKind.ENTITY) == null, "the core draws no creature: its lane registers that");
		require(!ConfigChoiceIcons.drawn(ConfigChoiceIcons.renderer(IconKind.ENTITY), null, "minecraft:cow", 0, 0, 16),
				"a creature with no renderer gets the question mark");
		require(ConfigChoiceIcons.renderer(IconKind.STAND) != null && ConfigChoiceIcons.renderer(IconKind.ITEM) != null,
				"the core draws a Stand's head and an item");
		require(!ConfigChoiceIcons.drawn(ConfigChoiceIcons.renderer(IconKind.STAND), null, "Not An Id", 0, 0, 16),
				"a Stand id that is no id gets the question mark");
		require(!ConfigChoiceIcons.shows(IconKind.NONE), "NONE takes no room and draws nothing");
		boolean refused = false;
		try {
			ConfigChoiceIcons.register(IconKind.NONE, (graphics, id, x, y, size) -> true);
		}
		catch (IllegalArgumentException expected) {
			refused = true;
		}
		require(refused, "nothing is registered for NONE");
	}

	private static void verifyEveryKindFallsBack() {
		for (IconKind kind : DRAWN_KINDS) {
			require(ConfigChoiceIcons.shows(kind), kind + " has an icon to show");
			ConfigChoiceIcons.register(kind, (graphics, id, x, y, size) -> false);
			require(!ConfigChoiceIcons.drawn(ConfigChoiceIcons.renderer(kind), null, "test:gone", 0, 0, 16),
					kind + ": a renderer with nothing for the item leaves it the question mark");
			ConfigChoiceIcons.register(kind, (graphics, id, x, y, size) -> {
				throw new IllegalStateException("broken");
			});
			require(!ConfigChoiceIcons.drawn(ConfigChoiceIcons.renderer(kind), null, "test:gone", 0, 0, 16),
					kind + ": a renderer that fails leaves the question mark, not a broken list");
			ConfigChoiceIcons.register(kind, (graphics, id, x, y, size) -> true);
			require(ConfigChoiceIcons.drawn(ConfigChoiceIcons.renderer(kind), null, "test:here", 0, 0, 16),
					kind + ": a drawn icon is not covered by the question mark");
		}
	}

	private static void verifyRenderWiring() {
		String icons = compact(source("config/client/screen/ConfigChoiceIcons.java"));
		require(icons.contains("if(kind==IconKind.NONE){return;}if(!drawn(RENDERERS.get(kind),graphics,id,x,y,size)){"
				+ "RenderSystem.enableBlend();graphics.blit(UNKNOWN,x,y,size,size,0,0,16,16,16,16);}"),
				"an icon not drawn gets the question mark, whole, in its square");
		require(icons.contains("if(location==null||!JojoRegistries.DEFAULT_STANDS_REG.containsKey(location)){returnfalse;}")
				&& icons.contains("if(view.icon()==null){returnfalse;}"), "a Stand unknown or without a head has nothing to draw");
		require(icons.contains("if(item==Items.AIR){returnfalse;}"), "an item unknown has nothing to draw");
		require(compact(source("config/client/screen/PaperMarkedList.java"))
				.contains("ConfigChoiceIcons.render(graphics,item.icon(),item.id(),left+4,frameY+2,16);"),
				"a marked row draws its item's icon through the fallback");
		require(compact(source("config/client/screen/PaperChecklist.java"))
				.contains("(graphics,x,y,size)->ConfigChoiceIcons.render(graphics,kind,id,x,y,size)"),
				"a checklist row draws its item's icon through the fallback");
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("ChoiceIconFallbackSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("ChoiceIconFallbackSmokeTest: " + message);
		}
	}
}
