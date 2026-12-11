package rotp.addons.twoh;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

public abstract class RealityOverwriteEvent extends Event {
    private final ServerPlayer user;
    private final ResourceLocation operation;
    private final @Nullable LivingEntity target;
    private final long souls;

    private RealityOverwriteEvent(ServerPlayer user, ResourceLocation operation, @Nullable LivingEntity target, long souls) {
        this.user = user;
        this.operation = operation;
        this.target = target;
        this.souls = souls;
    }

    public ServerPlayer user() { return user; }
    public ResourceLocation operation() { return operation; }
    public @Nullable LivingEntity target() { return target; }
    public long souls() { return souls; }

    public static final class Pre extends RealityOverwriteEvent implements ICancellableEvent {
        public Pre(ServerPlayer user, ResourceLocation operation, @Nullable LivingEntity target, long souls) {
            super(user, operation, target, souls);
        }
    }

    public static final class Post extends RealityOverwriteEvent {
        public Post(ServerPlayer user, ResourceLocation operation, @Nullable LivingEntity target, long souls) {
            super(user, operation, target, souls);
        }
    }
}
