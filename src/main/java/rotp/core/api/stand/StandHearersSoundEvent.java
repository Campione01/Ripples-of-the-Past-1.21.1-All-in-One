package rotp.core.api.stand;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

/**
 * A positional sound that only those who can hear Stands get. Posted on the server, on the NeoForge bus, in place of
 * {@link PlayLevelSoundEvent.AtPosition}, so listeners of that event see it too; one that keeps a sound to play it later or
 * elsewhere tells it apart by this class and keeps its audience (StandUtil.playSoundToStandHearers).
 */
public class StandHearersSoundEvent extends PlayLevelSoundEvent.AtPosition {
	@Nullable private final Entity emitter;

	public StandHearersSoundEvent(Level level, @Nullable Entity emitter, Vec3 position, Holder<SoundEvent> sound,
			SoundSource source, float volume, float pitch) {
		super(level, position, sound, source, volume, pitch);
		this.emitter = emitter;
	}

	/** The entity making the sound; null for a sound of a place alone. */
	@Nullable
	public Entity getEmitter() {
		return emitter;
	}
}
