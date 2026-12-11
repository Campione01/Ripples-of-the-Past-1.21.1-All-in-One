package rotp.addons.twoh.client.realm;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** The realm's names and fixed numbers on the client side. */
@OnlyIn(Dist.CLIENT)
public final class HeavenRealm {
    /** The dimension (the backend's data) and its special-effects id (this lane's). */
    public static final ResourceKey<Level> DIMENSION =
            ResourceKey.create(Registries.DIMENSION, id("over_heaven"));
    public static final ResourceLocation EFFECTS = id("heaven");
    public static final ResourceLocation FLOOR_BLOCK = id("over_heaven_floor");
    /** The floor block sits at y 64; its top is the realm's ground. */
    public static final float FLOOR_TOP = 65.0F;
    /**
     * The default realm's arena radius: the size the player sets (ADDENDUM-60, 16 to 256 blocks) comes in each SESSION
     * message; this is only what the client takes before one has come.
     */
    public static final float ARENA_RADIUS = 45.0F;
    /** The marks of the floor are measured from an origin on a 1024-block grid: stable, and precise in a float. */
    private static final double ORIGIN_GRID = 1024.0;

    public static final ResourceLocation SKY_CUBE = id("textures/environment/heaven/sky_cube.png");
    public static final ResourceLocation GALAXY = id("textures/environment/heaven/galaxy.png");
    public static final ResourceLocation GALAXY_WASH = id("textures/environment/heaven/galaxy_wash.png");
    public static final ResourceLocation SHELL_PICTURE = id("textures/environment/heaven/heaven_shell.png");
    public static final ResourceLocation TRANSITION_RING = id("textures/environment/heaven/transition_ring.png");
    public static final ResourceLocation TARGET_RING = id("textures/environment/heaven/target_ring.png");
    public static final ResourceLocation BEAM = id("textures/environment/heaven/beam.png");
    public static final ResourceLocation SWEEP = id("textures/environment/heaven/sweep.png");
    public static final ResourceLocation MOTE = id("textures/environment/heaven/mote.png");

    private HeavenRealm() {}

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, path);
    }

    public static boolean isRealm(Level level) {
        return level != null && level.dimension().equals(DIMENSION);
    }

    /** The origin the shader's coordinates are taken from for a camera at {@code camera}. */
    public static Vec3 origin(Vec3 camera) {
        return new Vec3(Math.floor(camera.x / ORIGIN_GRID) * ORIGIN_GRID, 0.0,
                Math.floor(camera.z / ORIGIN_GRID) * ORIGIN_GRID);
    }
}
