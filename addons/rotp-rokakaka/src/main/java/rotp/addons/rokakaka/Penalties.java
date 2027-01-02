package rotp.addons.rokakaka;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.stand.StandStaminaModifiers;
import rotp.core.api.stand.StandSummonCommandBlocker;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.util.functions.DamageUtil;

final class Penalties {
    private static final int PERIOD = 1_800;
    private static final double DEVIATION = 0.0172275;
    static ModConfigSpec.IntValue ticksPerStage;
    static ModConfigSpec.BooleanValue lethal;

    private Penalties() {}

    static void configure(ModConfigSpec.Builder builder) {
        builder.push("rockDisease");
        ticksPerStage = builder.comment("Player ticks per stage of rock disease, excluding time offline.")
                .defineInRange("rockDiseaseTicksPerStage", 72_000, 1, Integer.MAX_VALUE);
        lethal = builder.comment("Allow terminal rock disease to take the last point of health.")
                .define("rockDiseaseLethal", true);
        builder.pop();
    }

    static void register(IEventBus bus) {
        LivingHandUseBlockers.register(RokakakaAddon.id("stone_offhand"), Penalties::blocked);
        StandStaminaModifiers.registerTickGain(RokakakaAddon.id("stone_lungs"),
                power -> severity(power.getUser(), 5) == 2 ? 0.85F : 1.0F);
        StandSummonCommandBlockers.register(RokakakaAddon.id("stone_stutter"), StandSummonCommandBlocker.withMessage(
                (user, power, summoning) -> summoning && stuttering(user),
                Component.translatable("message.rotp_rokakaka.summon_stutter")));
        StoneRepairs.register();
        var game = NeoForge.EVENT_BUS;
        game.addListener(Penalties::join);
        game.addListener(Penalties::jump);
        game.addListener(Penalties::breathe);
        game.addListener(Penalties::playerTick);
        game.addListener(Penalties::mobTick);
        game.addListener(EventPriority.LOWEST, Penalties::death);
        game.addListener(EventPriority.HIGHEST, Penalties::use);
        game.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickItem.class, Penalties::interact);
        game.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, Penalties::interact);
        game.addListener(EventPriority.HIGHEST, PlayerInteractEvent.EntityInteract.class, Penalties::interact);
        game.addListener(EventPriority.HIGHEST, PlayerInteractEvent.EntityInteractSpecific.class, Penalties::interact);
    }

    static void apply(LivingEntity entity) {
        RokakakaState state = RokakakaState.peek(entity);
        if (state == null || entity.level().isClientSide()) return;
        StoneImmunity.cleanse(entity, state);
        StoneAttributes.apply(entity, state);
        state.unapplied = false;
        if (state.effective(6) == 0) {
            state.heartMoving = false;
            state.heartTicks = 0;
            state.lastHeartPosition = null;
        } else if (state.lastHeartPosition == null) {
            state.lastHeartPosition = entity.position();
        }
    }

    private static int severity(LivingEntity entity, int zone) {
        RokakakaState state = entity == null ? null : RokakakaState.peek(entity);
        return state == null ? 0 : state.effective(zone);
    }

    private static boolean blocked(LivingEntity entity, InteractionHand hand) {
        return hand == InteractionHand.OFF_HAND && entity instanceof Player player
                && severity(player, 1 - StoneAttributes.mainArm(player)) == 2;
    }

    // The core queries physical hand availability for abilities. Vanilla use and feeding have separate entry points.
    private static void interact(PlayerInteractEvent event) {
        if (!blocked(event.getEntity(), event.getHand())) return;
        if (event instanceof PlayerInteractEvent.RightClickItem item) {
            item.setCancellationResult(InteractionResult.FAIL);
            item.setCanceled(true);
        } else if (event instanceof PlayerInteractEvent.RightClickBlock block) {
            block.setCancellationResult(InteractionResult.FAIL);
            block.setCanceled(true);
        } else if (event instanceof PlayerInteractEvent.EntityInteractSpecific specific) {
            specific.setCancellationResult(InteractionResult.FAIL);
            specific.setCanceled(true);
        } else if (event instanceof PlayerInteractEvent.EntityInteract entity) {
            entity.setCancellationResult(InteractionResult.FAIL);
            entity.setCanceled(true);
        } else return;
        clink(event.getEntity());
    }

    private static void clink(Player player) {
        ExchangeFeedback.offhand(player);
        player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                SoundEvents.STONE_HIT, player.getSoundSource(), 0.8F, 1.3F);
    }

    private static void use(LivingEntityUseItemEvent.Start event) {
        if (event.getHand() != InteractionHand.OFF_HAND || !(event.getEntity() instanceof Player player)) return;
        int stage = severity(player, 1 - StoneAttributes.mainArm(player));
        if (stage == 2) {
            event.setCanceled(true);
            clink(player);
        } else if (stage == 1 && event.getDuration() > 0 && completesByItself(event.getItem())) {
            // Bows, shields and tridents measure their charge from the remaining time. Only finished uses can be slowed.
            event.setDuration((int) Math.min(Integer.MAX_VALUE, (event.getDuration() * 3L + 1) / 2));
        }
    }

    private static boolean completesByItself(ItemStack stack) {
        UseAnim animation = stack.getUseAnimation();
        return animation == UseAnim.EAT || animation == UseAnim.DRINK;
    }

    private static void jump(LivingJumpEvent event) {
        if (!(event.getEntity() instanceof Player player) || !player.isSprinting()) return;
        if (severity(player, 2) != 2 && severity(player, 3) != 2) return;
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        player.addDeltaMovement(new Vec3(Mth.sin(yaw) * 0.2, 0, -Mth.cos(yaw) * 0.2));
    }

    private static void breathe(LivingBreatheEvent event) {
        if (event.canBreathe() || !(event.getEntity() instanceof Player player)) return;
        int stage = severity(player, 5);
        if (stage > 0) event.setConsumeAirAmount(event.getConsumeAirAmount() * (stage == 2 ? 4 : 2));
    }

    private static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof LivingEntity living) {
            // Transient modifiers are absent on deserialized mobs and dimension transfers.
            apply(living);
        } else if (!event.loadedFromDisk() && event.getEntity() instanceof AbstractArrow arrow
                && arrow.getOwner() instanceof LivingEntity owner && severity(owner, 4) == 2) {
            var random = arrow.getRandom();
            Vec3 motion = arrow.getDeltaMovement();
            double spread = DEVIATION * motion.length();
            arrow.setDeltaMovement(motion.add(random.triangle(0, spread), random.triangle(0, spread),
                    random.triangle(0, spread)));
        }
    }

    private static boolean stuttering(LivingEntity entity) {
        if (!(entity instanceof Player)) return false;
        var state = RokakakaState.peek(entity);
        return state != null && (state.neuroPetrification == 5 && inWindow(state.onlineTicks, 30)
                || state.rockDiseaseStage >= 2 && inWindow(state.rockDiseaseOnlineTicks, 20));
    }

    private static boolean inWindow(int ticks, int duration) {
        return ticks >= PERIOD && ticks % PERIOD < duration;
    }

    private static void playerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()) return;
        var state = RokakakaState.peek(player);
        if (state == null) return;
        if (StoneImmunity.cleanse(player, state)) {
            RokakakaState.sync(player);
            return;
        }
        boolean changed = temporaryLimb(state);
        if (state.neuroPetrification >= 3) {
            state.onlineTicks = advance(state.onlineTicks);
            if (state.neuroPetrification < 5 && state.onlineTicks % PERIOD == 0) {
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 40));
            }
        } else {
            state.onlineTicks = 0;
        }
        if (state.rockDiseaseStage > 0 && state.rockDiseaseStage < 4) {
            if (++state.rockDiseaseOnlineTicks >= ticksPerStage.get()) {
                state.disease(state.rockDiseaseStage + 1);
                changed = true;
            }
        } else if (state.rockDiseaseStage == 4) {
            state.rockDiseaseOnlineTicks = advance(state.rockDiseaseOnlineTicks);
            if (state.rockDiseaseOnlineTicks % 20 == 0) shards(player, 3);
            if (state.rockDiseaseOnlineTicks % 40 == 0) terminalDamage(player);
        }
        if (changed) RokakakaState.sync(player);
        else if (state.unapplied) RokakakaState.snapshot(player);
        else if (state.effective(0) != state.effective(1)) StoneAttributes.applyHands(player, state);
        if (player.isAlive()) heart(player, state);
    }

    private static int advance(int ticks) {
        return ticks == Integer.MAX_VALUE ? PERIOD + (ticks % PERIOD) + 1 : ticks + 1;
    }

    private static void terminalDamage(ServerPlayer player) {
        DamageSource source = RokakakaAddon.damage(player, "rokakaka_rock_disease", null);
        float amount = lethal.get() ? 1.0F : DamageUtil.amountLeavingHealth(player, source, 1.0F, 1.0F);
        if (amount > 0) player.hurt(source, amount);
    }

    private static void mobTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof Player)
                && !living.level().isClientSide() && living.isAlive()) {
            var state = RokakakaState.peek(living);
            if (state == null) return;
            if (StoneImmunity.cleanse(living, state)) {
                RokakakaState.sync(living);
                return;
            }
            // A transferred temporary limb runs on the mob's loaded ticks, as a player's runs on online ticks.
            if (temporaryLimb(state)) RokakakaState.sync(living);
            else if (state.unapplied) RokakakaState.snapshot(living);
            if (living.isAlive()) heart(living, state);
        }
    }

    private static boolean temporaryLimb(RokakakaState state) {
        if (state.tempLimbZone < 0 || --state.tempLimbRemainingOnlineTicks > 0) return false;
        state.tempLimbZone = -1;
        state.tempLimbRemainingOnlineTicks = 0;
        return true;
    }

    private static void heart(LivingEntity entity, RokakakaState state) {
        int stage = state.effective(6);
        if (stage == 0) return;
        if (stage == 1 && entity instanceof Player) {
            Vec3 previous = state.lastHeartPosition;
            state.lastHeartPosition = entity.position();
            boolean moving = previous != null && previous.distanceToSqr(entity.position()) >= 1.0E-8;
            if (state.heartMoving != moving) {
                state.heartMoving = moving;
                RokakakaState.snapshot(entity);
            }
            if (!moving) return;
        }
        if (++state.heartTicks >= (stage == 2 ? 20 : 60)) {
            state.heartTicks = 0;
            entity.hurt(RokakakaAddon.damage(entity, "rokakaka_petrification", null), 1.0F);
        }
    }

    private static void death(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Player) && severity(entity, 6) > 0) shards(entity, 18);
    }

    private static void shards(LivingEntity entity, int count) {
        if (entity.level() instanceof ServerLevel level) {
            // A player's own view draws these client-side below the camera (RokakakaMoments.bodyFlakes).
            for (var viewer : level.players()) {
                if (viewer == entity) continue;
                level.sendParticles(viewer, RokakakaParticles.STONE_SHARD.get(), false,
                        entity.getX(), entity.getY(0.5), entity.getZ(), count, 0.25, 0.4, 0.25, 0.06);
            }
        }
    }
}
