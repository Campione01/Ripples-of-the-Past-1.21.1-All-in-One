package rotp.addons.oasis.client;

import javax.annotation.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** A drop in the game's own three pictures of one: it hangs on a body for a moment, falls, and lies where it has landed. */
final class MudDrop extends TextureSheetParticle {
    private static final int HANGS_TICKS = 6;
    private static final int FALLS_AT_MOST_TICKS = 60;
    private static final int LIES_TICKS = 14;
    private static final float FALLS_BLOCKS_PER_TICK_EACH_TICK = 0.05F;
    private static final double SLOWED = 0.98;

    private enum State { HANGS, FALLS, LIES }

    @Nullable private final Entity on;
    private final Vec3 where;
    private State state;
    private int left;

    /** One that hangs on a body and goes with it. */
    static MudDrop on(ClientLevel level, Entity body, Vec3 at, int color) {
        return new MudDrop(level, body, at, Vec3.ZERO, color);
    }

    static MudDrop flying(ClientLevel level, Vec3 at, Vec3 speed, int color) {
        return new MudDrop(level, null, at, speed, color);
    }

    private MudDrop(ClientLevel level, @Nullable Entity on, Vec3 at, Vec3 speed, int color) {
        super(level, at.x, at.y, at.z);
        this.on = on;
        where = on == null ? at : at.subtract(on.position());
        xd = speed.x;
        yd = speed.y;
        zd = speed.z;
        setSize(0.01F, 0.01F);
        setColor((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F);
        become(on == null ? State.FALLS : State.HANGS);
    }

    private void become(State next) {
        state = next;
        left = switch (next) {
            case HANGS -> 2 + random.nextInt(HANGS_TICKS);
            case FALLS -> FALLS_AT_MOST_TICKS;
            case LIES -> LIES_TICKS;
        };
        setSprite(MudDrips.picture(switch (next) {
            case HANGS -> "drip_hang";
            case FALLS -> "drip_fall";
            case LIES -> "drip_land";
        }));
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (left-- <= 0 && state != State.HANGS || on != null && on.isRemoved() && state == State.HANGS) {
            remove();
            return;
        }
        switch (state) {
            case HANGS -> {
                setPos(on.getX() + where.x, on.getY() + where.y, on.getZ() + where.z);
                if (left <= 0) {
                    become(State.FALLS);
                }
            }
            case FALLS -> {
                yd -= FALLS_BLOCKS_PER_TICK_EACH_TICK;
                move(xd, yd, zd);
                xd *= SLOWED;
                yd *= SLOWED;
                zd *= SLOWED;
                if (onGround) {
                    become(State.LIES);
                }
            }
            case LIES -> {}
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }
}
