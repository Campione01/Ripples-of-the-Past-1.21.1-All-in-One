package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

/**
 * A sword that is more than a flat picture, for {@link ShadeForm}: triangles in the space of its own model, in whatever lengths that has.
 * The three directions stand at right angles to one another and are one long; {@code across} is {@code toPoint x toEdge}.
 *
 * @param zero from where the way along the sword is counted
 * @param root how far from there the blade begins
 * @param point and how far it reaches
 * @param drawsItself nobody but its own mod knows how it looks: whether it may be seen through, and whether it is a sword at all
 */
record SolidSword(List<Face> faces, Vector3f zero, Vector3f toPoint, Vector3f toEdge, Vector3f across, float root, float point,
        boolean drawsItself) implements ShadeForm.Sword {
    /** @param corners three @param steel whether it belongs to the blade */
    record Face(Vector3f[] corners, boolean steel) {}

    static SolidSword of(BladeShape shape, boolean drawsItself) {
        List<Face> faces = new ArrayList<>(2 * shape.cells().size());
        for (BladeCell cell : shape.cells()) {
            Vector3f[] four = cell.corners();
            faces.add(new Face(new Vector3f[] {four[0], four[1], four[2]}, cell.steel()));
            faces.add(new Face(new Vector3f[] {four[0], four[2], four[3]}, cell.steel()));
        }
        float point = new Vector3f(shape.point()).sub(shape.grip()).dot(shape.toPoint());
        return new SolidSword(faces, shape.grip(), shape.toPoint(), shape.toEdge(), shape.across(),
                point - shape.rows() * shape.texelBlocks(), point, drawsItself);
    }
}
