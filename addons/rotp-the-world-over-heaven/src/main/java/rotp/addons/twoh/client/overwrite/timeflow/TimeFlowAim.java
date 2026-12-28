package rotp.addons.twoh.client.overwrite.timeflow;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRaycast;
import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.net.TimeFlowAimPayloads;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Writing a time-flow area at a distant place (TWOH time HANDOFF-FRONTEND, aim an area): the Time Flow tab's "Aim the
 * area" closes the page once the server has the settings, and he looks around in the world; the server says where the
 * square would land as his look moves from chunk to chunk ({@link AimAsk}), and the square shows on the ground (OwFx).
 * The attack button writes it where the server's ray lands now, and the square then stays while he speaks; the use
 * button stops aiming. A press that writes nothing is answered with one short line, and he keeps aiming. The aim stops
 * when a screen opens, when the server drops the area, on a level change and on logout. Client thread only.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TimeFlowAim {
    private enum Mode { OFF, AIMING, WRITING }

    private static final AimAsk ASK = new AimAsk();
    private static Mode mode = Mode.OFF;
    /** The area the aim is for: another one ends it. */
    @Nullable
    private static TimeFlowSpec area;
    @Nullable
    private static TimeFlowAimPayloads.Request sent;

    private TimeFlowAim() {}

    /** Whether "Aim the area" can be offered: the settings are an area's and the aim channel is there. */
    public static boolean available() {
        TimeFlowDraft draft = TimeFlowClient.session().draft();
        return draft.scope() == Scope.AREA && draft.allowed(Scope.AREA) && channel();
    }

    /** Begins aiming an area the server has taken: the page closes so he can look around. */
    static void start(TimeFlowSpec taken) {
        stop();
        area = taken;
        mode = Mode.AIMING;
        TruthPageScreen.closeIfOpen();
    }

    static boolean channel() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(TimeFlowAimPayloads.Request.TYPE);
    }

    // ---------------------------------------------------------------------------------------------- the look
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (mode == Mode.OFF) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        if (mode == Mode.WRITING) {
            if (OwState.charge() == null) {
                stop();
            }
            return;
        }
        TimeFlowSpec held = TimeFlowClient.session().aimed();
        if (held == null && sent != null && sent.write() && OwState.charge() != null) {
            // he has begun to speak; where the square stands is still on its way
            return;
        }
        if (held == null || !held.equals(area) || mc.screen != null || !channel()) {
            stop();
            return;
        }
        int id = ASK.preview(look(mc, mc.player), mc.level.getGameTime());
        if (id >= 0) {
            send(id, false);
        }
    }

    /** The chunk his look reaches, as the server would cast it (from his Stand while he steers it), or MISS. */
    private static long look(Minecraft mc, LocalPlayer player) {
        Entity eye = eye(player);
        Vec3 start = eye.getEyePosition();
        Vec3 end = start.add(eye.getViewVector(1F).scale(TwohRaycast.POSITION_RANGE));
        BlockHitResult hit = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY, eye));
        return hit.getType() == HitResult.Type.BLOCK
                ? ChunkPos.asLong(hit.getBlockPos().getX() >> 4, hit.getBlockPos().getZ() >> 4) : AimAsk.MISS;
    }

    private static Entity eye(LocalPlayer player) {
        StandPower power = StandPower.get(player);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        return stand != null && !stand.isRemoved() && stand.level() == player.level() && stand.isManuallyControlled()
                ? stand : player;
    }

    private static void send(int id, boolean write) {
        TimeFlowAimPayloads.Request request = new TimeFlowAimPayloads.Request(null, id, write);
        sent = request;
        PacketDistributor.sendToServer(request);
    }

    // ---------------------------------------------------------------------------------------------- the buttons
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouse(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mode != Mode.AIMING || mc.screen != null || event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        if (mc.options.keyAttack.matchesMouse(event.getButton())) {
            event.setCanceled(true);
            write();
        }
        else if (mc.options.keyUse.matchesMouse(event.getButton())) {
            event.setCanceled(true);
            stop();
        }
    }

    /** Attack or use bound to a key rather than a button. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (mode != Mode.AIMING || Minecraft.getInstance().screen != null) {
            return;
        }
        if (event.isAttack()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            write();
        }
        else if (event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            stop();
        }
    }

    private static void write() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !channel()) {
            return;
        }
        int id = ASK.write(look(mc, mc.player), mc.level.getGameTime());
        if (id >= 0) {
            send(id, true);
        }
    }

    // ---------------------------------------------------------------------------------------------- the answer
    /** rotp_twoh:time_flow_landing: only the answer to the latest request, in this level, counts. */
    public static void accept(TimeFlowAimPayloads.Reply reply) {
        Minecraft mc = Minecraft.getInstance();
        TimeFlowAimPayloads.Request request = sent;
        if (mode != Mode.AIMING || request == null || !request.equals(reply.request())
                || !ASK.answers(reply.request().requestId()) || mc.level == null
                || !mc.level.dimension().location().equals(reply.dimension())) {
            return;
        }
        ASK.answered();
        BlockPos hit = reply.hit();
        if (reply.code() == Code.OK && hit != null) {
            // the server has let the area go once he begins to speak
            boolean begun = request.write() && TimeFlowClient.session().aimed() == null;
            if (begun) {
                mode = Mode.WRITING;
            }
            ChunkPos centre = new ChunkPos(hit);
            OwFx.showArea(centre.x, centre.z, reply.radiusChunks(), hit, begun);
            return;
        }
        // the square shows nothing it cannot be; why it cannot be is told when he presses
        OwFx.hideArea();
        if (!request.write()) {
            return;
        }
        if (reply.code() == Code.OUT_OF_REACH) {
            OwHud.say(Component.translatable("gui.rotp_twoh.timeflow.aim.miss"), false);
        }
        else {
            OwHud.say(Component.translatableWithFallback(TimeFlowText.codeKey(reply.code(), reply.multiplier(),
                    reply.radiusChunks(), Scope.AREA, TimeFlowClient.session().draft().limits()), reply.code().name()), true);
        }
    }

    // ---------------------------------------------------------------------------------------------- the end
    /** Ends the aim and its square. */
    public static void stop() {
        mode = Mode.OFF;
        area = null;
        sent = null;
        ASK.reset();
        OwFx.hideArea();
    }

    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level().dimension() != event.getNewPlayer().level().dimension()) {
            stop();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            stop();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }
}
