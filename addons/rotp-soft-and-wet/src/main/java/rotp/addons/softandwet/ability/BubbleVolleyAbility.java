package rotp.addons.softandwet.ability;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.core.powersystem.standpower.packet.TrStandAbilityCooldownPacket;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID)
public final class BubbleVolleyAbility {
    // The HUD has a display key so the core's cooldown gate leaves the second press to the spread action.
    static final String SPREAD_RECHARGE = "rotp_sw:plunder_spread";
    private static final WeakHashMap<LivingEntity, Integer> SPREAD_TIMERS = new WeakHashMap<>();

    private BubbleVolleyAbility() {}

    public static List<PlunderBubbleEntity> owned(ServerLevel level, UUID owner) {
        List<PlunderBubbleEntity> bubbles = new ArrayList<>();
        for (var entity : level.getAllEntities()) {
            if (entity instanceof PlunderBubbleEntity bubble && bubble.isAlive() && owner.equals(bubble.ownerId())) {
                bubbles.add(bubble);
            }
        }
        return bubbles;
    }

    public static boolean hasSpread(LivingEntity user) {
        return user.level() instanceof ServerLevel level
                && owned(level, user.getUUID()).stream().anyMatch(bubble -> bubble.isSpread() && bubble.isFlying());
    }

    public static boolean spreadReady(LivingEntity user) {
        return user.level().isClientSide() || spreadCooldownRemaining(user) == 0;
    }

    static void startSpreadCooldown(LivingEntity user) {
        SPREAD_TIMERS.put(user, user.tickCount + PLUNDER_SPREAD_COOLDOWN);
        if (user instanceof ServerPlayer player) {
            syncSpreadCooldown(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void syncSpreadCooldownAfterDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncSpreadCooldown(player);
        }
    }

    private static int spreadCooldownRemaining(LivingEntity user) {
        return Math.max(0, SPREAD_TIMERS.getOrDefault(user, user.tickCount) - user.tickCount);
    }

    private static void syncSpreadCooldown(ServerPlayer player) {
        int remaining = spreadCooldownRemaining(player);
        if (remaining > 0 && player.connection != null) {
            int fixedTicks = TrStandAbilityCooldownPacket.supportsServerTail(player) ? remaining : 0;
            PacketDistributor.sendToPlayer(player, new TrStandAbilityCooldownPacket(player.getId(), SPREAD_RECHARGE,
                    remaining, PLUNDER_SPREAD_COOLDOWN, fixedTicks));
        }
    }

    public static void popSpread(LivingEntity user) {
        if (user.level() instanceof ServerLevel level) {
            owned(level, user.getUUID()).stream().filter(PlunderBubbleEntity::isSpread).forEach(PlunderBubbleEntity::pop);
        }
    }

    public static boolean spawn(LivingEntity owner, Vec3 origin, Vec3 direction, PlunderKind kind, boolean spread) {
        if (!(owner.level() instanceof ServerLevel level)) {
            return false;
        }
        PlunderBubbleEntity bubble = PlunderBubbleEntity.launch(owner, origin, direction, kind, spread);
        List<PlunderBubbleEntity> existing = owned(level, owner.getUUID());
        if (!level.addFreshEntity(bubble)) {
            return false;
        }
        if (existing.size() >= PLUNDER_CAP) {
            existing.sort(Comparator.comparingLong(PlunderBubbleEntity::createdAt)
                    .thenComparingInt(PlunderBubbleEntity::getId));
            existing.getFirst().pop();
        }
        return true;
    }
}
