package rotp.core.client.polaroid;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;

public final class PhotoCacheContractSmokeTest {
	private PhotoCacheContractSmokeTest() {}

	public static void run() {
		UUID unsolicitedServer = UUID.randomUUID();
		long unsolicitedPhoto = 9_001L;
		check(PhotosCache.getPhotoHolder(unsolicitedServer, unsolicitedPhoto) == null,
				"lookup for unsolicited photo data must not allocate a cache entry");
		check(PhotosCache.getPhotoHolder(unsolicitedServer, unsolicitedPhoto) == null,
				"repeated unsolicited lookup must remain allocation-free");

		PhotosCache.PendingAssignmentTimeout timeout =
				new PhotosCache.PendingAssignmentTimeout();
		for (int tick = 1;
				tick < PhotosCache.PHOTO_ASSIGNMENT_TIMEOUT_TICKS; tick++) {
			check(!timeout.tick(),
					"pending photo must remain available before assignment timeout");
		}
		check(timeout.tick(),
				"pending photo must expire when no assignment response arrives");

		// R775 UI review: a photo's texture is named in ASCII digits where the locale writes numbers in its own (Persian,
		// Bengali, Marathi, Nepali, Burmese), which a ResourceLocation refuses
		Locale format = Locale.getDefault(Locale.Category.FORMAT);
		try {
			Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("fa-IR"));
			check(!String.format("%d", 1).equals("1"), "the Persian locale writes 1 in its own digit");
			for (String tag : List.of("fa-IR", "bn-BD", "mr-IN", "ne-NP", "my-MM")) {
				Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag(tag));
				String path = PhotosCache.PhotoInstance.texturePath(new UUID(0, 41), 9_001L);
				check(ResourceLocation.isValidPath(path) && path.equals("dynamic/jojo_photo_41_9001"),
						"a photo's texture in " + tag + " is " + path);
			}
		}
		finally {
			Locale.setDefault(Locale.Category.FORMAT, format);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
