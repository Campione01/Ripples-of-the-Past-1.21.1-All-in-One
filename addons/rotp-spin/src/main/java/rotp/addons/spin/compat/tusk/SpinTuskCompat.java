package rotp.addons.spin.compat.tusk;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.breaker.BallBreakerAddon;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.power.SpinData;
import rotp.core.api.entity.PlayerDataCarryOver;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class SpinTuskCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MOD_ID = "rotp_t";
    private static final String INFUSION = "rotp_spin_tusk_herb_ticks";
    private static final TagKey<Item> HERBS = TagKey.create(Registries.ITEM, SpinAddon.id("tusk_nail_herbs"));
    private static final ResourceKey<MobEffect> INFINITE = ResourceKey.create(Registries.MOB_EFFECT,
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "infinite_spin"));
    private static volatile Api api;

    private SpinTuskCompat() {}

    public static void register(IEventBus bus) {
        if (!ModList.get().isLoaded(MOD_ID)) return;
        bus.addListener(SpinTuskCompat::setup);
        PlayerDataCarryOver.register(INFUSION);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            try {
                api = Api.resolve();
                NeoForge.EVENT_BUS.addListener(SpinTuskCompat::join);
                NeoForge.EVENT_BUS.addListener(SpinTuskCompat::chew);
                NeoForge.EVENT_BUS.addListener(SpinTuskCompat::tick);
                NeoForge.EVENT_BUS.addListener(SpinTuskCompat::reportGoldenSpin);
            } catch (ReflectiveOperationException | LinkageError error) {
                LOGGER.warn("Spin's optional Tusk compatibility is disabled: unsupported Tusk API", error);
            }
        });
    }

    private static void join(EntityJoinLevelEvent event) {
        Api bridge = api;
        if (bridge == null || event.loadedFromDisk() || event.getLevel().isClientSide()
                || !SpinConfig.COMPAT_TUSK_ENABLED.get() || !bridge.nailType().isInstance(event.getEntity())
                || !(event.getEntity() instanceof Projectile nail) || !(nail.getOwner() instanceof LivingEntity owner)) return;
        int lesson = SpinData.effectiveLessonOf(owner);
        if (lesson < 4 || SpinData.goldenMultiplier(event.getLevel(), owner, false) <= 1) return;
        int charge = (lesson >= 5 ? SpinConfig.COMPAT_TUSK_CHARGE_5 : SpinConfig.COMPAT_TUSK_CHARGE_4).get();
        if (charge <= 0) return;
        try {
            bridge.addNailSpinCharge().invoke(null, nail, charge);
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
        }
    }

    private static void chew(PlayerInteractEvent.RightClickItem event) {
        Api bridge = api;
        if (bridge == null || !SpinConfig.COMPAT_TUSK_ENABLED.get()
                || !SpinConfig.COMPAT_TUSK_HERBS_ENABLED.get() || !event.getItemStack().is(HERBS)) return;
        Player player = event.getEntity();
        try {
            if (!(boolean) bridge.isTuskUser().invoke(null, player)) return;
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var tag = player.getPersistentData();
        int duration = SpinConfig.COMPAT_TUSK_HERB_DURATION.get();
        tag.putInt(INFUSION, TuskHerbRules.extendInfusion(tag.getInt(INFUSION), duration,
                duration * SpinConfig.COMPAT_TUSK_HERB_MAX_STACK.get()));
        event.getItemStack().consume(1, player);
        level.playSound(null, player, SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.6F, 1.2F);
    }

    private static void tick(PlayerTickEvent.Post event) {
        Api bridge = api;
        Player player = event.getEntity();
        if (bridge == null || player.level().isClientSide()) return;
        var tag = player.getPersistentData();
        int remaining = tag.getInt(INFUSION);
        if (remaining > 0) {
            if (--remaining == 0) tag.remove(INFUSION);
            else tag.putInt(INFUSION, remaining);
        }
        if (!SpinConfig.COMPAT_TUSK_ENABLED.get() || !SpinConfig.COMPAT_TUSK_HERBS_ENABLED.get()) return;
        int interval = SpinConfig.COMPAT_TUSK_HERB_INTERVAL.get();
        if (!TuskHerbRules.growsNailThisTick(remaining, interval, 0, TuskHerbRules.MAX_NAILS)) return;
        try {
            if ((boolean) bridge.isTuskUser().invoke(null, player)) {
                bridge.regrowOneNail().invoke(null, player);
            }
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
        }
    }

    private static void reportGoldenSpin(ServerTickEvent.Post event) {
        Api bridge = api;
        if (bridge == null || !SpinConfig.COMPAT_TUSK_ENABLED.get()) return;
        try {
            // A frozen player skips PlayerTickEvent.Post but still needs the last sampled gallop reported.
            for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
                if (!(boolean) bridge.isTuskUser().invoke(null, player)) continue;
                SpinData data = SpinData.of(player).orElse(null);
                bridge.reportGoldenSpin().invoke(null, player, data != null && data.hasGallopSuperSpin(),
                        data != null ? data.gallopProgress() : 0.0F);
            }
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
        }
    }

    public static void beforeSpinningHit(LivingEntity victim, LivingEntity owner, boolean chipped) {
        Api bridge = api;
        if (bridge == null || !(victim.level() instanceof ServerLevel level) || !SpinConfig.COMPAT_TUSK_ENABLED.get()) return;
        try {
            if (!TuskInfiniteRules.counterRotates(SpinConfig.COMPAT_TUSK_COUNTER_ENABLED.get(),
                    (boolean) bridge.isInfiniteSpinning().invoke(null, victim), chipped, SpinData.effectiveLessonOf(owner),
                    SpinConfig.COMPAT_TUSK_INFINITE_LESSON.get(), SpinConfig.COMPAT_TUSK_COUNTER_NEEDS_SUPER_SPIN.get(),
                    hasSuperSpin(owner))) return;
            if (!(boolean) bridge.clearInfiniteSpin().invoke(null, victim)) return;
            if (victim.getVehicle() instanceof LivingEntity mount) {
                bridge.clearInfiniteSpin().invoke(null, mount);
            }
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
            return;
        }
        level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY(0.5), victim.getZ(), 12,
                victim.getBbWidth() * 0.5, victim.getBbHeight() * 0.3, victim.getBbWidth() * 0.5, 0.2);
        level.playSound(null, victim, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.4F, 1.8F);
    }

    /**
     * SBR ch. 86: Tusk ACT4 crosses D4C's Love Train only with the perfect Golden Spin. For ACT4 that is its user's
     * horseback full-gallop Super Spin (BallBreakerAddon.isPerfectGoldenSpin); our Tusk has no perfect nail or ball,
     * so the other half never applies to it.
     */
    public static boolean carriesPerfectGoldenSpin(@Nullable Entity owner) {
        Api bridge = api;
        if (bridge == null || !SpinConfig.COMPAT_TUSK_ENABLED.get() || !(owner instanceof LivingEntity user)
                || user.level().isClientSide()) return false;
        try {
            return (boolean) bridge.isAct4User().invoke(null, user)
                    && BallBreakerAddon.isPerfectGoldenSpin(
                            SpinData.of(user).map(SpinData::hasGallopSuperSpin).orElse(false), false);
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
            return false;
        }
    }

    /** Assaults carry the charge they started with. Ordinary strikes use the current gallop. */
    public static boolean act4StrikeCarriesPerfectGoldenSpin(DamageSource source) {
        Api bridge = api;
        if (bridge == null || !SpinConfig.COMPAT_TUSK_ENABLED.get() || !source.is(ModDamageTypes.STAND_ATTACK)
                || !(source.getDirectEntity() instanceof StandEntity stand) || !bridge.standType().isInstance(stand)
                || stand.level().isClientSide()) return false;
        try {
            return (boolean) bridge.isNailAssaultBusy().invoke(stand)
                    ? (boolean) bridge.hasGoldenAssault().invoke(stand)
                    : carriesPerfectGoldenSpin(stand.getUser());
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
            return false;
        }
    }

    public static boolean isInfiniteRotation(@Nullable MobEffectInstance effect) {
        return effect != null && effect.getEffect().is(INFINITE);
    }

    public static boolean infiniteSpinAppliedWithPerfectGoldenSpin(LivingEntity victim) {
        Api bridge = api;
        if (bridge == null || !SpinConfig.COMPAT_TUSK_ENABLED.get() || victim.level().isClientSide()) return false;
        try {
            return (boolean) bridge.infiniteSpinAppliedWithPerfectGoldenSpin().invoke(null, victim);
        } catch (ReflectiveOperationException error) {
            disable(bridge, error);
            return false;
        }
    }

    private static boolean hasSuperSpin(LivingEntity owner) {
        return SpinData.of(owner).map(data -> data.hasSuperSpin(owner.level().getGameTime())).orElse(false);
    }

    private static synchronized void disable(Api failed, ReflectiveOperationException error) {
        if (api == failed) {
            api = null;
            LOGGER.warn("Spin's optional Tusk compatibility stopped after a Tusk API failure", error);
        }
    }

    private record Api(Class<?> nailType, Class<?> standType, Method isTuskUser, Method isAct4User,
            Method addNailSpinCharge, Method regrowOneNail, Method reportGoldenSpin, Method isInfiniteSpinning,
            Method infiniteSpinAppliedWithPerfectGoldenSpin, Method clearInfiniteSpin,
            Method isNailAssaultBusy, Method hasGoldenAssault) {
        static Api resolve() throws ReflectiveOperationException {
            Class<?> type = Class.forName("rotp.addons.tusk.compat.TuskSpinApi", false, SpinTuskCompat.class.getClassLoader());
            Class<?> nail = (Class<?>) requireMethod(type, "nailEntityClass", Class.class).invoke(null);
            Class<?> stand = (Class<?>) requireMethod(type, "standEntityClass", Class.class).invoke(null);
            if (nail == null || stand == null || !Projectile.class.isAssignableFrom(nail)
                    || !StandEntity.class.isAssignableFrom(stand)) {
                throw new ReflectiveOperationException("Unsupported Tusk entity classes");
            }
            Api bridge = new Api(nail, stand,
                    requireMethod(type, "isTuskUser", boolean.class, LivingEntity.class),
                    requireMethod(type, "isAct4User", boolean.class, LivingEntity.class),
                    requireMethod(type, "addNailSpinCharge", void.class, Entity.class, int.class),
                    requireMethod(type, "regrowOneNail", boolean.class, Player.class),
                    requireMethod(type, "reportGoldenSpin", void.class, LivingEntity.class, boolean.class, float.class),
                    requireMethod(type, "isInfiniteSpinning", boolean.class, LivingEntity.class),
                    requireMethod(type, "infiniteSpinAppliedWithPerfectGoldenSpin", boolean.class, LivingEntity.class),
                    requireMethod(type, "clearInfiniteSpin", boolean.class, LivingEntity.class),
                    requireStandFlag(stand, "isNailAssaultBusy"),
                    requireStandFlag(stand, "hasGoldenAssault"));
            BiConsumer<LivingEntity, Float> consumer = SpinData::consumeGallop;
            requireMethod(type, "registerGallopConsumer", void.class, BiConsumer.class).invoke(null, consumer);
            return bridge;
        }

        private static Method requireStandFlag(Class<?> stand, String name) throws NoSuchMethodException {
            Method method = stand.getMethod(name);
            if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != boolean.class) {
                throw new NoSuchMethodException(stand.getName() + "." + name);
            }
            return method;
        }

        private static Method requireMethod(Class<?> type, String name, Class<?> returnType, Class<?>... parameters)
                throws NoSuchMethodException {
            Method method = type.getMethod(name, parameters);
            if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != returnType) {
                throw new NoSuchMethodException(type.getName() + "." + name);
            }
            return method;
        }
    }
}
