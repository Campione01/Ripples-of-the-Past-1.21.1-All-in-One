package rotp.addons.anubis.client.render;

import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.google.common.collect.MapMaker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.host.Hosts;

/**
 * Where the spirit's blade was last painted in somebody's hand, or steel of ours in that of somebody who has not got it: whatever flies
 * off it sets out from there. The sword before one's own eyes is where one sees it, not where one's body has it. Render thread only.
 *
 * @param part what of the sword it was
 * @param eye of whoever saw it
 * @param fromModel from the space of the model to the world, as seen from there
 * @param paintedAt in the ticks of the body
 */
record BladePlace(BladeShape shape, SwordPart part, Vec3 eye, Matrix4f fromModel, int paintedAt) {
    /** Later than that nobody knows where it is: it was behind somebody's back, or is no more. */
    private static final int KNOWN_FOR_TICKS = 3;

    /** By identity: a player who comes back out of another world is another being with the same number. */
    private static final Map<LivingEntity, BladePlace> LAST = new MapMaker().weakKeys().makeMap();

    /** @param toCamera from the space of the model to the world as seen from the camera, or to the picture of the hand */
    static void note(LivingEntity body, ItemStack stack, BladeShape shape, Matrix4f toCamera, boolean firstPerson) {
        if (firstPerson || WorldPass.isOn()) {
            Matrix4f fromModel = firstPerson ? WorldPass.handInWorld().mul(toCamera) : new Matrix4f(toCamera);
            LAST.put(body, new BladePlace(shape, Hosts.partOf(stack), Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(),
                    fromModel, body.tickCount));
        }
    }

    @Nullable
    static BladePlace of(LivingEntity body) {
        BladePlace last = LAST.get(body);
        return last == null || Math.abs(body.tickCount - last.paintedAt) > KNOWN_FOR_TICKS ? null : last;
    }

    Vec3 inWorld(Vector3f inModel) {
        Vector3f fromEye = fromModel.transformPosition(new Vector3f(inModel));
        return eye.add(fromEye.x, fromEye.y, fromEye.z);
    }

    /** One long. */
    Vector3f toPoint() {
        return fromModel.transformDirection(new Vector3f(shape.toPoint())).normalize();
    }
}
