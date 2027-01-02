package rotp.addons.kingcrimson.client.epitaph;

import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.client.KingCrimsonAfterimageHalo;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;
import rotp.core.util.mod.LogOnce;

/**
 * The halo of Time Erase's afterimages around the phantoms that stand in the world (KingCrimsonAfterimageHalo draws it; a clip
 * lays its own, EpitaphClipOverlay). Around those the game drew in this frame, so that what is culled or too far has none, and
 * not around one the blocks hide: an erase has no ground left to hide anything, here the light would show it through the hill.
 */
@OnlyIn(Dist.CLIENT)
public final class EpitaphPhantomHalo {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The phantoms drawn since the last halo, each with its rule for the faces over the camera. */
    private static final Reference2ObjectMap<Entity, PhantomLook.Near> DRAWN = new Reference2ObjectLinkedOpenHashMap<>();
    /** Those the blocks hide from the camera, as of the last client tick. */
    private static final IntSet HIDDEN = new IntOpenHashSet();

    private EpitaphPhantomHalo() {}

    /** From the renderer of the phantoms: this one was drawn. */
    static void drawn(Entity puppet, PhantomLook.Near near) {
        DRAWN.put(puppet, near);
    }

    /** Once a client tick, while phantoms with a halo stand in the world: the rays from the camera to each. */
    static void tick(EpitaphPhantomWorld world) {
        HIDDEN.clear();
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for (Entity puppet : world.puppets()) {
            if (!EpitaphClipView.seen(world.level(), eye, puppet.getBoundingBox())) {
                HIDDEN.add(puppet.getId());
            }
        }
    }

    /** Adds the phantoms of this frame to what the halo lies around, seen from this eye; asked once a frame. */
    public static void addTo(List<KingCrimsonAfterimageHalo.Body> bodies, Vec3 eye, float partialTick) {
        if (DRAWN.isEmpty()) {
            return;
        }
        PhantomLook look = EpitaphClientSession.look();
        // as EpitaphPhantomRenderer draws them
        float part = EpitaphClientSession.isResting() ? 1.0F : partialTick;
        for (var one : DRAWN.reference2ObjectEntrySet()) {
            Entity puppet = one.getKey();
            // the faces over the camera would fill the view with light
            PhantomLook.Near near = one.getValue() == PhantomLook.Near.KEEP ? PhantomLook.Near.KEEP : PhantomLook.Near.DROP;
            if (look.hasHalo() && !HIDDEN.contains(puppet.getId()) && EpitaphClientSession.isPuppet(puppet)) {
                bodies.add(source -> draw(look, eye, puppet, part, source, near));
            }
        }
        DRAWN.clear();
    }

    // Inside the flag, as the phantom itself is drawn. One whose renderer throws is left out, the halo of the others stays.
    private static void draw(PhantomLook look, Vec3 eye, Entity puppet, float partialTick, MultiBufferSource source,
            PhantomLook.Near near) {
        boolean active = PhantomContext.active;
        PhantomContext.active = true;
        try {
            look.drawFrom(eye, puppet, partialTick, source, near);
        }
        catch (RuntimeException failure) {
            LogOnce.warn(LOGGER, puppet.getType(), "Epitaph[client-halo] the phantom of a {} could not be drawn for its halo",
                    puppet.getType().toShortString(), failure);
        }
        finally {
            PhantomContext.active = active;
        }
    }

    /** The prediction is over. */
    static void clear() {
        DRAWN.clear();
        HIDDEN.clear();
    }
}
