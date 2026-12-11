package rotp.addons.softandwet.ability;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.plunder.PlunderKind;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

public final class BubbleVolleyAbility {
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
        return user.tickCount >= SPREAD_TIMERS.getOrDefault(user, 0);
    }

    static void startSpreadCooldown(LivingEntity user) {
        SPREAD_TIMERS.put(user, user.tickCount + PLUNDER_SPREAD_COOLDOWN);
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
