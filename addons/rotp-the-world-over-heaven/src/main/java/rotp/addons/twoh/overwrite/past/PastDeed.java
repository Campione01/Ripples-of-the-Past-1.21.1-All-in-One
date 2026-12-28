package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What happened, with the numbers and things that a rewrite of it needs. Health is in points, two for a heart. */
public sealed interface PastDeed {
    MapCodec<PastDeed> CODEC = Type.CODEC.dispatchMap("deed", PastDeed::type, Type::codec);

    Type type();

    default PastKind kind() {
        return type().kind;
    }

    /** Stays for good and is never pushed out. */
    default boolean milestone() {
        return type().milestone;
    }

    enum Type implements StringRepresentable {
        BUILT(PastKind.ORIGIN, true, () -> Built.CODEC),
        BORN(PastKind.ORIGIN, true, () -> Born.CODEC),
        NAMED(PastKind.NAME, true, () -> Named.CODEC),
        CONVERTED(PastKind.CONVERSION, true, () -> Converted.CODEC),
        TRADED(PastKind.VILLAGER, true, () -> Traded.CODEC),
        STAND_GAINED(PastKind.POWERS, true, () -> StandGained.CODEC),
        WOUND(PastKind.WOUND, false, () -> Wound.CODEC),
        HEALED(PastKind.HEALING, false, () -> Healed.CODEC),
        EFFECT_TOOK(PastKind.EFFECT, false, () -> EffectTook.CODEC),
        EFFECT_LEFT(PastKind.EFFECT, false, () -> EffectLeft.CODEC),
        KILLED(PastKind.KILL, false, () -> Killed.CODEC),
        CHASED(PastKind.CHASE, false, () -> Chased.CODEC),
        FED(PastKind.CARE, false, () -> Fed.CODEC),
        SHORN(PastKind.CARE, false, () -> Shorn.CODEC),
        MILKED(PastKind.CARE, false, () -> Milked.CODEC),
        TAMED(PastKind.TAMED, true, () -> Tamed.CODEC),
        THING(PastKind.THING, false, () -> Thing.CODEC),
        MOVED(PastKind.MOVE, false, () -> Moved.CODEC),
        FELL(PastKind.FALL, false, () -> Fell.CODEC),
        EXPLODED(PastKind.BLAST, false, () -> Exploded.CODEC),
        CAUGHT(PastKind.BLAST, false, () -> Caught.CODEC),
        BLOCKS(PastKind.BLOCKS, false, () -> Blocks.CODEC),
        STOPPED(PastKind.REWRITTEN, false, () -> Stopped.CODEC);

        static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

        private final PastKind kind;
        private final boolean milestone;
        // The records initialise this interface, and with it this enum, before their own codecs exist.
        private final Supplier<MapCodec<? extends PastDeed>> codec;
        private final String name = name().toLowerCase(Locale.ROOT);

        Type(PastKind kind, boolean milestone, Supplier<MapCodec<? extends PastDeed>> codec) {
            this.kind = kind;
            this.milestone = milestone;
            this.codec = codec;
        }

        MapCodec<? extends PastDeed> codec() {
            return codec.get();
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** Somebody put the last block of this construct. */
    record Built() implements PastDeed {
        static final MapCodec<Built> CODEC = MapCodec.unit(new Built());

        @Override
        public Type type() {
            return Type.BUILT;
        }
    }

    /** The other being is one of its parents. */
    record Born() implements PastDeed {
        static final MapCodec<Born> CODEC = MapCodec.unit(new Born());

        @Override
        public Type type() {
            return Type.BORN;
        }
    }

    /** @param stayed whether it would have stayed for good without the name */
    record Named(Component name, boolean stayed) implements PastDeed {
        static final MapCodec<Named> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ComponentSerialization.CODEC.fieldOf("name").forGetter(Named::name),
                Codec.BOOL.optionalFieldOf("stayed", false).forGetter(Named::stayed)
        ).apply(instance, Named::new));

        @Override
        public Type type() {
            return Type.NAMED;
        }
    }

    enum Cause implements StringRepresentable {
        BITTEN, DROWNED, STRUCK, CHANGED, CURED, GROWN;

        static final Codec<Cause> CODEC = StringRepresentable.fromEnum(Cause::values);
        private final String name = name().toLowerCase(Locale.ROOT);

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** @param body the former body; without it what it was can only be read */
    record Converted(ResourceLocation former, Cause cause, Optional<PastBody> body) implements PastDeed {
        static final MapCodec<Converted> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("former").forGetter(Converted::former),
                Cause.CODEC.fieldOf("cause").forGetter(Converted::cause),
                PastBody.CODEC.optionalFieldOf(PastBody.FIELD).forGetter(Converted::body)
        ).apply(instance, Converted::new));

        @Override
        public Type type() {
            return Type.CONVERTED;
        }
    }

    /** What this trader has sold to somebody or bought from them, in all. */
    record Traded(int deals) implements PastDeed {
        static final MapCodec<Traded> CODEC = Codec.INT.fieldOf("deals").xmap(Traded::new, Traded::deals);

        @Override
        public Type type() {
            return Type.TRADED;
        }
    }

    enum Way implements StringRepresentable {
        ARROW, DISC, CORPSE, EVOLVED, ASCENDED, OTHER,
        /** Only another form of the Stand it had, which is no event. */
        SAME_STAND;

        static final Codec<Way> CODEC = StringRepresentable.fromEnum(Way::values);
        private final String name = name().toLowerCase(Locale.ROOT);

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    record StandGained(ResourceLocation stand, Way way) implements PastDeed {
        static final MapCodec<StandGained> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("stand").forGetter(StandGained::stand),
                Way.CODEC.fieldOf("way").forGetter(StandGained::way)
        ).apply(instance, StandGained::new));

        @Override
        public Type type() {
            return Type.STAND_GAINED;
        }
    }

    /**
     * A blow, a fight of several, or what the surroundings did.
     *
     * @param golden golden hearts lost, in points
     * @param fireTicks how long it set the body on fire
     * @param effects what came with it
     */
    record Wound(PastHow how, float health, float golden, int blows, int fireTicks, List<MobEffectInstance> effects)
            implements PastDeed {
        static final MapCodec<Wound> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                StringRepresentable.fromEnum(PastHow::values).fieldOf("how").forGetter(Wound::how),
                Codec.FLOAT.fieldOf("health").forGetter(Wound::health),
                Codec.FLOAT.optionalFieldOf("golden", 0F).forGetter(Wound::golden),
                Codec.INT.optionalFieldOf("blows", 1).forGetter(Wound::blows),
                Codec.INT.optionalFieldOf("fire_ticks", 0).forGetter(Wound::fireTicks),
                MobEffectInstance.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(Wound::effects)
        ).apply(instance, Wound::new));

        public Wound {
            effects = List.copyOf(effects);
        }

        @Override
        public Type type() {
            return Type.WOUND;
        }

        float points() {
            return health + golden;
        }

        /** What its fire or poison took afterwards, which is no blow of its own. */
        Wound more(float moreHealth, float moreGolden) {
            return new Wound(how, health + moreHealth, golden + moreGolden, blows, fireTicks, effects);
        }

        Wound withFire(int ticks) {
            return new Wound(how, health, golden, blows, Math.max(fireTicks, ticks), effects);
        }

        Wound with(MobEffectInstance effect) {
            var now = new ArrayList<>(effects);
            now.removeIf(had -> had.getEffect().equals(effect.getEffect()));
            now.add(effect);
            return new Wound(how, health, golden, blows, fireTicks, now);
        }
    }

    /** @param before the health it had until then */
    record Healed(float health, float before) implements PastDeed {
        static final MapCodec<Healed> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.FLOAT.fieldOf("health").forGetter(Healed::health),
                Codec.FLOAT.optionalFieldOf("before", 0F).forGetter(Healed::before)
        ).apply(instance, Healed::new));

        @Override
        public Type type() {
            return Type.HEALED;
        }
    }

    /** The effect as it was when it began. */
    record EffectTook(MobEffectInstance effect) implements PastDeed {
        static final MapCodec<EffectTook> CODEC = MobEffectInstance.CODEC.fieldOf("effect").xmap(EffectTook::new, EffectTook::effect);

        @Override
        public Type type() {
            return Type.EFFECT_TOOK;
        }
    }

    /** @param effect with the time it still had, or its whole time when it ran out by itself */
    record EffectLeft(MobEffectInstance effect, boolean cured) implements PastDeed {
        static final MapCodec<EffectLeft> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                MobEffectInstance.CODEC.fieldOf("effect").forGetter(EffectLeft::effect),
                Codec.BOOL.optionalFieldOf("cured", false).forGetter(EffectLeft::cured)
        ).apply(instance, EffectLeft::new));

        @Override
        public Type type() {
            return Type.EFFECT_LEFT;
        }
    }

    /** @param dear a player, or somebody's companion: remembered for good */
    record Killed(boolean dear, Optional<PastBody> body) implements PastDeed {
        static final MapCodec<Killed> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.BOOL.optionalFieldOf("dear", false).forGetter(Killed::dear),
                PastBody.CODEC.optionalFieldOf(PastBody.FIELD).forGetter(Killed::body)
        ).apply(instance, Killed::new));

        @Override
        public Type type() {
            return Type.KILLED;
        }

        @Override
        public boolean milestone() {
            return dear;
        }
    }

    record Chased(boolean provoked) implements PastDeed {
        static final MapCodec<Chased> CODEC = Codec.BOOL.optionalFieldOf("provoked", false).xmap(Chased::new, Chased::provoked);

        @Override
        public Type type() {
            return Type.CHASED;
        }
    }

    /**
     * A meal from somebody's hand, or one's own.
     *
     * @param food hunger points that a player gained by it
     * @param health what it healed
     * @param growthTicks how much older it made a young one
     * @param temper how much closer it brought a horse to being tamed
     * @param courting whether it put the animal in the mood
     */
    record Fed(ItemStack meal, int food, float saturation, float health, int growthTicks, int temper, boolean courting)
            implements PastDeed {
        static final MapCodec<Fed> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ItemStack.CODEC.fieldOf("meal").forGetter(Fed::meal),
                Codec.INT.optionalFieldOf("food", 0).forGetter(Fed::food),
                Codec.FLOAT.optionalFieldOf("saturation", 0F).forGetter(Fed::saturation),
                Codec.FLOAT.optionalFieldOf("health", 0F).forGetter(Fed::health),
                Codec.INT.optionalFieldOf("growth_ticks", 0).forGetter(Fed::growthTicks),
                Codec.INT.optionalFieldOf("temper", 0).forGetter(Fed::temper),
                Codec.BOOL.optionalFieldOf("courting", false).forGetter(Fed::courting)
        ).apply(instance, Fed::new));

        @Override
        public Type type() {
            return Type.FED;
        }
    }

    /** Its wool, its pumpkin or its mushrooms are gone. */
    record Shorn() implements PastDeed {
        static final MapCodec<Shorn> CODEC = MapCodec.unit(new Shorn());

        @Override
        public Type type() {
            return Type.SHORN;
        }
    }

    record Milked() implements PastDeed {
        static final MapCodec<Milked> CODEC = MapCodec.unit(new Milked());

        @Override
        public Type type() {
            return Type.MILKED;
        }
    }

    record Tamed() implements PastDeed {
        static final MapCodec<Tamed> CODEC = MapCodec.unit(new Tamed());

        @Override
        public Type type() {
            return Type.TAMED;
        }
    }

    enum Act implements StringRepresentable {
        TOOK, LOST, BARTERED;

        static final Codec<Act> CODEC = StringRepresentable.fromEnum(Act::values);
        private final String name = name().toLowerCase(Locale.ROOT);

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /**
     * @param stacks several of a kind up to one whole stack, or all that a player lost with their life
     * @param loose the items on the ground that came of it, while they can still be found
     * @param given what was handed over for it
     * @param whole false when only what they were is still known, and no longer what was in or on them
     */
    record Thing(Act act, List<ItemStack> stacks, List<UUID> loose, List<ItemStack> given, boolean whole) implements PastDeed {
        static final MapCodec<Thing> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Act.CODEC.fieldOf("act").forGetter(Thing::act),
                ItemStack.CODEC.listOf().fieldOf("stacks").forGetter(Thing::stacks),
                UUIDUtil.CODEC.listOf().optionalFieldOf("loose", List.of()).forGetter(Thing::loose),
                ItemStack.CODEC.listOf().optionalFieldOf("given", List.of()).forGetter(Thing::given),
                Codec.BOOL.optionalFieldOf("whole", true).forGetter(Thing::whole)
        ).apply(instance, Thing::new));

        public Thing {
            stacks = List.copyOf(stacks);
            loose = List.copyOf(loose);
            given = List.copyOf(given);
        }

        Thing(Act act, List<ItemStack> stacks, List<UUID> loose, List<ItemStack> given) {
            this(act, stacks, loose, given, true);
        }

        @Override
        public Type type() {
            return Type.THING;
        }
    }

    /** Where it was before it came here. */
    record Moved(ResourceKey<Level> dimension, Vec3 place, float yaw, float pitch, boolean crossed) implements PastDeed {
        static final MapCodec<Moved> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Moved::dimension),
                Vec3.CODEC.fieldOf("place").forGetter(Moved::place),
                Codec.FLOAT.optionalFieldOf("yaw", 0F).forGetter(Moved::yaw),
                Codec.FLOAT.optionalFieldOf("pitch", 0F).forGetter(Moved::pitch),
                Codec.BOOL.optionalFieldOf("crossed", false).forGetter(Moved::crossed)
        ).apply(instance, Moved::new));

        @Override
        public Type type() {
            return Type.MOVED;
        }
    }

    /** From where, and what the ground took. */
    record Fell(ResourceKey<Level> dimension, Vec3 place, float health, float golden) implements PastDeed {
        static final MapCodec<Fell> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Fell::dimension),
                Vec3.CODEC.fieldOf("place").forGetter(Fell::place),
                Codec.FLOAT.fieldOf("health").forGetter(Fell::health),
                Codec.FLOAT.optionalFieldOf("golden", 0F).forGetter(Fell::golden)
        ).apply(instance, Fell::new));

        @Override
        public Type type() {
            return Type.FELL;
        }
    }

    record Exploded(UUID blast, Optional<PastCrater> crater) implements PastDeed {
        static final MapCodec<Exploded> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("blast").forGetter(Exploded::blast),
                PastCrater.CODEC.optionalFieldOf(PastCrater.FIELD).forGetter(Exploded::crater)
        ).apply(instance, Exploded::new));

        @Override
        public Type type() {
            return Type.EXPLODED;
        }
    }

    /** @param crater only in the logs that keep one for the blast */
    record Caught(UUID blast, float health, float golden, Optional<PastCrater> crater) implements PastDeed {
        static final MapCodec<Caught> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("blast").forGetter(Caught::blast),
                Codec.FLOAT.fieldOf("health").forGetter(Caught::health),
                Codec.FLOAT.optionalFieldOf("golden", 0F).forGetter(Caught::golden),
                PastCrater.CODEC.optionalFieldOf(PastCrater.FIELD).forGetter(Caught::crater)
        ).apply(instance, Caught::new));

        @Override
        public Type type() {
            return Type.CAUGHT;
        }
    }

    enum Work implements StringRepresentable {
        TOOK, PLACED, BROKE, ATE;

        static final Codec<Work> CODEC = StringRepresentable.fromEnum(Work::values);
        private final String name = name().toLowerCase(Locale.ROOT);

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    record Blocks(Work work, PastCells cells) implements PastDeed {
        static final MapCodec<Blocks> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Work.CODEC.fieldOf("work").forGetter(Blocks::work),
                PastCells.CODEC.fieldOf("cells").forGetter(Blocks::cells)
        ).apply(instance, Blocks::new));

        @Override
        public Type type() {
            return Type.BLOCKS;
        }
    }

    /** Held in stopped time, and what it lost while it was. */
    record Stopped(float health, float golden) implements PastDeed {
        static final MapCodec<Stopped> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.FLOAT.optionalFieldOf("health", 0F).forGetter(Stopped::health),
                Codec.FLOAT.optionalFieldOf("golden", 0F).forGetter(Stopped::golden)
        ).apply(instance, Stopped::new));

        @Override
        public Type type() {
            return Type.STOPPED;
        }
    }
}
