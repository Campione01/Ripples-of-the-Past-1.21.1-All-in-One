package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirls;
import rotp.addons.twoh.client.overwrite.IndividualTime;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The overwrite's world effects of wave 1 (frontend brief 8; gate passed 2026-11-26): the release of each operation
 * group, the revive and the Aura Armor flash; the charge links stay for what still charges (Over Heaven). The payload
 * adapter turns rotp_twoh:overwrite_fx and rotp_twoh:aura_armor into {@link Event} and {@link #auraArmor}; everything
 * past that lives here. Until the payload names each target's operation and the drops of a revive, the effects fall
 * back as the coordinator accepted: the life group shows the gold light, attributes keep their group's icon still, a
 * revive draws no drop trails, and a blocked hit's ripple faces the viewer.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class OwFx {
    public enum Phase { CHARGE_START, CHARGE_END, SUCCESS, INTERRUPTED, COUNTERED }

    /**
     * One target of a charge: an entity id (or -1), a block position for a block target, whether it is a dead record,
     * its operation's index in the catalogue (or -1) and for attributes the sign of the change (or 0).
     */
    public record Spot(int entityId, @Nullable BlockPos pos, boolean dead, int opIndex, int raise) {}

    /** {@code requiredTicks} 0 when not known; {@code dropIds} the revive's returned drops. */
    public record Event(Phase phase, String group, int casterId, List<Spot> spots, double sizeHint, int requiredTicks,
            int heldTicks, int[] dropIds) {}

    private static final int MAX_RELEASES_PER_EVENT = 24;
    private static final FxBatch BATCH = new FxBatch();
    private static final ChargeLinks LINKS = new ChargeLinks();
    private static final Releases RELEASES = new Releases();
    private static final ReviveFx REVIVES = new ReviveFx();
    private static final EraseFx ERASES = new EraseFx();
    /** Living bodies that left the client level in the last ticks: an erased one is usually gone before its release. */
    private static final Map<Integer, Left> LEFT = new HashMap<>();

    private record Left(LivingEntity body, long at) {}

    private OwFx() {}

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    // ---------------------------------------------------------------------------------------------- entry points
    public static void accept(Event event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        // a write is real at once (owner, 2026-12-11); only Over Heaven still charges, and its links show the hold
        long now = now();
        Group group = OwCodes.parse(Group.class, event.group(), Group.VITAL);
        switch (event.phase()) {
            case CHARGE_START -> {
                List<ChargeLinks.Target> targets = new ArrayList<>();
                for (Spot spot : event.spots()) {
                    Vec3 point = spot.pos() != null ? Vec3.atCenterOf(spot.pos()) : null;
                    if (spot.entityId() < 0 && point == null) {
                        continue;
                    }
                    targets.add(new ChargeLinks.Target(spot.entityId(), point, groupOf(spot, group).colour & 0xFFFFFF));
                }
                LINKS.start(event.casterId(), targets, event.requiredTicks(), event.heldTicks(), now);
            }
            case CHARGE_END -> LINKS.ended(event.casterId(), now);
            case INTERRUPTED, COUNTERED -> LINKS.broken(event.casterId(), now, Minecraft.getInstance().getTimer()
                    .getGameTimeDeltaPartialTick(false));
            case SUCCESS -> {
                LINKS.released(event.casterId());
                release(event, group, now);
            }
        }
    }

    /** rotp_twoh:aura_armor; {@code from} is where the hit came from, null when the payload does not say. */
    public static void auraArmor(int entityId, boolean blocked, @Nullable Vec3 from) {
        AuraArmorFx.hit(entityId, blocked, from, now());
    }

    private static Group groupOf(Spot spot, Group fallback) {
        return op(spot).map(OpDef::group).orElse(fallback);
    }

    private static Optional<OpDef> op(Spot spot) {
        return OwState.defs().op(spot.opIndex());
    }

    @Nullable
    private static String ownPath(@Nullable OpDef op) {
        return op != null && TheWorldOverHeavenAddon.MOD_ID.equals(op.id().getNamespace()) ? op.id().getPath() : null;
    }

    /** A GUI sprite's own texture file, to draw the operation's icon in the world. */
    static ResourceLocation spriteTexture(ResourceLocation sprite) {
        return ResourceLocation.fromNamespaceAndPath(sprite.getNamespace(),
                "textures/gui/sprites/" + sprite.getPath() + ".png");
    }

    private static void release(Event event, Group fallbackGroup, long now) {
        Minecraft mc = Minecraft.getInstance();
        float size = FxMath.sizeHint(event.sizeHint());
        int made = 0;
        for (Spot spot : event.spots()) {
            if (made >= MAX_RELEASES_PER_EVENT) {
                break;
            }
            OpDef op = op(spot).orElse(null);
            Group group = op != null ? op.group() : fallbackGroup;
            String path = ownPath(op);
            Entity entity = spot.entityId() >= 0 ? mc.level.getEntity(spot.entityId()) : null;
            Left left = spot.entityId() >= 0 ? LEFT.get(spot.entityId()) : null;
            boolean living = entity instanceof LivingEntity || entity == null && left != null;
            FxStyle style = FxStyle.of(path, group, spot.dead(), living, spot.raise());
            made++;
            if (op != null && IndividualTime.is(op.id()) && spot.entityId() >= 0) {
                IndividualTimeFx.written(spot.entityId(), now);
            }
            if (style == FxStyle.REVIVE) {
                REVIVES.start(event.casterId(), event.dropIds(), now);
                continue;
            }
            if (style == FxStyle.ERASE) {
                LivingEntity body = entity instanceof LivingEntity le ? le : left != null ? left.body() : null;
                ERASES.start(spot.entityId(), body, spot.pos() != null ? Vec3.atBottomCenterOf(spot.pos()) : null, now);
                continue;
            }
            Vec3 feet;
            float height, width;
            if (entity != null) {
                feet = entity.position();
                height = entity.getBbHeight();
                width = entity.getBbWidth();
            }
            else if (spot.pos() != null) {
                feet = Vec3.atBottomCenterOf(spot.pos());
                height = 1F;
                width = 1F;
            }
            else if (left != null) {
                feet = left.body().position();
                height = left.body().getBbHeight();
                width = left.body().getBbWidth();
            }
            else {
                continue;
            }
            // recalling a Stand: the warp where the Stand is released, on it while this client has it (the old
            // ripple's anchor); with the Stand already gone, where the release lands
            Entity stand = "recall_stand".equals(path) && entity != null ? FxShapes.standOf(entity) : null;
            if (stand != null) {
                RefTwirls.light(stand.getId(), stand.position(), stand.getBbHeight(), stand.getBbWidth());
                continue;
            }
            // every other overwrite: the short light warp at the target (ADDENDUM-55 sections 10 to 11.2)
            RefTwirls.light(spot.entityId(), feet, height, width);
            int colour = group.colour & 0xFFFFFF;
            if (style == FxStyle.WILL) {
                colour = FxStyle.willColour(path, colour);
            }
            ResourceLocation glyph = style.glyph()
                    ? spriteTexture(op != null ? OwText.opIcon(op) : group.sprite()) : null;
            if (FxStyle.warpOnly(path)) {
                continue;
            }
            RELEASES.add(new Releases.Release(style, spot.entityId(), now, size, colour, glyph, feet, height, width,
                    "recall_stand".equals(path)));
        }
    }

    // ---------------------------------------------------------------------------------------------- wiring
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> LivingEntityRenderLayerExtensions.register(TheWorldOverHeavenAddon.id("aura_armor_flash"),
                100, new AuraArmorFx()));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        long now = now();
        LINKS.tick(now);
        RELEASES.tick(now);
        REVIVES.tick(now);
        ERASES.tick(now);
        BodyPass.tick(now);
        AuraArmorFx.tick(now);
        IndividualTimeFx.tick(now);
        for (Iterator<Left> it = LEFT.values().iterator(); it.hasNext();) {
            Left left = it.next();
            if (now - left.at() > 10 || now < left.at()) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            ERASES.drawDetached(event.getPoseStack(), mc.renderBuffers().bufferSource(), partialTick);
        }
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            long now = now();
            BATCH.begin(event.getCamera());
            LINKS.render(BATCH, now, partialTick);
            RELEASES.render(BATCH, now, partialTick);
            REVIVES.render(BATCH, now, partialTick);
            AuraArmorFx.render(BATCH, now, partialTick);
            IndividualTimeFx.render(BATCH, now, partialTick);
            BATCH.flush(event.getPoseStack(), mc.renderBuffers().bufferSource());
            RELEASES.renderGlyphs(event.getPoseStack(), mc.renderBuffers().bufferSource(), event.getCamera(), now,
                    partialTick);
            BodyPass.burning().clear();
        }
    }

    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        BodyPass.onRenderLiving(event);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel) {
            REVIVES.joined(event.getEntity(), now());
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel) {
            IndividualTimeFx.left(event.getEntity().getId());
        }
        if (event.getLevel() instanceof ClientLevel && event.getEntity() instanceof LivingEntity living) {
            LEFT.put(living.getId(), new Left(living, now()));
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level().dimension() != event.getNewPlayer().level().dimension()) {
            reset();
        }
    }

    /** The client's level is replaced: the bodies kept for a last frame belong to it. */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            reset();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    public static void reset() {
        LINKS.clear();
        RELEASES.clear();
        REVIVES.clear();
        ERASES.clear();
        BodyPass.clear();
        AuraArmorFx.clear();
        IndividualTimeFx.clear();
        LEFT.clear();
    }
}
