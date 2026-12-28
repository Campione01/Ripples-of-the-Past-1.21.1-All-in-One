package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.vision.MotionSight;
import rotp.addons.scarymonsters.vision.MotionVisionRules;
import rotp.core.api.entity.PlayerForms;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The full Dinosaur Form's sight for the local player (MotionVisionRules): once a client tick it samples every living
 * thing around him, players too, and keeps the ids of the still ones, which the entity render dispatcher then skips
 * (mixin.MotionVisionRenderMixin), and the moving ones a sight line reaches, which the level renderer then draws as
 * glowing, in the theme's colour (mixin.client.MotionVisionGlowMixin): their line is the game's own.
 * It holds nothing and changes nothing while the form is off.
 */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
public final class MotionVisionClient {
    private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();
    private static final IntOpenHashSet HIDDEN = new IntOpenHashSet();
    private static final ReferenceOpenHashSet<LivingEntity> OUTLINED = new ReferenceOpenHashSet<>();
    private static boolean active;
    private static long tick;
    @Nullable
    private static ClientLevel trackedLevel;

    private MotionVisionClient() {}

    /** Whether the entity is a still creature the local player cannot see. */
    public static boolean hides(Entity entity) {
        return active && HIDDEN.contains(entity.getId());
    }

    /** Whether the entity is a moving creature the local player sees outlined. */
    public static boolean outlines(Entity entity) {
        return OUTLINED.contains(entity);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null || PlayerForms.form(player)
                    .filter(form -> form.source().equals(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE)).isEmpty()) {
            reset();
            return;
        }
        if (level != trackedLevel) {
            reset();
            trackedLevel = level;
        }
        active = true;
        // Paused, nothing moves; the creatures keep the sight they had.
        if (minecraft.isPaused()) return;
        tick++;
        update(minecraft, level, player);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    private static void reset() {
        active = false;
        trackedLevel = null;
        TRACKS.clear();
        HIDDEN.clear();
        OUTLINED.clear();
    }

    private static void update(Minecraft minecraft, ClientLevel level, LocalPlayer player) {
        HIDDEN.clear();
        OUTLINED.clear();
        Vec3 eyes = player.getEyePosition();
        double trackRangeSqr = MotionVisionRules.TRACK_RANGE * MotionVisionRules.TRACK_RANGE;
        double outlineRangeSqr = MotionVisionRules.OUTLINE_RANGE * MotionVisionRules.OUTLINE_RANGE;
        List<LivingEntity> candidates = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !isSubject(minecraft, player, living)
                    || living.distanceToSqr(player) > trackRangeSqr) {
                continue;
            }
            Track track = TRACKS.get(living.getId());
            if (track == null || track.entity != living) {
                track = new Track(living);
                TRACKS.put(living.getId(), track);
            }
            else {
                track.sample(tick);
            }
            track.generation = tick;
            if (!MotionVisionRules.seen(tick, track.lastMotion)) {
                HIDDEN.add(living.getId());
            }
            else if (!living.isInvisibleTo(player) && living.distanceToSqr(eyes) <= outlineRangeSqr) {
                candidates.add(living);
            }
        }
        TRACKS.values().removeIf(track -> track.generation != tick);
        candidates.sort(Comparator.comparingDouble(living -> living.distanceToSqr(eyes)));
        for (LivingEntity living : candidates) {
            if (OUTLINED.size() >= MotionVisionRules.MAX_OUTLINED) break;
            if (MotionVisionRules.outlined(true, living.distanceToSqr(eyes),
                    MotionSight.unobstructed(level, eyes, living, player))) {
                OUTLINED.add(living);
            }
        }
    }

    // The creatures the sight rules apply to: not the player himself, what he rides or carries, armour stands or Stands
    // (the core decides who sees a Stand), spectators, nor his own dinosaurs (the creator's view).
    private static boolean isSubject(Minecraft minecraft, LocalPlayer player, LivingEntity living) {
        return living != player && living != minecraft.getCameraEntity() && !living.isSpectator()
                && !(living instanceof ArmorStand) && !(living instanceof StandEntity)
                && living.getVehicle() != player && player.getVehicle() != living
                && !(living instanceof ScaryDinosaurEntity dinosaur
                        && MotionVisionRules.ownDinosaur(player.getUUID(), dinosaur.getSyncedOwner()));
    }

    private static final class Track {
        private final LivingEntity entity;
        private double x;
        private double y;
        private double z;
        private float headYaw;
        private float pitch;
        private float bodyYaw;
        private long lastMotion = MotionVisionRules.NEVER;
        private long generation;

        private Track(LivingEntity entity) {
            this.entity = entity;
            remember();
        }

        private void sample(long now) {
            if (MotionVisionRules.moved(entity.getX() - x, entity.getY() - y, entity.getZ() - z,
                    MotionVisionRules.angleDelta(headYaw, entity.getYHeadRot()),
                    MotionVisionRules.angleDelta(pitch, entity.getXRot()),
                    MotionVisionRules.angleDelta(bodyYaw, entity.yBodyRot),
                    entity.swinging)) {
                lastMotion = now;
            }
            remember();
        }

        private void remember() {
            x = entity.getX();
            y = entity.getY();
            z = entity.getZ();
            headYaw = entity.getYHeadRot();
            pitch = entity.getXRot();
            bodyYaw = entity.yBodyRot;
        }
    }
}
