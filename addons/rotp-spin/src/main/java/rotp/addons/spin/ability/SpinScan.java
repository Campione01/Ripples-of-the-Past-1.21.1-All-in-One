package rotp.addons.spin.ability;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.DoublePredicate;
import javax.annotation.Nullable;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.ability.SpinTechniques.BallTechnique;
import rotp.addons.spin.config.SpinConfig;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entityglow.EntityGlowChannel;
import rotp.core.util.mod.LogOnce;

public final class SpinScan {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String D4C_ID = "rotp_d4c";
    private static final ResourceLocation RIGHT_EYE = ResourceLocation.fromNamespaceAndPath(D4C_ID, "saint_corpse_right_eye");
    private static final int SCAN_RADIUS = 24;
    private static final int VIBRATION_RADIUS = 12;
    private static final int PULSE_TICKS = 100;
    private static final int WEAK_POINT_TICKS = 200;
    private static final double WEAK_POINT_MULTIPLIER = 1.5;
    private static final int UPDATE_TICKS = 5;
    private static final int MAX_TARGETS = 4096;
    private static final OptionalInt SCAN_COLOR = OptionalInt.of(0xE8A44D);
    private static final Map<ServerPlayer, ScanView> VIEWS = new WeakHashMap<>();
    private static final Set<LivingEntity> CLIENT_MARKS = Collections.newSetFromMap(new WeakHashMap<>());

    private SpinScan() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(SpinScan::registerPayloads);
        NeoForge.EVENT_BUS.addListener(SpinScan::tickViewer);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event ->
                VIEWS.values().removeIf(view -> view.level.getServer() == event.getServer()));
    }

    public static boolean hasRightEye(LivingEntity user) {
        if (!ModList.get().isLoaded(D4C_ID)) return false;
        Method method = D4CApi.HAS_PART;
        if (method == null) return false;
        try {
            return Boolean.TRUE.equals(method.invoke(null, user, RIGHT_EYE));
        } catch (ReflectiveOperationException | LinkageError ex) {
            LogOnce.warn(LOGGER, null, "D4C did not answer whether the right eye is worn; its scan bonus is off", ex);
            return false;
        }
    }

    public static boolean hasStandaloneVibrationSense() {
        return !ModList.get().isLoaded(D4C_ID) || !SpinConfig.CANON_SCAN_REQUIRES_RIGHT_EYE.get();
    }

    private static final class D4CApi {
        private static final Method HAS_PART = findPartPredicate();

        @Nullable
        private static Method findPartPredicate() {
            try {
                return Class.forName("rotp.addons.d4c.D4CSaintCorpse").getMethod("hasPart",
                        LivingEntity.class, ResourceLocation.class);
            } catch (ReflectiveOperationException | LinkageError ex) {
                LOGGER.warn("D4C is loaded but D4CSaintCorpse.hasPart is missing; the right eye's scan bonus is off", ex);
                return null;
            }
        }
    }

    public static void sweep(ServerPlayer viewer, Vec3 from, Vec3 to, Set<UUID> scanned) {
        ScanView view = view(viewer);
        long now = view.level.getGameTime();
        reveal(viewer, view, from, to, scanned, now + PULSE_TICKS);
        if (now >= view.nextUpdate) show(viewer, view);
    }

    public static void impact(ServerPlayer viewer, BallTechnique technique, Vec3 from, Vec3 hit, Set<UUID> scanned) {
        if (!viewer.isAlive() || viewer.isSpectator() || !technique.isAvailable(viewer)) return;
        ScanView view = view(viewer);
        long until = view.level.getGameTime() + PULSE_TICKS;
        view.impact = new Impact(hit, technique, until, scanned);
        if (technique == BallTechnique.SCAN) {
            reveal(viewer, view, from, hit, scanned, until);
        } else if (!BallTechnique.SCAN.isAvailable(viewer)) {
            view.contacts.clear();
        }
        show(viewer, view);
    }

    private static ScanView view(ServerPlayer viewer) {
        ScanView view = VIEWS.get(viewer);
        if (view == null || view.level != viewer.serverLevel()) {
            view = new ScanView(viewer.serverLevel());
            VIEWS.put(viewer, view);
        }
        return view;
    }

    private static void reveal(ServerPlayer viewer, ScanView view, Vec3 from, Vec3 to, Set<UUID> scanned,
            long visibleUntil) {
        long weakUntil = view.level.getGameTime() + WEAK_POINT_TICKS;
        for (LivingEntity target : targets(viewer, view.level, from, to, SCAN_RADIUS)) {
            UUID id = target.getUUID();
            Contact previous = view.contacts.get(id);
            long outline = previous == null ? visibleUntil : Math.max(visibleUntil, previous.visibleUntil);
            long bonus = scanned.add(id) ? weakUntil : previous == null ? 0 : previous.weakUntil;
            view.contacts.put(id, new Contact(outline, bonus));
        }
    }

    public static boolean isMarked(ServerPlayer viewer, LivingEntity target) {
        ScanView view = VIEWS.get(viewer);
        if (view == null || view.level != viewer.level() || view.level != target.level()) return false;
        Contact contact = view.contacts.get(target.getUUID());
        return contact != null && contact.visibleUntil > view.level.getGameTime() && BallTechnique.SCAN.isAvailable(viewer);
    }

    public static boolean hitWithWeakPoint(ServerPlayer user, LivingEntity target, float damage, DoublePredicate hit) {
        if (damage <= 0) return hit.test(damage);
        ScanView view = VIEWS.get(user);
        if (view == null || view.level != target.level() || view.level != user.level()) return hit.test(damage);
        UUID id = target.getUUID();
        Contact contact = view.contacts.get(id);
        if (contact == null || contact.weakUntil <= view.level.getGameTime()) return hit.test(damage);
        if (!user.isAlive() || user.isSpectator() || !BallTechnique.SCAN.isAvailable(user)) {
            view.contacts.clear();
            return hit.test(damage);
        }
        Contact spent = new Contact(contact.visibleUntil, 0);
        view.contacts.put(id, spent);
        boolean hurt = hit.test(damage * WEAK_POINT_MULTIPLIER);
        if (!hurt) view.contacts.replace(id, spent, contact);
        return hurt;
    }

    private static List<LivingEntity> targets(ServerPlayer viewer, ServerLevel level, Vec3 from, Vec3 to, int radius) {
        Vec3 travel = to.subtract(from);
        double lengthSq = travel.lengthSqr();
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(radius),
                target -> target.isAlive() && target != viewer && !target.isSpectator() && !(target instanceof ArmorStand)
                        && (!(target instanceof StandEntity stand) || stand.getUser() != viewer)
                        && distanceToPath(target.getBoundingBox().getCenter(), from, travel, lengthSq) <= radius * radius);
    }

    private static double distanceToPath(Vec3 point, Vec3 from, Vec3 travel, double lengthSq) {
        double t = lengthSq == 0 ? 0 : Mth.clamp(point.subtract(from).dot(travel) / lengthSq, 0, 1);
        return point.distanceToSqr(from.add(travel.scale(t)));
    }

    private static void tickViewer(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) return;
        ScanView view = VIEWS.get(viewer);
        if (view == null) return;
        if (viewer.serverLevel() != view.level || !viewer.isAlive() || viewer.isSpectator()) {
            VIEWS.remove(viewer);
            send(viewer, new HighlightPayload(view.level.dimension().location(), List.of()));
            return;
        }
        long now = view.level.getGameTime();
        boolean lostEye = !view.contacts.isEmpty() && !BallTechnique.SCAN.isAvailable(viewer);
        if (lostEye) view.contacts.clear();
        boolean ended = view.impact != null && (view.impact.until <= now || !view.impact.technique.isAvailable(viewer));
        if (ended) view.impact = null;
        view.contacts.values().removeIf(contact -> contact.visibleUntil <= now && contact.weakUntil <= now);
        if (lostEye || ended || now >= view.nextUpdate) show(viewer, view);
        if (view.impact == null && view.contacts.isEmpty()) VIEWS.remove(viewer);
    }

    private static void show(ServerPlayer viewer, ScanView view) {
        long now = view.level.getGameTime();
        Set<LivingEntity> visible = new LinkedHashSet<>();
        if (view.impact != null) {
            Impact impact = view.impact;
            if (impact.technique == BallTechnique.SCAN) {
                reveal(viewer, view, impact.center, impact.center, impact.scanned, impact.until);
            } else {
                visible.addAll(targets(viewer, view.level, impact.center, impact.center, VIBRATION_RADIUS));
            }
        }
        view.contacts.forEach((id, contact) -> {
            if (contact.visibleUntil > now && view.level.getEntity(id) instanceof LivingEntity target && target.isAlive()) {
                visible.add(target);
            }
        });
        if (!visible.isEmpty() || view.showing) {
            var ids = visible.stream().sorted(Comparator.comparingDouble(viewer::distanceToSqr)).limit(MAX_TARGETS)
                    .map(LivingEntity::getId).toList();
            send(viewer, new HighlightPayload(view.level.dimension().location(), ids));
        }
        view.showing = !visible.isEmpty();
        view.nextUpdate = now + UPDATE_TICKS;
    }

    private static void send(ServerPlayer viewer, HighlightPayload payload) {
        if (viewer.connection != null && viewer.connection.hasChannel(HighlightPayload.TYPE)) {
            PacketDistributor.sendToPlayer(viewer, payload);
        }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // 2: SpinData's private part, which travels in the core's power packet, is shorter
        event.registrar("2").playToClient(HighlightPayload.TYPE, HighlightPayload.CODEC,
                (payload, context) -> showClientHighlights(context.player().level(), payload));
    }

    private static void showClientHighlights(Level level, HighlightPayload payload) {
        if (!level.isClientSide() || !level.dimension().location().equals(payload.dimension())) return;
        // R773 only exposes fixed channels. Hamon writes this channel solely for its local player, who cannot also have Spin.
        // GE and the Corpse eye effects own their own channel, so their cleanup cannot remove a Scan mark.
        EntityGlowChannel channel = EntityGlowChannel.HAMON_DETECTOR;
        Set<LivingEntity> current = new HashSet<>();
        for (int id : payload.targetIds()) {
            if (level.getEntity(id) instanceof LivingEntity target && target.isAlive()) {
                channel.apply(target, SCAN_COLOR, UPDATE_TICKS + 3);
                current.add(target);
            }
        }
        for (LivingEntity previous : CLIENT_MARKS) {
            if (!current.contains(previous) && channel.currentGlow(previous).filter(SCAN_COLOR::equals).isPresent()) {
                channel.clear(previous);
            }
        }
        CLIENT_MARKS.clear();
        CLIENT_MARKS.addAll(current);
    }

    private static final class ScanView {
        final ServerLevel level;
        final Map<UUID, Contact> contacts = new HashMap<>();
        @Nullable Impact impact;
        long nextUpdate;
        boolean showing;

        ScanView(ServerLevel level) {
            this.level = level;
        }
    }

    private record Contact(long visibleUntil, long weakUntil) {}
    private record Impact(Vec3 center, BallTechnique technique, long until, Set<UUID> scanned) {}

    public record HighlightPayload(ResourceLocation dimension, List<Integer> targetIds) implements CustomPacketPayload {
        public static final Type<HighlightPayload> TYPE = new Type<>(SpinAddon.id("scan_highlights"));
        private static final StreamCodec<RegistryFriendlyByteBuf, HighlightPayload> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, HighlightPayload::dimension,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_TARGETS)), HighlightPayload::targetIds,
                HighlightPayload::new);

        @Override
        public Type<HighlightPayload> type() { return TYPE; }
    }
}
