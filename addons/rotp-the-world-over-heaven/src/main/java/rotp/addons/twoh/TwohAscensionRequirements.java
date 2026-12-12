package rotp.addons.twoh;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.advancements.DisplayInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.item.DioDiaryItem;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.SummonedStand;

public final class TwohAscensionRequirements {
    public static final int DEFAULT_FRIEND_RANGE = 32;
    public static final int DEFAULT_HOLD_TICKS = 100;
    public static final List<String> DEFAULT_ADVANCEMENTS = List.of(
            "stone_mask", "get_vampirism", "drain_humans", "create_zombie", "vampire_kill_hamon",
            "coffin_sleep", "stand_arrow", "get_stand", "time_ability", "stand_kill_stand", "resolve",
            "stand_max", "time_stop_9", "soul").stream().map(id -> "jojo_ripples:jojo/" + id).toList();
    private static final ResourceLocation STAND_KILL_STAND = ResourceLocation.parse("jojo_ripples:jojo/stand_kill_stand");
    private static final ResourceLocation STAND_MAX = ResourceLocation.parse("jojo_ripples:jojo/stand_max");
    private static final ResourceLocation SOUL = ResourceLocation.parse("jojo_ripples:jojo/soul");
    private static final String POWER_USER_DEFEATED = "rotp_twoh:stand_defeated_power_user";
    private static final String INELIGIBLE_STAND_KILL = "rotp_twoh:ineligible_stand_kill";
    private static final long NO_STAND_KILL = Long.MIN_VALUE;

    public record Settings(int friendRange, int holdTicks, List<ResourceLocation> advancements) {
        public Settings { advancements = List.copyOf(advancements); }

        public static Settings fromConfig(int friendRange, int holdTicks, List<? extends String> ids) {
            return new Settings(friendRange, holdTicks, ids.stream().map(ResourceLocation::parse).toList());
        }
    }

    public record Phrase(ResourceLocation advancement, Component title, boolean complete, Optional<Component> hint) {}

    /** Authoritative data for the diary's six conditions, star socket and ordered password rows. */
    public record DiaryData(boolean summonedWorld, Optional<Component> friend, boolean souls, List<Phrase> phrases,
            boolean courage, boolean place, boolean star) {
        public DiaryData { phrases = List.copyOf(phrases); }
        public boolean allPhrasesComplete() { return phrases.stream().allMatch(Phrase::complete); }
    }

    private static final Settings DEFAULTS = Settings.fromConfig(DEFAULT_FRIEND_RANGE, DEFAULT_HOLD_TICKS,
            DEFAULT_ADVANCEMENTS);
    private static volatile Supplier<Settings> settings = () -> DEFAULTS;

    private TwohAscensionRequirements() {}

    public static Supplier<Settings> installSettings(Supplier<Settings> serverSettings) {
        Supplier<Settings> previous = settings;
        settings = Objects.requireNonNull(serverSettings);
        return previous;
    }

    public static Settings settings() {
        return settings.get();
    }

    public static boolean isAdvancementId(Object value) {
        return value instanceof String id && id.contains(":") && ResourceLocation.tryParse(id) != null;
    }

    public static Optional<LivingEntity> friend(ServerPlayer player) {
        double radius = settings().friendRange();
        return player.serverLevel().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                entity -> entity.isAlive() && !(entity instanceof Player) && !(entity instanceof SummonedStand)
                        && entity.distanceToSqr(player) <= radius * radius && ownedBy(entity, player))
                .stream().min(Comparator.comparingDouble(player::distanceToSqr));
    }

    private static boolean ownedBy(LivingEntity entity, ServerPlayer player) {
        if (entity instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
            return player.getUUID().equals(ownable.getOwnerUUID());
        }
        return CreatureBonds.isBondedTo(entity, player.getUUID());
    }

    @Nullable
    static ServerPlayer recordStandVictory(LivingEntity victim, DamageSource source) {
        var attacker = StandDamageContext.attackerOf(source);
        if (attacker == null || !(attacker.power().getUser() instanceof ServerPlayer player)
                || StandDamageContext.isOwnUser(attacker, victim) || ownedBy(victim, player)) {
            return null;
        }
        PlayerPower power = PlayerPower.get(victim);
        if (BossLikeEntities.is(victim) || StandUtil.isEntityStandUser(victim) || power != null && power.hasPower()) {
            CompoundTag persisted = ascensionProgress(player);
            persisted.putBoolean(POWER_USER_DEFEATED, true);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
            return player;
        }
        return null;
    }

    /** Watch for a fresh award of the core advancement during this death. */
    @Nullable
    static ServerPlayer legacyStandKillCandidate(LivingEntity victim, DamageSource source) {
        if (source.getEntity() instanceof LivingEntity killer
                && StandUtil.getStandUser(killer) instanceof ServerPlayer player && victim != player
                && StandUtil.isEntityStandUser(victim) && legacyStandKillTime(player) == NO_STAND_KILL) {
            return player;
        }
        return null;
    }

    static void recordIneligibleStandKill(ServerPlayer player) {
        long time = legacyStandKillTime(player);
        if (time != NO_STAND_KILL) {
            CompoundTag persisted = ascensionProgress(player);
            persisted.putLong(INELIGIBLE_STAND_KILL, time);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        }
    }

    private static CompoundTag ascensionProgress(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    static boolean allAdvancementsComplete(ServerPlayer player) {
        return settings().advancements().stream().allMatch(id -> isComplete(player, id));
    }

    private static boolean isComplete(ServerPlayer player, ResourceLocation id) {
        if (STAND_KILL_STAND.equals(id)) {
            CompoundTag persisted = ascensionProgress(player);
            if (persisted.getBoolean(POWER_USER_DEFEATED)) {
                return true;
            }
            long time = legacyStandKillTime(player);
            return time != NO_STAND_KILL && (!persisted.contains(INELIGIBLE_STAND_KILL, Tag.TAG_LONG)
                    || persisted.getLong(INELIGIBLE_STAND_KILL) != time);
        }
        if (advancementDone(player, id)) {
            return true;
        }
        return SOUL.equals(id) && (player.serverLevel().getLevelData().isHardcore()
                || JojoDefinitions.isUndeadOrVampiric(player)) && advancementDone(player, STAND_MAX);
    }

    private static long legacyStandKillTime(ServerPlayer player) {
        var advancement = player.server.getAdvancements().get(STAND_KILL_STAND);
        if (advancement != null) {
            var progress = player.getAdvancements().getOrStartProgress(advancement);
            if (progress.isDone()) {
                var date = progress.getFirstProgressDate();
                // Vanilla saves an advancement's award time at second precision.
                return date == null ? NO_STAND_KILL : date.getEpochSecond();
            }
        }
        return NO_STAND_KILL;
    }

    private static boolean advancementDone(ServerPlayer player, ResourceLocation id) {
        var advancement = player.server.getAdvancements().get(id);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    public static DiaryData diaryData(ServerPlayer player, ItemStack diary) {
        StandPower power = StandPower.get(player);
        boolean hasWorld = power != null && power.getPowerType() == ModStands.THE_WORLD.get();
        boolean courage = hasWorld && !power.isSummoned() && TwohAscensionRite.isReciting(player);
        return new DiaryData(hasWorld && (power.isSummoned() || courage),
                friend(player).map(LivingEntity::getDisplayName), SinnerSoulLedger.isComplete(diary),
                settings().advancements().stream().map(id -> phrase(player, id)).toList(), courage,
                (!HeavenPlace.needsPlace() || HeavenPlace.atPlace(player))
                        && (!HeavenPlace.needsMoon() || HeavenPlace.isNewMoonNight(player)),
                DioDiaryItem.hasStar(diary));
    }

    private static Phrase phrase(ServerPlayer player, ResourceLocation id) {
        var advancement = player.server.getAdvancements().get(id);
        Component title = advancement == null ? Component.literal(id.toString())
                : advancement.value().display().map(DisplayInfo::getTitle).orElseGet(() -> Component.literal(id.toString()));
        boolean complete = isComplete(player, id);
        Optional<Component> hint = switch (id.toString()) {
            case "jojo_ripples:jojo/stand_kill_stand" -> Optional.of(Component.translatable(
                    "diary.rotp_twoh.ascension.password_hint.stand_kill_stand"));
            case "jojo_ripples:jojo/soul" -> Optional.of(Component.translatable(
                    "diary.rotp_twoh.ascension.password_hint.soul"));
            default -> Optional.empty();
        };
        return new Phrase(id, title, complete, hint);
    }
}
