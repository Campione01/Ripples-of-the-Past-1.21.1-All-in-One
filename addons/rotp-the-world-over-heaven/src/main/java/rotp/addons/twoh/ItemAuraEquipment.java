package rotp.addons.twoh;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.overwrite.ItemGrantComponents;

public final class ItemAuraEquipment {
    static final ItemAuraEquipment INSTANCE = new ItemAuraEquipment();
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.BODY);
    private static final int PASS_TICKS = 20;
    private static final int PULSE_TICKS = 60;

    private final Map<MinecraftServer, Set<LivingEntity>> candidates = new HashMap<>();

    private ItemAuraEquipment() {}

    public static void register(IEventBus gameBus, BooleanSupplier enforcing, IntSupplier maxActive) {
        INSTANCE.subscribe(gameBus, enforcing, maxActive);
    }

    private void subscribe(IEventBus gameBus, BooleanSupplier enforcing, IntSupplier maxActive) {
        gameBus.addListener(this::equipmentChanged);
        gameBus.addListener(this::leaveLevel);
        gameBus.addListener((ServerStoppedEvent event) -> candidates.remove(event.getServer()));
        gameBus.addListener((ServerTickEvent.Post event) -> {
            if (event.getServer().getTickCount() % PASS_TICKS == 0 && enforcing.getAsBoolean()) {
                pass(event.getServer(), maxActive.getAsInt());
            }
        });
    }

    private void equipmentChanged(LivingEquipmentChangeEvent event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || !SLOTS.contains(event.getSlot())) {
            return;
        }
        var server = level.getServer();
        if (hasAura(event.getTo())) {
            candidates.computeIfAbsent(server, ignored -> new LinkedHashSet<>()).add(entity);
        } else if (hasAura(event.getFrom()) && !hasAura(entity)) {
            forget(server, entity);
        }
    }

    private void leaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity living) {
            forget(level.getServer(), living);
        }
    }

    private void forget(MinecraftServer server, LivingEntity entity) {
        var active = candidates.get(server);
        if (active != null) {
            active.remove(entity);
            if (active.isEmpty()) {
                candidates.remove(server);
            }
        }
    }

    /** Returns the number of candidates visited, for the bounded-pass fixture. */
    int pass(MinecraftServer server, int maxActive) {
        var active = candidates.get(server);
        if (active == null) {
            return 0;
        }
        int visited = 0;
        for (var entity : List.copyOf(active)) {
            if (!active.contains(entity)) {
                continue;
            }
            visited++;
            if (entity.isAlive()) {
                pulse(entity, maxActive);
            }
            if (!entity.isAlive() || !hasAura(entity)) {
                forget(server, entity);
            }
        }
        return visited;
    }

    private static void pulse(LivingEntity entity, int maxActive) {
        int active = 0;
        for (EquipmentSlot slot : SLOTS) {
            if (active >= maxActive) {
                break;
            }
            ItemStack stack = entity.getItemBySlot(slot);
            var aura = stack.get(ItemGrantComponents.AURA.get());
            if (aura == null) {
                continue;
            }
            active++;
            for (var effect : aura.effects()) {
                BuiltInRegistries.MOB_EFFECT.getHolder(effect.effect())
                        .filter(holder -> !holder.value().isInstantenous())
                        .ifPresent(holder -> entity.addEffect(
                                new MobEffectInstance(holder, PULSE_TICKS, effect.level() - 1, false, false, true)));
            }
            if (aura.remainingTicks() != MobEffectInstance.INFINITE_DURATION) {
                int remaining = aura.remainingTicks() - PASS_TICKS;
                if (remaining > 0) {
                    stack.set(ItemGrantComponents.AURA.get(), aura.withRemainingTicks(remaining));
                } else {
                    stack.remove(ItemGrantComponents.AURA.get());
                }
            }
        }
    }

    private static boolean hasAura(LivingEntity entity) {
        for (var slot : SLOTS) {
            if (hasAura(entity.getItemBySlot(slot))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAura(ItemStack stack) {
        return stack.has(ItemGrantComponents.AURA.get());
    }
}
