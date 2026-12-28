package rotp.core.api.client.render;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.ApiStatus;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The depth of the level's blocks and bodies without water, glass and other translucent terrain, for an add-on's pass over
 * the finished picture: what hides the pass is in it, what the pass is only seen through is not. Client only, render thread.
 *
 * <p>Minecraft has drawn all of it at {@code AFTER_BLOCK_ENTITIES}. Iris, with a shader pack and without one, holds the
 * bodies back and draws them just before the translucent terrain, so a copy taken at that stage would miss them. This
 * names the right moment in either case, with Fabulous graphics too. The core copies nothing itself: a frame in which
 * nobody asks costs nothing, and one in which somebody does costs their copy.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class OpaqueScene {
	private static final List<Runnable> WAITING = new ArrayList<>();

	private OpaqueScene() {}

	/**
	 * Runs {@code copy} once in this frame, as soon as the main target's depth holds the blocks and the bodies: at once, or
	 * with Iris later in the same frame, just before the translucent terrain. Call it on the render thread at
	 * {@code RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES}, anew in each frame that needs it. Asked for at a later stage,
	 * it finds water and glass in the depth already, or with Iris does not run at all.
	 *
	 * <p>{@code copy} reads the depth texture of {@code Minecraft.getMainRenderTarget()}, not of whatever framebuffer is
	 * bound, and puts the GL state back as it found it. The Stands of the core's translucent queue are not in the depth
	 * yet. If the frame is broken off before the bodies are drawn, {@code copy} is dropped, so a copy of an earlier frame
	 * must not be taken for this one's.</p>
	 *
	 * @param copy takes the caller's own copy of the depth, never null; what it throws reaches the level's renderer
	 */
	public static void whenDrawn(Runnable copy) {
		RenderSystem.assertOnRenderThread();
		whenDrawn(WorldRenderBuffers.batchesWorld(Minecraft.getInstance().renderBuffers().bufferSource()), copy);
	}

	static void whenDrawn(boolean bodiesHeldBack, Runnable copy) {
		if (bodiesHeldBack) {
			WAITING.add(copy);
		}
		else {
			copy.run();
		}
	}

	/** Called by the core when the level's drawing begins: what is still waiting belongs to a frame that was broken off. */
	@ApiStatus.Internal
	public static void beginFrame() {
		WAITING.clear();
	}

	/** Called by the core just before the translucent terrain, and before the Stands and auras that join the world there. */
	@ApiStatus.Internal
	public static void beforeTranslucents() {
		if (WAITING.isEmpty()) {
			return;
		}
		List<Runnable> copies = List.copyOf(WAITING);
		WAITING.clear();
		copies.forEach(Runnable::run);
	}
}
