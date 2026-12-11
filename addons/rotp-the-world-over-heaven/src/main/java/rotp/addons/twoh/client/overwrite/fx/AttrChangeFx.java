package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.joml.Vector3f;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.AttributeEditorPayloads.Change;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The growth stage's and the Curios slots' change (overwrite_attribute_change v1): growing up sends green motes up the
 * body with a few sparkles, turning young draws pale green motes in to a smaller ring; a slot gained rings the chest in
 * gold with motes rising, a slot lost closes a grey ring in with a wisp of smoke. A frog and a tadpole become a new
 * body: the effect waits a moment for it to arrive. Vanilla particles only.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class AttrChangeFx {
    /** Ticks a change waits for its body (a new entity after a frog or tadpole change). */
    static final int WAIT = 20;
    static final int RING = 14;

    private static final ParticleOptions GREEN = new DustParticleOptions(new Vector3f(0.45F, 0.85F, 0.35F), 1.0F);
    private static final ParticleOptions PALE_GREEN = new DustParticleOptions(new Vector3f(0.78F, 0.95F, 0.70F), 0.8F);
    private static final ParticleOptions GOLD = new DustParticleOptions(new Vector3f(0.94F, 0.74F, 0.25F), 1.0F);
    private static final ParticleOptions GREY = new DustParticleOptions(new Vector3f(0.55F, 0.55F, 0.60F), 1.0F);

    private record Waiting(int entityId, AttrChange style, int[] left) {}

    private static final List<Waiting> WAITING = new ArrayList<>();

    private AttrChangeFx() {}

    public static void play(Change change) {
        AttrChange style = AttrChange.of(change.kind(), change.before(), change.after());
        if (style != AttrChange.NONE) {
            WAITING.add(new Waiting(change.targetEntityId(), style, new int[] {WAIT}));
            tick();
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!WAITING.isEmpty()) {
            tick();
        }
    }

    private static void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            WAITING.clear();
            return;
        }
        for (Iterator<Waiting> it = WAITING.iterator(); it.hasNext(); ) {
            Waiting w = it.next();
            Entity body = level.getEntity(w.entityId());
            if (body != null) {
                draw(level, body, w.style());
                it.remove();
            }
            else if (--w.left()[0] <= 0) {
                it.remove();
            }
        }
    }

    private static void draw(ClientLevel level, Entity body, AttrChange style) {
        Vec3 feet = body.position();
        double r = Math.max(0.35, body.getBbWidth() * 0.75);
        double h = Math.max(0.4, body.getBbHeight());
        double chest = feet.y + h * 0.6;
        for (int i = 0; i < RING; i++) {
            double a = 2.0 * Math.PI * i / RING;
            double cx = Math.cos(a);
            double cz = Math.sin(a);
            switch (style) {
                case GROW_UP -> level.addParticle(GREEN, feet.x + cx * r, feet.y + 0.1 + (i % 4) * h / 4,
                        feet.z + cz * r, 0.0, 0.08, 0.0);
                case GROW_YOUNG -> level.addParticle(PALE_GREEN, feet.x + cx * r * 1.6, feet.y + h * 0.5,
                        feet.z + cz * r * 1.6, -cx * 0.07, -0.01, -cz * 0.07);
                case SLOT_GAINED -> level.addParticle(GOLD, feet.x + cx * r, chest, feet.z + cz * r, cx * 0.04, 0.05,
                        cz * 0.04);
                case SLOT_LOST -> level.addParticle(GREY, feet.x + cx * r * 1.5, chest, feet.z + cz * r * 1.5,
                        -cx * 0.06, 0.0, -cz * 0.06);
                default -> {}
            }
        }
        if (style == AttrChange.GROW_UP) {
            for (int i = 0; i < 5; i++) {
                level.addParticle(ParticleTypes.HAPPY_VILLAGER, feet.x + (i - 2) * r * 0.4, feet.y + h + 0.1,
                        feet.z, 0.0, 0.02, 0.0);
            }
        }
        else if (style == AttrChange.SLOT_LOST) {
            level.addParticle(ParticleTypes.SMOKE, feet.x, chest, feet.z, 0.0, 0.03, 0.0);
        }
    }
}
