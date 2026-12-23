package rotp.core.api.history;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ObjIntConsumer;
import java.util.function.ObjLongConsumer;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.image.StackForms;
import rotp.core.subsystems.history.image.StandProofHistory;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * An entity as it was when {@link WorldCopies#takeEntity} took it. {@link #data()} and {@link #dimension()} are all of it
 * that can be stored. It does not change. Kept in memory it holds on to the entity and its level: let go of it when the
 * level closes.
 */
public final class EntityCopy {
	private final CompoundTag data;
	@Nullable private final ResourceKey<Level> dimension;
	@Nullable private final Entity source;

	private EntityCopy(CompoundTag data, @Nullable ResourceKey<Level> dimension, @Nullable Entity source) {
		this.data = Objects.requireNonNull(data, "data");
		this.dimension = dimension;
		this.source = source;
	}

	/** {@link #of(CompoundTag, ResourceKey, Entity)} in the dimension that the entity is in, if there is one. */
	public static EntityCopy of(CompoundTag data, @Nullable Entity entity) {
		return of(data, entity != null ? entity.level().dimension() : null, entity);
	}

	/**
	 * @param data      what {@link #data()} gave, stored or changed since
	 * @param dimension what {@link #dimension()} gave, stored with it; null if nobody knows it any more
	 * @param entity    the entity it was taken of if it is still at hand, else null: only that comes back for a few types
	 *                  ({@link CopyWay#OBJECT}), and it tells what became of it
	 */
	public static EntityCopy of(CompoundTag data, @Nullable ResourceKey<Level> dimension, @Nullable Entity entity) {
		return new EntityCopy(data, dimension, entity);
	}

	/**
	 * What the game would save of the entity, with its type id and without its passengers, and beside it what was seen from
	 * outside if that is not enough. Read only: copy it before a change.
	 */
	public CompoundTag data() {
		return data;
	}

	/** Where it was. A copy is put back there and nowhere else; null if that is not known: then its user answers for it. */
	@Nullable
	public ResourceKey<Level> dimension() {
		return dimension;
	}

	/** The same entity with other data. */
	public EntityCopy withData(CompoundTag changed) {
		return new EntityCopy(changed, dimension, source);
	}

	public CopyWay way() {
		return !EntityCopies.inParts(data) ? CopyWay.WHOLE : object() != null ? CopyWay.OBJECT : CopyWay.PARTS;
	}

	/**
	 * Names everything it holds without reading it, as {@link BlockCopy#forEachStack} does. A trader's offer and the bow an
	 * arrow came from are not held, nor is what it only shows ({@link WorldCopies#nameShownItems}).
	 */
	public void forEachStack(ObjIntConsumer<CompoundTag> visit) {
		EntityCopies.forEachStack(data, visit);
	}

	/** {@link #forEachStack} by the form of the items, with what is in boxes and without items proof against Stands. */
	public void forEachForm(HolderLookup.Provider registries, ObjLongConsumer<ItemForm> visit) {
		forEachStack((stack, count) -> StackForms.forEach(stack, count, registries, visit));
	}

	/**
	 * The same entity without some of what it holds, see {@link BlockCopy#without}.
	 *
	 * @return null if nothing is left of it, as of a lying item
	 */
	@Nullable
	public EntityCopy without(Map<ItemForm, Long> amounts, HolderLookup.Provider registries, List<ItemStack> over) {
		CompoundTag left = StackForms.without(data, EntityCopies::forEachStack, amounts, registries, over);
		return left == data ? this : StandProofHistory.hasLostItself(left) ? null : withData(left);
	}

	/** The entity itself where the data is not enough to make it anew. */
	@ApiStatus.Internal
	@Nullable
	public Entity object() {
		return EntityCopies.needsObject(data) ? source : null;
	}

	/** The entity it was taken of, whatever became of it. */
	@ApiStatus.Internal
	@Nullable
	public Entity source() {
		return source;
	}
}
