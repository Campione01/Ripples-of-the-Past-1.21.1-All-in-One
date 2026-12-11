package rotp.addons.twoh.overwrite.position;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Position-specific input. The server resolves all target identities independently. */
public sealed interface PositionInput {
    enum Default implements PositionInput { INSTANCE }
    enum Crosshair implements PositionInput { INSTANCE }

    record Coordinates(ResourceLocation dimension, Vec3 position) implements PositionInput {}
    record ReturnPoint(int slot, boolean save) implements PositionInput {}
    record Throw(Vec3 direction) implements PositionInput {}
}
