package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWire.PRESET_SLOTS;
import static rotp.addons.twoh.net.OverwriteWireCodecs.POS;
import static rotp.addons.twoh.net.OverwriteWireCodecs.VECTOR;
import static rotp.addons.twoh.net.OverwriteWireCodecs.enumCodec;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.core.api.entity.TargetContacts;

/**
 * What goes with a press of Reality Overwrite's touch. A client writes it for its own player; the server adds the slot to a
 * press that comes without the key.
 *
 * @param showsWrite whether his screen showed the write he speaks, so that the press is meant to stop it; null when the
 *                   press does not say
 * @param folds      the press was for the words that stand beside the target already: nothing is done for it
 * @param number     the facts of what it meets come back with this number; {@link #NO_FACTS} when none are wanted
 * @param slot       the slot it writes, counted from 0, whatever slot the key writes, or {@link #NO_SLOT} for none; null for
 *                   the key's own press
 * @param met        what stood before the Stand's fist on his own screen; null when he names nothing
 */
public record TouchPress(@Nullable Boolean showsWrite, boolean folds, int number, @Nullable Integer slot,
        @Nullable Met met) {
    public static final int NO_FACTS = 0;
    public static final int NO_SLOT = -1;
    public static final TouchPress PLAIN = new TouchPress(null, false, NO_FACTS, null, null);

    /** Flags of the first byte. What one of them announces follows that byte, in this order. */
    private static final int SHOWS_WRITE = 1;
    private static final int FOLDS = 2;
    private static final int WANTS_FACTS = 4;
    private static final int NAMES_TARGET = 8;
    private static final int NAMES_SLOT = 16;

    public TouchPress {
        requireValid(number, slot);
    }

    /** Whether it names a slot to write; one with {@link #NO_SLOT} or from the key does not. */
    public boolean writesSlot() {
        return slot != null && slot != NO_SLOT;
    }

    static void requireValid(int number, @Nullable Integer slot) {
        if (number < NO_FACTS || slot != null && (slot < NO_SLOT || slot >= PRESET_SLOTS)) {
            throw new IllegalArgumentException("Invalid press of Reality Overwrite");
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeByte((Boolean.TRUE.equals(showsWrite) ? SHOWS_WRITE : 0) | (folds ? FOLDS : 0)
                | (number == NO_FACTS ? 0 : WANTS_FACTS) | (met == null ? 0 : NAMES_TARGET)
                | (slot == null ? 0 : NAMES_SLOT));
        if (number != NO_FACTS) buf.writeVarInt(number);
        if (met != null) Met.STREAM_CODEC.encode(buf, met);
        if (slot != null) buf.writeByte(slot);
    }

    /** Leaves the reader index where it is: the press and the strike that comes of it read the same bytes. */
    public static TouchPress read(@Nullable FriendlyByteBuf input) {
        if (input == null || !input.isReadable()) return PLAIN;
        var buf = new FriendlyByteBuf(input.slice());
        int flags = buf.readByte();
        int number = (flags & WANTS_FACTS) == 0 ? NO_FACTS : buf.readVarInt();
        Met met = (flags & NAMES_TARGET) == 0 ? null : Met.STREAM_CODEC.decode(buf);
        Integer slot = (flags & NAMES_SLOT) == 0 ? null : (int) buf.readByte();
        return new TouchPress((flags & SHOWS_WRITE) != 0, (flags & FOLDS) != 0, number, slot, met);
    }

    /**
     * What stood before the Stand's fist on the presser's own screen. The server looks for itself whether it is there and
     * near enough ({@link OverwriteReach#named}).
     *
     * @param entity   what the crosshair met itself, a Stand and not its user; null for a block or a fluid
     * @param position the place of the block or the fluid, met at {@code face}; both null for an entity
     * @param point    where the crosshair met it, in the level
     */
    public record Met(CrosshairKind kind, @Nullable UUID entity, @Nullable BlockPos position, @Nullable Direction face,
            Vec3 point) {
        static final StreamCodec<FriendlyByteBuf, Met> STREAM_CODEC = codec();

        public Met {
            boolean isEntity = kind == CrosshairKind.ENTITY;
            if (isEntity == (entity == null) || isEntity != (position == null) || isEntity != (face == null)) {
                throw new IllegalArgumentException("A press names an entity or a side of a block");
            }
        }

        /** What the fist would meet by {@link OverwriteReach#contact}, while the Stand is out. */
        public static Met of(OverwriteReach.Target hit) {
            return new Met(hit.kind(), hit.entity(), hit.position(), hit.face(), hit.hit());
        }

        /** What he looks at himself while the Stand is away. Only an entity: his eyes pass a fluid that a fist meets. */
        public static Met of(Entity seen, Vec3 point) {
            return new Met(CrosshairKind.ENTITY, TargetContacts.owner(seen).getUUID(), null, null, point);
        }

        private static StreamCodec<FriendlyByteBuf, Met> codec() {
            var kinds = enumCodec(CrosshairKind.class);
            var faces = enumCodec(Direction.class);
            return StreamCodec.of((buf, met) -> {
                kinds.encode(buf, met.kind());
                if (met.entity() != null) {
                    buf.writeUUID(met.entity());
                } else {
                    POS.encode(buf, met.position());
                    faces.encode(buf, met.face());
                }
                VECTOR.encode(buf, met.point());
            }, buf -> {
                var kind = kinds.decode(buf);
                return kind == CrosshairKind.ENTITY ? new Met(kind, buf.readUUID(), null, null, VECTOR.decode(buf))
                        : new Met(kind, null, POS.decode(buf), faces.decode(buf), VECTOR.decode(buf));
            });
        }
    }
}
