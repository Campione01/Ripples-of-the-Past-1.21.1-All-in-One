package rotp.addons.twoh.overwrite.past;

import com.mojang.serialization.Codec;

import net.minecraft.world.entity.LivingEntity;

/** One thing about a being that a rewrite sets, and that an undo sets back while it still is as the rewrite left it. */
abstract class PastFacet<T> {
    final String name;
    final Codec<T> values;

    PastFacet(String name, Codec<T> values) {
        this.name = name;
        this.values = values;
    }

    /** Whether such a being has this at all: the game can have made one of another kind of it. */
    boolean isFor(LivingEntity being) {
        return true;
    }

    abstract T read(LivingEntity being);

    abstract void write(LivingEntity being, T value);

    boolean isStill(T left, T present) {
        return left.equals(present);
    }

    /** What the former value would be by now, for one that runs on by itself. */
    T afterwards(T was, long elapsedTicks) {
        return was;
    }

    /** Sets back what still is as the rewrite left it. */
    void takeBack(LivingEntity being, T was, T left, long elapsedTicks) {
        write(being, afterwards(was, elapsedTicks));
    }
}
