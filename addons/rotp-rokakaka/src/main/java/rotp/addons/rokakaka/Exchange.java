package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import rotp.addons.rokakaka.ExchangeItem.Kind;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.init.ModStatusEffects;
import rotp.core.util.functions.DamageUtil;

final class Exchange {
    private static final TagKey<EntityType<?>> INELIGIBLE = TagKey.create(Registries.ENTITY_TYPE,
            RokakakaAddon.id("exchange_ineligible"));
    private static final TagKey<MobEffect> CURABLE = TagKey.create(Registries.MOB_EFFECT,
            RokakakaAddon.id("curable_by_original_rokakaka"));
    private static final TagKey<MobEffect> LOVE_TRAIN = TagKey.create(Registries.MOB_EFFECT, RokakakaAddon.id("love_train"));
    private static final double CONTACT_GAP = 1.4D;
    private static final int HEART = 6;
    private static final int TORSO = 5;

    enum PvpMode { ALLOW_ALL, HOSTILE_ONLY, NEVER_PLAYERS }

    static ModConfigSpec.EnumValue<PvpMode> pvpMode;

    private Exchange() {}

    static void configure(ModConfigSpec.Builder builder) {
        builder.push("exchange");
        pvpMode = builder.comment("HOSTILE_ONLY allows retaliation against the last attacker for five seconds.",
                        "Server PvP and team friendly fire always apply.")
                .defineEnum("newRokakakaPvpMode", PvpMode.ALLOW_ALL);
        builder.pop();
    }

    static void register(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, Exchange::feed);
        NeoForge.EVENT_BUS.addListener(Exchange::stopAutonomousUse);
    }

    private static void stopAutonomousUse(LivingEntityUseItemEvent.Start event) {
        if (event.getItem().getItem() instanceof ExchangeItem && !(event.getEntity() instanceof Player)) {
            event.setCanceled(true);
        }
    }

    static boolean loveTrain(LivingEntity entity) {
        return entity.getActiveEffects().stream().anyMatch(effect -> effect.getEffect().is(LOVE_TRAIN));
    }

    static boolean eligible(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel) || !entity.isAlive() || entity.isSpectator()
                || entity instanceof Player player && player.isCreative()
                || entity.getType().is(INELIGIBLE) || BossLikeEntities.is(entity)
                || EntityTimeRates.isPersonallyFrozen(entity)
                || loveTrain(entity) || StoneImmunity.applies(entity)) {
            return false;
        }
        LifeClassifier.Verdict verdict = LifeClassifier.of(entity);
        return verdict == LifeClassifier.Verdict.PLAYER || verdict == LifeClassifier.Verdict.LIFE;
    }

    static boolean tamedBy(LivingEntity mob, ServerPlayer player) {
        return mob instanceof OwnableEntity owned && player.getUUID().equals(owned.getOwnerUUID())
                && (mob instanceof TamableAnimal pet && pet.isTame()
                || mob instanceof AbstractHorse horse && horse.isTamed());
    }

    static boolean onWall(LivingEntity entity) {
        BlockPos below = entity.getBlockPosBelowThatAffectsMyMovement();
        return entity.level().hasChunkAt(below) && Plants.blessed(entity.level().getBlockState(below));
    }

    static double gapSquared(LivingEntity first, LivingEntity second) {
        AABB a = first.getBoundingBox();
        AABB b = second.getBoundingBox();
        double x = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double y = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double z = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return x * x + y * y + z * z;
    }

    static boolean contact(LivingEntity first, LivingEntity second) {
        return first != second && first.level() == second.level()
                && withinContactGap(gapSquared(first, second));
    }

    static boolean withinContactGap(double squaredGap) {
        // Account for rounding of world-space box edges before squaring the inclusive distance.
        double limit = CONTACT_GAP + Math.ulp((double) Level.MAX_LEVEL_SIZE);
        return squaredGap <= limit * limit;
    }

    @Nullable
    private static LivingEntity nearest(ServerPlayer user) {
        return user.level().getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(CONTACT_GAP + 1.0E-7D),
                        target -> contact(user, target) && eligible(target)
                                && !Pairings.open(target))
                .stream().min(Comparator.comparingDouble((LivingEntity target) -> gapSquared(user, target))
                        .thenComparing(LivingEntity::getUUID)).orElse(null);
    }

    static void contactParticles(ServerPlayer user, LivingEntity target, int remaining) {
        var cue = contactCue(remaining);
        if (cue == null) return;
        Vec3 from = user.getBoundingBox().getCenter();
        Vec3 to = target.getBoundingBox().getCenter();
        Vec3 point = from.lerp(to, 1.0 - (remaining % 20) / 20.0);
        Vec3 sideways = to.subtract(from).cross(new Vec3(0, 1, 0)).normalize();
        double angle = remaining * Math.PI / 10;
        Vec3 flake = point.add(sideways.scale(0.11 * Math.cos(angle))).add(0, 0.11 * Math.sin(angle), 0);
        user.serverLevel().sendParticles(cue == ContactCue.RIPPLE ? RokakakaParticles.CONTACT_EDDY.get()
                        : RokakakaParticles.STONE_FLAKE.get(), flake.x, flake.y, flake.z, 1, 0.03, 0.03, 0.03, 0.0);
    }

    enum ContactCue { FLAKE, RIPPLE }

    // Stone dust drifts across the gap every fourth tick; every fifth tick a pale crack ripple marks the contact (no beam).
    @Nullable
    static ContactCue contactCue(int remaining) {
        if (remaining % 5 == 0) return ContactCue.RIPPLE;
        return remaining % 4 == 0 ? ContactCue.FLAKE : null;
    }

    private static boolean refuse(ServerPlayer user, String reason) {
        user.displayClientMessage(Component.translatable("message.rotp_rokakaka.exchange." + reason), true);
        return false;
    }

    static boolean refuseContact(ServerPlayer user) {
        boolean immune = !user.level().getEntitiesOfClass(LivingEntity.class,
                user.getBoundingBox().inflate(CONTACT_GAP + 1.0E-7D), other -> other.isAlive()
                        && contact(user, other) && StoneImmunity.applies(other)).isEmpty();
        return refuse(user, immune ? "immune" : "no_contact");
    }

    static boolean preflight(ServerPlayer user, Kind kind) {
        if (!user.isAlive() || user.isSpectator()) return false;
        if (StoneImmunity.applies(user)) return refuse(user, "immune");
        if (EntityTimeRates.isPersonallyFrozen(user)) return refuse(user, "frozen");
        if (kind == Kind.ORIGINAL) return needsOriginal(user) || refuse(user, "healthy");
        if (kind == Kind.VIAL) return true;
        if (!eligible(user)) return refuse(user, "ineligible");
        if (Pairings.open(user)) return refuse(user, "pending");
        RokakakaState state = RokakakaState.get(user);
        if (user.level().getGameTime() < state.exchangeCooldownDeadlineGameTime) return refuse(user, "cooldown");
        if (kind == Kind.SAP) {
            if (state.rockDiseaseStage == 0 && worstZone(state) < 0) return refuse(user, "no_injury");
            LivingEntity target = nearest(user);
            if (target == null) return refuseContact(user);
            if (!pvpAllows(user, target)) return refuse(user, "protected");
        }
        return true;
    }

    private static void feed(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        // Only mobs are fed. Any other target falls through to the vanilla interaction and to eating it oneself.
        if (!(stack.getItem() instanceof ExchangeItem item) || !item.kind.fruit()
                || !(event.getTarget() instanceof Mob mob)) return;
        if (!event.getLevel().isClientSide()) {
            if (!(event.getEntity() instanceof ServerPlayer payer)
                    || !payer.isAlive() || payer.isSpectator() || EntityTimeRates.isPersonallyFrozen(payer)
                    || Pairings.open(mob)) return;
            if (StoneImmunity.applies(mob) || item.kind == Kind.NEW && StoneImmunity.applies(payer)) {
                refuse(payer, "immune");
                return;
            }
            if (!eligible(mob)) return;
            if (item.kind == Kind.NEW) {
                // An existing pairing on the feeder is precisely how the owner completes a pet fusion.
                long now = payer.level().getGameTime();
                String reason = !eligible(payer) ? "ineligible"
                        : !tamedBy(mob, payer) ? "not_tamed"
                        : !onWall(payer) || !onWall(mob) ? "off_soil"
                        : !contact(payer, mob) ? "too_far"
                        : now < RokakakaState.get(mob).exchangeCooldownDeadlineGameTime
                        || !Pairings.open(payer) && now < RokakakaState.get(payer).exchangeCooldownDeadlineGameTime ? "cooldown"
                        : null;
                if (reason != null) {
                    refuse(payer, reason);
                    return;
                }
                Pairings.enqueue(mob, payer, event.getHand(), stack);
            }
            else {
                if (mob.getTarget() == payer || mob instanceof Enemy && mob.isAggressive()) return;
                if (!needsOriginal(mob)) {
                    refuse(payer, "healthy");
                    return;
                }
                stack.consume(1, payer);
                long now = payer.level().getGameTime();
                RokakakaState.get(payer).lastUseGameTime = now;
                RokakakaState.get(mob).lastUseGameTime = now;
                original(mob);
                ExchangeFeedback.moment(ExchangeFeedback.Kind.ORIGINAL, payer, mob);
            }
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    static void nourish(ServerPlayer player) {
        player.getFoodData().eat(ExchangeItem.FRUIT);
    }

    private static boolean vialCures(Holder<MobEffect> effect) {
        return effect.is(MobEffects.POISON) || effect.is(MobEffects.WITHER)
                || effect.is(ModStatusEffects.BLEEDING) || effect.is(ModStatusEffects.MISSHAPEN_FACE)
                || effect.is(ModStatusEffects.MISSHAPEN_ARMS) || effect.is(ModStatusEffects.MISSHAPEN_LEGS);
    }

    private static boolean originalCures(Holder<MobEffect> effect) {
        return vialCures(effect) || effect.is(CURABLE) || effect.is(MobEffects.WEAKNESS)
                || effect.is(MobEffects.BLINDNESS) || effect.is(MobEffects.DIG_SLOWDOWN)
                || effect.is(MobEffects.MOVEMENT_SLOWDOWN) || effect.is(MobEffects.CONFUSION);
    }

    private static List<MobEffectInstance> clearEffects(LivingEntity user, Kind kind) {
        List<MobEffectInstance> removed = new ArrayList<>();
        for (MobEffectInstance effect : List.copyOf(user.getActiveEffects())) {
            boolean clear = switch (kind) {
                case ORIGINAL -> originalCures(effect.getEffect());
                case VIAL -> vialCures(effect.getEffect());
                case NEW -> effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL;
                case SAP -> false;
            };
            if (clear && user.removeEffect(effect.getEffect())) removed.add(effect);
        }
        return removed;
    }

    static boolean needsOriginal(LivingEntity eater) {
        return weight(eater) > 0 || ModList.get().isLoaded("rotp_t") && SpinCure.spinning(eater);
    }

    static void endSpin(LivingEntity eater) {
        if (ModList.get().isLoaded("rotp_t")) SpinCure.clear(eater);
    }

    static float weight(LivingEntity eater) {
        int curable = 0;
        for (var effect : eater.getActiveEffects()) {
            if (originalCures(effect.getEffect())) curable++;
        }
        return (eater.getMaxHealth() - eater.getHealth()) / eater.getMaxHealth() + 0.25F * curable;
    }

    static boolean emergency(LivingEntity eater) {
        return eater.getHealth() <= eater.getMaxHealth() * 0.25F
                || eater.hasEffect(ModStatusEffects.BLEEDING) || eater.hasEffect(MobEffects.WITHER);
    }

    static void original(LivingEntity eater) {
        original(eater, false);
    }

    static void original(LivingEntity eater, boolean rapid) {
        if (StoneImmunity.applies(eater)) return;
        float weight = weight(eater);
        clearEffects(eater, Kind.ORIGINAL);
        endSpin(eater);
        eater.setHealth(eater.getMaxHealth());
        float overflow = roll(eater, weight, rapid || weight >= 0.85F ? 2 : 1);
        if (overflow > 0) eater.hurt(RokakakaAddon.damage(eater, "rokakaka_petrification", null), overflow);
        RokakakaState.sync(eater);
    }

    // Returns the damage owed by a body with no zone left to petrify.
    private static float roll(LivingEntity target, float weight, int steps) {
        byte[] zones = RokakakaState.get(target).zoneSeverities;
        while (steps > 0) {
            int total = 0;
            for (int i = 0; i < TORSO; i++) {
                if (zones[i] < 2) total += 15;
            }
            int limit = TORSO;
            if (weight >= 0.60F || total == 0) {
                limit = zones.length;
                if (zones[TORSO] < 2) total += 15;
                if (zones[HEART] < 2) total += 10;
            }
            if (total == 0) return 10.0F;
            int choice = target.getRandom().nextInt(total);
            for (int i = 0; i < limit; i++) {
                if (zones[i] >= 2) continue;
                choice -= i == HEART ? 10 : 15;
                if (choice < 0) {
                    int add = Math.min(steps, 2 - zones[i]);
                    zones[i] += (byte) add;
                    steps -= add;
                    break;
                }
            }
        }
        return 0;
    }

    static void vial(ServerPlayer user) {
        if (StoneImmunity.applies(user)) return;
        clearEffects(user, Kind.VIAL);
        user.setHealth(user.getHealth() + 0.6F * user.getMaxHealth());
        RokakakaState state = RokakakaState.get(user);
        state.tempLimbZone = (byte) user.getRandom().nextInt(4);
        state.tempLimbRemainingOnlineTicks = 6000;
        state.neuroPetrification = (byte) Math.min(5, state.neuroPetrification + 1);
        if (state.neuroPetrification <= 2) user.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 40));
        RokakakaState.sync(user);
    }

    static boolean pvpAllows(ServerPlayer user, LivingEntity target) {
        if (!(target instanceof Player player)) return true;
        if (!user.serverLevel().getServer().isPvpAllowed() || !user.canHarmPlayer(player)) return false;
        return switch (pvpMode.get()) {
            case ALLOW_ALL -> true;
            case NEVER_PLAYERS -> false;
            case HOSTILE_ONLY -> user.getLastHurtByMob() == target
                    && user.tickCount - user.getLastHurtByMobTimestamp() <= 100;
        };
    }

    private static void copyEffect(ServerPlayer user, LivingEntity target, MobEffectInstance effect) {
        int duration = effect.isInfiniteDuration() ? 1200 : Math.min(1200, effect.getDuration());
        MobEffectInstance copy = new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(),
                effect.isAmbient(), effect.isVisible(), effect.showIcon());
        copy.getCures().clear();
        copy.getCures().addAll(effect.getCures());
        target.addEffect(copy, user);
    }

    static boolean transfer(ServerPlayer user, LivingEntity target) {
        return transfer(user, target, () -> {});
    }

    static boolean transfer(ServerPlayer user, LivingEntity target, Runnable payment) {
        if (StoneImmunity.applies(target)) return refuse(user, "immune");
        if (!contact(user, target) || !eligible(user) || !eligible(target)
                || Pairings.open(user) || Pairings.open(target) || !pvpAllows(user, target)) return false;
        // Damage listeners can kill the eater and drop the inventory before control returns.
        payment.run();
        Recovery recovery = Recovery.before(user);
        RokakakaState from = RokakakaState.get(user);
        RokakakaState to = RokakakaState.get(target);
        List<MobEffectInstance> removed = clearEffects(user, Kind.NEW);
        endSpin(user);
        float healed = user.getMaxHealth() - user.getHealth();
        user.setHealth(user.getMaxHealth());
        int severity = 0;
        int disease = from.rockDiseaseStage;
        boolean lethal = from.zoneSeverities[HEART] == 2 || disease == 4;
        for (int i = 0; i < from.zoneSeverities.length; i++) {
            severity += from.zoneSeverities[i];
            to.zoneSeverities[i] = (byte) Math.max(to.zoneSeverities[i], from.zoneSeverities[i]);
        }
        boolean clean = severity == 0 && disease == 0 && from.tempLimbZone < 0 && from.neuroPetrification == 0;
        to.neuroPetrification = (byte) Math.min(5, to.neuroPetrification + from.neuroPetrification);
        if (from.tempLimbZone >= 0 && from.tempLimbRemainingOnlineTicks >= to.tempLimbRemainingOnlineTicks) {
            to.tempLimbZone = from.tempLimbZone;
            to.tempLimbRemainingOnlineTicks = from.tempLimbRemainingOnlineTicks;
        }
        if (disease > 0) {
            int stage = target instanceof Player ? Math.max(2, disease) : disease;
            if (stage > to.rockDiseaseStage) to.disease(stage);
        }
        from.clearStone();
        from.disease(0);
        float overflow = 0;
        if (target instanceof Player) {
            removed.forEach(effect -> copyEffect(user, target, effect));
            if (clean && healed >= 4.0F) overflow = roll(target, healed / user.getMaxHealth() + 0.25F * removed.size(), 1);
        }
        recovery.exchanged(user);
        // A clean eater passes nothing lethal, so the overflow shares the nonlethal cap of the exchange.
        settle(user, target, healed + overflow, severity, disease, lethal, ExchangeFeedback.Kind.TRANSFER);
        return true;
    }

    private static int worstZone(RokakakaState state) {
        int worst = -1;
        for (int zone = HEART; zone >= 0; zone--) {
            if (state.zoneSeverities[zone] > (worst < 0 ? 0 : state.zoneSeverities[worst])) worst = zone;
        }
        return worst;
    }

    static ItemStack sap(ServerPlayer user, ItemStack stack) {
        if (StoneImmunity.applies(user)) return stack;
        LivingEntity target = nearest(user);
        if (target == null || !pvpAllows(user, target)) return stack;
        Recovery recovery = Recovery.before(user);
        RokakakaState from = RokakakaState.get(user);
        RokakakaState to = RokakakaState.get(target);
        int disease = from.rockDiseaseStage;
        int severity = 0;
        float healed = 0;
        boolean lethal = disease == 4;
        if (disease > 0) {
            if (disease > to.rockDiseaseStage) to.disease(disease);
            from.disease(0);
        }
        else {
            int zone = worstZone(from);
            if (zone < 0) return stack;
            severity = from.zoneSeverities[zone];
            lethal = zone == HEART && severity == 2;
            to.zoneSeverities[zone] = (byte) Math.max(severity, to.zoneSeverities[zone]);
            from.zoneSeverities[zone] = 0;
            healed = (user.getMaxHealth() - user.getHealth()) * 0.5F;
            user.setHealth(user.getHealth() + healed);
        }
        from.lastUseGameTime = user.level().getGameTime();
        from.exchangeCooldownDeadlineGameTime = from.lastUseGameTime + 600;
        user.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(stack.getItem()));
        ItemStack result = ItemUtils.createFilledResult(stack, user, new ItemStack(Items.STICK));
        recovery.exchanged(user);
        settle(user, target, healed, severity, disease, lethal, ExchangeFeedback.Kind.SAP);
        return result;
    }

    private static void settle(ServerPlayer user, LivingEntity target, float healed, int severity,
                               int disease, boolean lethal, ExchangeFeedback.Kind kind) {
        RokakakaState.sync(user);
        RokakakaState.sync(target);
        ExchangeFeedback.moment(kind, user, target);
        if (kind == ExchangeFeedback.Kind.TRANSFER && target instanceof Mob) {
            target.playSound(net.minecraft.sounds.SoundEvents.DEEPSLATE_BREAK, 1F, 1F);
        }
        DamageSource source = RokakakaAddon.damage(target, "rokakaka_exchange", user);
        float damage;
        if (target instanceof Player) {
            damage = lethal ? healed : DamageUtil.amountLeavingHealth(target, source, healed, 1.0F);
        }
        else {
            damage = disease >= 3 ? 100.0F : Math.max(healed, 12.0F) + 10.0F * severity;
        }
        if (damage > 0) target.hurt(source, damage);
    }
}
