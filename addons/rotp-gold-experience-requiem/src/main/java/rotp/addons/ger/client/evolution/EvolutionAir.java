package rotp.addons.ger.client.evolution;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.addons.ger.client.evolution.air.AirPass;
import rotp.addons.ger.client.evolution.real.EvoPass;
import rotp.addons.ger.evolution.GerEvolutionRise;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * What {@link AirPass} has to know of the world about an evolution: the ground's heights, where the mist lies, where the two
 * left the ground and what it is made of there, and the user's body as it was drawn in this frame.
 */
final class EvolutionAir {
    private static final int GROUND_BLOCKS = AirPass.GROUND_BLOCKS;
    /** So far below somebody's feet the ground under them is looked for, and so far under that one the ground round them. */
    private static final int GROUND_BELOW_BLOCKS = 8;
    private static final int LOWER_BLOCKS = 4;
    /** What is higher than this over the ground they stand on is a wall. */
    private static final double WALL_BLOCKS = 1.0D;
    private static final float LOOKS_AGAIN_TICKS = 10.0F;
    /** The share of the way to them that the mist goes in a tick. */
    private static final float MIST_FOLLOWS = 0.12F;
    /** The middle of Requiem's head over the joint it turns in, in the model's blocks. */
    private static final float HEAD_MIDDLE_BLOCKS = 0.28F;

    /** What is kept of one view while it runs. Places are the world's. */
    private static final class Scene {
        @Nullable Vec3 mist;
        /** Between the two on the ground as they left it; null before. */
        @Nullable Vec3 left;
        float lookX;
        float lookZ;
        float tick;
        double ground;
        final double[] heights = new double[GROUND_BLOCKS * GROUND_BLOCKS];
        int cornerX;
        int cornerZ;
        float lookedAt = -LOOKS_AGAIN_TICKS;
        @Nullable BlockState made;
        BlockPos madeAt = BlockPos.ZERO;
        /** The corners of the user's body in this frame, from the eye. */
        float[] body = {};
    }

    private static final Map<EvolutionView, Scene> SCENES = new WeakHashMap<>();

    private EvolutionAir() {}

    /** From the user's own renderer: the corners of the quads, from the eye. */
    static void bodyOf(EvolutionView view, float[] corners) {
        SCENES.computeIfAbsent(view, v -> new Scene()).body = corners;
    }

    /**
     * @param still       the world's place of {@link EvoPass.Frame#origin}
     * @param risenYaw    the user's turn as they were taken up, in degrees; null while they stand
     * @param requiemHead the bone of Requiem's head, null while he is not posed
     */
    static AirPass.Surroundings around(EvolutionView view, ClientLevel level, LivingEntity user, EvoPass.Frame f, Vec3 still,
            @Nullable Float risenYaw, @Nullable Matrix4f requiemHead) {
        Scene scene = SCENES.computeIfAbsent(view, v -> new Scene());
        Vec3 feet = still.add(f.user.x, f.user.y, f.user.z);
        if (scene.left == null) {
            scene.ground = top(level, Mth.floor(feet.x), Mth.floor(feet.z), feet.y + 0.5D, GROUND_BELOW_BLOCKS);
        }
        if (scene.left == null && f.tick >= GerEvolutionTimeline.RISE) {
            leave(scene, level, user, feet, risenYaw != null ? risenYaw : user.getYRot());
        }
        Vec3 between = scene.left != null ? scene.left
                : new Vec3(f.user.x + f.stand.x, 0.0D, f.user.z + f.stand.z).scale(0.5D).add(still.x, scene.ground, still.z);
        if (scene.mist == null) {
            scene.mist = between;
        }
        // by the evolution's own clock: it stands still when the user does in stopped time
        float follows = 1.0F - (float) Math.pow(1.0F - MIST_FOLLOWS, Math.max(f.tick - scene.tick, 0.0F));
        scene.mist = scene.mist.lerp(between, follows);
        scene.tick = f.tick;
        heights(scene, level, f.tick);

        AirPass.Surroundings s = new AirPass.Surroundings();
        s.mist.set(from(scene.mist, still));
        if (scene.left != null) {
            s.left.set(from(scene.left, still));
        }
        s.lookX = scene.lookX;
        s.lookZ = scene.lookZ;
        for (int i = 0; i < s.heights.length; i++) {
            s.heights[i] = (float) (scene.heights[i] - still.y);
        }
        s.groundX = (float) (scene.cornerX - still.x);
        s.groundZ = (float) (scene.cornerZ - still.z);
        s.ownEyes = GerEvolutionClient.ownEyes(user);
        if (!s.ownEyes) {
            s.user = scene.body;
            s.userHead = new Vector3f(f.user).add(0.0F, user.getEyeHeight(), 0.0F);
        }
        // it is noted anew in every frame in which somebody draws it
        scene.body = new float[0];
        if (requiemHead != null) {
            s.figureHead = requiemHead.transformPosition(0.0F, -HEAD_MIDDLE_BLOCKS, 0.0F, new Vector3f());
        }
        splinters(scene, level, s);
        return s;
    }

    private static Vector3f from(Vec3 place, Vec3 still) {
        return place.subtract(still).toVector3f();
    }

    private static void leave(Scene scene, ClientLevel level, LivingEntity user, Vec3 feet, float yaw) {
        Vec3 half = GerEvolutionRise.requiemOffset(user, yaw, 0.0F).scale(0.5D);
        scene.left = new Vec3(feet.x + half.x, scene.ground, feet.z + half.z);
        scene.lookX = -Mth.sin(yaw * Mth.DEG_TO_RAD);
        scene.lookZ = Mth.cos(yaw * Mth.DEG_TO_RAD);
        BlockPos under = BlockPos.containing(feet.x, scene.ground - 0.01D, feet.z);
        BlockState state = level.getBlockState(under);
        // water and air throw up no splinters
        if (!state.getCollisionShape(level, under).isEmpty()) {
            scene.made = state;
            scene.madeAt = under;
        }
    }

    private static void splinters(Scene scene, ClientLevel level, AirPass.Surroundings s) {
        if (scene.made == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        TextureAtlasSprite skin = minecraft.getBlockRenderer().getBlockModel(scene.made).getParticleIcon(ModelData.EMPTY);
        s.groundSkin = minecraft.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getId();
        s.groundSkinAt[0] = skin.getU0();
        s.groundSkinAt[1] = skin.getV0();
        s.groundSkinAt[2] = skin.getU1();
        s.groundSkinAt[3] = skin.getV1();
        // grass breaks as the earth under it, which has no tint: as vanilla's own particles have it
        int tint = scene.made.is(Blocks.GRASS_BLOCK) ? -1 : minecraft.getBlockColors().getColor(scene.made, level, scene.madeAt, 0);
        if (tint != -1) {
            s.groundTint.set((tint >> 16 & 255) / 255.0F, (tint >> 8 & 255) / 255.0F, (tint & 255) / 255.0F);
        }
    }

    // ---- the ground ----

    private static void heights(Scene scene, ClientLevel level, float tick) {
        int x = Mth.floor(scene.mist.x) - GROUND_BLOCKS / 2;
        int z = Mth.floor(scene.mist.z) - GROUND_BLOCKS / 2;
        if (x == scene.cornerX && z == scene.cornerZ && Math.abs(tick - scene.lookedAt) < LOOKS_AGAIN_TICKS) {
            return;
        }
        scene.cornerX = x;
        scene.cornerZ = z;
        scene.lookedAt = tick;
        for (int i = 0; i < scene.heights.length; i++) {
            scene.heights[i] = top(level, x + i % GROUND_BLOCKS, z + i / GROUND_BLOCKS, scene.ground + WALL_BLOCKS, LOWER_BLOCKS);
        }
    }

    /** The highest thing that carries or floats in a column of blocks, from {@code from} down; that far below if there is none. */
    private static double top(ClientLevel level, int x, int z, double from, int below) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, Mth.floor(from), z);
        for (int i = 0; i <= below; i++) {
            BlockState state = level.getBlockState(at);
            VoxelShape shape = state.getCollisionShape(level, at);
            if (!shape.isEmpty()) {
                return at.getY() + shape.max(Direction.Axis.Y);
            }
            FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty()) {
                return at.getY() + fluid.getHeight(level, at);
            }
            at.move(Direction.DOWN);
        }
        return from - below;
    }
}
