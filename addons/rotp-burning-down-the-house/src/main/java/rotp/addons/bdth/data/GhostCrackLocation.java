package rotp.addons.bdth.data;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A crack endpoint: where it is, which way its wall faces, and (for an owner's open crack) which entity it is. */
public record GhostCrackLocation(ResourceKey<Level> dimension, Vec3 pos, Direction normal, @Nullable UUID crackId) {
    public Vec3 exitPos() {
        return pos.add(normal.getStepX() * 0.9, 0.0, normal.getStepZ() * 0.9);
    }

    public float exitYaw() {
        return normal.toYRot();
    }

    public CompoundTag toNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putString("Dim", dimension.location().toString());
        nbt.putDouble("X", pos.x);
        nbt.putDouble("Y", pos.y);
        nbt.putDouble("Z", pos.z);
        nbt.putByte("Normal", (byte) normal.get3DDataValue());
        if (crackId != null) {
            nbt.putUUID("Crack", crackId);
        }
        return nbt;
    }

    @Nullable
    public static GhostCrackLocation fromNbt(CompoundTag nbt) {
        if (!nbt.contains("Dim")) {
            return null;
        }
        ResourceLocation dimId = ResourceLocation.tryParse(nbt.getString("Dim"));
        if (dimId == null) {
            return null;
        }
        Direction normal = Direction.from3DDataValue(nbt.getByte("Normal"));
        if (normal.getAxis().isVertical()) {
            return null;
        }
        Vec3 pos = new Vec3(nbt.getDouble("X"), nbt.getDouble("Y"), nbt.getDouble("Z"));
        if (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)) {
            return null;
        }
        return new GhostCrackLocation(ResourceKey.create(Registries.DIMENSION, dimId), pos, normal,
                nbt.hasUUID("Crack") ? nbt.getUUID("Crack") : null);
    }
}
