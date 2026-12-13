package rotp.core.api.interplay;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/** Server game bus events for an enabled rule. A block contact can have no target entity. */
public abstract class InterplayEvent extends Event {
	private final InterplayRules.Entry entry;
	private final Entity source;
	@Nullable private final Entity target;
	@Nullable private final BlockPos pos;

	private InterplayEvent(InterplayRules.Entry entry, Entity source, @Nullable Entity target, @Nullable BlockPos pos) {
		this.entry = entry;
		this.source = source;
		this.target = target;
		this.pos = pos == null ? null : pos.immutable();
	}

	public ResourceLocation getId() { return entry.id(); }
	public InterplayRule getRule() { return entry.rule(); }
	@Nullable public Element getElement() { return getRule().trigger(); }
	public Entity getSource() { return source; }
	@Nullable public Entity getTarget() { return target; }
	@Nullable public BlockPos getPos() { return pos; }

	/** Cancellation prevents both the effect and Post. */
	public static final class Pre extends InterplayEvent implements ICancellableEvent {
		Pre(InterplayRules.Entry entry, Entity source, @Nullable Entity target, @Nullable BlockPos pos) {
			super(entry, source, target, pos);
		}
	}

	public static final class Post extends InterplayEvent {
		Post(InterplayEvent pre) {
			super(pre.entry, pre.source, pre.target, pre.pos);
		}
	}
}
