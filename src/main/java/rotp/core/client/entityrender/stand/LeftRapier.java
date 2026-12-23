package rotp.core.client.entityrender.stand;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.joml.Vector3f;

import rotp.core.client.entityrender.ModelUtil;
import rotp.core.client.entityrender.parsemodel.CustomModelCube;
import rotp.core.compat.v1_21_4.missingmethods._ModelPart$Polygon;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;

/**
 * Silver Chariot's rapier in its left hand, where it goes while the right one holds a second sword: the mirror image of
 * the model's own rapier, made here so that no model file changes. A model with a {@code left_rapier} of its own keeps it.
 */
public final class LeftRapier {
	public static final String LEFT = "left_";
	private static final String RIGHT = "right_";
	/** The hilt; the blade hangs on it. */
	public static final String RAPIER = "rapier";
	public static final String BLADE = "rapier_blade";

	private LeftRapier() {}

	/** Adds the hidden part, before the model lists its parts: one that comes later is not moved by the clips. */
	static void addTo(ModelPart root) {
		Map<String, ModelPart> parts = ModelUtil.mapNamedModelParts(root);
		ModelPart rapier = parts.get(RAPIER);
		if (rapier == null || parts.containsKey(LEFT + RAPIER)) {
			return;
		}
		parts.forEach((name, arm) -> {
			if (name.startsWith(RIGHT) && arm.children.get(RAPIER) == rapier) {
				ModelPart otherArm = parts.get(LEFT + name.substring(RIGHT.length()));
				if (otherArm != null) {
					ModelPart leftRapier = mirrored(rapier);
					leftRapier.visible = false;
					otherArm.children.put(LEFT + RAPIER, leftRapier);
				}
			}
		});
	}

	private static ModelPart mirrored(ModelPart part) {
		Map<String, ModelPart> children = new HashMap<>();
		part.children.forEach((name, child) -> children.put(LEFT + name, mirrored(child)));
		ModelPart mirrored = new ModelPart(part.cubes.stream().map(LeftRapier::mirrored).toList(), children);
		PartPose pose = part.getInitialPose();
		mirrored.setInitialPose(PartPose.offsetAndRotation(-pose.x, pose.y, pose.z, pose.xRot, -pose.yRot, -pose.zRot));
		mirrored.resetPose();
		return mirrored;
	}

	private static ModelPart.Cube mirrored(ModelPart.Cube cube) {
		ModelPart.Cube mirrored = new CustomModelCube(0, 0, -cube.maxX, cube.minY, cube.minZ,
				cube.maxX - cube.minX, cube.maxY - cube.minY, cube.maxZ - cube.minZ, 0, 0, 0, false, 1, 1, Set.of());
		mirrored.polygons = new ModelPart.Polygon[cube.polygons.length];
		for (int i = 0; i < cube.polygons.length; i++) {
			mirrored.polygons[i] = mirrored(cube.polygons[i]);
		}
		return mirrored;
	}

	// the corners in reverse order: shader packs take a face's normal from their direction, not from the one written here
	private static ModelPart.Polygon mirrored(ModelPart.Polygon face) {
		int corners = face.vertices.length;
		ModelPart.Vertex[] vertices = new ModelPart.Vertex[corners];
		for (int i = 0; i < corners; i++) {
			ModelPart.Vertex corner = face.vertices[corners - 1 - i];
			vertices[i] = new ModelPart.Vertex(-corner.pos.x, corner.pos.y, corner.pos.z, corner.u, corner.v);
		}
		return _ModelPart$Polygon.create(vertices, new Vector3f(-face.normal.x, face.normal.y, face.normal.z));
	}
}
