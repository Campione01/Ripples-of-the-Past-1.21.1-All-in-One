package rotp.core.api.client.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.core.core.JojoMod;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Owner-keyed replacements for the vanilla night sky's star mesh.
 *
 * <p>Among active providers the highest priority wins; equal priorities are ordered by owner ID. Registration
 * order does not matter. With no provider registered, or none that answers for the level, the stars are exactly
 * vanilla's: the mesh is not touched. A provider that fails, or whose field has no drawable star, is logged once
 * and left out.</p>
 *
 * <p>The mesh is vanilla's (a quad per star on a sphere of radius {@value #SKY_RADIUS}, turning with the time of
 * day, drawn with the star brightness as the shader colour) with one more vertex attribute, the star's colour, so
 * it is drawn with the position-and-colour shader. The mesh is rebuilt only when {@link ClientStarField#key()}
 * changes. Shader packs that replace the star draw see the same geometry, with the colour attribute added.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class ClientStarFields {
	public static final int DEFAULT_PRIORITY = 0;
	/** Vanilla's sphere: LevelRenderer.drawStars puts every star at this distance. */
	public static final float SKY_RADIUS = 100.0F;

	private static final Map<ResourceLocation, Registration> PROVIDERS = new LinkedHashMap<>();
	private static final Set<String> REPORTED = new HashSet<>();
	private static volatile List<Registration> snapshot = List.of();

	private ClientStarFields() {}

	public static synchronized void register(ResourceLocation owner, ClientStarFieldProvider provider) {
		register(owner, DEFAULT_PRIORITY, provider);
	}

	public static synchronized void register(ResourceLocation owner, int priority, ClientStarFieldProvider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, new Registration(owner, priority, provider)) != null) {
			throw new IllegalStateException("Duplicate client star field provider: " + owner);
		}
		publishSnapshot();
	}

	/** The field the level draws, with the key it answered; null for vanilla's stars. */
	@ApiStatus.Internal
	@Nullable
	public static Active resolve(ClientLevel level) {
		ClientStarFieldQuery query = new ClientStarFieldQuery(level);
		for (Registration registration : snapshot) {
			try {
				ClientStarField field = registration.provider().field(query);
				if (field != null) {
					return new Active(registration.owner(), field, field.key());
				}
			}
			catch (RuntimeException error) {
				logFailure(registration.owner(), "field resolution", error);
			}
		}
		return null;
	}

	/** The stars of the field that can be drawn; empty when it has none or its provider fails. */
	@ApiStatus.Internal
	public static List<ClientStarField.Star> drawableStars(Active active) {
		List<ClientStarField.Star> drawable = new ArrayList<>();
		try {
			List<ClientStarField.Star> stars = Objects.requireNonNull(active.field().stars(), "stars");
			for (ClientStarField.Star star : stars) {
				if (star != null && star.isValid()) {
					drawable.add(star);
				}
			}
		}
		catch (RuntimeException error) {
			logFailure(active.owner(), "star list", error);
			return List.of();
		}
		if (drawable.isEmpty()) {
			logOnce(active.owner(), "empty field", "Client star field provider {} gave no drawable star; vanilla's stars stay.");
		}
		return List.copyOf(drawable);
	}

	/**
	 * Whether the star buffer is built again once the providers' answer changed: to a drawable field, or back to
	 * vanilla's stars after a field. Vanilla's stars with no field before and none now are never touched.
	 */
	@ApiStatus.Internal
	public static boolean rebuildNeeded(boolean builtFromField, boolean fieldDrawable) {
		return fieldDrawable || builtFromField;
	}

	/**
	 * The four corners of a star's square, x y z each, in the order vanilla draws them (counter-clockwise from the
	 * viewer, which is at the origin). Vanilla's own arithmetic: the square turns about the direction by the roll.
	 */
	public static float[] corners(ClientStarField.Star star) {
		Vector3f centre = new Vector3f(star.x(), star.y(), star.z()).normalize(SKY_RADIUS);
		Quaternionf rotation = new Quaternionf().rotateTo(new Vector3f(0.0F, 0.0F, -1.0F), centre).rotateZ(star.roll());
		float size = star.size();
		float[][] offsets = {{size, -size}, {size, size}, {-size, size}, {-size, -size}};
		float[] corners = new float[12];
		for (int i = 0; i < 4; i++) {
			Vector3f corner = new Vector3f(centre).add(new Vector3f(offsets[i][0], offsets[i][1], 0.0F).rotate(rotation));
			corners[i * 3] = corner.x;
			corners[i * 3 + 1] = corner.y;
			corners[i * 3 + 2] = corner.z;
		}
		return corners;
	}

	/** The star mesh in position-and-colour format. The stars must be drawable and not empty. */
	@ApiStatus.Internal
	public static MeshData buildMesh(Tesselator tesselator, List<ClientStarField.Star> stars) {
		BufferBuilder builder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (ClientStarField.Star star : stars) {
			float[] corners = corners(star);
			for (int i = 0; i < 4; i++) {
				builder.addVertex(corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]).setColor(star.argb());
			}
		}
		return builder.buildOrThrow();
	}

	private static void logFailure(ResourceLocation owner, String phase, RuntimeException error) {
		logOnce(owner, phase, "Client star field provider {} failed during " + phase + "; vanilla's stars stay.", error);
	}

	private static void logOnce(ResourceLocation owner, String phase, String message, Object... extra) {
		boolean first;
		synchronized (REPORTED) {
			first = REPORTED.add(owner + "/" + phase);
		}
		if (first) {
			Object[] arguments = new Object[1 + extra.length];
			arguments[0] = owner;
			System.arraycopy(extra, 0, arguments, 1, extra.length);
			JojoMod.getLogger().error(message, arguments);
		}
	}

	private static void publishSnapshot() {
		List<Registration> registrations = new ArrayList<>(PROVIDERS.values());
		registrations.sort(Comparator.<Registration>comparingInt(Registration::priority).reversed().thenComparing(Registration::owner));
		snapshot = List.copyOf(registrations);
	}

	static synchronized List<ResourceLocation> registeredOwners() {
		return List.copyOf(PROVIDERS.keySet());
	}

	static List<ResourceLocation> resolutionOrder() {
		return snapshot.stream().map(Registration::owner).toList();
	}

	static synchronized void resetForTests() {
		PROVIDERS.clear();
		snapshot = List.of();
		synchronized (REPORTED) {
			REPORTED.clear();
		}
	}

	/** The winning field of a level, as {@link #resolve} found it. */
	public record Active(ResourceLocation owner, ClientStarField field, long key) {}

	private record Registration(ResourceLocation owner, int priority, ClientStarFieldProvider provider) {}
}
