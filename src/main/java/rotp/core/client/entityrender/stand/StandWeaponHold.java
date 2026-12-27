package rotp.core.client.entityrender.stand;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.core.client.entityanim.AnimationMirror;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Where a hand and an item meet, as {@link StandWeaponHolds} reads it: how a Stand or one of its skins holds its weapons, or
 * how an item is gripped.
 *
 * @param right the item in the right hand
 * @param left the item in the left hand, empty for the mirror image of the right one
 * @param heldSize how large everything in this Stand's hands is drawn, against a man's things; empty for what its model says
 *                 ({@link StandEntityModel#heldSize}), and always empty for an item's grip
 */
record StandWeaponHold(Place right, Optional<Place> left, Optional<Float> heldSize) {
	/** Of a Stand or a skin. */
	static final Codec<StandWeaponHold> CODEC = codec(Place.FIELDS, ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("held_size"));
	/** Of an item, which knows no Stand's bones. */
	static final Codec<StandWeaponHold> GRIP_CODEC = codec(Place.GRIP_FIELDS, MapCodec.unit(Optional.empty()));

	private static Codec<StandWeaponHold> codec(MapCodec<Place> place, MapCodec<Optional<Float>> heldSize) {
		return onlyKnown(RecordCodecBuilder.mapCodec(instance -> instance.group(
				place.forGetter(StandWeaponHold::right),
				onlyKnown(place).optionalFieldOf("left").forGetter(StandWeaponHold::left),
				heldSize.forGetter(StandWeaponHold::heldSize))
				.apply(instance, StandWeaponHold::new)));
	}

	/** An entry that gives a size and says nothing about where a weapon sits. */
	private boolean isSizeAlone() {
		return heldSize.isPresent() && left.isEmpty() && right.equals(Place.AT_ITEM_BONE);
	}

	/** This entry above another one for the same Stand or skin: the place and the size are each taken from the upper one that says it. */
	StandWeaponHold over(@Nullable StandWeaponHold lower) {
		if (lower == null) {
			return this;
		}
		StandWeaponHold place = isSizeAlone() ? lower : this;
		return new StandWeaponHold(place.right, place.left, heldSize.or(lower::heldSize));
	}

	Place in(HumanoidArm arm) {
		return arm == HumanoidArm.RIGHT ? right : left.orElseGet(right::mirrored);
	}

	/** With the place in one hand changed; {@code hold} null for nothing said so far. */
	static StandWeaponHold edited(@Nullable StandWeaponHold hold, HumanoidArm arm, UnaryOperator<Place> change) {
		StandWeaponHold before = hold != null ? hold : new StandWeaponHold(Place.AT_ITEM_BONE, Optional.empty(), Optional.empty());
		Place changed = change.apply(before.in(arm));
		return arm == HumanoidArm.RIGHT ? new StandWeaponHold(changed, before.left(), before.heldSize())
				: new StandWeaponHold(before.right(), Optional.of(changed), before.heldSize());
	}

	/**
	 * The item's place in one hand, in the numbers of a clip that keys the hand's item bone (right_item, left_item), and on
	 * top of what the clip playing keys there.
	 *
	 * @param positionPixels in sixteenths of a block, to the Stand's left, up and to its back
	 * @param rotationDegrees about x, then y, then z, about the bone's pivot
	 * @param bone the bone of the Stand's model to hang on, empty for the item bone; the way to a hand on a rig without arms
	 */
	record Place(Vector3f positionPixels, Vector3f rotationDegrees, Vector3f scale, Optional<String> bone) {
		static final Place AT_ITEM_BONE = new Place(new Vector3f(), new Vector3f(), new Vector3f(1), Optional.empty());
		/** What vanilla's item/handheld does to a flat sword; the same in both hands, as it turns the picture and not the hand. */
		static final Place AS_VANILLA_SWORD = new Place(new Vector3f(1.7F, -1.5F, -4), new Vector3f(0, -55, 90), new Vector3f(0.85F), Optional.empty());
		private static final MapCodec<Place> GRIP_FIELDS = RecordCodecBuilder.mapCodec(instance -> instance.group(
				ExtraCodecs.VECTOR3F.optionalFieldOf("position", new Vector3f()).forGetter(Place::positionPixels),
				ExtraCodecs.VECTOR3F.optionalFieldOf("rotation", new Vector3f()).forGetter(Place::rotationDegrees),
				ExtraCodecs.VECTOR3F.optionalFieldOf("scale", new Vector3f(1)).forGetter(Place::scale))
				.apply(instance, (position, rotation, scale) -> new Place(position, rotation, scale, Optional.empty())));
		private static final MapCodec<Place> FIELDS = Codec.mapPair(GRIP_FIELDS, Codec.STRING.optionalFieldOf("bone"))
				.xmap(read -> read.getFirst().withBone(read.getSecond()), place -> Pair.of(place, place.bone()));

		// 0 - x, not -x: a -0 would be written out
		Place mirrored() {
			return new Place(new Vector3f(0 - positionPixels.x, positionPixels.y, positionPixels.z),
					new Vector3f(rotationDegrees.x, 0 - rotationDegrees.y, 0 - rotationDegrees.z), scale, bone.map(AnimationMirror::otherHandBone));
		}

		// a clip's position counts up, a model part's down (RotpAnimDefinition.adjustBlockbenchVec); the turn is a model part's
		void apply(PoseStack poseStack) {
			poseStack.translate(positionPixels.x / 16, -positionPixels.y / 16, positionPixels.z / 16);
			poseStack.mulPose(new Quaternionf().rotationZYX(rotationDegrees.z * Mth.DEG_TO_RAD,
					rotationDegrees.y * Mth.DEG_TO_RAD, rotationDegrees.x * Mth.DEG_TO_RAD));
			poseStack.scale(scale.x, scale.y, scale.z);
		}

		Place withPosition(Vector3f pixels) {
			return new Place(pixels, rotationDegrees, scale, bone);
		}

		Place withRotation(Vector3f degrees) {
			return new Place(positionPixels, degrees, scale, bone);
		}

		Place withScale(Vector3f scale) {
			return new Place(positionPixels, rotationDegrees, scale, bone);
		}

		Place withBone(Optional<String> bone) {
			return new Place(positionPixels, rotationDegrees, scale, bone);
		}
	}

	/** An item's way into one hand of a Stand: how the Stand holds it, and from there how the item is gripped. */
	record InHand(Place hold, Place grip) {
		static final InHand AT_ITEM_BONE = new InHand(Place.AT_ITEM_BONE, Place.AT_ITEM_BONE);
	}

	/** The Stands' file: {@code stands} by Stand type, {@code skins} by skin. */
	record Stands(Map<ResourceLocation, StandWeaponHold> stands, Map<ResourceLocation, StandWeaponHold> skins) {
		static final Stands NONE = new Stands(Map.of(), Map.of());
		static final Codec<Stands> CODEC = onlyKnown(RecordCodecBuilder.mapCodec(instance -> instance.group(
				Codec.unboundedMap(ResourceLocation.CODEC, StandWeaponHold.CODEC).optionalFieldOf("stands", Map.of()).forGetter(Stands::stands),
				Codec.unboundedMap(ResourceLocation.CODEC, StandWeaponHold.CODEC).optionalFieldOf("skins", Map.of()).forGetter(Stands::skins))
				.apply(instance, Stands::new)));

		/** The skin's entry, else the Stand's, else null; one that gives a size alone is none. */
		@Nullable
		StandWeaponHold hold(@Nullable ResourceLocation standType, @Nullable ResourceLocation skin) {
			StandWeaponHold ofSkin = skin != null ? withPlace(skins.get(skin)) : null;
			return ofSkin != null || standType == null ? ofSkin : withPlace(stands.get(standType));
		}

		@Nullable
		private static StandWeaponHold withPlace(@Nullable StandWeaponHold entry) {
			return entry == null || entry.isSizeAlone() ? null : entry;
		}

		/**
		 * The size the files give to what the Stand holds, the skin's before the Stand's; null for what its model says.
		 *
		 * @param standType whose body is seen: the Stand the skin was made for
		 */
		@Nullable
		Float heldSize(@Nullable ResourceLocation standType, @Nullable ResourceLocation skin) {
			Optional<Float> ofSkin = heldSize(skins, skin);
			return ofSkin.or(() -> heldSize(stands, standType)).orElse(null);
		}

		private static Optional<Float> heldSize(Map<ResourceLocation, StandWeaponHold> entries, @Nullable ResourceLocation id) {
			StandWeaponHold entry = id != null ? entries.get(id) : null;
			return entry != null ? entry.heldSize() : Optional.empty();
		}

		/** @param hold null to drop the entry; one without a size leaves the size that is there */
		Stands withStand(ResourceLocation standType, @Nullable StandWeaponHold hold) {
			return new Stands(with(stands, standType, hold != null ? hold.over(stands.get(standType)) : null), skins);
		}

		/** @param hold as in {@link #withStand} */
		Stands withSkin(ResourceLocation skin, @Nullable StandWeaponHold hold) {
			return new Stands(stands, with(skins, skin, hold != null ? hold.over(skins.get(skin)) : null));
		}

		JsonElement toJson() {
			return CODEC.encodeStart(JsonOps.INSTANCE, new Stands(new TreeMap<>(stands), new TreeMap<>(skins))).getOrThrow();
		}
	}

	/** The same entries with one in place of the old one, or without it when {@code value} is null. */
	static <V> Map<ResourceLocation, V> with(Map<ResourceLocation, V> entries, ResourceLocation id, @Nullable V value) {
		Map<ResourceLocation, V> changed = new TreeMap<>(entries);
		if (value != null) {
			changed.put(id, value);
		}
		else {
			changed.remove(id);
		}
		return Map.copyOf(changed);
	}

	// a misspelt name would otherwise do nothing, and say nothing
	private static <A> Codec<A> onlyKnown(MapCodec<A> fields) {
		Codec<A> codec = fields.codec();
		return new Codec<>() {
			@Override
			public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
				Set<String> known = names(ops, fields.keys(ops));
				return ops.getMap(input).flatMap(map -> {
					Set<String> unknown = names(ops, map.entries().map(Pair::getFirst));
					unknown.removeAll(known);
					return unknown.isEmpty() ? codec.decode(ops, input)
							: DataResult.error(() -> "unknown name " + String.join(", ", unknown) + " (known: " + String.join(", ", known) + ")");
				});
			}

			@Override
			public <T> DataResult<T> encode(A input, DynamicOps<T> ops, T prefix) {
				return codec.encode(input, ops, prefix);
			}
		};
	}

	private static <T> Set<String> names(DynamicOps<T> ops, Stream<T> keys) {
		return keys.map(key -> ops.getStringValue(key).result().orElse(String.valueOf(key))).collect(Collectors.toCollection(TreeSet::new));
	}
}
