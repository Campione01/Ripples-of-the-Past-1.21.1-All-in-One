package rotp.addons.twoh.client.overwrite.fx;

import java.util.List;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Shapes the effects share: rings of squares, where a body's chest and eyes are, a user's Stand and its fists. */
final class FxShapes {
    static final int GOLD = 0xF4C95D;
    static final int GOLD_DEEP = 0xC8962E;
    static final int WARM = 0xFFF8EC;
    static final int WHITE = 0xFFFFFF;
    static final int GREY = 0x8F8F99;
    static final int BLACK = 0x0D0A12;

    private FxShapes() {}

    /**
     * A stepped ring of squares about one square apart; {@code normal} null lies flat, else the ring faces that way.
     * Every {@code every}-th square is the lead colour.
     */
    static void ring(FxBatch b, Vec3 c, float r, float size, int rgb, float alpha, @Nullable Vec3 normal,
            int leadRgb, int every) {
        if (alpha <= 0.01F || r <= 0) {
            return;
        }
        Vector3f u = new Vector3f(1, 0, 0);
        Vector3f v = new Vector3f(0, 0, 1);
        if (normal != null && normal.lengthSqr() > 1e-6) {
            Vector3f n = new Vector3f((float) normal.x, (float) normal.y, (float) normal.z).normalize();
            u.set(n).cross(0, 1, 0);
            if (u.lengthSquared() < 1e-6F) {
                u.set(1, 0, 0);
            }
            u.normalize();
            v.set(n).cross(u).normalize();
        }
        int n = Math.max(12, (int) (2 * Math.PI * r / (size * 1.1)));
        for (int i = 0; i < n && b.room(); i++) {
            double a = 2 * Math.PI * i / n;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            double x = c.x + (u.x * cos + v.x * sin) * r;
            double y = c.y + (u.y * cos + v.y * sin) * r;
            double z = c.z + (u.z * cos + v.z * sin) * r;
            b.square(x, y, z, size, every > 0 && i % every == 0 ? leadRgb : rgb, alpha);
        }
    }

    /**
     * The gold light (gate sheets 02 and 04): a shaft in stepped bands, warm white at its axis and deep gold at its
     * edge, fading in four steps toward its top. With {@code wash} a faint copy lies in front of the body as well, so
     * the light reads on the body instead of only around it.
     */
    static void goldColumn(FxBatch b, Vec3 feet, float radius, float height, float strength, float washToward) {
        if (strength <= 0.01F) {
            return;
        }
        float[][] bands = {{1.34F, 0F, 0.85F}, {0.2F, 0.77F, 0.6F}, {0.1F, 0.92F, 0.35F}};
        int[] colours = {WARM, GOLD, GOLD_DEEP};
        for (int j = 0; j < 4; j++) {
            double y0 = feet.y + height * j / 4.0;
            double y1 = feet.y + height * (j + 1) / 4.0;
            float level = (4 - j) / 4F;
            for (int k = 0; k < bands.length; k++) {
                float width = bands[k][0] * radius, side = bands[k][1] * radius;
                float alpha = bands[k][2] * level * strength;
                b.column(feet.x, y0, feet.z, y1, width, side, colours[k], alpha, 0);
                if (side > 0) {
                    b.column(feet.x, y0, feet.z, y1, width, -side, colours[k], alpha, 0);
                }
                if (washToward > 0 && k < 2) {
                    b.column(feet.x, y0, feet.z, y1, width, side, colours[k], alpha * 0.3F, washToward);
                    if (side > 0) {
                        b.column(feet.x, y0, feet.z, y1, width, -side, colours[k], alpha * 0.3F, washToward);
                    }
                }
            }
        }
    }

    /** Whether this is the body the camera is in (first person): nothing is drawn around the viewer's own eyes. */
    static boolean viewerInside(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    static Vec3 chest(Entity e, float partialTick) {
        return e.getPosition(partialTick).add(0, e.getBbHeight() * 0.6, 0);
    }

    static Vec3 feet(Entity e, float partialTick) {
        return e.getPosition(partialTick);
    }

    /** The front of the head at eye height, and the sideways unit vector, for the will's two eyes. */
    static Vec3[] eyes(Entity e, float partialTick) {
        Vec3 eye = e.getEyePosition(partialTick);
        float yaw = e instanceof LivingEntity living ? living.getViewYRot(partialTick) : e.getViewYRot(partialTick);
        double r = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(r), 0, Math.cos(r));
        Vec3 side = new Vec3(Math.cos(r), 0, Math.sin(r));
        double depth = Math.max(0.2, e.getBbWidth() * 0.5);
        double apart = Math.max(0.06, e.getBbWidth() * 0.2);
        Vec3 front = eye.add(forward.scale(depth + 0.02));
        return new Vec3[] {front.add(side.scale(apart)), front.subtract(side.scale(apart))};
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

    /**
     * The two fists of a charging Stand where its model draws them (StandFists); for a Stand not drawn this frame, the
     * place the Reality Overwrite hold puts them, forward at chest height; with no Stand, the user's chest.
     */
    static Vec3[] fists(Entity user, float partialTick) {
        StandEntity stand = standOf(user);
        Vec3[] drawn = stand != null ? StandFists.of(stand) : null;
        if (drawn != null) {
            return drawn;
        }
        Entity anchor = stand != null ? stand : user;
        float yaw = anchor instanceof LivingEntity living ? living.getViewYRot(partialTick) : anchor.getYRot();
        double r = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(r), 0, Math.cos(r));
        Vec3 side = new Vec3(Math.cos(r), 0, Math.sin(r));
        double scale = anchor.getBbHeight() / 1.8;
        Vec3 base = anchor.getPosition(partialTick).add(0, anchor.getBbHeight() * 0.655, 0)
                .add(forward.scale((stand != null ? 0.5 : 0.35) * scale));
        double apart = 0.3 * scale;
        return new Vec3[] {base.add(side.scale(apart)), base.subtract(side.scale(apart))};
    }
}
