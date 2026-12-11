package rotp.addons.bdth.event;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import rotp.addons.bdth.entity.GhostBulletEntity;

/** Posted once per living entity a ghost bullet passes through; a handler that reacts marks it handled. */
public class GhostBulletPassThroughEvent extends Event {
    private final GhostBulletEntity bullet;
    private final LivingEntity target;
    private boolean handled;

    public GhostBulletPassThroughEvent(GhostBulletEntity bullet, LivingEntity target) {
        this.bullet = bullet;
        this.target = target;
    }

    public GhostBulletEntity getBullet() {
        return bullet;
    }

    public LivingEntity getTarget() {
        return target;
    }

    public boolean isHandled() {
        return handled;
    }

    public void setHandled() {
        handled = true;
    }
}
