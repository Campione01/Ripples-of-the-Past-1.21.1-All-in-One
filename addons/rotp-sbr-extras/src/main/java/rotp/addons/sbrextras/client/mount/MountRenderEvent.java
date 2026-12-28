package rotp.addons.sbrextras.client.mount;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.Event;

/** Client game-bus hook from the shared layer, in the animated parent model's coordinate space. */
public final class MountRenderEvent extends Event {
    public final Mob mount;
    public final EntityModel<?> model;
    public final PoseStack pose;
    public final MultiBufferSource buffers;
    public final int light;
    public final float partialTick;

    MountRenderEvent(Mob mount, EntityModel<?> model, PoseStack pose, MultiBufferSource buffers,
            int light, float partialTick) {
        this.mount = mount;
        this.model = model;
        this.pose = pose;
        this.buffers = buffers;
        this.light = light;
        this.partialTick = partialTick;
    }
}
