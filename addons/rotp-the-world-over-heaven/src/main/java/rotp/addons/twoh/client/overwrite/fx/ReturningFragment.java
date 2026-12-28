package rotp.addons.twoh.client.overwrite.fx;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload.Piece;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload.Stage;

/**
 * A fragment of a block that comes back, as its breaking would look backwards: it lies where it once fell and flies up into
 * its place. If the writer stops it falls again; when the place is written the block itself stands there.
 */
final class ReturningFragment extends TerrainParticle {
    private static final double GRAVITY = 0.04;
    private static final int SHORTEST_FLIGHT_TICKS = 9;
    private static final int LONGEST_FLIGHT_TICKS = 16;
    private static final int APPEARS_TICKS = 4;
    /** It waits so long in its place for the block, on a slow line. */
    private static final int WAITS_TICKS = 20;
    private static final int LONGEST_FALL_BLOCKS = 8;

    private final AreaPlaceFx.Place place;
    private final Vec3 home;
    private final Vec3 ground;
    private final int flightTicks;
    private final int homeAt;
    private boolean falls;
    private int light;

    private ReturningFragment(ClientLevel level, AreaPlaceFx.Place place, Piece piece, Vec3 home, Vec3 ground, int homeAt) {
        super(level, ground.x, ground.y, ground.z, 0, 0, 0, piece.state(), piece.pos());
        updateSprite(piece.state(), piece.pos());
        this.place = place;
        this.home = home;
        this.ground = ground;
        this.homeAt = homeAt;
        this.flightTicks = Math.min(homeAt, SHORTEST_FLIGHT_TICKS + random.nextInt(LONGEST_FLIGHT_TICKS - SHORTEST_FLIGHT_TICKS + 1));
        this.lifetime = homeAt + WAITS_TICKS;
        this.light = super.getLightColor(0);
    }

    /** @param ticks until the block itself comes */
    static void add(ClientLevel level, AreaPlaceFx.Place place, Piece piece, int ticks) {
        var random = level.random;
        var home = somewhereIn(level, piece.pos());
        double away = random.nextDouble() * 1.5, angle = random.nextDouble() * Math.PI * 2;
        var beside = home.add(Math.cos(angle) * away, 0, Math.sin(angle) * away);
        var ground = under(level, AreaPlaceFx.height(level, BlockPos.containing(beside)) > 0 ? home : beside);
        Minecraft.getInstance().particleEngine.add(new ReturningFragment(level, place, piece, home, ground, ticks));
    }

    /** The engine admits new particles on a tick, so queue them before the write. */
    static void addDust(ClientLevel level, AreaPlaceFx.Place place, Piece piece, int waitTicks) {
        var random = level.random;
        var at = somewhereIn(level, piece.pos());
        var dust = new Dust(level, place, piece, at, waitTicks);
        dust.setParticleSpeed(random.nextGaussian() * 0.02, random.nextDouble() * 0.04, random.nextGaussian() * 0.02);
        dust.setLifetime(8 + random.nextInt(8));
        Minecraft.getInstance().particleEngine.add(dust);
    }

    private static final class Dust extends TerrainParticle {
        private final AreaPlaceFx.Place place;
        private final Piece piece;
        private int waitTicks;
        private boolean shown;

        private Dust(ClientLevel level, AreaPlaceFx.Place place, Piece piece, Vec3 at, int waitTicks) {
            super(level, at.x, at.y, at.z, 0, 0, 0, piece.state(), piece.pos());
            updateSprite(piece.state(), piece.pos());
            this.place = place;
            this.piece = piece;
            this.waitTicks = waitTicks;
        }

        private boolean discarded() {
            var minecraft = Minecraft.getInstance();
            if (place.stage() == Stage.STOPPED || minecraft.level != level || minecraft.player == null || minecraft.gameMode == null) {
                remove();
            }
            return !isAlive();
        }

        @Override
        public void tick() {
            if (discarded()) return;
            if (shown) super.tick();
            else if (--waitTicks < 0) remove();
        }

        @Override
        public void render(VertexConsumer buffer, Camera camera, float partialTick) {
            if (discarded()) return;
            if (!shown) {
                if (place.stage() != Stage.WRITTEN) return;
                // Either a block update or a whole chunk can arrive between ticks.
                BlockPos origin = piece.pos();
                var chunk = level.getChunkSource().getChunk(origin.getX() >> 4, origin.getZ() >> 4, ChunkStatus.FULL, false);
                if (chunk == null || chunk.getBlockState(origin) == piece.state()) return;
                shown = true;
            }
            super.render(buffer, camera, partialTick);
        }
    }

    private static Vec3 somewhereIn(ClientLevel level, BlockPos pos) {
        return new Vec3(pos.getX() + 0.1 + level.random.nextDouble() * 0.8, pos.getY() + 0.1 + level.random.nextDouble() * 0.8,
                pos.getZ() + 0.1 + level.random.nextDouble() * 0.8);
    }

    private static Vec3 under(ClientLevel level, Vec3 from) {
        var at = BlockPos.containing(from).mutable();
        for (int fallen = 0; fallen <= LONGEST_FALL_BLOCKS; fallen++, at.move(Direction.DOWN)) {
            double height = AreaPlaceFx.height(level, at);
            if (height > 0) return new Vec3(from.x, Math.min(from.y, at.getY() + height + 0.05), from.z);
        }
        return from.subtract(0, LONGEST_FALL_BLOCKS / 2.0, 0);
    }

    @Override
    public void tick() {
        if (!falls && place.stage() == Stage.STOPPED) falls = true;
        if (falls) {
            super.tick();
            return;
        }
        xo = x;
        yo = y;
        zo = z;
        if (place.stage() == Stage.WRITTEN || ++age >= lifetime) {
            remove();
            return;
        }
        // The time since it broke, running backwards: 1 as it lies on the ground, 0 in its place.
        double fallen = Math.clamp((double) (homeAt - age) / flightTicks, 0, 1);
        var at = home.lerp(ground, fallen).add(0, GRAVITY / 2 * flightTicks * flightTicks * fallen * (1 - fallen), 0);
        setPos(at.x, at.y, at.z);
        setParticleSpeed(x - xo, y - yo, z - zo);
    }

    /** The light of its last free place: in the tick in which the block itself comes, the fragment lies inside it. */
    @Override
    public int getLightColor(float partialTick) {
        var at = BlockPos.containing(x, y, z);
        if (!level.getBlockState(at).isSolidRender(level, at)) light = super.getLightColor(partialTick);
        return light;
    }

    @Override
    public float getQuadSize(float partialTick) {
        return super.getQuadSize(partialTick) * Math.min(1, (age + partialTick) / APPEARS_TICKS);
    }
}
