package rotp.core.api.interplay;

import javax.annotation.Nullable;

import rotp.core.api.simulation.EntitySimulations;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/** One server-side block contact. The event retains the state at impact, even if the block changes. */
public final class ElementContactEvent extends Event {
	public enum Kind { PUNCH, WAVE, PROJECTILE, INFUSION }

	private final ServerLevel level;
	private final BlockPos pos;
	private final BlockState state;
	private final Entity source;
	private final Element element;
	private final Kind kind;
	@Nullable private final Projectile projectile;

	public static void post(ServerLevel level, BlockPos pos, BlockState state, Entity source, Element element, Kind kind,
			@Nullable Projectile projectile) {
		if (source.level() == level && !state.isAir()
				&& !EntitySimulations.isSimulated(source) && !EntitySimulations.isSimulated(projectile)) {
			NeoForge.EVENT_BUS.post(new ElementContactEvent(level, pos, state, source, element, kind, projectile));
		}
	}

	private ElementContactEvent(ServerLevel level, BlockPos pos, BlockState state, Entity source, Element element, Kind kind,
			@Nullable Projectile projectile) {
		this.level = level;
		this.pos = pos.immutable();
		this.state = state;
		this.source = source;
		this.element = element;
		this.kind = kind;
		this.projectile = projectile;
	}

	public ServerLevel getLevel() { return level; }
	public BlockPos getPos() { return pos; }
	public BlockState getState() { return state; }
	public Entity getSource() { return source; }
	public Element getElement() { return element; }
	public Kind getKind() { return kind; }
	@Nullable public Projectile getProjectile() { return projectile; }
}
