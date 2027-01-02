package rotp.addons.tomboftheboom;

import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.damage.LateDefences;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;

/** The blades belong to the wearer for thorns damage, and to the caster for recasting and Stand experience. */
@EventBusSubscriber(modid = TombOfTheBoomAddon.MOD_ID)
public final class Blademail extends MobEffect {
    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, TombOfTheBoomAddon.MOD_ID);
    public static final DeferredHolder<MobEffect, Blademail> EFFECT = EFFECTS.register("blademail", Blademail::new);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TombOfTheBoomAddon.MOD_ID);
    private static final Supplier<AttachmentType<UUID>> CASTER = ATTACHMENTS.register("blademail_caster",
            () -> AttachmentType.builder(() -> new UUID(0L, 0L)).serialize(UUIDUtil.CODEC).build());

    private Blademail() {
        super(MobEffectCategory.NEUTRAL, 0x91ABB8);
    }

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(Blademail::setup);
        LateDefences.register(TombOfTheBoomAddon.id("blademail_shell"), Blademail::pastShell);
    }

    private static void setup(FMLCommonSetupEvent event) {
        // Covers removal and players starting to track a wearer partway through the cast.
        event.enqueueWork(() -> ModStatusEffects.TRACKED_EFFECTS.add(EFFECT));
    }

    public static boolean showsSpikes(LivingEntity wearer) {
        return wearer.isAlive() && !wearer.isInvisible() && !wearer.isSpectator() && wearer.hasEffect(EFFECT);
    }

    public static boolean apply(LivingEntity user, LivingEntity target) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive() || !TombOfTheBoomAddon.hasStand(user)
                || target == null || target.level() != user.level() || !target.isAlive()) {
            return false;
        }
        if (target.hasEffect(EFFECT)) {
            return target.hasData(CASTER) && user.getUUID().equals(target.getData(CASTER)) && target.removeEffect(EFFECT);
        }
        boolean support = user instanceof Mob mob && CreatureBonds.relation(mob, target).isFriendly();
        boolean landed = false;
        if (target != user && !support) {
            float burst = (float) (ArmorConfig.burstDamage.getAsDouble()
                    + Blood.tier(user, target) * ArmorConfig.burstPerTier.getAsDouble());
            if (burst > 0) {
                if (!TombCombat.hit(user, target, burst)) return false;
                landed = true;
            }
        }
        if (!target.isAlive()) {
            return true;
        }
        MobEffectInstance blades = new MobEffectInstance(EFFECT, ArmorConfig.bladeDuration.getAsInt(), 0, false, false, false);
        if (!StandStatusOrigins.apply(target, blades, user)) {
            // A resisted follow-up does not refund an enemy burst that already landed.
            return landed;
        }
        target.setData(CASTER, user.getUUID());
        StandPower.addExp(user, ArmorConfig.castExperience.get().floatValue());
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.TRIDENT_THROW.value(),
                target.getSoundSource(), 0.8F, 1.25F);
        level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), target.getX(), target.getY(0.5), target.getZ(),
                18, target.getBbWidth() * 0.4, target.getBbHeight() * 0.3, target.getBbWidth() * 0.4, 0.08);
        return true;
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % ArmorConfig.contactInterval.getAsInt() == 0;
    }

    @Override
    public boolean applyEffectTick(LivingEntity wearer, int amplifier) {
        if (wearer.level() instanceof ServerLevel level && wearer.isAlive()) {
            StandPower caster = caster(level, wearer);
            double reach = ArmorConfig.contactReach.getAsDouble();
            float contact = ArmorConfig.contactDamage.get().floatValue();
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, wearer.getBoundingBox().inflate(reach))) {
                if (thorns(wearer, other, caster, contact) && caster != null) {
                    caster.addExp(ArmorConfig.contactExperience.get().floatValue());
                }
            }
        }
        return true;
    }

    @SubscribeEvent
    public static void protect(LivingDamageEvent.Pre event) {
        event.setNewDamage(pastShell(event.getEntity(), event.getSource(), event.getNewDamage()));
    }

    /** What the wearer's own shell leaves of a blow, also asked before it lands: changes nothing, server only. */
    static float pastShell(LivingEntity wearer, DamageSource source, float amount) {
        if (!(wearer.level() instanceof ServerLevel) || !wearer.hasEffect(EFFECT) || !wearer.hasData(CASTER)
                || !wearer.getUUID().equals(wearer.getData(CASTER)) || !stoppedByShell(source)) return amount;
        return (float) (amount * (1.0 - ArmorConfig.shellReduction.getAsDouble()));
    }

    private static boolean stoppedByShell(DamageSource source) {
        if (source instanceof StandLinkDamageSource link) source = link.actualSource;
        if (source.is(DamageTypeTags.IS_FIRE) || source.is(Tags.DamageTypes.IS_MAGIC)
                || source.is(DamageTypeTags.IS_EXPLOSION)) return false;
        // A projectile carries its own material. Never infer it from the shooter's current hand.
        if (source.getDirectEntity() instanceof Projectile shot) return Iron.metal(shot);
        if (!(source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || source.is(DamageTypes.PLAYER_ATTACK) || source.is(ModDamageTypes.STAND_ATTACK))) return false;
        LivingEntity attacker = DamageUtil.getMeleeAttacker(source);
        if (attacker == null) return false;
        ItemStack weapon = attacker.getWeaponItem();
        return weapon.isEmpty() || Iron.metal(weapon);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void reflect(LivingDamageEvent.Post event) {
        LivingEntity wearer = event.getEntity();
        DamageSource source = event.getSource() instanceof StandLinkDamageSource link ? link.actualSource : event.getSource();
        if (!(wearer.level() instanceof ServerLevel level) || !wearer.hasEffect(EFFECT)
                || event.getNewDamage() <= 0.0F || source.is(DamageTypes.THORNS)) {
            return;
        }
        LivingEntity attacker = DamageUtil.getMeleeAttacker(source);
        if (attacker != null) {
            thorns(wearer, StandUtil.getStandUser(attacker), caster(level, wearer),
                    event.getNewDamage() * ArmorConfig.reflection.get().floatValue());
        }
    }

    private static boolean thorns(LivingEntity wearer, LivingEntity other, StandPower caster, float amount) {
        if (amount <= 0 || !other.isAlive()) return false;
        LivingEntity target = StandUtil.getStandUser(other);
        if (target == StandUtil.getStandUser(wearer) || !JojoModUtil.canHarm(wearer, other)) return false;
        if (wearer.hasData(CASTER)) {
            UUID owner = wearer.getData(CASTER);
            if (owner.equals(target.getUUID()) || target instanceof net.minecraft.world.entity.OwnableEntity pet
                    && owner.equals(pet.getOwnerUUID())) return false;
        }
        // An enemy wears the spikes but cannot turn them against the caster's side.
        if (caster != null) {
            LivingEntity user = caster.getUser();
            if (target == user || user.isAlliedTo(target) || TombCombat.protectedFromMob(user, target)
                    || user instanceof Player player && target instanceof Player ally && !player.canHarmPlayer(ally)) {
                return false;
            }
        }
        try (var damage = StandDamageContext.enter(caster)) {
            if (!DamageUtil.hurtThroughInvulTicks(other, wearer.damageSources().thorns(wearer), amount)) return false;
        }
        wearer.level().playSound(null, other.getX(), other.getY(), other.getZ(),
                SoundEvents.CHAIN_HIT, wearer.getSoundSource(), 0.5F, 1.35F);
        return true;
    }

    private static StandPower caster(ServerLevel level, LivingEntity wearer) {
        if (!wearer.hasData(CASTER)) return null;
        UUID id = wearer.getData(CASTER);
        // A caster in another dimension still decides whom the blades spare.
        if (level.getEntity(id) instanceof LivingEntity user && TombOfTheBoomAddon.hasStand(user)) return StandPower.get(user);
        for (ServerLevel other : level.getServer().getAllLevels()) {
            if (other != level && other.getEntity(id) instanceof LivingEntity user && TombOfTheBoomAddon.hasStand(user)) {
                return StandPower.get(user);
            }
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void removed(MobEffectEvent.Remove event) {
        if (event.getEffect().is(EFFECT)) {
            event.getEntity().removeData(CASTER);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void expired(MobEffectEvent.Expired event) {
        MobEffectInstance effect = event.getEffectInstance();
        if (effect != null && effect.getEffect().is(EFFECT)) {
            event.getEntity().removeData(CASTER);
        }
    }
}
