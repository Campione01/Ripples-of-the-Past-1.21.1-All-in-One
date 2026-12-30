package rotp.core.api.time.event;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Posted on the server game bus once per affected level when a rewind is about to be tried. A listener may open
 * a history mark here. The server samples it at the end of this tick, before the rewind's safe point. This event
 * cannot be canceled. The rewind can still fail or be defused. See {@link RewindAppliedEvent} for a landed rewind.
 */
public final class RewindStartEvent extends Event {
	@Nullable private final LivingEntity rewinder;
	private final ServerLevel level;
	private final AABB region;
	private final ResourceLocation source;
	@Nullable private final Vec3 origin;

	public RewindStartEvent(@Nullable LivingEntity rewinder, ServerLevel level, AABB region, ResourceLocation source,
			@Nullable Vec3 origin) {
		this.rewinder = rewinder;
		this.level = level;
		this.region = region;
		this.source = source;
		this.origin = origin;
	}

	public static void post(@Nullable LivingEntity rewinder, ServerLevel level, AABB region, ResourceLocation source,
			@Nullable Vec3 origin) {
		NeoForge.EVENT_BUS.post(new RewindStartEvent(rewinder, level, region, source, origin));
	}

	/** Who is rewinding, if anyone. This need not be the one who set off the bomb. */
	@Nullable
	public LivingEntity getRewinder() {
		return rewinder;
	}

	public ServerLevel getLevel() {
		return level;
	}

	/** The region the rewind reaches in this level. */
	public AABB getRegion() {
		return region;
	}

	public ResourceLocation getSource() {
		return source;
	}

	/**
	 * Where the rewind begins, null in every other level. Mandom uses the user's position, Over Heaven the centre
	 * of the area, Bites the Dust the being that set it off, the user on a reset press or the host at lodging.
	 */
	@Nullable
	public Vec3 getOrigin() {
		return origin;
	}
}
