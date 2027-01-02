package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Where a blow meets a body as it is drawn. The point the server names lies on the body's box, which a cow's head stands out of
 * and a ghast's arms hang below. Render thread.
 */
public final class StruckSurface implements VertexConsumer {
    /** On the surface, from the body's feet. {@code inwards}: a unit vector straight into it there. */
    public record Point(Vector3f at, Vector3f inwards) {}

    private final Vector3f from;
    private final Vector3f way;
    private final Vector3f named;
    private final Vector3f[] corners = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private int corner;
    @Nullable
    private Point met;
    private float metAt = Float.POSITIVE_INFINITY;
    @Nullable
    private Point nearest;
    private float nearestSquared = Float.POSITIVE_INFINITY;

    private StruckSurface(Vector3f from, Vector3f way, Vector3f named) {
        this.from = from;
        this.way = way;
        this.named = named;
    }

    /**
     * The first point of the body on the way of the blow, or its point nearest to the one named where the blow goes past it.
     *
     * @param from  where the blow comes from, in the world
     * @param named the point the server names, in the world
     * @return null for a body that draws nothing
     */
    @Nullable
    public static Point of(LivingEntity body, float partialTick, Vec3 from, Vec3 named) {
        Vec3 feet = body.getPosition(partialTick);
        Vector3f start = from.subtract(feet).toVector3f();
        Vector3f end = named.subtract(feet).toVector3f();
        Vector3f way = new Vector3f(end).sub(start);
        if (way.lengthSquared() < 1.0E-8F) {
            way.set(0.0F, -1.0F, 0.0F);
        }
        StruckSurface found = new StruckSurface(start, way.normalize(), end);
        // the recorder of the erased bodies: their renderer writes into builders of the game, which every batching mod takes
        FrozenBody.capture(Minecraft.getInstance().getEntityRenderDispatcher(), body, partialTick, false)
                .draw(type -> found, Vec3.ZERO, 1.0F, Vec3.ZERO);
        return found.met != null ? found.met : found.nearest;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        corners[corner++].set(x, y, z);
        if (corner == corners.length) {
            corner = 0;
            quad();
        }
        return this;
    }

    private void quad() {
        Vector3f across = new Vector3f(corners[2]).sub(corners[0]);
        Vector3f inwards = across.cross(new Vector3f(corners[3]).sub(corners[1]));
        if (inwards.lengthSquared() < 1.0E-12F) {
            return;
        }
        inwards.normalize();
        float towards = inwards.dot(way);
        if (towards < 0.0F) {
            inwards.negate();
        }
        Vector3f middle = new Vector3f(corners[0]).add(corners[1]).add(corners[2]).add(corners[3]).mul(0.25F);
        float squared = middle.distanceSquared(named);
        if (squared < nearestSquared) {
            nearestSquared = squared;
            nearest = new Point(middle, inwards);
        }
        if (Math.abs(towards) < 1.0E-4F) {
            return;
        }
        float t = new Vector3f(corners[0]).sub(from).dot(inwards) / way.dot(inwards);
        if (t < 0.0F || t >= metAt) {
            return;
        }
        Vector3f at = new Vector3f(way).mul(t).add(from);
        if (isInside(at, inwards)) {
            metAt = t;
            met = new Point(at, inwards);
        }
    }

    /** On the same side of all four edges. */
    private boolean isInside(Vector3f at, Vector3f normal) {
        int side = 0;
        for (int k = 0; k < corners.length; k++) {
            Vector3f edge = new Vector3f(corners[(k + 1) % corners.length]).sub(corners[k]);
            float turn = edge.cross(new Vector3f(at).sub(corners[k])).dot(normal);
            if (Math.abs(turn) < 1.0E-7F) {
                continue;
            }
            int now = turn > 0.0F ? 1 : -1;
            if (side == -now) {
                return false;
            }
            side = now;
        }
        return true;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }
}
