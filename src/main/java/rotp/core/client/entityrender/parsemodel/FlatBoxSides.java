package rotp.core.client.entityrender.parsemodel;

import org.joml.Vector3f;

import net.minecraft.client.model.geom.ModelPart;

/**
 * A box without thickness has its two sides in one place, where they flicker into each other when their textures differ.
 * The model files keep such boxes; the baked sides stand a little apart.
 */
public final class FlatBoxSides {
	/** How far apart the two sides of a flat box stand, in model pixels (1/16 block): half of it to each side. */
	public static final float GAP_PX = 0.02F;

	private FlatBoxSides() {}

	/**
	 * Moves the two sides of a box that is flat on exactly one axis, and not inflated on it, by half of {@link #GAP_PX} each
	 * in the direction it looks. A box with only one of these sides stays as it is, and so does every other face.
	 * @param polygons the box's baked faces, none null; the moved ones get new vertices in place
	 * @param dimensions the box's size before inflation, in model pixels
	 * @param grow its inflation to each side, in model pixels
	 */
	public static void setApart(ModelPart.Polygon[] polygons, Vector3f dimensions, Vector3f grow) {
		int flatAxis = -1;
		for (int axis = 0; axis < 3; axis++) {
			if (dimensions.get(axis) == 0) {
				if (flatAxis >= 0) {
					return;
				}
				flatAxis = axis;
			}
		}
		if (flatAxis < 0 || grow.get(flatAxis) != 0) {
			return;
		}

		ModelPart.Polygon front = null;
		ModelPart.Polygon back = null;
		for (ModelPart.Polygon polygon : polygons) {
			// the baked normal, as a mirrored box's sides look the other way than their names say
			float looks = polygon.normal.get(flatAxis);
			if (looks > 0) {
				front = polygon;
			}
			else if (looks < 0) {
				back = polygon;
			}
		}
		if (front != null && back != null) {
			moveOut(front);
			moveOut(back);
		}
	}

	private static void moveOut(ModelPart.Polygon side) {
		for (int i = 0; i < side.vertices.length; i++) {
			ModelPart.Vertex vertex = side.vertices[i];
			side.vertices[i] = new ModelPart.Vertex(new Vector3f(vertex.pos).fma(GAP_PX / 2, side.normal), vertex.u, vertex.v);
		}
	}
}
