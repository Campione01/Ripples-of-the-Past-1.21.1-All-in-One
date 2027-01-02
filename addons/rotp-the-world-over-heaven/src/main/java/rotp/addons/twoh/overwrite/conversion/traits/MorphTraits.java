package rotp.addons.twoh.overwrite.conversion.traits;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpecies;
import rotp.addons.twoh.overwrite.conversion.species.SpeciesEntry;
import rotp.addons.twoh.overwrite.conversion.species.SpeciesProfile;
import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.api.world.FinishedChunks;

@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphTraits {
    private static final ResourceLocation SWIM = ResourceLocation.parse("rotp_twoh:morph_swim_speed");
    private static final ResourceLocation SHAPE = ResourceLocation.parse("rotp_twoh:shape");
    /** From one tick of the player to the next. */
    private static final int BRIEF_TICKS = 2;
    private static final Map<ServerPlayer, Boolean> CHARGED = new WeakHashMap<>();

    private MorphTraits() {}

    public static Optional<SpeciesProfile> profile(Entity target) {
        return target instanceof ServerPlayer player
                ? MorphSpecies.active(player).map(active -> active.profile()) : Optional.empty();
    }

    public static boolean has(Entity entity, String id) {
        return trait(entity, id).isPresent();
    }

    public static Optional<SpeciesEntry> trait(Entity entity, String id) {
        return profile(entity).flatMap(profile -> profile.trait(id));
    }

    public static boolean isCharged(ServerPlayer player) {
        return CHARGED.containsKey(player) && has(player, "charged_by_lightning");
    }

    public static void onFormChanged(ServerPlayer player) {
        CHARGED.remove(player);
        if (MorphSpecies.active(player).isEmpty()) updateSwim(player, 1);
        MorphWeaknesses.onFormChanged(player);
    }

    public static double formAttribute(ServerPlayer player, Holder<Attribute> attribute, double original) {
        var optional = profile(player);
        if (optional.isEmpty()) return original;
        SpeciesProfile profile = optional.get();
        if (attribute == Attributes.ARMOR && player.isShiftKeyDown()) {
            return original + profile.trait("shell").map(value -> value.number("armor", 20)).orElse(0.0);
        }
        if (attribute != Attributes.MOVEMENT_SPEED) return original;
        if (player.isShiftKeyDown() && (profile.trait("shell").isPresent() || profile.trait("roll_up").isPresent())) {
            return 0;
        }
        double factor = 1;
        if (!player.isInWaterOrBubble()) {
            factor = profile.trait("aquatic").map(value -> value.number("land", 0.6)).orElse(1.0);
            factor = Math.min(factor, MorphWeaknesses.active(player, "land_slow")
                    .map(value -> value.number("multiplier", 0.35)).orElse(1.0));
        }
        if (lavaBelow(player)) {
            factor *= 1 + profile.trait("lava_walk").map(value -> value.number("speed_bonus", 0.3)).orElse(0.0);
        } else if (MorphWeaknesses.active(player, "cold_slow").isPresent()) {
            factor *= 0.66;
        }
        return original * factor;
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var optional = profile(player);
        if (optional.isEmpty()) {
            updateSwim(player, 1);
            CHARGED.remove(player);
            return;
        }
        var profile = optional.get();
        double swim = profile.trait("aquatic").map(value -> value.number("swim", 1.5)).orElse(1.0);
        updateSwim(player, swim);
        // M6 handles player movement. The server applies attributes and damage traits.
        profile.trait("effect").ifPresent(value -> giveEffect(player, effect(value.id("effect", null)),
                value.integer("amplifier", 0)));
        profile.trait("jump_boost").ifPresent(value -> NativeGifts.lend(player, SHAPE, NativeGift.JUMP,
                value.integer("amplifier", 0) + 1, BRIEF_TICKS));
        if (profile.trait("snow_trail").isPresent()) leaveSnow(player);
    }

    private static void updateSwim(ServerPlayer player, double multiplier) {
        var swim = player.getAttribute(NeoForgeMod.SWIM_SPEED);
        if (swim == null) return;
        var previous = swim.getModifier(SWIM);
        if (multiplier == 1) {
            if (previous != null) swim.removeModifier(SWIM);
        } else if (previous == null || previous.amount() != multiplier - 1) {
            swim.addOrUpdateTransientModifier(new AttributeModifier(SWIM, multiplier - 1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    // Night Vision, the one effect our own shapes have, is the shape's nature. Any other can only come from a data pack.
    private static void giveEffect(ServerPlayer player, Holder<MobEffect> effect, int amplifier) {
        if (effect == null) return;
        if (effect.value() == MobEffects.NIGHT_VISION.value()) {
            NativeGifts.lend(player, SHAPE, NativeGift.NIGHT_VISION, 1, BRIEF_TICKS);
        } else if (!player.hasEffect(effect)) {
            player.addEffect(new MobEffectInstance(effect, BRIEF_TICKS, amplifier, true, false, false));
        }
    }

    private static Holder<MobEffect> effect(ResourceLocation id) {
        return id == null ? null : BuiltInRegistries.MOB_EFFECT.getHolder(id).orElse(null);
    }

    public static boolean canClimb(ServerPlayer player) {
        if (!player.horizontalCollision || player.isSpectator()) return false;
        return trait(player, "climb_walls").map(value -> {
            var blocked = value.selectors("invalid_blocks");
            return blocked.isEmpty() || net.minecraft.core.BlockPos.betweenClosedStream(
                    player.getBoundingBox().inflate(0.08, 0, 0.08)).map(player.level()::getBlockState)
                    .noneMatch(state -> matchesBlock(blocked, state));
        }).orElse(false);
    }

    static boolean lavaBelow(ServerPlayer player) {
        return player.isInLava() || player.level().getFluidState(player.getOnPos()).is(FluidTags.LAVA);
    }

    private static void leaveSnow(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var pos = player.blockPosition();
        var snow = Blocks.SNOW.defaultBlockState();
        if (player.onGround() && level.isEmptyBlock(pos) && !level.getBiome(pos).is(BiomeTags.SNOW_GOLEM_MELTS)
                && snow.canSurvive(level, pos) && EventHooks.canEntityGrief(level, player)) {
            level.setBlockAndUpdate(pos, snow);
        }
    }

    public static boolean ignoresBlock(Entity entity, BlockState state) {
        if (state.is(Blocks.COBWEB) && has(entity, "cobweb_free")) return true;
        return trait(entity, "immune_to").map(value -> matchesBlock(value.selectors("blocks"), state)).orElse(false);
    }

    private static boolean matchesBlock(java.util.List<String> selectors, BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        return selectors.stream().anyMatch(value -> value.startsWith("#")
                ? state.is(TagKey.create(Registries.BLOCK, ResourceLocation.parse(value.substring(1))))
                : id.equals(value));
    }

    @SubscribeEvent
    public static void effectApplicable(MobEffectEvent.Applicable event) {
        var type = event.getEffectInstance().getEffect();
        if (has(event.getEntity(), "undead") && (type == MobEffects.POISON || type == MobEffects.REGENERATION)
                || type.unwrapKey().map(key -> trait(event.getEntity(), "effect_immunity")
                        .map(value -> value.ids("effects").contains(key.location())).orElse(false)).orElse(false)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    @SubscribeEvent
    public static void incoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var source = event.getSource();
        if (source.is(DamageTypeTags.IS_FALL)) {
            double reduce = trait(player, "fall_reduce").map(value -> value.number("amount", 0)).orElse(0.0);
            if (has(player, "slow_fall")) reduce = event.getAmount();
            event.setAmount((float) Math.max(0, event.getAmount() - reduce));
        }
        if (source.is(DamageTypes.SWEET_BERRY_BUSH) && ignoresBlock(player, Blocks.SWEET_BERRY_BUSH.defaultBlockState())) {
            event.setCanceled(true);
            return;
        }
        if (source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker
                && has(player, "arthropod")) {
            int bane = baneLevel(attacker);
            if (bane > 0) event.setAmount(event.getAmount() + bane * 2.5F);
        }
        if (player.isShiftKeyDown()) {
            trait(player, "roll_up").ifPresent(value -> event.setAmount((float) (event.getAmount() * value.number("factor", 0.5))));
        }
        trait(player, "damage_modifier").ifPresent(value -> {
            String match = value.text("damage_tag", "");
            if (!match.isEmpty() && (match.startsWith("#")
                    ? source.is(TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.parse(match.substring(1))))
                    : source.typeHolder().unwrapKey().map(key -> key.location().toString().equals(match)).orElse(false))) {
                event.setAmount((float) (event.getAmount() * value.number("multiplier", 1)));
            }
        });
    }

    @SubscribeEvent
    public static void afterDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || event.getSource().is(DamageTypes.THORNS)) return;
        if (event.getSource().getEntity() instanceof ServerPlayer attacker
                && event.getSource().getDirectEntity() == attacker && attacker != event.getEntity()) {
            trait(attacker, "attack_effect").ifPresent(value -> {
                var effect = effect(value.id("effect", null));
                if (effect != null) event.getEntity().addEffect(new MobEffectInstance(effect,
                        value.integer("duration", 100), value.integer("amplifier", 0)), attacker);
            });
        }
        if (event.getEntity() instanceof ServerPlayer target && event.getSource().getEntity() instanceof LivingEntity attacker
                && attacker != target && event.getSource().getDirectEntity() == attacker) {
            if (target.getDeltaMovement().horizontalDistanceSqr() < 0.0025) {
                trait(target, "thorns").ifPresent(value -> attacker.hurt(target.damageSources().thorns(target),
                        (float) value.number("amount", 2)));
            }
            int bane = has(target, "arthropod") ? baneLevel(attacker) : 0;
            if (bane > 0) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                        20 + target.getRandom().nextInt(10 * bane + 1), 3), attacker);
            }
        }
    }

    private static int baneLevel(LivingEntity attacker) {
        return attacker.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(net.minecraft.world.item.enchantment.Enchantments.BANE_OF_ARTHROPODS)
                .map(enchantment -> net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                        enchantment, attacker.getMainHandItem())).orElse(0);
    }

    @SubscribeEvent
    public static void onLightning(EntityStruckByLightningEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && has(player, "charged_by_lightning")) {
            CHARGED.put(player, true);
        }
    }

    @SubscribeEvent
    public static void projectileImpact(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof ServerPlayer player)
                || StoppedTime.holds(player)) {
            return;
        }
        if (has(player, "projectile_deflect") && event.getProjectile().deflect(
                ProjectileDeflection.REVERSE, player, event.getProjectile().getOwner(), false)) {
            event.setCanceled(true);
        } else {
            trait(player, "projectile_dodge_teleport").ifPresent(value -> {
                double distance = value.number("distance", 16);
                for (int i = 0; i < 16; i++) {
                    var random = player.getRandom();
                    Vec3 next = player.position().add((random.nextDouble() - 0.5) * 2 * distance,
                            random.nextInt(9) - 4, (random.nextDouble() - 0.5) * 2 * distance);
                    AABB there = player.getBoundingBox().move(next.subtract(player.position()));
                    if (FinishedChunks.areReadyForCollision(player.serverLevel(),
                            BlockPos.containing(there.minX, there.minY, there.minZ),
                            BlockPos.containing(there.maxX, there.maxY, there.maxZ))
                            && player.randomTeleport(next.x, next.y, next.z, true)) {
                        event.setCanceled(true);
                        return;
                    }
                }
            });
        }
    }
}
