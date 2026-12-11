package rotp.addons.twoh.overwrite.conversion.weaknesses;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.animal.Wolf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpecies;
import rotp.addons.twoh.overwrite.conversion.species.SpeciesEntry;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.addons.twoh.overwrite.conversion.interop.MorphPowerInterop;

@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphWeaknesses {
    private static final List<String> NEW_WEAKNESSES = List.of("water_damage", "dries_out", "needs_air", "land_slow",
            "heat_damage", "freeze_extra", "cold_slow", "lightning_lethal", "fears_cats", "fears_wolves");
    private static final Map<ServerPlayer, Integer> DRY_TICKS = new WeakHashMap<>();

    private MorphWeaknesses() {}

    public static void register() {
        var removal = new EntityWeaknesses.Grade(CoreWeaknesses.FULL, Component.translatable("weakness.jojo_ripples.grade.full"));
        for (String id : NEW_WEAKNESSES) {
            EntityWeaknesses.register(new EntityWeaknesses.Definition(key(id),
                    Component.translatable("weakness.rotp_twoh.morph." + id), entity -> has(entity, id), List.of(removal)));
        }
    }

    public static ResourceLocation key(String id) {
        return switch (id) {
            case "sun_burn" -> CoreWeaknesses.SUNLIGHT;
            case "hamon" -> CoreWeaknesses.HAMON;
            case "iron_golem_aggro" -> CoreWeaknesses.IRON_GOLEM_AGGRO;
            default -> ResourceLocation.fromNamespaceAndPath("rotp_twoh", "morph/" + id);
        };
    }

    public static boolean has(LivingEntity entity, String id) {
        return innate(entity, id).isPresent();
    }

    public static boolean ironGolemAggro(LivingEntity entity) {
        return entity instanceof ServerPlayer player && MorphSpecies.active(player)
                .map(form -> form.profile().relations().hostile(net.minecraft.world.entity.EntityType.IRON_GOLEM))
                .orElse(false);
    }

    public static Optional<SpeciesEntry> active(LivingEntity entity, String id) {
        return CoreWeaknesses.isRemoved(entity, key(id)) ? Optional.empty() : innate(entity, id);
    }

    private static Optional<SpeciesEntry> innate(LivingEntity entity, String id) {
        return entity instanceof ServerPlayer player
                ? MorphSpecies.active(player).flatMap(form -> form.profile().weakness(id)) : Optional.empty();
    }

    public static void onFormChanged(ServerPlayer player) {
        DRY_TICKS.remove(player);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!player.isAlive() || player.isSpectator() || MorphSpecies.active(player).isEmpty()) {
            onFormChanged(player);
            return;
        }
        if (player.isInWaterRainOrBubble()) {
            active(player, "water_damage").ifPresent(value ->
                    player.hurt(player.damageSources().drown(), (float) value.number("amount", 1)));
        }
        var dry = active(player, "dries_out");
        if (dry.isPresent() && !player.isInWaterRainOrBubble()) {
            int limit = dry.get().integer("ticks", 300);
            int count = DRY_TICKS.compute(player, (ignored, before) -> Math.min(limit + 20, before == null ? 1 : before + 1));
            if (count >= limit && player.tickCount % 20 == 0) {
                player.hurt(player.damageSources().dryOut(), 1);
            }
        } else {
            DRY_TICKS.remove(player);
        }
        if (active(player, "heat_damage").isPresent() && player.serverLevel().getBiome(player.blockPosition())
                .is(BiomeTags.SNOW_GOLEM_MELTS)) {
            player.hurt(player.damageSources().onFire(), 1);
        }
        active(player, "sun_burn").ifPresent(weakness -> tickSun(player, weakness));
        if (player.tickCount % 10 == 0 && (nearCats(player) || nearWolves(player))) {
            if (!player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 11, 0, true, false, false));
            }
            player.serverLevel().sendParticles(ParticleTypes.SMOKE, player.getX(), player.getEyeY(), player.getZ(),
                    2, 0.2, 0.12, 0.2, 0);
        }
    }

    private static boolean nearCats(ServerPlayer player) {
        return active(player, "fears_cats").map(value -> {
            var area = player.getBoundingBox().inflate(value.number("radius", 6));
            return !player.serverLevel().getEntitiesOfClass(Cat.class, area, LivingEntity::isAlive).isEmpty()
                    || !player.serverLevel().getEntitiesOfClass(Ocelot.class, area, LivingEntity::isAlive).isEmpty();
        }).orElse(false);
    }

    private static boolean nearWolves(ServerPlayer player) {
        return active(player, "fears_wolves").map(value -> !player.serverLevel()
                .getEntitiesOfClass(Wolf.class, player.getBoundingBox().inflate(value.number("radius", 6)), LivingEntity::isAlive)
                .isEmpty()).orElse(false);
    }

    private static void tickSun(ServerPlayer player, SpeciesEntry weakness) {
        if (!MorphPowerInterop.permitsMorphSunBurn(player) || !SunWeakness.isSunny(player.serverLevel())
                || player.isInWaterRainOrBubble()) return;
        float brightness = player.getLightLevelDependentMagicValue();
        if (brightness <= 0.5F || player.getRandom().nextFloat() * 30 >= (brightness - 0.4F) * 2
                || !player.serverLevel().canSeeSky(BlockPos.containing(player.getX(), player.getEyeY(), player.getZ()))) {
            return;
        }
        var helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!helmet.isEmpty()) {
            if (helmet.isDamageableItem()) helmet.hurtAndBreak(player.getRandom().nextInt(2), player, EquipmentSlot.HEAD);
            return;
        }
        player.igniteForSeconds(weakness.integer("seconds", 8));
    }

    @SubscribeEvent
    public static void lightning(EntityStruckByLightningEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && active(player, "lightning_lethal").isPresent()) {
            player.hurt(player.damageSources().lightningBolt(), Float.MAX_VALUE);
        }
    }

    @SubscribeEvent
    public static void damage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypes.FREEZE)) {
            active(event.getEntity(), "freeze_extra").ifPresent(value ->
                    event.setAmount((float) (event.getAmount() * value.number("multiplier", 5))));
        }
    }

    @SubscribeEvent
    public static void breathing(LivingBreatheEvent event) {
        if (has(event.getEntity(), "needs_air") && active(event.getEntity(), "needs_air").isEmpty()) {
            event.setCanBreathe(true);
        }
    }
}
