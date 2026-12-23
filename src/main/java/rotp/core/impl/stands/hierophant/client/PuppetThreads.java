package rotp.core.impl.stands.hierophant.client;

import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.hierophant.PuppetGrip;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * What a player sees of Hierophant Green while it is inside them: a few of its threads at each side of their view, further in
 * while it moves them than while it only sits there, and drawing back as it loses its hold.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class PuppetThreads {
	private static final int THREADS_PER_SIDE = 7;
	private static final int SHORTEST_TEXELS = 12;
	private static final int LONGEST_TEXELS = 40;
	private static final float SCREEN_HEIGHT_TEXELS = 360.0F;
	private static final float REACH_AT_REST = 0.4F;
	private static final float CREEP_PER_TICK = 0.08F;
	private static final int OPACITY = 0xA8 << 24;
	/** Texel by texel, in the colours of Hierophant Green's strings and, underneath, of the dark of its body. */
	private static final int[] BEADS = { 0x00B619, 0x00B319, 0x00B619, 0x00B018, 0xFFFFFF, 0x00B319, 0x00B619 };
	private static final int SHADE = 0x008110;
	/** Beyond this share of its length a thread is too thin for a shade. */
	private static final float SHADED_SHARE = 2.0F / 3.0F;

	private static List<Strand> threads = List.of();
	/** From 0, out of sight, to 1. */
	private static float reach;
	private static int ageTicks;

	private PuppetThreads() {}

	/**
	 * @param startShare how far down the side of the screen it comes in, 0 to 1
	 * @param bendTexels how much lower than there each of its texels hangs, from the edge inwards
	 */
	private record Strand(boolean isOnTheRight, float startShare, int[] bendTexels, float swayPhase) {

		static Strand grow(int index, Random random) {
			int[] bends = new int[SHORTEST_TEXELS + random.nextInt(LONGEST_TEXELS - SHORTEST_TEXELS + 1)];
			for (int i = 1; i < bends.length; i++) {
				bends[i] = bends[i - 1] + (random.nextInt(4) == 0 ? random.nextBoolean() ? 1 : -1 : 0);
			}
			float place = (index % THREADS_PER_SIDE + 0.2F + 0.6F * random.nextFloat()) / THREADS_PER_SIDE;
			return new Strand(index >= THREADS_PER_SIDE, place, bends, random.nextFloat() * Mth.TWO_PI);
		}

		void render(GuiGraphics guiGraphics, int texel) {
			int shown = Math.round(bendTexels.length * reach);
			int start = (int) (startShare * guiGraphics.guiHeight() / texel);
			for (int i = 0; i < shown; i++) {
				float looseness = 1.5F * i / bendTexels.length;
				int y = (start + bendTexels[i] + Math.round(looseness * Mth.sin(ageTicks * 0.12F + swayPhase - i * 0.3F))) * texel;
				int x = isOnTheRight ? guiGraphics.guiWidth() - (i + 1) * texel : i * texel;
				// counted from the tip, so that the thread slides in and out and is not painted longer
				guiGraphics.fill(x, y, x + texel, y + texel, OPACITY | BEADS[(shown - i) % BEADS.length]);
				if (i < shown * SHADED_SHARE) {
					guiGraphics.fill(x, y + texel, x + texel, y + 2 * texel, OPACITY | SHADE);
				}
			}
		}
	}

	@SubscribeEvent
	public static void addLayer(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, JojoMod.resLoc("puppet_threads"), PuppetThreads::render);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			reach = 0.0F;
			threads = List.of();
			return;
		}
		if (TimeStopState.shouldFreezeClientEntity(mc.player)) {
			return;
		}
		PuppetGrip grip = PuppetedSelf.grip();
		float wanted = grip == null ? 0.0F : (PuppetedSelf.isMoved() ? 1.0F : REACH_AT_REST) * (0.5F + 0.5F * grip.share());
		if (wanted > 0.0F && threads.isEmpty()) {
			Random random = new Random();
			threads = IntStream.range(0, 2 * THREADS_PER_SIDE).mapToObj(index -> Strand.grow(index, random)).toList();
		}
		reach = Mth.approach(reach, wanted, CREEP_PER_TICK);
		ageTicks++;
		if (reach == 0.0F) {
			threads = List.of();
		}
	}

	private static void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (threads.isEmpty() || mc.options.hideGui || mc.player == null || mc.getCameraEntity() != mc.player) {
			return;
		}
		int texel = Math.max(1, Math.round(guiGraphics.guiHeight() / SCREEN_HEIGHT_TEXELS));
		threads.forEach(strand -> strand.render(guiGraphics, texel));
	}
}
