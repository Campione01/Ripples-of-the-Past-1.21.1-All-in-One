package rotp.core.api.creature;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The parameter of one order: nothing, an entity, a point in a dimension, a number of ticks, or a mode. */
public final class OrderParam {
	public enum Shape {
		NONE,
		ENTITY,
		POSITION,
		TICKS,
		MODE
	}

	public static final OrderParam NONE = new OrderParam(Shape.NONE, null, null, null, 0, null);
	public static final int MAX_MODE_LENGTH = 32;

	private final Shape shape;
	@Nullable private final UUID entity;
	@Nullable private final ResourceKey<Level> dimension;
	@Nullable private final Vec3 position;
	private final int ticks;
	@Nullable private final String mode;

	private OrderParam(Shape shape, @Nullable UUID entity, @Nullable ResourceKey<Level> dimension,
			@Nullable Vec3 position, int ticks, @Nullable String mode) {
		this.shape = shape;
		this.entity = entity;
		this.dimension = dimension;
		this.position = position;
		this.ticks = ticks;
		this.mode = mode;
	}

	public static OrderParam none() {
		return NONE;
	}

	public static OrderParam entity(UUID entity) {
		return new OrderParam(Shape.ENTITY, Objects.requireNonNull(entity, "entity"), null, null, 0, null);
	}

	public static OrderParam entity(Entity entity) {
		return entity(entity.getUUID());
	}

	public static OrderParam position(ResourceKey<Level> dimension, Vec3 position) {
		return new OrderParam(Shape.POSITION, null, Objects.requireNonNull(dimension, "dimension"),
				Objects.requireNonNull(position, "position"), 0, null);
	}

	/** A block: the centre of it. */
	public static OrderParam block(ResourceKey<Level> dimension, BlockPos pos) {
		return position(dimension, Vec3.atCenterOf(pos));
	}

	public static OrderParam ticks(int ticks) {
		return new OrderParam(Shape.TICKS, null, null, null, ticks, null);
	}

	public static OrderParam mode(String mode) {
		Objects.requireNonNull(mode, "mode");
		if (mode.length() > MAX_MODE_LENGTH) {
			throw new IllegalArgumentException("Order mode too long: " + mode.length());
		}
		return new OrderParam(Shape.MODE, null, null, null, 0, mode);
	}

	public Shape shape() {
		return shape;
	}

	@Nullable
	public UUID entityId() {
		return entity;
	}

	@Nullable
	public ResourceKey<Level> dimension() {
		return dimension;
	}

	@Nullable
	public Vec3 position() {
		return position;
	}

	/** The block of a position. */
	@Nullable
	public BlockPos blockPos() {
		return position != null ? BlockPos.containing(position) : null;
	}

	public int ticks() {
		return ticks;
	}

	@Nullable
	public String mode() {
		return mode;
	}

	/** The entity of an ENTITY parameter in this level, or null. */
	@Nullable
	public Entity resolveEntity(ServerLevel level) {
		return entity != null ? level.getEntity(entity) : null;
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		switch (shape) {
			case NONE -> tag.putString("Kind", "NONE");
			case ENTITY -> {
				tag.putString("Kind", "ENTITY");
				tag.putUUID("Uuid", entity);
			}
			case POSITION -> {
				tag.putString("Kind", "POS");
				tag.putString("Dim", dimension.location().toString());
				tag.putDouble("X", position.x);
				tag.putDouble("Y", position.y);
				tag.putDouble("Z", position.z);
			}
			case TICKS -> {
				tag.putString("Kind", "TICKS");
				tag.putInt("Ticks", ticks);
			}
			case MODE -> {
				tag.putString("Kind", "MODE");
				tag.putString("Mode", mode);
			}
		}
		return tag;
	}

	/** A parameter saved by {@link #save}; NONE for anything unreadable. */
	public static OrderParam load(CompoundTag tag) {
		String kind = tag.getString("Kind");
		switch (kind) {
			case "ENTITY":
				return tag.hasUUID("Uuid") ? entity(tag.getUUID("Uuid")) : NONE;
			case "POS": {
				ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dim"));
				if (dimension == null || !tag.contains("X", Tag.TAG_DOUBLE)) {
					return NONE;
				}
				return position(ResourceKey.create(Registries.DIMENSION, dimension),
						new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z")));
			}
			case "TICKS":
				return ticks(tag.getInt("Ticks"));
			case "MODE": {
				String mode = tag.getString("Mode");
				return mode.isEmpty() || mode.length() > MAX_MODE_LENGTH ? NONE : mode(mode);
			}
			default:
				return NONE;
		}
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeEnum(shape);
		switch (shape) {
			case NONE -> {}
			case ENTITY -> buf.writeUUID(entity);
			case POSITION -> {
				buf.writeResourceKey(dimension);
				buf.writeDouble(position.x);
				buf.writeDouble(position.y);
				buf.writeDouble(position.z);
			}
			case TICKS -> buf.writeVarInt(ticks);
			case MODE -> buf.writeUtf(mode, MAX_MODE_LENGTH);
		}
	}

	public static OrderParam read(FriendlyByteBuf buf) {
		Shape shape = buf.readEnum(Shape.class);
		return switch (shape) {
			case NONE -> NONE;
			case ENTITY -> entity(buf.readUUID());
			case POSITION -> {
				ResourceKey<Level> dimension = buf.readResourceKey(Registries.DIMENSION);
				yield position(dimension, new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
			}
			case TICKS -> ticks(buf.readVarInt());
			case MODE -> mode(buf.readUtf(MAX_MODE_LENGTH));
		};
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof OrderParam param && shape == param.shape && Objects.equals(entity, param.entity)
				&& Objects.equals(dimension, param.dimension) && Objects.equals(position, param.position)
				&& ticks == param.ticks && Objects.equals(mode, param.mode);
	}

	@Override
	public int hashCode() {
		return Objects.hash(shape, entity, dimension, position, ticks, mode);
	}

	@Override
	public String toString() {
		return switch (shape) {
			case NONE -> "none";
			case ENTITY -> "entity " + entity;
			case POSITION -> "position " + dimension.location() + " " + position;
			case TICKS -> ticks + " ticks";
			case MODE -> "mode " + mode;
		};
	}
}
