package rotp.addons.tomboftheboom;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** Transient server-level footprints. Overlapping trails refresh one modifier and have independent owners. */
final class SandTrail {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TombOfTheBoomAddon.MOD_ID);
    private static final Supplier<AttachmentType<SandTrail>> TRAILS = TYPES.register("sand_trails",
            () -> AttachmentType.builder(SandTrail::new).build());
    private static final ResourceLocation DRAG = TombOfTheBoomAddon.id("trail_drag");

    private final List<Ribbon> ribbons = new ArrayList<>();
    private final Map<LivingEntity, Map<LivingEntity, Long>> slowed = new HashMap<>();

    private SandTrail() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        NeoForge.EVENT_BUS.addListener(SandTrail::tick);
        NeoForge.EVENT_BUS.addListener(SandTrail::depart);
    }

    static void leave(LivingEntity user, TombStandEntity stand) {
        if (!(user.level() instanceof ServerLevel level) || stand.level() != level) return;
        SandTrail state = level.getData(TRAILS);
        long now = level.getGameTime();
        Vec3 spot = stand.position();
        Ribbon path = state.ribbons.stream().filter(r -> r.user == user && r.connects(spot, now))
                .findFirst().orElse(null);
        if (path == null) {
            path = new Ribbon(user);
            state.ribbons.add(path);
        }
        Vec3 start = path.steps.isEmpty() ? spot : path.steps.getLast().end;
        path.steps.add(new Step(start, spot, now));
        double spread = TombCombat.size(user, 0.12);
        level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), spot.x, spot.y + 0.10, spot.z, 3, spread, 0.05, spread, 0.01);
        if (path.steps.size() == 1 || now % 4 == 0 && !spot.equals(start)) {
            level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.METAL_STEP, SoundSource.PLAYERS, 0.4F, 1.4F);
        }
    }

    private record Step(Vec3 start, Vec3 end, long time) {
        boolean crosses(AABB box) {
            return box.contains(start) || box.contains(end) || box.clip(start, end).isPresent();
        }
    }

    private static final class Ribbon {
        final LivingEntity user;
        final List<Step> steps = new ArrayList<>();

        Ribbon(LivingEntity user) { this.user = user; }

        boolean connects(Vec3 point, long now) {
            Step previous = steps.getLast();
            return previous.time == now - 1 && previous.end.distanceTo(point) <= ChainConfig.maxStride.getAsDouble();
        }

        boolean advance(ServerLevel level, long now, SandTrail state) {
            if (!valid(level, user)) return false;
            steps.removeIf(step -> now - step.time >= ChainConfig.trailTicks.getAsInt());
            if (steps.isEmpty()) return false;
            double width = TombCombat.size(user, ChainConfig.trailRadius.getAsDouble());
            double height = TombCombat.size(user, ChainConfig.trailHeight.getAsDouble());
            double spread = TombCombat.size(user, 0.1);
            AABB bounds = new AABB(steps.getFirst().start, steps.getLast().end);
            for (Step step : steps) {
                bounds = bounds.minmax(new AABB(step.start, step.end));
                if (now > step.time && (now - step.time) % 4 == 0) {
                    Vec3 p = step.start.lerp(step.end, 0.5);
                    level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), p.x, p.y + 0.10, p.z, 2, spread, 0.03, spread, 0);
                }
            }
            if (StoppedTime.holds(user)) return true;
            // One broad-phase query per continuous path. Test the actual segments around corners.
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds.inflate(width, height, width))) {
                if (!enemy(user, target)) continue;
                AABB contact = target.getBoundingBox().inflate(width, height, width);
                if (steps.stream().anyMatch(step -> step.crosses(contact))
                        && !PowerEffectImmunity.isProof(target, user, PowerEffectImmunity.Kind.CONTROL)) {
                    state.slow(target, user, now);
                }
            }
            return true;
        }
    }

    private static boolean valid(ServerLevel level, LivingEntity user) {
        return user.isAlive() && user.level() == level && TombOfTheBoomAddon.hasStand(user);
    }

    private static boolean enemy(LivingEntity user, LivingEntity target) {
        return user != target && target.isAlive() && !target.isSpectator() && !(target instanceof StandEntity)
                && !user.isAlliedTo(target) && !target.isAlliedTo(user)
                && !(target instanceof OwnableEntity pet && user.getUUID().equals(pet.getOwnerUUID()))
                && !TombCombat.protectedFromMob(user, target) && DamageUtil.isNotFriendlyFire(user, target);
    }

    private void slow(LivingEntity target, LivingEntity user, long now) {
        var speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        var sources = slowed.computeIfAbsent(target, ignored -> new HashMap<>());
        if (sources.isEmpty()) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(DRAG, -ChainConfig.slowdown.getAsDouble(),
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        sources.put(user, now + ChainConfig.slowTicks.getAsInt());
    }

    private static void restore(LivingEntity target) {
        var speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(DRAG);
    }

    private static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.hasData(TRAILS)) return;
        SandTrail state = level.getData(TRAILS);
        long now = level.getGameTime();
        state.ribbons.removeIf(path -> !path.advance(level, now, state));
        state.slowed.entrySet().removeIf(entry -> {
            LivingEntity target = entry.getKey();
            entry.getValue().entrySet().removeIf(source -> now >= source.getValue()
                    || !valid(level, source.getKey()) || !enemy(source.getKey(), target));
            if (!entry.getValue().isEmpty()) return false;
            restore(target);
            return true;
        });
        if (state.ribbons.isEmpty() && state.slowed.isEmpty()) level.removeData(TRAILS);
    }

    private static void depart(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.hasData(TRAILS)
                || !(event.getEntity() instanceof LivingEntity entity)) return;
        SandTrail state = level.getData(TRAILS);
        state.ribbons.removeIf(path -> path.user == entity);
        if (state.slowed.remove(entity) != null) restore(entity);
        state.slowed.entrySet().removeIf(entry -> {
            entry.getValue().remove(entity);
            if (!entry.getValue().isEmpty()) return false;
            restore(entry.getKey());
            return true;
        });
    }
}
