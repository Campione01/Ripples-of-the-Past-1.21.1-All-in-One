package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The revive (frontend brief 8, gate sheet 04), 24 ticks beside the caster: a gold ring at the feet and a gold shaft
 * at once; from tick 3 to 12 the body builds from the feet up under a rising line of gold-white squares; at tick 12 it
 * flashes white and a ring runs out to 3 blocks, strong enough to read as a return from death; from tick 14 the drops
 * that still lie where it died fly back to it along arcs, when the payload names them.
 * The payload names the dead record, not the new body: the body is the living entity that joins the level within
 * 8 blocks of the caster in the second after the release.
 */
final class ReviveFx {
    private static final int MATCH_TICKS = 20;
    private static final double MATCH_RANGE = 8.0;

    private static final class Revive {
        final int casterId;
        final long start;
        final List<Vec3> drops;
        final int seed;
        @Nullable LivingEntity body;
        Vec3 at;

        Revive(int casterId, long start, List<Vec3> drops, Vec3 at) {
            this.casterId = casterId;
            this.start = start;
            this.drops = drops;
            this.at = at;
            this.seed = casterId * 17 + (int) start;
        }
    }

    private record Joined(LivingEntity entity, long at) {}

    private final List<Revive> active = new ArrayList<>();
    private final Deque<Joined> recent = new ArrayDeque<>();

    void start(int casterId, int[] dropIds, long now) {
        Minecraft mc = Minecraft.getInstance();
        Entity caster = mc.level != null ? mc.level.getEntity(casterId) : null;
        if (caster == null) {
            return;
        }
        // until the body joins, the light stands in front of the caster
        Vec3 look = caster.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        Vec3 at = caster.position().add(flat.lengthSqr() > 1e-6 ? flat.normalize().scale(1.5) : new Vec3(1.5, 0, 0));
        List<Vec3> drops = new ArrayList<>();
        for (int id : dropIds) {
            Entity drop = mc.level.getEntity(id);
            if (drop != null) {
                drops.add(drop.position());
            }
        }
        Revive r = new Revive(casterId, now, drops, at);
        active.add(r);
        // the body may have joined just before the release reached us
        for (Joined j : recent) {
            if (now - j.at() <= 6 && claim(r, j.entity())) {
                break;
            }
        }
    }

    /** A living entity joined the client level: the body of a revive still waiting for one. */
    void joined(Entity e, long now) {
        if (!(e instanceof LivingEntity living) || e instanceof StandEntity || e instanceof Player) {
            return;
        }
        recent.addLast(new Joined(living, now));
        while (recent.size() > 64) {
            recent.removeFirst();
        }
        for (Revive r : active) {
            if (r.body == null && now - r.start <= MATCH_TICKS && claim(r, living)) {
                return;
            }
        }
    }

    private boolean claim(Revive r, LivingEntity e) {
        Minecraft mc = Minecraft.getInstance();
        Entity caster = mc.level != null ? mc.level.getEntity(r.casterId) : null;
        if (caster == null || e.isRemoved() || e.distanceTo(caster) > MATCH_RANGE) {
            return false;
        }
        // no name test: the record's name is the server's wording and the client names the body in its own language;
        // nothing else joins this close to a player within a second (natural spawns keep 24 blocks away)
        for (Revive other : active) {
            if (other.body == e) {
                return false;
            }
        }
        r.body = e;
        r.at = e.position();
        BodyPass.build(e.getId(), r.start, e.getY(), e.getBbHeight());
        return true;
    }

    void tick(long now) {
        active.removeIf(r -> now - r.start > FxMath.REVIVE_TICKS + 2 || now < r.start - 40);
        recent.removeIf(j -> now - j.at() > 10);
    }

    void clear() {
        active.clear();
        recent.clear();
    }

    void render(FxBatch b, long now, float partialTick) {
        for (Revive r : active) {
            float age = now - r.start + partialTick;
            if (age < 0) {
                continue;
            }
            LivingEntity body = r.body != null && !r.body.isRemoved() ? r.body : null;
            Vec3 feet = body != null ? FxShapes.feet(body, partialTick) : r.at;
            float height = body != null ? body.getBbHeight() : 1.8F;
            float width = body != null ? body.getBbWidth() : 0.6F;
            float fade = age < 14 ? 1F : FxMath.clamp01(1 - (age - 14) / 10F);
            boolean inside = body != null && FxShapes.viewerInside(body);
            if (!inside) {
                FxShapes.goldColumn(b, feet, 0.7F, Math.max(3.2F, height * 1.7F), 0.8F * fade,
                        body != null && age > FxMath.REVIVE_FLASH_AT ? width * 0.5F + 0.06F : 0F);
            }
            for (int i = 0; i < 24 && b.room(); i++) {
                float ph = (float) ((age / 14.0 + FxMath.hash(r.seed, i, 50)) % 1.0);
                double a = FxMath.hash(r.seed, i, 51) * Math.PI * 2;
                double rad = 0.3 + 0.5 * FxMath.hash(r.seed, i, 52);
                b.square(feet.x + Math.cos(a) * rad, feet.y + 0.1 + ph * 2.8, feet.z + Math.sin(a) * rad,
                        1.5F * FxMath.PX, i % 3 == 0 ? FxShapes.GOLD : FxShapes.WARM, fade * (1 - ph * 0.5F));
            }
            Vec3 ground = feet.add(0, 0.02, 0);
            FxShapes.ring(b, ground, 0.75F, 1.5F * FxMath.PX, FxShapes.GOLD, FxMath.clamp01(age / 3F) * fade, null,
                    FxShapes.WHITE, 3);
            if (body != null && age >= FxMath.REVIVE_BUILD_FROM && age < FxMath.REVIVE_FLASH_AT) {
                double top = FxMath.reviveBuildTop(age, feet.y, height);
                float radius = Math.max(0.35F, width * 0.75F);
                FxShapes.ring(b, new Vec3(feet.x, top, feet.z), radius, 1.5F * FxMath.PX,
                        FxBatch.mix(FxShapes.GOLD, FxShapes.WHITE, 0.5F), 1F, null, FxShapes.WHITE, 2);
            }
            if (age >= FxMath.REVIVE_FLASH_AT) {
                float since = age - FxMath.REVIVE_FLASH_AT;
                FxShapes.ring(b, ground, 0.8F + 2.2F * FxMath.easeOut(since / 8F), 2 * FxMath.PX, FxShapes.GOLD,
                        FxMath.clamp01(1 - since / 10F), null, FxShapes.WHITE, 2);
            }
            if (age >= FxMath.REVIVE_DROPS_FROM && !r.drops.isEmpty()) {
                Vec3 end = feet.add(0, height * 0.55, 0);
                float k = FxMath.clamp01((age - FxMath.REVIVE_DROPS_FROM) / 8F);
                for (Vec3 start : r.drops) {
                    for (int tail = 0; tail < 5; tail++) {
                        float kk = Math.max(0, k - tail * 0.04F);
                        if (kk >= 1) {
                            continue;
                        }
                        Vec3 p = start.lerp(end, kk).add(0, 1.6 * Math.sin(Math.PI * kk), 0);
                        b.square(p.x, p.y, p.z, FxMath.PX * (2 - tail * 0.3F), FxShapes.GOLD, 0.8F - tail * 0.15F);
                    }
                }
            }
        }
    }
}
