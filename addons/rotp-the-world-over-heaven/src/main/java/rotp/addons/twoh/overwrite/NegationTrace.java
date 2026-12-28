package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.jetbrains.annotations.Nullable;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;

/**
 * What could be seen around a nullification before it, since the core does not say whether it ended anything: the
 * entities, what is written on those in reach and on whoever has a Stand, the blocks and the world effects. What an
 * add-on keeps only for itself goes unseen. Made and asked in the same tick, server side.
 */
final class NegationTrace {
    private final ServerLevel level;
    private final AABB region;
    private final List<Entity> present = new ArrayList<>();
    private final Map<Entity, Map<String, Object>> written = new HashMap<>();
    private final List<BlockState> blocks;
    private final List<WorldEffects.Key> worldEffects;

    NegationTrace(ServerLevel level, AABB region) {
        this.level = level;
        this.region = region;
        for (Entity entity : level.getAllEntities()) {
            present.add(entity);
            if (inReach(entity) || entity instanceof LivingEntity living
                    && (living instanceof StandEntity || StandSlots.holdsAnyStand(living))) {
                written.put(entity, read(entity));
            }
        }
        blocks = blocks();
        worldEffects = worldEffects();
    }

    /** Whether anything of that is gone or no longer as it was; what has only been added is no end. */
    boolean ended() {
        return present.stream().anyMatch(Entity::isRemoved)
                || !worldEffects().containsAll(worldEffects)
                || written.entrySet().stream().anyMatch(entry -> changed(entry.getKey(), entry.getValue()))
                || !blocks().equals(blocks);
    }

    private boolean changed(Entity entity, Map<String, Object> before) {
        var now = read(entity);
        var different = before.keySet().stream().filter(key -> !before.get(key).equals(now.get(key))).toList();
        if (different.isEmpty()) return false;
        // A value that reads differently every time, as a copied stack does, says nothing.
        var again = read(entity);
        return different.stream().anyMatch(key -> Objects.equals(now.get(key), again.get(key)));
    }

    private Map<String, Object> read(Entity entity) {
        var values = new HashMap<String, Object>();
        if (inReach(entity)) {
            var saved = entity.saveWithoutId(new CompoundTag());
            putAll(values, "attached ", saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY));
            saved.remove(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            putAll(values, "saved ", saved);
        } else {
            putAll(values, "attached ", entity.serializeAttachments(level.registryAccess()));
        }
        var synched = entity.getEntityData().getNonDefaultValues();
        if (synched != null) synched.forEach(value -> values.put("synched " + value.id(), value.value()));
        put(values, "ridden", entity.getVehicle());
        if (entity instanceof LivingEntity living) {
            put(values, "possessed", LivingComponentPossession.getEntityPossessedBy(living));
            put(values, "controlled", EntityComponentController.getControlTarget(living));
            put(values, "grabbed", LivingComponentGrab.getEntityGrabbedBy(living));
            for (var power : StandSlots.powers(living)) {
                values.put("stand effects " + StandSlots.slotOf(power), List.copyOf(power.userStandEffects.getEffects()));
            }
        }
        if (entity instanceof StandEntity stand) put(values, "action", stand.getCurStandAction());
        return values;
    }

    private static void putAll(Map<String, Object> values, String prefix, @Nullable CompoundTag tag) {
        if (tag != null) tag.getAllKeys().forEach(key -> values.put(prefix + key, tag.get(key)));
    }

    private static void put(Map<String, Object> values, String key, @Nullable Object value) {
        if (value != null) values.put(key, value);
    }

    private boolean inReach(Entity entity) {
        return entity.getBoundingBox().intersects(region);
    }

    private List<BlockState> blocks() {
        return BlockPos.betweenClosedStream(region).map(level::getBlockState).toList();
    }

    private List<WorldEffects.Key> worldEffects() {
        return WorldEffects.list(level).stream().map(WorldEffects.Entry::key).toList();
    }
}
