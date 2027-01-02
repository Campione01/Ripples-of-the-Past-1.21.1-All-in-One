package rotp.addons.twoh.client.overwrite.fx;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The middle of a body as it is seen, to which its colours are drawn: of its faces, each as much as it is large. A cow's lies in
 * its trunk, well over the middle of its box. Client, render thread.
 */
public final class BodyMiddle {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean failed;

    private BodyMiddle() {}

    /**
     * From where the target is drawn, in blocks.
     *
     * @param drawn {@link FxShapes#drawnTick}
     */
    public static Vec3 of(Entity target, float drawn) {
        // a Stand's renderer draws into the core's own layer, whoever asks
        if (target instanceof LivingEntity body && !(target instanceof StandEntity)) {
            try {
                Vec3 middle = FrozenBody.capture(Minecraft.getInstance().getEntityRenderDispatcher(), body, drawn, true).middle();
                if (middle != null) {
                    return middle;
                }
            } catch (RuntimeException failure) {
                if (!failed) {
                    failed = true;
                    LOGGER.warn("Could not measure {}; the middle of its box is taken for its own.", target.getType(), failure);
                }
            }
        }
        return target instanceof LivingEntity ? new Vec3(0.0, target.getBbHeight() * 0.5, 0.0)
                : WritePlace.middle(target, drawn).subtract(target.getPosition(drawn));
    }
}
