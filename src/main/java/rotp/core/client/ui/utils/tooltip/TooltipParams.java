package rotp.core.client.ui.utils.tooltip;

import java.util.OptionalInt;

import org.joml.Vector2i;

import rotp.core.core.JojoMod;

import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * {@link RenderTooltipEvent.Color} works well out of the box when you want to change the tooltip for an item,
 * but my case of changing the colors in my UI is more specific
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public class TooltipParams {
	public OptionalInt backgroundStart;
	public OptionalInt backgroundEnd;
	public OptionalInt borderStart;
	public OptionalInt borderEnd;
	public boolean disableShadow;

	public TooltipParams(OptionalInt backgroundStart, OptionalInt backgroundEnd, OptionalInt borderStart, OptionalInt borderEnd, boolean disableShadow) {
		this.backgroundStart = backgroundStart;
		this.backgroundEnd = backgroundEnd;
		this.borderStart = borderStart;
		this.borderEnd = borderEnd;
		this.disableShadow = disableShadow;
	}
	
	public static TooltipParams paperStyle() { // white background with black border
		return new TooltipParams(
				OptionalInt.of(0xc0FFFFFF), 
				OptionalInt.of(0xc0FFFFFF),
				OptionalInt.of(0xc0000000),
				OptionalInt.of(0xc0000000), true);
	}
	
	public static TooltipParams paperStyle(float bgAlpha) {
		int alphaChannel = FastColor.as8BitChannel(bgAlpha)<< 24 ;
		return new TooltipParams(
				OptionalInt.of(alphaChannel | 0x00FFFFFF), 
				OptionalInt.of(alphaChannel | 0x00FFFFFF),
				OptionalInt.of(0xc0000000),
				OptionalInt.of(0xc0000000), true);
	}

	protected static TooltipParams instance;
	public static void set(TooltipParams params) {
		instance = params;
	}
	

	
	@SubscribeEvent
	public static void tooltipColor(RenderTooltipEvent.Color event) {
		if (instance != null) {
			instance.backgroundStart.ifPresent(event::setBackgroundStart);
			instance.backgroundEnd.ifPresent(event::setBackgroundEnd);
			instance.borderStart.ifPresent(event::setBorderStart);
			instance.borderEnd.ifPresent(event::setBorderEnd);
		}
	}
	
	public static boolean disableShadow() {
		return instance != null && instance.disableShadow;
	}

	/** The ink of a line whose style names no colour on the paper style; vanilla's white is kept for every other tooltip. */
	public static final int PAPER_INK = 0xFF000000;

	public static int defaultTextColor(int vanillaColor) {
		return instance != null && vanillaColor == -1 ? PAPER_INK : vanillaColor;
	}
	
	public static void renderTooltipPost() {
		instance = null;
	}

	/** Whether the tooltip drawn now is one of these (set for it, not yet drawn). */
	public static boolean active() {
		return instance != null;
	}

	// TooltipRenderUtil draws the background and border 4 px out from the text on every side
	static final int FRAME = 4;

	/**
	 * Where a tooltip the positioner put at {@code x}, {@code y} goes so that its whole frame stays on the screen: moved in
	 * from the right and bottom edges, then from the left and top ones, which win for a tooltip larger than the screen.
	 */
	public static Vector2i onScreen(int x, int y, int width, int height, int screenWidth, int screenHeight) {
		return new Vector2i(
				Math.max(FRAME, Math.min(x, screenWidth - FRAME - width)),
				Math.max(FRAME, Math.min(y, screenHeight - FRAME - height)));
	}
}
