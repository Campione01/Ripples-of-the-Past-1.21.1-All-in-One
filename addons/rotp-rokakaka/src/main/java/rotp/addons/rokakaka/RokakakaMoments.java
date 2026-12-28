package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * The client side of the four canon moments (GAMEPLAY-SUGGESTIONS 2) and the body feedback of suggestion 5: it turns
 * the server's cues and synced stage changes into world-lit particles, local sounds and the timers the HUD reads.
 * Everything here is display only and runs on the render thread.
 */
final class RokakakaMoments {
    private RokakakaMoments() {}

    private static final RandomSource RANDOM = RandomSource.create();

    // client ticks since start; every timer below is a tick of this clock
    static long now;

    static ExchangeFeedback.Lock contactLock = ExchangeFeedback.Lock.NONE;
    static String contactName = "";
    static long contactAt = Long.MIN_VALUE;
    // The eater whose session the contact cue belongs to; -1 when none.
    static int contactSource = -1;
    @Nullable private static ClientLevel shownLevel;

    static long crackAt = Long.MIN_VALUE;
    static long fusionAt = Long.MIN_VALUE;
    static int maskFadeStage;
    static long maskFadeAt = Long.MIN_VALUE;
    private static long offhandAt = Long.MIN_VALUE;

    private static int raisedZone = -1;
    private static long raisedAt = Long.MIN_VALUE;

    private static final Map<Integer, Long> CRUMBLING = new HashMap<>();
    private static final Map<Integer, Walk> WALKS = new HashMap<>();
    private static final List<Pending> PENDING = new ArrayList<>();

    private record Pending(long at, Runnable action) {}

    private static final class Walk {
        double x;
        double z;
        double distance;
        boolean swinging;
    }

    static boolean since(long at, int ticks) {
        return now - at >= 0 && now - at < ticks;
    }

    private static void later(int ticks, Runnable action) {
        PENDING.add(new Pending(now + ticks, action));
    }

    // ------------------------------------------------------------------ cues

    static void cue(ExchangeFeedback.Cue event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var level = mc.level;
        if (player == null || level == null) return;
        var signal = event.signal();
        var source = level.getEntity(signal.sourceId()) instanceof LivingEntity living ? living : null;
        var target = signal.targetId() < 0 ? null
                : level.getEntity(signal.targetId()) instanceof LivingEntity living ? living : null;
        switch (signal.kind()) {
            case RISK -> player.displayClientMessage(
                    ExchangeFeedback.riskText(ExchangeFeedback.Risk.valueOf(signal.detail())), true);
            case CONTACT -> {
                // Name the peer in this client's language when it is loaded here; the server's name otherwise.
                var peer = signal.sourceId() == player.getId() ? target : source;
                contact(player, signal.sourceId(), ExchangeFeedback.Lock.valueOf(signal.detail()),
                        peer != null && !signal.name().isEmpty() ? peer.getName().getString() : signal.name());
            }
            case ORIGINAL -> original(player, target != null ? target : source);
            case TRANSFER, SAP -> transfer(source, target);
            case FUSION -> fusion(player, source, target);
            case OFFHAND -> {
                if (signal.sourceId() == player.getId()) offhandAt = now;
            }
            case REFUSED -> {
                if (signal.sourceId() == player.getId() && player.isUsingItem()
                        && player.getUseItem().getItem() instanceof ExchangeItem) player.stopUsingItem();
            }
        }
    }

    private static void contact(Player player, int source, ExchangeFeedback.Lock lock, String name) {
        if (!Presentation.acceptsContact(player.getId(), contactSource, source, lock == ExchangeFeedback.Lock.NONE)) return;
        boolean lineShown = ExchangeFeedback.contactText(contactLock, contactName, contactSource == player.getId()) != null;
        contactSource = lock == ExchangeFeedback.Lock.NONE ? -1 : source;
        contactLock = lock;
        contactName = name;
        contactAt = now;
        var line = ExchangeFeedback.contactText(lock, name, source == player.getId());
        if (line != null || lineShown) player.displayClientMessage(line != null ? line : Component.empty(), true);
    }

    /** Original fruit or 6251: warm motes as the wounds close, then a crack of stone at the zone that paid. */
    private static void original(Player player, LivingEntity eater) {
        if (eater == null) return;
        burst(eater, RokakakaParticles.HEAL_MOTE.get(), 10, 0.5, 0.03);
        int zone = eater == player && since(raisedAt, 10) ? raisedZone : -1;
        later(3, () -> {
            if (!eater.isAlive() && eater != player) return;
            var point = zone >= 0 ? zonePoint(eater, zone) : eater.position().add(0, eater.getBbHeight() * 0.6, 0);
            bodyFlakes(eater.level(), eater, point, RokakakaParticles.STONE_SHARD.get(), 12 + RANDOM.nextInt(7), 0.12, 0.08);
            sound(point, SoundEvents.STONE_BREAK, 0.9F, 1.25F);
        });
        if (eater == player) {
            crackAt = now;
            // the risk preview still in the action bar was for this exchange, which is paid now
            if (zone >= 0) Minecraft.getInstance().gui.setOverlayMessage(Component.empty(), false);
        }
    }

    /** New fruit or sap: the cleared stone flakes off the eater and flies to the one who takes it on. */
    private static void transfer(LivingEntity from, LivingEntity to) {
        if (from == null || to == null) return;
        Vec3 start = from.position().add(0, from.getBbHeight() * 0.6, 0);
        Vec3 end = to.position().add(0, to.getBbHeight() * 0.6, 0);
        // fly time 14 ticks; lift cancels the flake's own fall over that time
        Vec3 velocity = end.subtract(start).scale(1.0 / 14).add(0, 0.04 * 0.6 * 14 / 2, 0);
        for (int i = 0; i < 14; i++) {
            int delay = i / 3;
            later(delay, () -> {
                Vec3 wanted = start.add((RANDOM.nextDouble() - 0.5) * 0.5, (RANDOM.nextDouble() - 0.5) * 0.6,
                        (RANDOM.nextDouble() - 0.5) * 0.5);
                var mc = Minecraft.getInstance();
                boolean inside = from == mc.player && mc.getCameraEntity() == from
                        && mc.options.getCameraType().isFirstPerson();
                Vec3 at = Presentation.flakeStart(wanted, inside, from.getY(), from.getBbHeight(), RANDOM.nextDouble(),
                        mc.gameRenderer.getMainCamera().getPosition());
                if (at != null) from.level().addParticle(RokakakaParticles.STONE_FLAKE.get(), at.x, at.y, at.z,
                        velocity.x, velocity.y, velocity.z);
            });
        }
        later(14, () -> {
            if (to.isAlive()) {
                bodyFlakes(to.level(), to, to.position().add(0, to.getBbHeight() * 0.55, 0),
                        RokakakaParticles.STONE_SHARD.get(), 8, 0.4, 0.02);
                sound(to.position(), SoundEvents.DEEPSLATE_PLACE, 0.8F, 0.9F);
            }
        });
    }

    /** Wall Eyes: two dust columns rise; the donor cracks over and falls apart in half a second. */
    private static void fusion(Player player, LivingEntity survivor, LivingEntity donor) {
        for (var who : new LivingEntity[] {survivor, donor}) {
            if (who == null) continue;
            Vec3 feet = who.position();
            for (int t = 0; t < 30; t += 2) {
                later(t, () -> {
                    for (int i = 0; i < 2; i++) {
                        who.level().addParticle(RokakakaParticles.FUSION_BURST.get(),
                                feet.x + (RANDOM.nextDouble() - 0.5) * 0.7, feet.y + 0.05,
                                feet.z + (RANDOM.nextDouble() - 0.5) * 0.7, 0, 0.02, 0);
                    }
                });
            }
        }
        if (donor != null) {
            CRUMBLING.put(donor.getId(), now + 10);
            sound(donor.position(), SoundEvents.DEEPSLATE_BREAK, 1.0F, 0.7F);
            for (int t = 0; t < 10; t++) {
                later(t, () -> bodyFlakes(donor.level(), donor,
                        donor.position().add(0, donor.getBbHeight() * RANDOM.nextDouble(), 0),
                        RokakakaParticles.STONE_FLAKE.get(), 3, 0.2, 0.0));
            }
        }
        if (survivor == player) fusionAt = now;
    }

    static boolean crumbling(LivingEntity entity) {
        var until = CRUMBLING.get(entity.getId());
        return until != null && now < until;
    }

    static void stage(ExchangeFeedback.StageChange event) {
        var entity = event.entity();
        var player = Minecraft.getInstance().player;
        boolean self = entity == player;
        if (event.after() > event.before()) {
            if (self) {
                raisedZone = event.zone();
                raisedAt = now;
            }
            return;
        }
        // repair peels stone off zone by zone
        var point = zonePoint(entity, event.zone());
        bodyFlakes(entity.level(), entity, point, RokakakaParticles.STONE_FLAKE.get(), 6, 0.15, 0.06);
        sound(point, SoundEvents.STONE_BREAK, 0.6F, 1.4F);
        if (self && event.zone() == 4) {
            maskFadeStage = event.before();
            maskFadeAt = now;
        }
    }

    // ------------------------------------------------------------------ body feedback (suggestion 5)

    static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null) {
            clear();
            shownLevel = null;
            return;
        }
        if (mc.level != shownLevel) {
            // A dimension change replaces the level between two ticks without a null in between.
            clear();
            shownLevel = mc.level;
        }
        if (mc.isPaused()) return;
        now++;
        // Due actions run from a copy, since an action may schedule more.
        var due = new ArrayList<Pending>();
        PENDING.removeIf(pending -> pending.at() <= now && due.add(pending));
        for (var pending : due) pending.action().run();
        // a world change can leave a backlog behind
        if (PENDING.size() > 512) PENDING.clear();
        CRUMBLING.values().removeIf(until -> until < now);
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        WALKS.keySet().removeIf(id -> !(mc.level.getEntity(id) instanceof Player));
        for (Player player : mc.level.players()) {
            if (player.isSpectator() || player.distanceToSqr(camera) > 48 * 48) continue;
            var state = RokakakaState.peek(player);
            if (state == null) continue;
            feedback(mc.level, player, state);
        }
    }

    /** Leaving a world drops every queued effect and timer, so nothing from it plays in the next one. */
    static void clear() {
        PENDING.clear();
        CRUMBLING.clear();
        WALKS.clear();
        contactLock = ExchangeFeedback.Lock.NONE;
        contactName = "";
        contactSource = -1;
        contactAt = crackAt = fusionAt = maskFadeAt = Long.MIN_VALUE;
        offhandAt = raisedAt = Long.MIN_VALUE;
        raisedZone = -1;
    }

    private static void feedback(ClientLevel level, Player player, RokakakaState state) {
        var walk = WALKS.computeIfAbsent(player.getId(), id -> {
            var created = new Walk();
            created.x = player.getX();
            created.z = player.getZ();
            return created;
        });
        double step = Math.sqrt(Mth.square(player.getX() - walk.x) + Mth.square(player.getZ() - walk.z));
        walk.x = player.getX();
        walk.z = player.getZ();
        if (state.effective(2) == 2 || state.effective(3) == 2) {
            if (player.onGround() && step > 0.01 && step < 1.0) {
                walk.distance += step;
                if (walk.distance >= 1.6) {
                    walk.distance = 0;
                    sound(player.position(), SoundEvents.DEEPSLATE_STEP, 0.55F, 0.65F);
                    if (RANDOM.nextInt(3) == 0) {
                        level.addParticle(RokakakaParticles.STONE_FLAKE.get(), player.getX(), player.getY() + 0.1,
                                player.getZ(), 0, 0.02, 0);
                    }
                }
            }
        }
        boolean swingStart = player.swinging && !walk.swinging && player.swingingArm == InteractionHand.MAIN_HAND;
        walk.swinging = player.swinging;
        if (swingStart && state.effective(Presentation.mainArmZone(player)) == 2) {
            sound(zonePoint(player, Presentation.mainArmZone(player)), SoundEvents.STONE_HIT, 0.7F, 0.6F);
        }
        for (int zone = 0; zone < 7; zone++) {
            if (state.effective(zone) == 2 && RANDOM.nextInt(160) == 0) {
                bodyFlakes(level, player, zonePoint(player, zone), RokakakaParticles.STONE_FLAKE.get(), 1, 0.1, 0.0);
            }
        }
        int disease = state.diseaseStage();
        if (disease >= 4 && RANDOM.nextInt(4) == 0 || disease == 3 && RANDOM.nextInt(40) == 0) {
            var point = player.position().add(0, player.getBbHeight() * (0.5 + 0.45 * RANDOM.nextDouble()), 0);
            bodyFlakes(level, player, point, RokakakaParticles.DISEASE_FLAKE.get(), 1, 0.25, 0.0);
        }
        // The server's stage four shards skip the sufferer; his own view gets them from here (Penalties.shards).
        if (disease >= 4 && player == Minecraft.getInstance().player && now % 20 == 0) {
            bodyFlakes(level, player, player.position().add(0, player.getBbHeight() * 0.5, 0),
                    RokakakaParticles.STONE_SHARD.get(), 3, 0.25, 0.06);
        }
    }

    /** A blocked off hand trembles for 4 ticks in first person (the server cue also plays the stone clink). */
    static void hand(RenderHandEvent event) {
        var mc = Minecraft.getInstance();
        if (event.getHand() != InteractionHand.OFF_HAND || !since(offhandAt, 4)) return;
        if (mc.player == null || mc.getCameraEntity() != mc.player) return;
        float t = (now - offhandAt) + event.getPartialTick();
        float amount = 0.025F * (1.0F - t / 4.0F);
        event.getPoseStack().translate(Mth.sin(t * 4.2F) * amount, Mth.cos(t * 5.1F) * amount * 0.5F, 0);
        event.getPoseStack().mulPose(Axis.ZP.rotationDegrees(Mth.sin(t * 3.7F) * 2.0F * (1.0F - t / 4.0F)));
    }

    // ------------------------------------------------------------------ helpers

    /** Where a zone sits on a standing body, in world space (left is the entity's own left). */
    static Vec3 zonePoint(LivingEntity entity, int zone) {
        double height = entity.getBbHeight();
        double side = switch (zone) {
            case 0 -> 0.36;
            case 1 -> -0.36;
            case 2 -> 0.12;
            case 3 -> -0.12;
            default -> 0;
        };
        double up = switch (zone) {
            case 0, 1 -> 0.62;
            case 2, 3 -> 0.2;
            case 4 -> 0.88;
            case 6 -> 0.66;
            default -> 0.58;
        };
        float yaw = entity.yBodyRot * Mth.DEG_TO_RAD;
        return entity.position().add(Mth.cos(yaw) * side, height * up, Mth.sin(yaw) * side);
    }

    private static void spray(Level level, Vec3 at, ParticleOptions particle, int count, double spread,
                              double speed) {
        for (int i = 0; i < count; i++) {
            level.addParticle(particle, at.x + (RANDOM.nextDouble() - 0.5) * spread * 2,
                    at.y + (RANDOM.nextDouble() - 0.5) * spread * 2, at.z + (RANDOM.nextDouble() - 0.5) * spread * 2,
                    RANDOM.nextGaussian() * speed, Math.abs(RANDOM.nextGaussian()) * speed + speed,
                    RANDOM.nextGaussian() * speed);
        }
    }

    /** Flakes off a body's own stone; the local player in first person gets them below the view (Presentation). */
    private static void bodyFlakes(Level level, LivingEntity body, Vec3 at, ParticleOptions particle, int count,
                                   double spread, double speed) {
        var mc = Minecraft.getInstance();
        if (body != mc.player || mc.getCameraEntity() != body || !mc.options.getCameraType().isFirstPerson()) {
            spray(level, at, particle, count, spread, speed);
            return;
        }
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        for (int i = 0; i < count; i++) {
            Vec3 wanted = at.add((RANDOM.nextDouble() - 0.5) * spread * 2, (RANDOM.nextDouble() - 0.5) * spread * 2,
                    (RANDOM.nextDouble() - 0.5) * spread * 2);
            Vec3 start = Presentation.flakeStart(wanted, true, body.getY(), body.getBbHeight(), RANDOM.nextDouble(),
                    camera);
            if (start != null) {
                level.addParticle(particle, start.x, start.y, start.z, RANDOM.nextGaussian() * speed,
                        Math.abs(RANDOM.nextGaussian()) * speed + speed, RANDOM.nextGaussian() * speed);
            }
        }
    }

    private static void burst(LivingEntity entity, ParticleOptions particle, int count, double spread, double speed) {
        spray(entity.level(), entity.position().add(0, entity.getBbHeight() * 0.55, 0), particle, count, spread, speed);
    }

    private static void sound(Vec3 at, SoundEvent sound, float volume, float pitch) {
        var level = Minecraft.getInstance().level;
        if (level != null) level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch, false);
    }
}
