package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlare;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where the pictures of a write stand and how large they are, in blocks. They are made for a figure: they are given its feet
 * and break out at its breast. A thing has neither; it is given feet so far below its middle that the breast is there.
 */
public record WritePlace(Vec3 feet, float width, float height) {
    /** On this target between two ticks. Client. */
    public static WritePlace of(Entity target, float partialTick) {
        if (target instanceof LivingEntity) {
            return new WritePlace(target.getPosition(partialTick), target.getBbWidth(), target.getBbHeight());
        }
        AABB box = target.getBoundingBox();
        return ofThing(middle(target, partialTick), (float) Math.max(box.getXsize(), box.getZsize()), (float) box.getYsize());
    }

    /** On a thing without a figure, by the middle of it. */
    static WritePlace ofThing(Vec3 middle, float width, float height) {
        return new WritePlace(middle.subtract(0, (RefAura.CENTRE + AuraFlare.BREAST) * height, 0), width, height);
    }

    /** The middle of a thing as it is seen: of its box, but for what the game draws elsewhere. Client. */
    static Vec3 middle(Entity thing, float partialTick) {
        Vec3 middle = thing.getBoundingBox().getCenter().add(thing.getPosition(partialTick)).subtract(thing.position())
                .subtract(0, above(thing), 0);
        Vec3 heading = heading(thing);
        return heading == null ? middle : middle.subtract(heading.scale(setBack(thing)));
    }

    /**
     * How far the middle of its box lies above what is seen of it, in blocks: the game draws an arrow at the foot of its box,
     * and an item that lies there at the top.
     */
    static double above(Entity thing) {
        return thing instanceof AbstractArrow ? thing.getBbHeight() * 0.5
                : thing instanceof ItemEntity ? thing.getBbHeight() * -0.5 : 0;
    }

    /** How far the middle of its picture lies behind where it is, in blocks: ArrowRenderer draws from 0.675 behind to 0.225 before. */
    static double setBack(Entity thing) {
        return Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(thing) instanceof ArrowRenderer ? 0.225 : 0.0;
    }

    /** Where it points or flies to; null for a thing without a point that does not move. */
    @Nullable
    static Vec3 heading(Entity thing) {
        if (thing instanceof AbstractArrow) {
            // a projectile's turn is measured the other way round than a body's look
            float yaw = thing.getYRot() * Mth.DEG_TO_RAD, pitch = thing.getXRot() * Mth.DEG_TO_RAD;
            return new Vec3(Mth.sin(yaw) * Mth.cos(pitch), Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
        }
        Vec3 flies = thing.getDeltaMovement();
        return flies.lengthSqr() > 1.0E-4 ? flies.normalize() : null;
    }
}
