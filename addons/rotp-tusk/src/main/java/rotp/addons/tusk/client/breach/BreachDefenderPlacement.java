package rotp.addons.tusk.client.breach;

import com.mojang.blaze3d.vertex.PoseStack;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * 0.8.0 BreachDefenderStand: while Tusk forces the wall, the defender's D4C stands in the scene at its user's place
 * (its pose is the scene clip d4c_breach_defender, which sets the hips where the scene puts them), and the user who is
 * the defender does not see his own D4C in first person. The move is made in the living render's own scope
 * (LivingRenderTransforms); the event only cancels.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class BreachDefenderPlacement {
    private BreachDefenderPlacement() {}

    @Nullable
    private static TuskEntity staging(LivingEntity entity) {
        return entity instanceof StandEntity stand && BreachScene.isD4C(stand) ? BreachScene.stagedBy(stand) : null;
    }

    private static boolean ownFirstPerson(LivingEntity stand) {
        Minecraft mc = Minecraft.getInstance();
        return ((StandEntity) stand).getUser() == mc.player && mc.options.getCameraType().isFirstPerson();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        if (staging(event.getEntity()) != null && ownFirstPerson(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    public static void place(LivingEntity entity, float partial, PoseStack pose) {
        TuskEntity breach = staging(entity);
        if (breach == null || ownFirstPerson(entity)) {
            return;
        }
        Vec3 offset = breach.getBreachOrigin().subtract(entity.getPosition(partial));
        pose.translate(offset.x, offset.y, offset.z);
    }
}
