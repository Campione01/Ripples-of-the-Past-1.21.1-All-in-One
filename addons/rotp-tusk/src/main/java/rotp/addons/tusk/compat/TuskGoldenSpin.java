package rotp.addons.tusk.compat;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

public final class TuskGoldenSpin {
    private static final int FULL_AMOUNT = 800;
    private static final int REPORT_TIMEOUT = 2;
    private static final int SYNC_INTERVAL = 2;
    private static final Map<LivingEntity, View> VIEWS = new WeakHashMap<>();

    private TuskGoldenSpin() {}

    public static void clearAll(MinecraftServer server) {
        VIEWS.keySet().removeIf(user -> user.getServer() == server);
    }

    public static boolean active(LivingEntity user) {
        View view = freshView(user);
        return view != null && view.perfect(user);
    }

    public static int amount(LivingEntity user) {
        View view = freshView(user);
        if (view == null) {
            return 0;
        }
        return view.perfect(user) ? FULL_AMOUNT : view.progressAmount;
    }

    // Called once at launch, after the move has captured its full-gallop state.
    public static void spend(LivingEntity user, float fraction) {
        TuskSpinApi.consumeGallop(user, fraction);
        View view = VIEWS.get(user);
        view.gallopSuperSpin = false;
        view.progressAmount = Math.round(FULL_AMOUNT * (1.0F - fraction));
        update(user, (ServerLevel) user.level(), view);
    }

    static void report(LivingEntity user, boolean gallopSuperSpin, float gallopProgress) {
        if (user == null || !(user.level() instanceof ServerLevel level)
                || !user.isAlive() || !TuskAddon.isTuskUser(user)) {
            return;
        }
        View view = VIEWS.computeIfAbsent(user, ignored -> new View());
        view.reportTick = level.getGameTime();
        float progress = Float.isFinite(gallopProgress) ? Math.clamp(gallopProgress, 0.0F, 1.0F) : 0.0F;
        view.gallopSuperSpin = gallopSuperSpin && progress == 1.0F;
        view.progressAmount = (int) (FULL_AMOUNT * progress);
        view.observeMount(user, view.reportTick);
        update(user, level, view);
    }

    public static void tick(LivingEntity user) {
        if (user != null && user.level() instanceof ServerLevel level) {
            View view = VIEWS.get(user);
            if (view != null) {
                update(user, level, view);
            }
        }
    }

    private static View freshView(LivingEntity user) {
        if (user == null || !(user.level() instanceof ServerLevel level)) {
            return null;
        }
        View view = VIEWS.get(user);
        return view != null && view.fresh(user, level.getGameTime()) ? view : null;
    }

    private static void update(LivingEntity user, ServerLevel level, View view) {
        long tick = level.getGameTime();
        boolean fresh = view.fresh(user, tick);
        boolean active = fresh && view.perfect(user);
        int amount = fresh ? view.progressAmount : 0;
        if (active) {
            amount = FULL_AMOUNT;
        }
        boolean activeChanged = active != view.active;
        view.active = active;

        Entity vehicle = user.getVehicle();
        UUID mountId = vehicle != null ? vehicle.getUUID() : null;
        if (!Objects.equals(mountId, view.voicedMount)) {
            view.voicedMount = null;
        }
        if (active && activeChanged) {
            level.playSound(null, user.blockPosition(), TuskAddon.CAVALRY_SPIN_READY.get(),
                    user.getSoundSource(), 1.0F, 1.0F);
            level.sendParticles(ParticleTypes.END_ROD, user.getX(), user.getEyeY(), user.getZ(),
                    20, 0.4, 0.4, 0.4, 0.4);
            if (mountId != null && view.voicedMount == null) {
                view.voicedMount = mountId;
                level.playSound(null, user, TuskAddon.JOHNNY_GOLDEN_SPIN.get(), SoundSource.VOICE, 1.0F, 1.0F);
            }
        }

        if (activeChanged || amount != view.syncedAmount
                && (amount == 0 || amount == FULL_AMOUNT || tick - view.syncTick >= SYNC_INTERVAL)) {
            view.syncedAmount = amount;
            view.syncTick = tick;
            TuskState state = TuskAddon.state(user);
            if (state != null) {
                state.sync();
            }
        }
    }

    private static final class View {
        private long reportTick;
        private boolean gallopSuperSpin;
        private int progressAmount;
        private boolean active;
        private int syncedAmount;
        private long syncTick = -SYNC_INTERVAL;
        private UUID voicedMount;
        private UUID sampledMount;
        private long mountedSampleTick = -REPORT_TIMEOUT;

        private void observeMount(LivingEntity user, long tick) {
            if (!gallopSuperSpin) {
                sampledMount = null;
                mountedSampleTick = -REPORT_TIMEOUT;
            }
            if (user.getVehicle() instanceof AbstractHorse horse && horse.isAlive() && !horse.isRemoved()) {
                if (sampledMount == null) {
                    sampledMount = horse.getUUID();
                }
                if (sampledMount.equals(horse.getUUID())) {
                    // Spin keeps reporting while frozen, but only a ticking mount can refresh its gallop sample.
                    if (!TimeStopState.shouldFreezeOnServer(horse) && !TimeStopState.shouldFreezeOnServer(user)) {
                        mountedSampleTick = tick;
                    } else if (user.zza <= 0.0F) {
                        mountedSampleTick = -REPORT_TIMEOUT;
                    }
                    return;
                }
            }
            mountedSampleTick = -REPORT_TIMEOUT;
        }

        private boolean fresh(LivingEntity user, long tick) {
            return recent(reportTick, tick) && user.isAlive() && TuskAddon.isTuskUser(user)
                    && mountedSourceValid(user, tick);
        }

        private boolean mountedSourceValid(LivingEntity user, long tick) {
            if (sampledMount == null) {
                return true;
            }
            return user.getVehicle() instanceof AbstractHorse horse && horse.isAlive() && !horse.isRemoved()
                    && sampledMount.equals(horse.getUUID()) && recent(mountedSampleTick, tick)
                    && (user.zza > 0.0F || !TimeStopState.shouldFreezeOnServer(horse));
        }

        private static boolean recent(long sampleTick, long tick) {
            long age = tick - sampleTick;
            return age >= 0 && age < REPORT_TIMEOUT;
        }

        private boolean perfect(LivingEntity user) {
            if (!gallopSuperSpin || TuskAddon.act(user) != TuskAddon.ACT_4) {
                return false;
            }
            StandPower power = StandPower.get(user);
            return power != null && power.getResolveLevel() >= 3;
        }
    }
}
