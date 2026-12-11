package rotp.addons.tusk.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.fx.ShaderPacks;
import rotp.addons.tusk.client.fx.TuskParticleRenderTypes;
import rotp.addons.tusk.util.ExecutionCombatTiming;

/**
 * The expanding ring a nail leaves (blue, golden) and the execution's exit ring (0.8.0 GoldenNailRingParticle).
 * Two 162-degree arcs on a pixel grid: an outer glow tier, a core, and a bright inner tier.
 */
public final class GoldenNailRingParticle extends TextureSheetParticle {
    private final Quaternionf rotation;
    private final Quaternionf frame = new Quaternionf();
    private final Vector3f corner = new Vector3f();
    private final float phase;
    private final boolean golden;
    private final boolean executionExit;
    private final float cell;
    private final boolean shaderPass = ShaderPacks.inUse();

    private GoldenNailRingParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz,
            SpriteSet sprites, boolean golden, boolean executionExit) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.golden = golden;
        this.executionExit = executionExit;
        phase = random.nextFloat() * (float) Math.PI * 2.0F;
        double speed = executionExit ? 0.26 : 0.3;
        xd = dx * speed;
        yd = dy * speed;
        zd = dz * speed;
        friction = 1.0F;
        gravity = 0.0F;
        hasPhysics = false;
        lifetime = executionExit ? 16 : 10;
        setSize(executionExit ? 2.8F : 0.9F, executionExit ? 2.8F : 0.9F);
        pickSprite(sprites);
        Vector3f axis = new Vector3f((float) dx, (float) dy, (float) dz);
        if (axis.lengthSquared() < 1.0E-4F) {
            axis.set(0.0F, 0.0F, 1.0F);
        } else {
            axis.normalize();
        }
        rotation = new Quaternionf().rotationTo(new Vector3f(0.0F, 0.0F, 1.0F), axis);
        cell = PixelFx.gridFor(executionExit ? ExecutionCombatTiming.exitRingRadius(1.0F) : 0.385F);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return shaderPass ? ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT : TuskParticleRenderTypes.ADDITIVE;
    }

    @Override
    public void tick() {
        super.tick();
        if (age >= lifetime) {
            remove();
        }
    }

    @Override
    public int getLightColor(float partial) {
        return 0xF000F0;
    }

    @Override
    public void render(VertexConsumer consumer, Camera camera, float partial) {
        float t = age + partial;
        float p = Math.min(1.0F, t / lifetime);
        float radius = executionExit ? ExecutionCombatTiming.exitRingRadius(p) : 0.065F + 0.32F * p;
        float alpha = 1.0F - p * p;
        frame.set(rotation);
        if (executionExit) {
            float tilt = (float) (Math.toRadians(20.0)
                    * (0.65 * Math.sin(t * 0.31 + phase) + 0.35 * Math.sin(t * 0.17 + phase * 3.0F)));
            float axis = t * 0.22F + phase;
            frame.rotateAxis(tilt, (float) Math.cos(axis), (float) Math.sin(axis), 0.0F);
        }
        Vec3 eye = camera.getPosition();
        float x = (float) (xo + (this.x - xo) * partial - eye.x);
        float y = (float) (yo + (this.y - yo) * partial - eye.y);
        float z = (float) (zo + (this.z - zo) * partial - eye.z);
        float spin = t * (executionExit ? 1.8F : 0.95F);
        float arc = (float) (Math.PI * 18.0 / 20.0);
        for (int half = 0; half < 2; half++) {
            float start = spin + (float) (half * Math.PI);
            if (executionExit) {
                band(consumer, x, y, z, radius, cell * 1.5F, start, arc, 1.0F, 0.74509805F, 0.21568628F,
                        alpha * 145.0F / 255.0F);
                band(consumer, x, y, z, radius, cell * 0.5F, start, arc, 1.0F, 0.9607843F, 0.6666667F, alpha);
            } else {
                band(consumer, x, y, z, radius, cell * 1.5F, start, arc,
                        shaderPass ? (golden ? 0.76F : 0.08F) : (golden ? 1.0F : 0.2F),
                        shaderPass ? (golden ? 0.36F : 0.38F) : (golden ? 0.66F : 0.5F),
                        shaderPass ? (golden ? 0.025F : 0.85F) : (golden ? 0.06F : 1.0F),
                        alpha * (shaderPass ? 0.7F : 0.18F));
                band(consumer, x, y, z, radius, cell * 0.5F, start, arc, golden ? 1.0F : 0.49803922F,
                        golden ? 0.9F : 0.7607843F, golden ? 0.4F : 0.9764706F, alpha * 0.6F);
                band(consumer, x, y, z, radius - cell, cell * 0.5F, start, arc, golden ? 1.0F : 0.72F,
                        golden ? 0.98F : 0.91F, golden ? 0.78F : 1.0F, alpha * 0.9F);
            }
        }
    }

    private void band(VertexConsumer consumer, float x, float y, float z, float radius, float halfWidth, float start,
            float length, float red, float green, float blue, float alpha) {
        float a = PixelFx.stepAlpha(alpha);
        if (a <= 0.0F) {
            return;
        }
        float u = (sprite.getU0() + sprite.getU1()) * 0.5F;
        float v = (sprite.getV0() + sprite.getV1()) * 0.5F;
        // Both windings, as 0.8.0: back-face culling keeps the one facing the camera.
        PixelFx.arcCells(radius, halfWidth, start, length, cell, (cx, cy) -> {
            vertex(consumer, x, y, z, cx, cy, u, v, red, green, blue, a);
            vertex(consumer, x, y, z, cx + cell, cy, u, v, red, green, blue, a);
            vertex(consumer, x, y, z, cx + cell, cy + cell, u, v, red, green, blue, a);
            vertex(consumer, x, y, z, cx, cy + cell, u, v, red, green, blue, a);
            vertex(consumer, x, y, z, cx, cy + cell, u, v, red, green, blue, a);
            vertex(consumer, x, y, z, cx + cell, cy + cell, u, v, red, green, blue, a);
            vertex(consumer, x, y, z, cx + cell, cy, u, v, red, green, blue, a);
            vertex(consumer, x, y, z, cx, cy, u, v, red, green, blue, a);
        });
    }

    private void vertex(VertexConsumer consumer, float x, float y, float z, float px, float py, float u, float v,
            float red, float green, float blue, float alpha) {
        Vector3f q = corner.set(px, py, 0.0F).rotate(frame);
        consumer.addVertex(x + q.x, y + q.y, z + q.z).setUv(u, v).setColor(red, green, blue, alpha).setLight(0xF000F0);
    }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final boolean golden;
        private final boolean exit;

        public Provider(SpriteSet sprites, boolean golden, boolean exit) {
            this.sprites = sprites;
            this.golden = golden;
            this.exit = exit;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                double dx, double dy, double dz) {
            return new GoldenNailRingParticle(level, x, y, z, dx, dy, dz, sprites, golden, exit);
        }
    }
}
