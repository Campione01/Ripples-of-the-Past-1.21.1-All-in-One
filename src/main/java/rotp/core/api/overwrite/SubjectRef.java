package rotp.core.api.overwrite;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** Durable subject identity. References never retain a live entity, inventory or network entity ID. */
public sealed interface SubjectRef {
	enum Kind { SELF, PLAYER, MOB, ITEM_ENTITY, PROJECTILE, OBJECT, STAND, HELD_ITEM, AREA }

	ResourceLocation dimension();
	Kind kind();

	record Entity(Kind kind, ResourceLocation dimension, UUID entityId) implements SubjectRef {
		public Entity {
			Objects.requireNonNull(kind);
			Objects.requireNonNull(dimension);
			Objects.requireNonNull(entityId);
			if (kind == Kind.STAND || kind == Kind.HELD_ITEM || kind == Kind.AREA) {
				throw new IllegalArgumentException("Use the specialized subject for " + kind);
			}
		}
	}

	record Stand(ResourceLocation dimension, UUID userId, ResourceLocation standId,
			OptionalInt slot, Optional<UUID> manifestation, Optional<UUID> action) implements SubjectRef {
		public Stand {
			Objects.requireNonNull(dimension);
			Objects.requireNonNull(userId);
			Objects.requireNonNull(standId);
			Objects.requireNonNull(slot);
			Objects.requireNonNull(manifestation);
			Objects.requireNonNull(action);
		}

		@Override public Kind kind() { return Kind.STAND; }
	}

	/** For a dropped item the holder is the item entity. Location is the native hand or slot key. */
	record Item(Kind kind, ResourceLocation dimension, UUID holder, String location,
			ResourceLocation itemId, Optional<UUID> nativeId) implements SubjectRef {
		public Item {
			if (kind != Kind.HELD_ITEM && kind != Kind.ITEM_ENTITY) {
				throw new IllegalArgumentException("Expected a held or dropped item");
			}
			Objects.requireNonNull(dimension);
			Objects.requireNonNull(holder);
			Objects.requireNonNull(location);
			Objects.requireNonNull(itemId);
			Objects.requireNonNull(nativeId);
		}
	}

	record Area(ResourceLocation dimension, BlockPos origin, Optional<ResourceLocation> field) implements SubjectRef {
		public Area {
			Objects.requireNonNull(dimension);
			origin = origin.immutable();
			Objects.requireNonNull(field);
		}

		@Override public Kind kind() { return Kind.AREA; }
	}
}
