package rotp.core.subsystems.soul.client;

import javax.annotation.Nullable;

import net.minecraft.client.CameraType;

/**
 * The view of a dying player whose soul ascends (owner, 12-22): first person from the soul's eyes for the whole of it,
 * whatever view was set, then the view they had. A view that other code sets meanwhile (the HUD editor or a photo that
 * puts back what it found) is the one they get back.
 */
final class SoulFirstPerson {
	@Nullable
	private CameraType before;

	/** The view to show now, {@code current} being the one that is set. */
	CameraType view(boolean fromSoul, CameraType current) {
		if (fromSoul) {
			if (before == null || !current.isFirstPerson()) {
				before = current;
			}
			return CameraType.FIRST_PERSON;
		}
		CameraType view = before != null ? before : current;
		before = null;
		return view;
	}
}
