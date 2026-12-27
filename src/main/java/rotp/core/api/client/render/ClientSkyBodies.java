package rotp.core.api.client.render;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix4fc;

import rotp.core.core.JojoMod;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Owner-keyed painters in the place of vanilla's sun and moon, at the very moment vanilla draws them: what a painter draws there with
 * vanilla's position-texture shader and blending lies in the same picture as they do, also in a shader pack's own, which paints it as
 * its sun or moon. Nothing is asked where the sky itself is replaced ({@link ClientSkyRenderers}).
 *
 * <p>The first painter in registration order that takes a body has it. With none registered a frame costs one empty-list check a body.
 * A painter that fails is logged once and vanilla's body drawn. Render thread.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class ClientSkyBodies {
	public enum Body { SUN, MOON }

	@FunctionalInterface
	public interface Painter {
		/**
		 * @param sky  the turned sky vanilla's body is drawn in, to the view: the sun lies 100 along y, the moon 100 against it, and
		 *             the sky turns about x. Not to be kept or changed
		 * @param usual draws vanilla's body as it would have been, once at the most
		 * @return false when the painter leaves this body alone and has drawn nothing: it is drawn as usual
		 */
		boolean paint(Body body, Matrix4fc sky, Runnable usual);
	}

	private static final Map<ResourceLocation, Painter> PAINTERS = new LinkedHashMap<>();
	private static final Set<ResourceLocation> REPORTED = new HashSet<>();
	private static volatile List<Map.Entry<ResourceLocation, Painter>> snapshot = List.of();

	private ClientSkyBodies() {}

	/** At client construction. */
	public static synchronized void register(ResourceLocation owner, Painter painter) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(painter, "painter");
		if (PAINTERS.putIfAbsent(owner, painter) != null) {
			throw new IllegalStateException("Duplicate painter of the sun and the moon: " + owner);
		}
		snapshot = List.copyOf(PAINTERS.entrySet());
	}

	@ApiStatus.Internal
	public static boolean hasPainters() {
		return !snapshot.isEmpty();
	}

	/** Has the body painted by whoever takes it, or as usual. */
	@ApiStatus.Internal
	public static void paint(Body body, Matrix4fc sky, Runnable usual) {
		boolean[] isDrawn = new boolean[1];
		Runnable once = () -> {
			if (!isDrawn[0]) {
				isDrawn[0] = true;
				usual.run();
			}
		};
		for (Map.Entry<ResourceLocation, Painter> entry : snapshot) {
			try {
				if (entry.getValue().paint(body, sky, once)) {
					return;
				}
			}
			catch (RuntimeException error) {
				if (REPORTED.add(entry.getKey())) {
					JojoMod.getLogger().error("The painter {} of the sun and the moon failed; they are drawn as usual.", entry.getKey(), error);
				}
			}
		}
		once.run();
	}
}
