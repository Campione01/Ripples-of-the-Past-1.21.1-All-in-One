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
	private final boolean standSkinSound;

	public StandHearersSoundEvent(Level level, @Nullable Entity emitter, Vec3 position, Holder<SoundEvent> sound,
			SoundSource source, float volume, float pitch, boolean standSkinSound) {
		super(level, position, sound, source, volume, pitch);
		this.emitter = emitter;
		this.standSkinSound = standSkinSound;
	}

	/**
	 * Whether it goes out as the core's Stand-skin sound packet (StandUtil.broadcastSound), rather than the game's plain
	 * sound packet in place of Level.playSound (StandUtil.playSoundToStandHearers, a Stand's playSound): what stands in for
	 * Level.playSound on the server has to take the second kind itself.
	 */
	public boolean isStandSkinSound() {
		return standSkinSound;
	}

	/** The entity making the sound; null for a sound of a place alone. */
	@Nullable
	public Entity getEmitter() {
		return emitter;
	}
}
