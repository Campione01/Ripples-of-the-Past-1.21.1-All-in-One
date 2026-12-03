package rotp.core.subsystems.time;

import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

/** Time ownership is separate from a projectile's vanilla damage and lifetime owner. */
@ApiStatus.Internal
public interface StandProjectileClock {
	@Nullable UUID jojo_ripples$standTimeUser();
}
