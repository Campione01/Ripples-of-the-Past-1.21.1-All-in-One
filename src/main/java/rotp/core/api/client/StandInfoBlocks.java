package rotp.core.api.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;

/**
 * Add-on blocks on the Stand info page of the JoJo menu, the page about the player himself (owner's call, 2026-12-04): what
 * an add-on keeps about him that the game screen does not show. They share the free part of the page right of the Stand's
 * model and above its description, {@link #WIDTH} by {@link #HEIGHT}, top to bottom in the order registered; what does
 * not fit is cut off. What a block's hover text says shows in the page's hover box after 1.5 s. Client side, on the
 * client thread.
 * <p>
 * An add-on built against a core without this class registers by an IMC message {@value #IMC_METHOD} to
 * {@code jojo_ripples} whose payload is a {@code Supplier} of an object with the four methods of {@link Block} (by name
 * and signature, nothing of the core implemented); a core without this class ignores the message.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class StandInfoBlocks {
	public static final String IMC_METHOD = "stand_info_block";
	/** The area's place on the page, from the page's top left corner. */
	public static final int X = 126;
	public static final int Y = 67;
	public static final int WIDTH = 98;
	public static final int HEIGHT = 90;
	/** Space between two blocks. */
	public static final int GAP = 4;
	/**
	 * How far right of the place it is drawn from the Stand's model has its middle: SkinView.renderInStandInfo draws its two
	 * figures at + 45 and + 60 and the icon in their place at + 52.
	 */
	public static final int MODEL_MIDDLE = 52;

	public interface Block {
		/** Whether it shows now: an add-on that the server does not run shows nothing. */
		boolean visible();

		/** Its height at this width. */
		int height(int width);

		/** Draws it at (x, y). */
		void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY);

		/** What the hover box says of the part under the pointer, or an empty list; equal lists are the same item. */
		List<Component> hover(int mouseX, int mouseY);
	}

	private static final List<Block> BLOCKS = new CopyOnWriteArrayList<>();

	private StandInfoBlocks() {}

	public static void register(Block block) {
		BLOCKS.add(Objects.requireNonNull(block, "block"));
	}

	@SubscribeEvent
	public static void onInterModProcess(InterModProcessEvent event) {
		InterModComms.getMessages(JojoMod.MOD_ID, IMC_METHOD::equals).forEach(message -> {
			try {
				register(adapt(message.messageSupplier().get()));
			}
			catch (RuntimeException wrong) {
				JojoMod.LOGGER.warn("{} sent a Stand info block the page cannot use", message.senderModId(), wrong);
			}
		});
	}

	/** A block from an object that has the four methods of {@link Block} without implementing it. */
	public static Block adapt(Object source) {
		if (source instanceof Supplier<?> supplier) source = supplier.get();
		if (source instanceof Block block) return block;
		Object target = Objects.requireNonNull(source, "block");
		MethodHandle visible = find(target, "visible", MethodType.methodType(boolean.class));
		MethodHandle height = find(target, "height", MethodType.methodType(int.class, int.class));
		MethodHandle render = find(target, "render", MethodType.methodType(void.class, GuiGraphics.class, Font.class,
				int.class, int.class, int.class, int.class, int.class));
		MethodHandle hover = find(target, "hover", MethodType.methodType(List.class, int.class, int.class));
		return new Block() {
			@Override
			public boolean visible() {
				return (boolean) call(visible);
			}

			@Override
			public int height(int width) {
				return (int) call(height, width);
			}

			@Override
			public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY) {
				call(render, graphics, font, x, y, width, mouseX, mouseY);
			}

			@Override
			@SuppressWarnings("unchecked")
			public List<Component> hover(int mouseX, int mouseY) {
				List<Component> lines = (List<Component>) call(hover, mouseX, mouseY);
				return lines != null ? lines : List.of();
			}
		};
	}

	private static MethodHandle find(Object target, String name, MethodType type) {
		try {
			return MethodHandles.publicLookup().findVirtual(target.getClass(), name, type).bindTo(target);
		}
		catch (NoSuchMethodException | IllegalAccessException missing) {
			throw new IllegalArgumentException(target.getClass().getName() + " has no public " + name + type, missing);
		}
	}

	private static Object call(MethodHandle handle, Object... args) {
		try {
			return handle.invokeWithArguments(args);
		}
		catch (RuntimeException | Error thrown) {
			throw thrown;
		}
		catch (Throwable checked) {
			throw new IllegalStateException(checked);
		}
	}

	/** The blocks that show now, in the order registered. A block that fails to answer does not show. */
	public static List<Block> visible() {
		List<Block> shown = new ArrayList<>();
		for (Block block : BLOCKS) {
			try {
				if (block.visible()) shown.add(block);
			}
			catch (RuntimeException failed) {
				// one add-on's fault leaves the page and the others' blocks
				LogOnce.warn(JojoMod.getLogger(), block.getClass(),
						"Stand info block {} failed to say whether it shows; it is left out", block.getClass().getName(), failed);
			}
		}
		return shown;
	}

	/**
	 * Where the page draws the Stand's model from. With a block showing, the model keeps the page's left part and the blocks
	 * the right; with none, the model takes the page's middle instead of leaving the area empty.
	 */
	public static int modelLeft(int pageX, int pageWidth, boolean blocksShown) {
		return blocksShown ? pageX : pageX + pageWidth / 2 - MODEL_MIDDLE;
	}

	/** The top of each block, from the area's top, for blocks of these heights. */
	public static int[] tops(int[] heights) {
		int[] tops = new int[heights.length];
		int y = 0;
		for (int i = 0; i < heights.length; i++) {
			tops[i] = y;
			y += Math.max(0, heights[i]) + GAP;
		}
		return tops;
	}
}
