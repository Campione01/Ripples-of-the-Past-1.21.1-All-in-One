package rotp.addons.twoh.client.overwrite.fx;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Where on a target, and in the viewer's own view, an effect stands. */
public final class FxShapes {
    private FxShapes() {}

    /** Whether this is the body the camera is in (first person): nothing is drawn around the viewer's own eyes. */
    static boolean viewerInside(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    static Vec3 eye() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }

    /** A point in front of the camera, {@code x} to its right and {@code y} up at 70 degrees of view. */
    static Vec3 inView(double x, double y, double ahead) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        return FxPlaces.inView(camera.getPosition(), new Vec3(camera.getLookVector()),
                new Vec3(camera.getLeftVector()).reverse(), new Vec3(camera.getUpVector()), mc.options.fov().get(), x, y,
                ahead);
    }

    /** {@link FxPlaces#clear} for a sign in the viewer's own view. */
    static float clear(FxPlaces.Area a) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 1 : FxPlaces.clear(mc.level, eye(), inView(a.x(), a.y(), a.ahead()),
                inView(a.x() - a.halfWidth(), a.y() - a.halfHeight(), a.ahead()),
                inView(a.x() - a.halfWidth(), a.y() + a.halfHeight(), a.ahead()),
                inView(a.x() + a.halfWidth(), a.y() - a.halfHeight(), a.ahead()),
                inView(a.x() + a.halfWidth(), a.y() + a.halfHeight(), a.ahead()));
    }

    /**
     * The partial tick this one is drawn with in a frame of the given one: in stopped or slowed time not the frame's. Whom the
     * viewer looks out of is not drawn; the camera goes by the same. For the place and the turn of a body alone: the clock of an
     * effect is FxClock's and StoppedTime's. Client, render thread.
     */
    public static float drawnTick(Entity e, float partialTick) {
        return ClientUtil.partialTick(e);
    }

    /** A body's breast in this frame; a thing has none, there it is the middle of what is seen of it. */
    static Vec3 chest(Entity e, float partialTick) {
        float drawn = drawnTick(e, partialTick);
        return e instanceof LivingEntity ? e.getPosition(drawn).add(0, e.getBbHeight() * 0.6, 0) : WritePlace.middle(e, drawn);
    }

    /** Where it would touch the ground: a thing under that middle. */
    static Vec3 feet(Entity e, float partialTick) {
        float drawn = drawnTick(e, partialTick);
        Vec3 at = e.getPosition(drawn);
        if (e instanceof LivingEntity) {
            return at;
        }
        Vec3 middle = WritePlace.middle(e, drawn);
        return new Vec3(middle.x, at.y, middle.z);
    }

    @Nullable
    static StandEntity standOf(Entity user) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(user instanceof LivingEntity)) {
            return null;
        }
        List<StandEntity> found = mc.level.getEntitiesOfClass(StandEntity.class, user.getBoundingBox().inflate(10),
                stand -> stand.getUser() == user && !stand.isRemoved());
        return found.isEmpty() ? null : found.get(0);
    }
}
