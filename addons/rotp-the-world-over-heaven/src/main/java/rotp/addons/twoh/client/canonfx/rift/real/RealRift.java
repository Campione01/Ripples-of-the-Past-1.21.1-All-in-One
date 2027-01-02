package rotp.addons.twoh.client.canonfx.rift.real;

import static org.lwjgl.opengl.GL33C.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;
import rotp.addons.twoh.client.canonfx.real.RealFxView;
import rotp.addons.twoh.client.canonfx.rift.RiftAtlas;
import rotp.addons.twoh.client.canonfx.rift.RiftFx;
import rotp.addons.twoh.client.canonfx.rift.RiftQuads;
import rotp.addons.twoh.client.realm.HeavenRealm;

/**
 * The realistic version of the rifts (CANON-FX.md 12.4.7): smooth openings from the atlas's distance field with their
 * walls, the realm inside, a glowing rim, light on the ground and shimmering air round them, and the motes as soft
 * glowing points. The classic state decides what is drawn and how open (RiftFx.frame(), RiftQuads, RiftFx.motes); with
 * no shader pack the openings are drawn in the world at AFTER_BLOCK_ENTITIES with the depth test, under a pack the
 * classic baked opening still goes through the pack and the realistic one is drawn after its final image where depth
 * copy B shows it in front.
 */
@OnlyIn(Dist.CLIENT)
public final class RealRift implements RealFxItem {
    public static final RealRift INSTANCE = new RealRift();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final float MOTE_INTENSITY = 3.2F;
    private static final float EDGE_MOTE_INTENSITY = 3.0F;

    private final RealRiftDraw draw = new RealRiftDraw();
    private float[] maxima;
    private int sdf;
    private boolean sdfFailed;

    private RealRift() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.RIFT;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return !RiftFx.frame().isEmpty() || RiftFx.zones() > 0;
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealRiftDraw.SPEC);
    }

    @Override
    public boolean drawsOpaque() {
        return !RealFx.underPack() && sdf != 0 && draw.ready() && !RiftFx.frame().isEmpty();
    }

    /** No shader pack: the openings in the world, with the depth (GL objects are made in {@link #collect}). */
    @Override
    public void opaque(RealFxView view, ClientLevel level, float now) {
        Vec3 camera = new Vec3(view.camX(), view.camY(), view.camZ());
        RealRiftDraw.Textures tx = textures(false);
        if (tx == null) {
            return;
        }
        draw.fill(elements(camera, now), maxima);
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
        draw.drawInWorld(view, tx, heaven(camera, now));
    }

    @Override
    public void collect(RealFxFrame frame) {
        if (!prepare()) {
            return;
        }
        Vec3 camera = frame.camera();
        draw.fill(elements(camera, frame.now()), maxima);
        RealRiftDraw.Textures tx = textures(true);
        if (tx != null) {
            draw.addTo(frame.batch(), frame.underPack(), tx, heaven(camera, frame.now()));
        }
        motes(frame);
    }

    /** The distance field and the instances' GL objects, made once (after the frame, never in its middle). */
    private boolean prepare() {
        if (sdfFailed) {
            return false;
        }
        if (sdf == 0) {
            long t0 = System.nanoTime();
            try {
                RealRiftSdf.Field field = RealRiftSdf.bake(maskAlpha());
                maxima = field.maxima();
                sdf = RealRiftDraw.upload(field);
                LOGGER.info("Canon FX realistic rifts: distance field made in {} ms", (System.nanoTime() - t0) / 1000000);
            } catch (IOException | RuntimeException e) {
                sdfFailed = true;
                LOGGER.warn("Canon FX realistic rifts: no distance field; the openings are not drawn.", e);
                return false;
            }
        }
        if (!draw.ready()) {
            draw.prime();
        }
        return true;
    }

    private static int[] maskAlpha() throws IOException {
        ResourceLocation id = TheWorldOverHeavenAddon.id(RiftAtlas.MASK_PATH);
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(id); NativeImage img = NativeImage.read(in)) {
            int[] out = new int[RiftAtlas.SIZE * RiftAtlas.SIZE];
            for (int y = 0; y < RiftAtlas.SIZE; y++) {
                for (int x = 0; x < RiftAtlas.SIZE; x++) {
                    out[y * RiftAtlas.SIZE + x] = (img.getPixelRGBA(x, y) >>> 24) & 255;
                }
            }
            return out;
        }
    }

    /** The frame's elements as the GPU takes them: each one's classic quad. */
    private static List<RealRiftDraw.Element> elements(Vec3 camera, float now) {
        List<RealRiftDraw.Element> out = new ArrayList<>();
        for (RiftFx.Drawn d : RiftFx.frame()) {
            float[] q = RiftQuads.corners(d, camera, now);
            // corners 0, 1, 3 carry the sprite's (0, 0), (0, 1) and (1, 0)
            float[] c0 = {q[0], q[1], q[2]};
            float[] u = {q[15] - q[0], q[16] - q[1], q[17] - q[2]};
            float[] v = {q[5] - q[0], q[6] - q[1], q[7] - q[2]};
            out.add(new RealRiftDraw.Element(d.element().kind(), c0, u, v, d.element().sprite(), Math.min(1.0F, d.open()),
                    Math.min(1.0F, d.strength())));
        }
        return out;
    }

    /** The realm's three pictures (looked up only after the frame: a first lookup loads) and the field. */
    private RealRiftDraw.Textures textures(boolean mayLoad) {
        var tm = Minecraft.getInstance().getTextureManager();
        if (!mayLoad && (tm.getTexture(HeavenRealm.SKY_CUBE, null) == null || tm.getTexture(HeavenRealm.GALAXY, null) == null
                || tm.getTexture(HeavenRealm.GALAXY_WASH, null) == null)) {
            return null;
        }
        return new RealRiftDraw.Textures(tm.getTexture(HeavenRealm.SKY_CUBE).getId(), tm.getTexture(HeavenRealm.GALAXY).getId(),
                tm.getTexture(HeavenRealm.GALAXY_WASH).getId(), sdf);
    }

    /** The background as the classic rift pass places it (RiftPass.draw). */
    private static RealRiftDraw.Heaven heaven(Vec3 camera, float now) {
        Vec3 origin = HeavenRealm.origin(camera);
        float camY = (float) (camera.y - origin.y);
        return new RealRiftDraw.Heaven((float) (camera.x - origin.x), camY, (float) (camera.z - origin.z),
                camY - RealRiftDraw.FLOOR_BELOW, (now % 72000.0F) / 20.0F);
    }

    /** The classic motes, as soft glowing points (white, pale violet, gold), swaying a little. */
    private static void motes(RealFxFrame frame) {
        for (RiftFx.Mote m : RiftFx.motes(frame.level(), frame.camera(), frame.now())) {
            float left = 1.0F - m.age() / m.life();
            float[] rgb = unit(m.rgb());
            double x = m.x();
            if (!m.edge()) {
                x += (RealFxTables.fbm(m.x(), m.age() * 0.05, m.z(), 3) - 0.5) * 0.3;
            }
            float intensity = m.edge() ? EDGE_MOTE_INTENSITY * left : MOTE_INTENSITY * left * m.open();
            frame.glow(new Vec3(x, m.y(), m.z()), m.big() ? 0.03F : 0.02F, rgb, intensity);
        }
    }

    /** A colour as linear light, its largest channel 1. */
    static float[] unit(int rgb) {
        float[] c = new float[3];
        float max = 0.0F;
        for (int i = 0; i < 3; i++) {
            c[i] = (float) Math.pow(((rgb >> (16 - 8 * i)) & 255) / 255.0, 2.2);
            max = Math.max(max, c[i]);
        }
        for (int i = 0; i < 3; i++) {
            c[i] /= max;
        }
        return c;
    }

    @Override
    public void close() {
        draw.close();
        if (sdf != 0) {
            glDeleteTextures(sdf);
            sdf = 0;
        }
        sdfFailed = false;
    }
}
