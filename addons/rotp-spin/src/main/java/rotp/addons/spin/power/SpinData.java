package rotp.addons.spin.power;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.ability.SpinLessonAbilities;
import rotp.addons.spin.ability.SpinMountDash;
import rotp.addons.spin.ability.SpinScan;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.power.SpinPage.SkillStatus;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class SpinData extends PlayerPowerData {
    public static final int MAX_MASTERY = 1000;
    public static final int BALL_HIT_MASTERY = 8;
    public static final int TECHNIQUE_MASTERY = 12;
    public static final int CHARGED_HIT_MASTERY = 15;

    private static final int MAX_COOLDOWNS = 32;
    private static final int MIGRATION_VERSION = 2;
    private static final int LESSONS_ACTIVE = 1;
    private static final int STANDALONE_VIBRATION = 2;
    private static final int RIGHT_EYE_HELD = 4;

    private int lesson = SpinLessons.FIRST;
    private int ballHits, hijacks, goldenHits;
    private int mastery, gallopMasteryTicks;
    private long learnedSkills;
    private boolean migratedClaimPending;
    private Overwrite overwrite = Overwrite.NONE;
    private long handFrameUntil;
    private int handFrameDuration;
    private int gallopHalfTicks, slowTicks;
    private double horseSpeed, horseX, horseZ;
    private Entity lastHorse;
    private long detourUntil;
    private int detourDuration;
    private final Map<String, Cooldown> cooldowns = new HashMap<>();
    private float syncedEnergy, syncedMax, syncedCost;
    private int syncedLesson = SpinLessons.FIRST;
    private int syncedChargeTicks;
    private float syncedChippedMax;
    private int syncedMastery;
    private int syncedSkillFlags = LESSONS_ACTIVE;
    private long syncedSealedSkills;
    private PracticeRequirements syncedPractice = new PracticeRequirements(0, 0, 0, 0);
    private Progress syncedProgress = new Progress(0, 0, false, 0, 0, 0, 0);

    public SpinData() {
        super(SpinAddon.SPIN.get());
    }

    public static Optional<SpinData> of(LivingEntity user) {
        return PlayerPower.getPowerData(user, SpinAddon.SPIN);
    }

    public static int lessonOf(LivingEntity user) {
        return of(user).map(SpinData::lesson).orElse(0);
    }

    public static int effectiveLessonOf(LivingEntity user) {
        return of(user).map(data -> data.effectiveLesson(user)).orElse(0);
    }

    public int lesson() { return lesson; }
    public int ballHits() { return ballHits; }
    public int hijacks() { return hijacks; }
    public int goldenHits() { return goldenHits; }
    public int mastery() { return mastery; }

    public int effectiveLesson(LivingEntity user) {
        return user.level().isClientSide() ? syncedLesson : effectiveLesson();
    }

    private int effectiveLesson() {
        int base = SpinConfig.LESSONS_ENABLED.get() ? lesson : SpinLessons.MAX;
        return SpinLessons.clamp(base + overwrite.lessonDelta());
    }

    public int effectiveMastery(LivingEntity user) {
        return user.level().isClientSide() ? syncedMastery : Math.min(MAX_MASTERY, mastery + overwrite.masteryBonus());
    }

    private static int masteryFloor(int lesson) {
        return switch (lesson) {
            case 2 -> 100;
            case 3 -> 250;
            case 4 -> 450;
            case 5 -> 750;
            default -> 0;
        };
    }

    private static int legacyMastery(int lesson) {
        return switch (lesson) {
            case 2 -> 150;
            case 3 -> 350;
            case 4 -> 600;
            case 5 -> MAX_MASTERY;
            default -> 0;
        };
    }

    public void awardMastery(LivingEntity user, int points) {
        if (!user.level().isClientSide() && addMastery(points)) syncPlayer(user);
    }

    private boolean addMastery(int points) {
        int gain = Mth.clamp(points, 0, MAX_MASTERY - mastery);
        mastery += gain;
        return gain > 0;
    }

    public boolean hasSkill(LivingEntity user, SpinSkill skill) {
        int flags;
        if (user.level().isClientSide()) flags = syncedSkillFlags;
        else if (skill == SpinSkill.THROW_SCANNING_BALL || skill == SpinSkill.VIBRATION_SENSE) flags = skillFlags(user);
        else flags = SpinConfig.LESSONS_ENABLED.get() ? LESSONS_ACTIVE : 0;
        return hasSkill(user, skill, flags);
    }

    private boolean hasSkill(LivingEntity user, SpinSkill skill, int flags) {
        if (isSealed(user, skill)) return false;
        if (skill == SpinSkill.THROW_SCANNING_BALL) return (flags & RIGHT_EYE_HELD) != 0;
        if (skill == SpinSkill.VIBRATION_SENSE && (flags & STANDALONE_VIBRATION) == 0) return false;
        return effectiveLesson(user) >= skill.lesson()
                && (skill.source() == SpinSkill.Source.LESSON || (flags & LESSONS_ACTIVE) == 0
                        || (learnedSkills & skill.flag()) != 0);
    }

    public boolean isSealed(LivingEntity user, SpinSkill skill) {
        return user.level().isClientSide() ? (syncedSealedSkills & skill.flag()) != 0 : overwrite.sealedSkills().contains(skill);
    }

    private int skillFlags(LivingEntity user) {
        if (user.level().isClientSide()) return syncedSkillFlags;
        int flags = SpinConfig.LESSONS_ENABLED.get() ? LESSONS_ACTIVE : 0;
        if (SpinScan.hasStandaloneVibrationSense()) flags |= STANDALONE_VIBRATION;
        if (SpinScan.hasRightEye(user)) flags |= RIGHT_EYE_HELD;
        return flags;
    }

    public SpinPage page(LivingEntity user) {
        var teacher = SpinTeachers.nearest(user);
        int flags = skillFlags(user);
        long claimable = migratedClaimPending ? eligibleSkills(user, flags) & ~learnedSkills : 0;
        var practice = user.level().isClientSide() ? syncedPractice : PracticeRequirements.current();
        var lessons = List.of(
                new SpinPage.LessonRow(1, masteryFloor(1), SpinPage.Practice.STEEL_BALL_HITS, ballHits, practice.ballHits()),
                new SpinPage.LessonRow(2, masteryFloor(2), SpinPage.Practice.MUSCLE_HIJACKS, hijacks, practice.hijacks()),
                new SpinPage.LessonRow(3, masteryFloor(3), SpinPage.Practice.SPINNING_BALL_HITS, goldenHits, practice.lesson4Hits()),
                new SpinPage.LessonRow(4, masteryFloor(4), SpinPage.Practice.GOLDEN_HITS, goldenHits, practice.lesson5Hits()),
                new SpinPage.LessonRow(5, masteryFloor(5), SpinPage.Practice.COMPLETE, 0, 0));
        var skills = SpinSkill.ordered().stream().map(skill -> new SpinPage.SkillRow(skill,
                skillStatus(user, skill, flags, teacher.isPresent()),
                skill.prerequisites().stream().filter(prerequisite -> !knows(prerequisite, learnedSkills)).toList(),
                (claimable & skill.flag()) != 0)).toList();
        return new SpinPage(lesson, effectiveLesson(user), mastery, effectiveMastery(user),
                teacher.map(entity -> new SpinPage.Teacher(entity.getDisplayName(), entity.distanceTo(user))), lessons, skills);
    }

    private SkillStatus skillStatus(LivingEntity user, SpinSkill skill, int flags, boolean hasTeacher) {
        if (hasSkill(user, skill, flags)) return SkillStatus.LEARNED;
        SkillStatus requirements = studyRequirements(user, skill, flags, learnedSkills);
        return requirements == SkillStatus.READY && !hasTeacher ? SkillStatus.TEACHER_REQUIRED : requirements;
    }

    private SkillStatus studyRequirements(LivingEntity user, SpinSkill skill, int flags, long learned) {
        if (isSealed(user, skill)) return SkillStatus.SEALED;
        if (skill == SpinSkill.THROW_SCANNING_BALL) return SkillStatus.RIGHT_EYE_REQUIRED;
        if (skill == SpinSkill.VIBRATION_SENSE && (flags & STANDALONE_VIBRATION) == 0) return SkillStatus.UNAVAILABLE;
        if (effectiveLesson(user) < skill.lesson() || lesson < skill.lesson()) return SkillStatus.LESSON_REQUIRED;
        if (mastery < skill.mastery()) return SkillStatus.MASTERY_REQUIRED;
        if (skill.prerequisites().stream().anyMatch(prerequisite -> !knows(prerequisite, learned))) {
            return SkillStatus.PREREQUISITE_REQUIRED;
        }
        return SkillStatus.READY;
    }

    private boolean knows(SpinSkill skill, long learned) {
        return skill.source() == SpinSkill.Source.LESSON ? lesson >= skill.lesson() : (learned & skill.flag()) != 0;
    }

    private long eligibleSkills(LivingEntity user, int flags) {
        long eligible = learnedSkills;
        if ((flags & LESSONS_ACTIVE) == 0) return eligible;
        for (SpinSkill skill : SpinSkill.ordered()) {
            if (skill.source() == SpinSkill.Source.TEACHER && studyRequirements(user, skill, flags, eligible) == SkillStatus.READY) {
                eligible |= skill.flag();
            }
        }
        return eligible;
    }

    public SkillStatus learnSkill(ServerPlayer user, SpinSkill skill) {
        SkillStatus status = skillStatus(user, skill, skillFlags(user), SpinTeachers.nearest(user).isPresent());
        if (status != SkillStatus.READY) return status;
        learnedSkills |= skill.flag();
        syncToPlayer(user);
        return SkillStatus.LEARNED;
    }

    public int learnAll(ServerPlayer user) {
        if (SpinTeachers.nearest(user).isEmpty()) return 0;
        return claimEligible(user, false);
    }

    private int claimEligible(ServerPlayer user, boolean login) {
        long eligible = eligibleSkills(user, skillFlags(user));
        int count = Long.bitCount(eligible & ~learnedSkills);
        if (count == 0 && !login) return 0;
        learnedSkills = eligible;
        migratedClaimPending = false;
        syncToPlayer(user);
        return count;
    }

    public static void onLogin(ServerPlayer user) {
        if (!SpinConfig.AUTO_CLAIM_MIGRATED_SKILLS.get() || !SpinConfig.LESSONS_ENABLED.get()) return;
        of(user).filter(data -> data.migratedClaimPending).ifPresent(data -> {
            int count = data.claimEligible(user, true);
            if (count > 0) user.sendSystemMessage(Component.translatable("commands.rotp_spin.spinskills.learned_all", count));
        });
    }

    public Overwrite overwrite() { return overwrite; }

    /** The overwrite ledger owns duration and restores the returned state on undo. */
    public Overwrite setOverwrite(LivingEntity user, Overwrite next) {
        Objects.requireNonNull(next);
        Overwrite previous = overwrite;
        if (!user.level().isClientSide() && !previous.equals(next)) {
            overwrite = next;
            syncPlayer(user);
        }
        return previous;
    }

    public static float energy(LivingEntity user) {
        if (user.level().isClientSide()) return of(user).map(data -> data.syncedEnergy).orElse(0.0F);
        return user instanceof Player player ? player.getData(SpinAddon.ENERGY).get() : 0.0F;
    }

    public float displayMax() { return syncedMax; }
    public float displayCost() { return syncedCost; }
    public int displayChargeTicks() { return syncedChargeTicks; }
    public float displayChippedMax() { return syncedChippedMax; }
    public Progress displayProgress() { return syncedProgress; }

    public static boolean hasEnergy(LivingEntity user, float amount) {
        return Float.isFinite(amount) && (amount <= 0.0F
                || user instanceof Player player && (player.getAbilities().instabuild || energy(user) >= amount));
    }

    public static boolean consumeEnergy(LivingEntity user, float amount) {
        if (!(user instanceof Player player) || !Float.isFinite(amount)) return false;
        if (player.getAbilities().instabuild || amount <= 0.0F) return true;
        return player.level().isClientSide() ? hasEnergy(user, amount) : player.getData(SpinAddon.ENERGY).consume(amount);
    }

    public static void sync(LivingEntity user) {
        if (user instanceof ServerPlayer player) of(player).ifPresent(data -> data.syncToPlayer(player));
    }

    private void syncPlayer(LivingEntity user) {
        if (user instanceof ServerPlayer player) syncToPlayer(player);
    }

    public void tickPlayer(ServerPlayer user) {
        var state = user.getData(SpinAddon.ENERGY);
        float max = SpinConfig.ENERGY_MAX.get().floatValue();
        float cost = SpinConfig.BALL_SPIN_COST.get().floatValue();
        float regeneration = SpinConfig.ENERGY_REGEN_PER_TICK.get().floatValue();
        if (effectiveMastery(user) == MAX_MASTERY) regeneration *= 1.15F;
        state.set(state.get() + regeneration, max);
        tickHorseback(user);
        if ((int) Math.floor(state.get()) != (int) Math.floor(syncedEnergy)
                || max != syncedMax || cost != syncedCost || effectiveLesson() != syncedLesson || skillFlags(user) != syncedSkillFlags
                || !PracticeRequirements.current().equals(syncedPractice) || !progressFor(user).equals(syncedProgress)) {
            syncToPlayer(user);
        }
    }

    @Override
    public void tick(Power<?> power) {
        super.tick(power);
        int steps = power instanceof PlayerPower playerPower ? playerPower.getCooldownSteps() : 1;
        if (steps > 0 && !cooldowns.isEmpty()) {
            cooldowns.replaceAll((name, cooldown) -> new Cooldown(cooldown.left - steps, cooldown.total));
            cooldowns.values().removeIf(cooldown -> cooldown.left <= 0);
        }
    }

    public boolean onCooldown(String name) {
        return cooldowns.containsKey(name);
    }

    public static void setCooldown(LivingEntity user, String name, int ticks) {
        if (!(user instanceof ServerPlayer player)) return;
        of(player).ifPresent(data -> {
            if (ticks > 0 && !player.getAbilities().instabuild) data.cooldowns.put(name, new Cooldown(ticks, ticks));
            else data.cooldowns.remove(name);
            data.syncToPlayer(player);
        });
    }

    @Override
    public float getAbilityCooldownRatio(String abilityName, float partialTick) {
        Cooldown cooldown = cooldowns.get(abilityName);
        return cooldown == null ? 0.0F : Mth.clamp((cooldown.left - partialTick) / cooldown.total, 0.0F, 1.0F);
    }

    @Override
    public void resetAbilityCooldowns(LivingEntity user) {
        if (!cooldowns.isEmpty()) {
            cooldowns.clear();
            sync(user);
        }
    }

    @Override
    public void syncCooldownsAtRate(ServerPlayer user) {
        if (!cooldowns.isEmpty()) syncToPlayer(user);
    }

    @Override
    public float getCommandMaxEnergy(LivingEntity user) {
        return SpinConfig.ENERGY_MAX.get().floatValue();
    }

    @Override
    public float getCommandEnergy() {
        return syncedEnergy;
    }

    @Override
    public void setCommandEnergy(LivingEntity user, float amount) {
        if (user instanceof ServerPlayer player) {
            player.getData(SpinAddon.ENERGY).set(amount, getCommandMaxEnergy(player));
            syncToPlayer(player);
        }
    }

    public static void practiceHit(LivingEntity thrower, Entity target) {
        practiceHit(thrower, target, BALL_HIT_MASTERY);
    }

    public static void practiceHit(LivingEntity thrower, Entity target, int points) {
        if (thrower.level().isClientSide() || !(target instanceof LivingEntity)
                || target instanceof ArmorStand || target instanceof StandEntity) return;
        of(thrower).ifPresent(data -> {
            boolean gained = data.addMastery(points);
            int previous = data.lesson;
            if (data.lesson == 1) {
                data.progress(thrower, 2, ++data.ballHits, SpinConfig.LESSON2_BALL_HITS.get());
            }
            if (data.lesson >= 3 && data.lesson < 5) {
                data.progress(thrower, data.lesson + 1, ++data.goldenHits,
                        data.lesson == 3 ? SpinConfig.LESSON4_GOLDEN_HITS.get() : SpinConfig.LESSON5_GOLDEN_HITS.get());
            }
            if (data.lesson == previous && (gained || previous == 1 || previous == 3 || previous == 4)) data.syncPlayer(thrower);
        });
    }

    public void practiceHijack(LivingEntity user) {
        if (user.level().isClientSide()) return;
        boolean gained = addMastery(TECHNIQUE_MASTERY);
        int previous = lesson;
        if (lesson == 2) {
            progress(user, 3, ++hijacks, SpinConfig.LESSON3_HIJACKS.get());
        }
        if (lesson == previous && (gained || previous == 2)) syncPlayer(user);
    }

    private void progress(LivingEntity user, int next, int done, int needed) {
        if (SpinConfig.LESSONS_ENABLED.get() && user instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable("rotp_spin.message.lesson_progress",
                    next, Math.min(done, needed), needed).withStyle(ChatFormatting.YELLOW), true);
        }
        int reached = SpinLessons.reached(lesson, ballHits, hijacks, goldenHits,
                SpinConfig.LESSON2_BALL_HITS.get(), SpinConfig.LESSON3_HIJACKS.get(),
                SpinConfig.LESSON4_GOLDEN_HITS.get(), SpinConfig.LESSON5_GOLDEN_HITS.get());
        if (reached > lesson) setLesson(user, reached, true);
    }

    public void setLesson(LivingEntity user, int newLesson, boolean announce) {
        if (user.level().isClientSide()) return;
        int old = lesson;
        lesson = SpinLessons.clamp(newLesson);
        mastery = Math.max(mastery, masteryFloor(lesson));
        if (lesson < old) ballHits = hijacks = goldenHits = 0;
        if (user instanceof ServerPlayer player) {
            syncToPlayer(player);
            if (announce && lesson > old) {
                player.sendSystemMessage(Component.translatable("rotp_spin.message.lesson_learned",
                        lesson, Component.translatable("rotp_spin.lesson." + lesson)).withStyle(ChatFormatting.GOLD));
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 1.0F);
            }
        }
    }

    public void frameGoldenRectangle(long time, int duration) {
        handFrameUntil = SpinGolden.handFrameUntil(time, duration);
        handFrameDuration = duration;
    }

    public boolean hasHandFrame(long time) {
        return SpinGolden.isHandFrameActive(time, handFrameUntil);
    }

    public static double goldenMultiplier(Level level, LivingEntity user, boolean chipped) {
        var data = of(user).orElse(null);
        if (data == null) return 1.0D;
        int lesson = data.effectiveLesson(user);
        if (lesson < 4) return 1.0D;
        boolean calibrated = data.hasHandFrame(level.getGameTime()) || data.naturallyCalibrated(level, user, lesson);
        double golden = SpinGolden.multiplier(lesson, calibrated, SpinConfig.GOLDEN_MULT_4.get(), SpinConfig.GOLDEN_MULT_5.get());
        return SpinSuperSpin.multiplier(!chipped && data.hasSuperSpin(level.getGameTime()), golden, SpinConfig.SUPER_SPIN_MULT.get());
    }

    private boolean naturallyCalibrated(Level level, LivingEntity user, int effectiveLesson) {
        boolean buckle = user instanceof Player player && player.getInventory().contains(
                stack -> stack.is(SpinAddon.CALIBRATION_BUCKLE.get()));
        var head = user.blockPosition().above();
        boolean snow = SpinConfig.GOLDEN_SNOWFALL_CALIBRATES.get() && level.isRaining() && level.canSeeSky(head)
                && level.getBiome(head).value().getPrecipitationAt(head) == Biome.Precipitation.SNOW;
        return SpinGolden.isCalibrated(effectiveLesson, SpinBiomes.category(level, user.blockPosition()),
                buckle, overwrite.calibrated() || snow, SpinConfig.GOLDEN_DEAD_CATEGORIES.get());
    }

    private void tickHorseback(ServerPlayer rider) {
        boolean wasReady = gallopReady();
        if (rider.getVehicle() instanceof AbstractHorse horse) {
            double dx = horse.getX() - horseX;
            double dz = horse.getZ() - horseZ;
            double raw = lastHorse == horse ? Math.sqrt(dx * dx + dz * dz) : 0.0D;
            horseX = horse.getX();
            horseZ = horse.getZ();
            lastHorse = horse;
            boolean crash = SpinSuperSpin.isCrash(horse.horizontalCollision, raw, horseSpeed,
                    SpinConfig.SUPER_SPIN_CRASH_STOP_FRACTION.get());
            if (crash) SpinMountDash.stop(rider);
            horseSpeed = SpinSuperSpin.smoothSpeed(horseSpeed, raw);
            boolean uninterrupted = !crash && !attacked(horse) && !attacked(rider);
            boolean healthy = healthy(horse);
            double minSpeed = SpinConfig.GOLDEN_HORSE_GALLOP_SPEED.get();
            if (uninterrupted && healthy && raw > 0.0D && horseSpeed >= minSpeed && ++gallopMasteryTicks == 20) {
                gallopMasteryTicks = 0;
                awardMastery(rider, 1);
            }
            int lesson = effectiveLesson();
            boolean galloping = SpinGolden.isGallopSuperSpin(lesson, horseSpeed, minSpeed);
            slowTicks = SpinSuperSpin.nextSlowTicks(slowTicks, galloping);
            int whole = SpinSuperSpin.nextGallopTicks(gallopHalfTicks / 2, galloping, slowTicks,
                    SpinConfig.SUPER_SPIN_GRACE_TICKS.get(), !uninterrupted || lesson < 4, healthy);
            if (whole == 0) gallopHalfTicks = 0;
            else if (galloping) {
                int extraHalfTick = SpinMountDash.isDashing(rider) ? 1 : 0;
                gallopHalfTicks = Math.min(SpinConfig.SUPER_SPIN_GALLOP_TICKS.get() * 2,
                        whole * 2 + gallopHalfTicks % 2 + extraHalfTick);
            }
        } else {
            gallopHalfTicks = slowTicks = 0;
            horseSpeed = 0.0D;
            lastHorse = null;
        }
        if (wasReady != gallopReady()) {
            boolean ready = gallopReady();
            rider.displayClientMessage(Component.translatable(ready ? "rotp_spin.message.super_spin_ready"
                    : "rotp_spin.message.super_spin_broken").withStyle(ready ? ChatFormatting.GOLD : ChatFormatting.GRAY), true);
        }
    }

    private static boolean attacked(LivingEntity entity) {
        var last = entity.getLastDamageSource();
        return entity.hurtTime > 0 && (last == null || !last.is(DamageTypes.FALL));
    }

    private boolean gallopReady() {
        return SpinSuperSpin.isGallopReady(gallopHalfTicks / 2, SpinConfig.SUPER_SPIN_GALLOP_TICKS.get());
    }

    public boolean hasGallopSuperSpin() {
        return effectiveLesson() >= 4 && !overwrite.sealedSkills().contains(SpinSkill.SUPER_SPIN) && gallopReady();
    }

    /** Pay for a golden move without breaking the gait or using up a Detour Kick. */
    public static void consumeGallop(LivingEntity user, float fraction) {
        if (!(user instanceof ServerPlayer player)) return;
        SpinData data = of(player).orElse(null);
        if (data == null || !data.hasGallopSuperSpin()) return;
        int capacity = SpinConfig.SUPER_SPIN_GALLOP_TICKS.get() * 2;
        data.gallopHalfTicks = capacity - Math.round(capacity * fraction);
        data.syncToPlayer(player);
    }

    public float gallopProgress() {
        int requiredTicks = SpinConfig.SUPER_SPIN_GALLOP_TICKS.get();
        return requiredTicks > 0 ? Math.min(1.0F, gallopHalfTicks * 0.5F / requiredTicks) : 0.0F;
    }

    public boolean hasSuperSpin(long time) {
        return hasGallopSuperSpin() || hasDetourSpin(time);
    }

    private boolean hasDetourSpin(long time) {
        return time < detourUntil && !overwrite.sealedSkills().contains(SpinSkill.SUPER_SPIN)
                && (overwrite.lessonDelta() >= 0 || effectiveLesson() >= 4);
    }

    private Progress progressFor(ServerPlayer user) {
        long time = user.level().getGameTime();
        int lesson = effectiveLesson();
        boolean framed = lesson >= 4 && hasHandFrame(time);
        boolean detour = hasDetourSpin(time);
        boolean natural = lesson >= 4 && naturallyCalibrated(user.level(), user, lesson);
        float gallop = lesson >= 4 && !isSealed(user, SpinSkill.SUPER_SPIN) ? gallopProgress() : 0;
        int hold = SpinConfig.HAND_FRAME_HOLD_TICKS.get();
        var action = LivingComponentAction.getCurEntityAction(user, PowerClass.PLAYER_POWER);
        float charge = lesson >= 4 && action instanceof SpinLessonAbilities.GoldenFrame.FrameAction frame
                && !frame.isOver() && frame.getPhase() == ActionPhase.PERFORM && frame.getPhaseTick() < hold
                ? frame.getPhaseTick() / (float) hold : 0;
        return new Progress(gallop, charge, natural, framed ? handFrameUntil : 0, framed ? handFrameDuration : 0,
                detour ? detourUntil : 0, detour ? detourDuration : 0);
    }

    private static boolean healthy(AbstractHorse horse) {
        return SpinSuperSpin.isHealthy(horse.getHealth(), horse.getMaxHealth(), SpinConfig.SUPER_SPIN_HORSE_MIN_HEALTH.get());
    }

    public static boolean tryDetour(LivingEntity user, AbstractHorse horse, boolean chipped) {
        if (user.level().isClientSide() || !SpinConfig.SUPER_SPIN_DETOUR_ENABLED.get()) return false;
        var data = of(user).orElse(null);
        boolean own = user.getVehicle() == horse || horse.isTamed() && user.getUUID().equals(horse.getOwnerUUID());
        if (data == null || data.isSealed(user, SpinSkill.DETOUR_KICK) || data.isSealed(user, SpinSkill.SUPER_SPIN)
                || !SpinSuperSpin.canDetour(data.effectiveLesson(), chipped, own, healthy(horse), horse.distanceToSqr(user),
                SpinConfig.SUPER_SPIN_DETOUR_RANGE.get())) return false;
        int duration = SpinConfig.SUPER_SPIN_DETOUR_DURATION_TICKS.get();
        data.detourUntil = SpinSuperSpin.detourUntil(user.level().getGameTime(), duration);
        data.detourDuration = duration;
        horse.makeMad();
        horse.playSound(SoundEvents.HORSE_ANGRY, 1.0F, 1.0F);
        float kick = SpinConfig.SUPER_SPIN_DETOUR_KICK_DAMAGE.get().floatValue();
        if (kick > 0.0F) user.hurt(user.damageSources().mobAttack(horse), kick);
        if (user instanceof ServerPlayer player) player.displayClientMessage(
                Component.translatable("rotp_spin.message.super_spin_detour", duration / 20).withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    @Override
    public void syncToPlayer(ServerPlayer user) {
        syncedEnergy = user.getData(SpinAddon.ENERGY).get();
        syncedMax = SpinConfig.ENERGY_MAX.get().floatValue();
        syncedCost = SpinConfig.BALL_SPIN_COST.get().floatValue();
        syncedLesson = effectiveLesson();
        syncedChargeTicks = SpinConfig.CHARGE_MAX_TICKS.get();
        syncedChippedMax = SpinConfig.CHARGE_CHIPPED_MAX.get().floatValue();
        syncedMastery = effectiveMastery(user);
        syncedSkillFlags = skillFlags(user);
        syncedSealedSkills = 0;
        for (SpinSkill skill : overwrite.sealedSkills()) syncedSealedSkills |= skill.flag();
        syncedPractice = PracticeRequirements.current();
        syncedProgress = progressFor(user);
        super.syncToPlayer(user);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        var tag = super.serializeNBT(registries);
        tag.putInt("Lesson", lesson);
        tag.putInt("BallHits", ballHits);
        tag.putInt("Hijacks", hijacks);
        tag.putInt("GoldenHits", goldenHits);
        tag.putInt("SpinMigrationVersion", MIGRATION_VERSION);
        tag.putInt("Mastery", mastery);
        tag.putInt("GallopMasteryTicks", gallopMasteryTicks);
        tag.putBoolean("MigratedSkillClaimPending", migratedClaimPending);
        var skills = new ListTag();
        for (SpinSkill skill : SpinSkill.ordered()) {
            if ((learnedSkills & skill.flag()) != 0) skills.add(StringTag.valueOf(skill.id()));
        }
        tag.put("LearnedSkills", skills);
        tag.putLong("HandFrameUntil", handFrameUntil);
        tag.putInt("HandFrameDuration", handFrameDuration);
        var timers = new CompoundTag();
        cooldowns.forEach((name, value) -> timers.putIntArray(name, new int[]{value.left, value.total}));
        tag.put("SpinCooldowns", timers);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        super.deserializeNBT(registries, tag);
        lesson = SpinLessons.clamp(tag.getInt("Lesson"));
        ballHits = tag.getInt("BallHits");
        hijacks = tag.getInt("Hijacks");
        goldenHits = tag.getInt("GoldenHits");
        boolean migrating = tag.getInt("SpinMigrationVersion") < MIGRATION_VERSION;
        int floor = migrating ? legacyMastery(lesson) : masteryFloor(lesson);
        mastery = Mth.clamp(tag.getInt("Mastery"), floor, MAX_MASTERY);
        gallopMasteryTicks = Mth.clamp(tag.getInt("GallopMasteryTicks"), 0, 19);
        migratedClaimPending = migrating || tag.getBoolean("MigratedSkillClaimPending");
        learnedSkills = 0;
        var skills = tag.getList("LearnedSkills", Tag.TAG_STRING);
        for (int i = 0; i < skills.size(); i++) {
            SpinSkill skill = SpinSkill.byId(skills.getString(i));
            if (skill != null && skill.source() == SpinSkill.Source.TEACHER) learnedSkills |= skill.flag();
        }
        overwrite = Overwrite.NONE;
        handFrameUntil = tag.getLong("HandFrameUntil");
        handFrameDuration = tag.contains("HandFrameDuration") ? tag.getInt("HandFrameDuration")
                : SpinConfig.HAND_FRAME_DURATION_TICKS.get();
        cooldowns.clear();
        var timers = tag.getCompound("SpinCooldowns");
        for (String name : timers.getAllKeys()) {
            if (cooldowns.size() >= MAX_COOLDOWNS) break;
            int[] raw = timers.getIntArray(name);
            if (raw.length == 2 && raw[0] > 0) cooldowns.put(name, new Cooldown(raw[0], Math.max(raw[0], raw[1])));
        }
    }

    @Override
    public void toBuf(FriendlyByteBuf buf, boolean tracking) {
        super.toBuf(buf, tracking);
        if (tracking) return;
        buf.writeVarInt(lesson);
        buf.writeVarInt(syncedLesson);
        buf.writeFloat(syncedEnergy);
        buf.writeFloat(syncedMax);
        buf.writeFloat(syncedCost);
        buf.writeVarInt(syncedChargeTicks);
        buf.writeFloat(syncedChippedMax);
        buf.writeVarInt(cooldowns.size());
        cooldowns.forEach((name, timer) -> {
            buf.writeUtf(name);
            buf.writeVarInt(timer.left);
            buf.writeVarInt(timer.total);
        });
        buf.writeVarInt(ballHits);
        buf.writeVarInt(hijacks);
        buf.writeVarInt(goldenHits);
        buf.writeVarInt(mastery);
        buf.writeVarInt(syncedMastery);
        buf.writeVarLong(learnedSkills);
        buf.writeBoolean(migratedClaimPending);
        buf.writeByte(syncedSkillFlags);
        buf.writeVarLong(syncedSealedSkills);
        buf.writeVarInt(syncedPractice.ballHits());
        buf.writeVarInt(syncedPractice.hijacks());
        buf.writeVarInt(syncedPractice.lesson4Hits());
        buf.writeVarInt(syncedPractice.lesson5Hits());
        buf.writeFloat(syncedProgress.gallop());
        buf.writeFloat(syncedProgress.calibrationCharge());
        buf.writeBoolean(syncedProgress.naturallyCalibrated());
        buf.writeVarLong(syncedProgress.calibrationUntil());
        buf.writeVarInt(syncedProgress.calibrationDuration());
        buf.writeVarLong(syncedProgress.detourUntil());
        buf.writeVarInt(syncedProgress.detourDuration());
    }

    @Override
    public void fromBuf(FriendlyByteBuf buf, boolean tracking) {
        super.fromBuf(buf, tracking);
        if (tracking) return;
        lesson = SpinLessons.clamp(buf.readVarInt());
        syncedLesson = SpinLessons.clamp(buf.readVarInt());
        syncedEnergy = buf.readFloat();
        syncedMax = buf.readFloat();
        syncedCost = buf.readFloat();
        syncedChargeTicks = buf.readVarInt();
        syncedChippedMax = buf.readFloat();
        cooldowns.clear();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_COOLDOWNS) throw new IllegalArgumentException("Invalid Spin cooldown count");
        for (int i = 0; i < count; ++i) {
            String name = buf.readUtf();
            int left = buf.readVarInt();
            int total = buf.readVarInt();
            if (left > 0) cooldowns.put(name, new Cooldown(left, Math.max(left, total)));
        }
        ballHits = buf.readVarInt();
        hijacks = buf.readVarInt();
        goldenHits = buf.readVarInt();
        mastery = Mth.clamp(buf.readVarInt(), 0, MAX_MASTERY);
        syncedMastery = Mth.clamp(buf.readVarInt(), 0, MAX_MASTERY);
        learnedSkills = buf.readVarLong();
        migratedClaimPending = buf.readBoolean();
        syncedSkillFlags = buf.readUnsignedByte();
        syncedSealedSkills = buf.readVarLong();
        syncedPractice = new PracticeRequirements(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        syncedProgress = new Progress(buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readVarLong(), buf.readVarInt(),
                buf.readVarLong(), buf.readVarInt());
    }

    public record Progress(float gallop, float calibrationCharge, boolean naturallyCalibrated, long calibrationUntil, int calibrationDuration,
            long detourUntil, int detourDuration) {
        public float calibration(long time) {
            if (calibrationCharge > 0) return calibrationCharge;
            float timed = remaining(time, calibrationUntil, calibrationDuration);
            return timed > 0 ? timed : naturallyCalibrated ? 1 : 0;
        }

        public float detour(long time) {
            return remaining(time, detourUntil, detourDuration);
        }

        private static float remaining(long time, long until, int duration) {
            return duration > 0 ? Mth.clamp((until - time) / (float) duration, 0, 1) : 0;
        }
    }

    public record Overwrite(int lessonDelta, int masteryBonus, boolean calibrated, Set<SpinSkill> sealedSkills) {
        public static final Overwrite NONE = new Overwrite(0, 0, false, Set.of());

        public Overwrite {
            sealedSkills = Set.copyOf(sealedSkills);
            if (lessonDelta < -2 || lessonDelta > 4 || masteryBonus < 0 || masteryBonus > 250 || sealedSkills.size() > 3) {
                throw new IllegalArgumentException("Spin overwrite exceeds lesson, mastery, or seal bounds");
            }
        }
    }

    private record PracticeRequirements(int ballHits, int hijacks, int lesson4Hits, int lesson5Hits) {
        static PracticeRequirements current() {
            return new PracticeRequirements(SpinConfig.LESSON2_BALL_HITS.get(), SpinConfig.LESSON3_HIJACKS.get(),
                    SpinConfig.LESSON4_GOLDEN_HITS.get(), SpinConfig.LESSON5_GOLDEN_HITS.get());
        }
    }

    private record Cooldown(int left, int total) {}
}
