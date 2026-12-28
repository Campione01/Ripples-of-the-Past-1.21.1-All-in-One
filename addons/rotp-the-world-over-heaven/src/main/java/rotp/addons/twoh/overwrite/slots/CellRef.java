package rotp.addons.twoh.overwrite.slots;

import java.util.UUID;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.StringRepresentable;

/**
 * Where a cell is. It names the place only: {@link Cells#find} looks up what is there now.
 *
 * @param holder the block, or the body or thing by its id
 * @param slot   the number of the cell in its store; for {@link Part#WORN} the ordinal of the {@code EquipmentSlot}; for
 *               {@link Part#CURIO} the number within its kind, or {@code -1 - number} for a cosmetic place
 * @param kind   for {@link Part#CURIO} the Curios identifier of its places, like {@code ring}; empty for all others
 */
public record CellRef(Either<GlobalPos, UUID> holder, Part part, int slot, String kind) {
    /**
     * Which cells of its holder: those of a store, the worn and held things of a body, a player's whole inventory, or what a
     * body wears in Curios slots.
     */
    public enum Part implements StringRepresentable {
        STORE("store"), WORN("worn"), BAG("bag"), CURIO("curio");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    static final Codec<CellRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.either(GlobalPos.CODEC, UUIDUtil.CODEC).fieldOf("holder").forGetter(CellRef::holder),
            StringRepresentable.fromEnum(Part::values).fieldOf("part").forGetter(CellRef::part),
            Codec.INT.fieldOf("slot").forGetter(CellRef::slot),
            Codec.STRING.optionalFieldOf("kind", "").forGetter(CellRef::kind)
    ).apply(instance, CellRef::new));

    static CellRef of(GlobalPos block, int slot) {
        return new CellRef(Either.left(block), Part.STORE, slot, "");
    }

    /** For what lay in a cell that is gone for good: no cell, only the place where it can come back. */
    static CellRef gone(GlobalPos home) {
        return of(home, -1);
    }

    /** Whether this is a cell of a block. A rewind puts back what lay in there. */
    boolean isInBlock() {
        return holder.left().isPresent() && slot >= 0;
    }

    static CellRef of(UUID holder, Part part, int slot) {
        return new CellRef(Either.right(holder), part, slot, "");
    }

    static CellRef curio(UUID holder, String kind, int number, boolean cosmetic) {
        return new CellRef(Either.right(holder), Part.CURIO, cosmetic ? -1 - number : number, kind);
    }
}
