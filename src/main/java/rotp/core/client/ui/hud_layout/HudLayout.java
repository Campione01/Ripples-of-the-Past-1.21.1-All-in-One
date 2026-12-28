package rotp.core.client.ui.hud_layout;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.ClientModSettings.HudPlacement;

/**
 * The HUD layout at run time: the registry of elements, this frame's reference boxes and packing, and the placement each
 * element draws in. Client thread only.
 * <p>
 * A frame starts at {@link #beginFrame} (RenderGuiEvent.Pre, {@link HudLayoutClient}); the first {@link #place} or
 * {@link #shown} of a pass packs every stack and the XP slot from the specs' {@code visible} and boxes. A container
 * screen draws the ability HUD again in its own pass ({@link #beginPass}).
 */
public final class HudLayout {
	public enum Pass { MAIN, CONTAINER }

	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Object REGISTRY = new Object();
	// replaced whole on each registration, so that a pass never sees the registry half changed
	private static volatile Map<String, HudSpec> specs = Map.of();
	private static volatile Map<String, String> aliases = Map.of();
	private static final Map<String, Placed> PLACED = new HashMap<>();
	private static final Set<String> FAILED_VISIBLE = new HashSet<>();
	@Nullable private static HudFrame frame;
	private static boolean hiddenByScreen;
	private static long frameNumber;
	private static Pass pass = Pass.MAIN;
	@Nullable private static HudPacker.Result packed;
	private static boolean packing;
	@Nullable private static HudPacker.Result mainPacked;
	@Nullable private static Map<String, HudPlacement> draft;
	private static Set<String> previewed = Set.of();

	/** Where an element was placed in a pass: its default box, its box on the screen, its scale. */
	public record Placed(long frame, Pass pass, HudBox defaultBox, HudBox screenBox, float scale, boolean shown, boolean moved) {}

	private HudLayout() {}

	/** Adds an element, or replaces the one with its id. Any thread. */
	public static HudSpec register(HudSpec spec) {
		synchronized (REGISTRY) {
			Map<String, HudSpec> nextSpecs = new LinkedHashMap<>(specs);
			nextSpecs.put(spec.id(), spec);
			Map<String, String> nextAliases = new HashMap<>(aliases);
			for (String alias : spec.aliases()) {
				nextAliases.put(alias, spec.id());
			}
			specs = Collections.unmodifiableMap(nextSpecs);
			aliases = Collections.unmodifiableMap(nextAliases);
		}
		packed = null;
		return spec;
	}

	/** Whether an element with this id (or this alias) is registered. */
	public static boolean isRegistered(String id) {
		return spec(id) != null;
	}

	public static Collection<HudSpec> specs() {
		return specs.values();
	}

	@Nullable
	public static HudSpec spec(String id) {
		HudSpec spec = specs.get(id);
		if (spec == null) {
			String target = aliases.get(id);
			spec = target != null ? specs.get(target) : null;
		}
		return spec;
	}

	// frame and pass

	public static void beginFrame(HudFrame newFrame) {
		beginFrame(newFrame, false);
	}

	/** {@code screenHidesHud}: whether the open screen is one that hides the mods' HUD: every element counts as hidden then. */
	public static void beginFrame(HudFrame newFrame, boolean screenHidesHud) {
		frame = newFrame;
		hiddenByScreen = screenHidesHud;
		frameNumber++;
		pass = Pass.MAIN;
		packed = null;
		mainPacked = null;
	}

	public static long frameNumber() {
		return frameNumber;
	}

	public static Pass pass() {
		return pass;
	}

	public static HudFrame frame() {
		if (frame == null) {
			frame = LiveHudFrame.capture(Minecraft.getInstance());
		}
		return frame;
	}

	/** A container screen's pass: packed again, its elements seeing their container state. */
	public static void beginPass(Pass newPass) {
		if (newPass == Pass.CONTAINER && pass == Pass.MAIN) {
			mainPacked = packed;
			packed = null;
		}
		pass = newPass;
	}

	public static void endPass() {
		if (pass == Pass.CONTAINER) {
			packed = mainPacked;
			mainPacked = null;
		}
		pass = Pass.MAIN;
	}

	/**
	 * This pass's packing. Asking for it while it is being made (from a spec's visibility test or box) throws; a
	 * visibility test that does so counts as hidden, logged once ({@link #visible}).
	 */
	private static HudPacker.Result packed() {
		HudPacker.Result result = packed;
		if (result == null) {
			if (packing) {
				throw new IllegalStateException("The HUD layout is being packed: a visibility test or box may not ask for it");
			}
			packing = true;
			try {
				result = HudPacker.pack(frame(), specs.values(), HudLayout::shownForPacking, HudLayout::moved);
			}
			finally {
				packing = false;
			}
			packed = result;
		}
		return result;
	}

	private static boolean shownForPacking(HudSpec spec) {
		return visible(spec) || draft != null && previewed.contains(spec.id());
	}

	/** The spec's own test, and no screen that hides the HUD; a test that throws counts as hidden, and is logged once. */
	public static boolean visible(HudSpec spec) {
		if (hiddenByScreen) {
			return false;
		}
		try {
			return spec.visible();
		}
		catch (RuntimeException exception) {
			if (FAILED_VISIBLE.add(spec.id())) {
				LOGGER.error("The visibility test of HUD element {} failed", spec.id(), exception);
			}
			return false;
		}
	}

	// placing

	/** Places an element at its spec's default box. */
	public static Placement place(GuiGraphics graphics, String id) {
		HudSpec spec = spec(id);
		return place(graphics, id, spec != null ? spec.box(frame()) : HudBox.EMPTY);
	}

	/** Places an element whose drawer measured its default box this frame. */
	public static Placement place(GuiGraphics graphics, String id, HudBox defaultBox) {
		if (hiddenByScreen) {
			return Placement.HIDDEN;
		}
		HudFrame current = frame();
		HudSpec spec = spec(id);
		HudPacker.Result result = spec != null ? packed() : null;
		Placement.Fixed fixed = HudResolver.resolve(spec, defaultBox, spec != null ? entry(spec) : null, result, current);
		String key = spec != null ? spec.id() : id;
		PLACED.put(key, new Placed(frameNumber, pass, fixed.defaultBox(), fixed.screenBox(), fixed.scale(), fixed.shown(),
				fixed.moved()));
		if (!fixed.shown()) {
			return Placement.HIDDEN;
		}
		if (HudResolver.isIdentity(fixed)) {
			return fixed;
		}
		return new Pushed(graphics.pose(), fixed);
	}

	/** Whether the element shows this pass: its own test, and not a loser of the XP slot (only a claimant can lose it). */
	public static boolean shown(String id) {
		HudSpec spec = spec(id);
		if (spec == null || !visible(spec)) {
			return false;
		}
		return spec.xpSlot() <= 0 || !packed().slotLosers().contains(spec.id());
	}

	/** Whether the player placed it: a saved entry, or one in the editor's draft. */
	public static boolean moved(String id) {
		HudSpec spec = spec(id);
		return spec != null ? entry(spec) != null : entries().containsKey(id);
	}

	public static boolean isSlotLoser(String id) {
		HudSpec spec = spec(id);
		return spec != null && spec.xpSlot() > 0 && packed().slotLosers().contains(spec.id());
	}

	/** Whether vanilla's experience bar and level give way this frame: a claimant took the slot, or a moved one shows. */
	public static boolean hidesVanillaExperience() {
		return packed().hidesVanillaExperience();
	}

	public static boolean hidesJumpMeter() {
		return packed().hidesJumpMeter();
	}

	/** Where the element is on the screen this frame, or null when it was not placed this frame. */
	@Nullable
	public static HudBox screenBox(String id) {
		Placed placed = placed(id);
		return placed != null && placed.frame() == frameNumber && placed.shown() ? placed.screenBox() : null;
	}

	/** The element's last placement, of any frame. */
	@Nullable
	public static Placed placed(String id) {
		HudSpec spec = spec(id);
		return PLACED.get(spec != null ? spec.id() : id);
	}

	/** Whether it was drawn this frame by its own code. */
	public static boolean drawnThisFrame(String id) {
		Placed placed = placed(id);
		return placed != null && placed.frame() == frameNumber && placed.shown();
	}

	public static HudBox ref(HudRef ref) {
		return frame().ref(ref);
	}

	/** Where packing put a stacked element's default box this pass (its shift), 0, 0 when it stayed. */
	public static int[] packedShift(String id) {
		HudSpec spec = spec(id);
		return spec != null ? packed().shift(spec.id()) : new int[] {0, 0};
	}

	/** Whether packing gave the element its compact shape this pass ({@link HudSpec.Builder#compact}): it draws that one then. */
	public static boolean compacted(String id) {
		HudSpec spec = spec(id);
		return spec != null && packed().compacted().contains(spec.id());
	}

	// the stored layout and the editor

	private static Map<String, HudPlacement> entries() {
		if (draft != null) {
			return draft;
		}
		ClientModSettings instance = ClientModSettings.getInstance();
		return instance != null ? ClientModSettings.getSettingsReadOnly().hudLayout.elements : Map.of();
	}

	@Nullable
	private static HudPlacement entry(HudSpec spec) {
		Map<String, HudPlacement> entries = entries();
		HudPlacement entry = entries.get(spec.id());
		if (entry == null) {
			for (String alias : spec.aliases()) {
				entry = entries.get(alias);
				if (entry != null) {
					break;
				}
			}
		}
		return entry;
	}

	@Nullable
	public static HudPlacement entry(String id) {
		HudSpec spec = spec(id);
		return spec != null ? entry(spec) : entries().get(id);
	}

	/** The editor's draft is what the HUD draws from until {@link #endEdit}. */
	public static void beginEdit(Map<String, HudPlacement> editorDraft) {
		draft = editorDraft;
		packed = null;
	}

	public static void endEdit() {
		draft = null;
		previewed = Set.of();
		packed = null;
	}

	public static boolean editing() {
		return draft != null;
	}

	/** The elements the editor draws with sample values: they pack as if shown. */
	public static void setPreviewed(Set<String> ids) {
		if (!previewed.equals(ids)) {
			previewed = Set.copyOf(ids);
			packed = null;
		}
	}

	public static Set<String> previewed() {
		return previewed;
	}

	/** The draft changed: pack again before the next draw. */
	public static void draftChanged() {
		packed = null;
	}

	/** A placement that pushed a pose: translate to the target, scale, translate back from the default box. */
	private static final class Pushed implements Placement {
		private final PoseStack pose;
		private final Placement.Fixed fixed;
		private boolean closed;

		Pushed(PoseStack pose, Placement.Fixed fixed) {
			this.pose = pose;
			this.fixed = fixed;
			HudBox to = fixed.screenBox();
			HudBox from = fixed.defaultBox();
			pose.pushPose();
			pose.translate(to.x(), to.y(), 0);
			pose.scale(fixed.scale(), fixed.scale(), 1);
			pose.translate(-from.x(), -from.y(), 0);
		}

		@Override
		public boolean shown() {
			return true;
		}

		@Override
		public boolean moved() {
			return fixed.moved();
		}

		@Override
		public float scale() {
			return fixed.scale();
		}

		@Override
		public HudBox screenBox() {
			return fixed.screenBox();
		}

		@Override
		public HudBox defaultBox() {
			return fixed.defaultBox();
		}

		@Override
		public double localX(double screenX) {
			return fixed.localX(screenX);
		}

		@Override
		public double localY(double screenY) {
			return fixed.localY(screenY);
		}

		@Override
		public ScreenRectangle toScreen(ScreenRectangle local) {
			return fixed.toScreen(local);
		}

		@Override
		public HudBox toScreen(HudBox local) {
			return fixed.toScreen(local);
		}

		@Override
		public void close() {
			if (!closed) {
				closed = true;
				pose.popPose();
			}
		}
	}
}
