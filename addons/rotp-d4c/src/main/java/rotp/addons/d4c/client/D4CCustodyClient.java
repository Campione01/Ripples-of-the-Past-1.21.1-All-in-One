package rotp.addons.d4c.client;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseFinderService;
import rotp.addons.d4c.network.CustodyViewPayload;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;

/** Private observations belonging to the current player and level. No entity tracking data is published. */
@EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
public final class D4CCustodyClient {
    private static final String KEY = "message.rotp_d4c.custody.";
    private static final Map<UUID, View> VIEWS = new LinkedHashMap<>();
    private static WeakReference<Player> viewer = new WeakReference<>(null);
    @Nullable private static Component shown;
    // A new report is shown at once; otherwise a short one could expire while the rotation shows the others.
    @Nullable private static UUID fresh;
    private static long rotation;

    private D4CCustodyClient() {}

    private record View(CustodyViewPayload payload, long until, List<Particle> particles) {
        void stop() {
            particles.forEach(Particle::remove);
        }

        CustodyViewPayload current(long now) {
            return new CustodyViewPayload(payload.recordId(), payload.operationId(), (int) (until - now),
                    payload.springs(), payload.parts(), payload.direction(), payload.linkedUser());
        }
    }

    public static void accept(Player player, CustodyViewPayload payload) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player != player || mc.level != player.level() || mc.gameMode == null) return;
        if (viewer.get() != player) {
            reset(mc);
            viewer = new WeakReference<>(player);
        }
        var previous = VIEWS.get(payload.recordId());
        if (previous != null) previous.stop();
        if (payload.remainingTicks() <= 0) {
            VIEWS.remove(payload.recordId());
            if (VIEWS.isEmpty()) releaseLine(mc);
            return;
        }
        List<Particle> marks = new ArrayList<>();
        for (var spring : payload.springs()) {
            mark(mc, marks, Vec3.atCenterOf(spring).add(0, 0.65, 0));
        }
        if (payload.direction().lengthSqr() > 0) {
            for (int i = 1; i <= 4; i++) mark(mc, marks,
                    player.getEyePosition().add(payload.direction().scale(i * 0.6)));
        }
        if (previous == null) fresh = payload.recordId();
        VIEWS.put(payload.recordId(), new View(payload, mc.level.getGameTime() + payload.remainingTicks(), marks));
    }

    private static void mark(Minecraft mc, List<Particle> marks, Vec3 point) {
        Particle particle = mc.particleEngine.createParticle(D4CAddon.GOLD_LIGHT.get(),
                point.x, point.y, point.z, 0, 0, 0);
        if (particle != null) marks.add(particle);
    }

    /** For the frontend. The list includes all simultaneous private reports and their local remaining time. */
    public static List<CustodyViewPayload> current() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null || viewer.get() != mc.player
                || mc.level != mc.player.level()) return List.of();
        long now = mc.level.getGameTime();
        return VIEWS.values().stream().filter(view -> now < view.until).map(view -> view.current(now)).toList();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(Minecraft.getInstance());
    }

    private static void reset(Minecraft mc) {
        VIEWS.values().forEach(View::stop);
        VIEWS.clear();
        fresh = null;
        viewer.clear();
        releaseLine(mc);
    }

    private static void releaseLine(Minecraft mc) {
        if (shown != null && mc.gui instanceof GuiAccessor gui && gui.getOverlayMessageString() == shown) {
            mc.gui.setOverlayMessage(Component.empty(), false);
        }
        shown = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (VIEWS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameMode == null || viewer.get() != mc.player
                || mc.level != mc.player.level()) {
            reset(mc);
            return;
        }
        long now = mc.level.getGameTime();
        VIEWS.values().removeIf(view -> {
            if (now < view.until) return false;
            view.stop();
            return true;
        });
        // A vanilla action-bar hint yields to other messages. Never erase another ability's line.
        if (!(mc.gui instanceof GuiAccessor gui)) return;
        var active = gui.getOverlayMessageString();
        if (active != null && active != shown && !active.equals(Component.empty()) && gui.getOverlayMessageTime() > 0) {
            shown = null;
            return;
        }
        var lines = new ArrayList<Component>();
        int start = -1;
        for (var entry : VIEWS.entrySet()) {
            if (entry.getKey().equals(fresh)) start = lines.size();
            append(lines, entry.getValue().payload);
        }
        if (lines.isEmpty()) {
            releaseLine(mc);
            return;
        }
        if (start >= 0 && start < lines.size()) rotation = start - now / 20;
        fresh = null;
        var next = lines.get(Math.floorMod(now / 20 + rotation, lines.size()));
        if (!next.equals(shown) || gui.getOverlayMessageTime() <= 20) {
            shown = next;
            mc.gui.setOverlayMessage(shown, false);
        }
    }

    private static void append(List<Component> lines, CustodyViewPayload payload) {
        for (var pos : payload.springs()) {
            lines.add(Component.translatable(KEY + "spring", pos.getX(), pos.getY(), pos.getZ()));
        }
        for (var row : payload.parts()) {
            var part = BuiltInRegistries.ITEM.get(row.part()).getDescription();
            lines.add(Component.translatable(KEY + (row.active() ? "active" : "inactive"), part, source(row.source())));
        }
        if (payload.operationId().equals(D4CAddon.id("sbr/companion_direction"))) {
            var vector = payload.direction();
            String compass = Math.abs(vector.y) > 0.9 ? (vector.y > 0 ? "above" : "below")
                    : D4CCorpseFinderService.horizontalDirection(vector.x, vector.z);
            lines.add(vector.lengthSqr() == 0 ? Component.translatable(KEY + "here")
                    : Component.translatable(KEY + "direction", Component.translatable("direction.rotp_d4c." + compass)));
        }
        if (payload.operationId().equals(D4CAddon.id("sbr/vessel_link"))) {
            lines.add(Component.translatable(KEY + "link", payload.linkedUser()));
        }
    }

    private static Component source(String source) {
        String[] path = source.split("/");
        String key = KEY + "slot.";
        if (source.startsWith("body/")) return Component.translatable(key + "absorbed");
        if (path.length == 2 && path[0].equals("pack")) {
            return Component.translatable(key + path[0], path[1]);
        }
        if (path.length >= 3 && path[0].equals("storage")) {
            return Component.translatable(key + path[0], path[1], path[path.length - 1]);
        }
        return Component.translatable(key + source);
    }
}
