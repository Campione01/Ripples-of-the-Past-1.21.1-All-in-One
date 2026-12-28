package rotp.addons.twoh;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Voice;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.entityattachment.PlayerVoiceLineData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.JojoModUtil;

public final class TwohVoice {
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<Boolean>> NO_SOULS_SAID =
            ATTACHMENTS.register("no_souls_voice_said",
                    () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build());
    private static final Map<Cue, DeferredHolder<SoundEvent, SoundEvent>> EVENTS = new EnumMap<>(Cue.class);
    private static final DeferredHolder<SoundEvent, SoundEvent> ASCENSION_PHRASES = registerSound("ascension_phrases");
    private static final ResourceLocation STAR_PLATINUM = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final ResourceLocation THE_WORLD = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "the_world");
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("c", "bosses"));
    private static final int RECENT_COMBAT = 30 * 20;
    private static final int OPPONENT_REPEAT = 300 * 20;
    private static final int RAMPAGE_WINDOW = 10 * 20;
    private static final double BLINK_RADIUS = 16.0;
    private static final double INTRUDER_RADIUS = 32.0;

    // A voice state belongs to the live entity. UUIDs keep opponents from being retained by the speaker.
    private static final Map<LivingEntity, CombatVoice> COMBAT = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> ASCENSIONS = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<Integer, StopWatch>> TIME_STOPS = new WeakHashMap<>();
    @Nullable private static ServerPlayer spoken;

    static {
        for (Cue cue : Cue.values()) {
            EVENTS.put(cue, registerSound(cue.name().toLowerCase(Locale.ROOT)));
        }
        for (String name : new String[] {


                "hit_by_overwrite", "diary_intro", "diary_locked",
                "realm", "ascension"}) {
            registerSound(name);
        }
        for (int i = 1; i <= 10; i++) {
            registerSound("diary_note_" + i);
        }
    }

    private TwohVoice() {}

    public enum Trigger {
        RUSH(Cue.RUSH), TAKEDOWN(Cue.TAKEDOWN), BLINK(Cue.BLINK), LIGHTNING(Cue.LIGHTNING),
        DARK_ENERGY(Cue.DARK_ENERGY), GRAB(Cue.GRAB), KNIVES(Cue.KNIVES), AURA_ARMOR(Cue.AURA_ARMOR);

        private final Cue cue;

        Trigger(Cue cue) {
            this.cue = cue;
        }
    }

    private enum Cue {
        RUSH(6), TAKEDOWN(6), TAKEDOWN_SP(6), BLINK(30), LIGHTNING(10), DARK_ENERGY(10), GRAB(10), KNIVES(10), HEAVEN_PEERLESS(0, true),
        HURT(8), HURT_HEAVY(15), STATUS(20), LOW_HEALTH(0), AURA_ARMOR(60),
        OVER_HEAVEN(0), OVER_HEAVEN_SP(0), OVER_HEAVEN_SUCCESS(0), OVER_HEAVEN_SUCCESS_SP(0),
        OVERWRITE_CHARGE(0, true), OVERWRITE_RELEASE(8),
        ERASE_RELEASE(0, true), ERASE_RELEASE_SP(0, true), NEGATE(0), REVIVE(0),
        NO_SOULS(0, true, true), COUNTERED(30), GUARD_BREAK(0, true),
        DEFEAT(0, true), DEFEAT_SP(0, true), TIME_STOP_INTRUDER(0), TIME_STOP_INTRUDER_SP(0),
        KILL(15), KILL_SP(0, true), RAMPAGE(120), SP_ENGAGE(0), SP_LOW(0),
        ASCENSION_HOLD(0, true), ASCENSION_LAUGH(0, true),
        DIARY_ONE_LEFT(0, false, true), DIARY_COMPLETE(0, true, true),
        REALM_CLOSE(0, true), REALM_COLLAPSE(0, true);

        private final int repeatTicks;
        private final boolean interrupt;
        private final boolean holderOnly;

        Cue(int repeatSeconds) {
            this(repeatSeconds, false);
        }

        Cue(int repeatSeconds, boolean interrupt) {
            this(repeatSeconds, interrupt, false);
        }

        Cue(int repeatSeconds, boolean interrupt, boolean holderOnly) {
            this.repeatTicks = repeatSeconds * 20;
            this.interrupt = interrupt;
            this.holderOnly = holderOnly;
        }
    }

    /**
     * The lines that time a charge: the world changes as the line ends, he himself two thirds into it. The server cannot
     * read a sound file, so the recordings' lengths stand here; a resource pack, a muted voice or a lost packet never
     * changes the charge.
     */
    enum ChargeLine {
        THIS_IS_THE_TRUTH(Cue.OVERWRITE_RELEASE, 41), TRUTH_AS_I_WILL(Cue.OVERWRITE_CHARGE, 57), BUT(Cue.NEGATE, 25);

        private final Cue cue;
        final int ticks;

        ChargeLine(Cue cue, int ticks) {
            this.cue = cue;
            this.ticks = ticks;
        }
    }

    private static DeferredHolder<SoundEvent, SoundEvent> registerSound(String name) {
        String path = "twoh.voice." + name;
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(TheWorldOverHeavenAddon.id(path)));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
        ATTACHMENTS.register(modBus);
        IEventBus gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, TwohVoice::onDamage);
        gameBus.addListener(EventPriority.LOWEST, LivingDeathEvent.class, TwohVoice::onDeath);
        gameBus.addListener(EventPriority.LOWEST, MobEffectEvent.Added.class, TwohVoice::onEffect);
        gameBus.addListener(EntityTickEvent.Post.class, TwohVoice::onEntityTick);
        gameBus.addListener(TimeStopLifecycleEvent.Added.class, TwohVoice::onStopAdded);
        gameBus.addListener(TimeStopLifecycleEvent.Removed.class, TwohVoice::onStopRemoved);
        gameBus.addListener(LevelTickEvent.Post.class, TwohVoice::onLevelTick);
        gameBus.addListener(ServerTickEvent.Post.class, TwohVoice::onServerTick);
    }

    static boolean diaryCuesArePrivate() {
        return Cue.DIARY_ONE_LEFT.holderOnly && Cue.DIARY_COMPLETE.holderOnly;
    }

    public static boolean trigger(LivingEntity speaker, Trigger trigger) {
        return trigger(speaker, trigger, null);
    }

    /** Called at the committed action. The blink call belongs after the teleport. */
    public static boolean trigger(LivingEntity speaker, Trigger trigger, @Nullable LivingEntity opponent) {
        if (!combatSpeaker(speaker)
                || trigger == Trigger.BLINK && !hasNearbyEnemy(speaker)
                || trigger == Trigger.KNIVES && !speaker.getRandom().nextBoolean()) {
            return false;
        }
        return say(speaker, trigger.cue, standUser(opponent));
    }

    /** A charge goes by its line, so nothing holds the line back: it cuts off any other and waits for no cooldown. */
    static void startChargeLine(ServerPlayer player, ChargeLine line) {
        var data = player.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get());
        // the next ordinary write does not repeat it right away
        if (line.cue.repeatTicks > 0) data.checkNotRepeatingVoiceLine(EVENTS.get(line.cue), line.cue.repeatTicks);
        send(player, data, line.cue, true);
    }

    static void stopChargeLine(ServerPlayer player, ChargeLine line) {
        stopLine(player, EVENTS.get(line.cue));
    }

    /** A rewind has already taken his body out of the level, where the core looks for those who hear him. */
    private static void stopLine(ServerPlayer speaker, Holder<SoundEvent> line) {
        JojoModUtil.stopVoiceLine(speaker, line);
        if (speaker.isRemoved()) {
            speaker.connection.send(new ClientboundStopSoundPacket(line.value().getLocation(), SoundSource.VOICE));
        }
    }

    /** Writes that say nothing: he has said it in the charge already, or he takes something back. */
    static <T> T withoutLine(ServerPlayer player, Supplier<T> writes) {
        var outer = spoken;
        spoken = player;
        try {
            return writes.get();
        } finally {
            spoken = outer;
        }
    }

    static void heavenPeerless(ServerPlayer player) {
        say(player, Cue.HEAVEN_PEERLESS);
    }

    static void overHeaven(ServerPlayer player, boolean success) {
        boolean starPlatinum = player.serverLevel().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(8), opponent -> opponent != player && isStarPlatinum(opponent)).size() > 0;
        Cue cue = success ? (starPlatinum ? Cue.OVER_HEAVEN_SUCCESS_SP : Cue.OVER_HEAVEN_SUCCESS)
                : (starPlatinum ? Cue.OVER_HEAVEN_SP : Cue.OVER_HEAVEN);
        say(player, cue);
    }

    static void overwrite(ServerPlayer player, Voice voice, @Nullable LivingEntity target) {
        if (player == spoken) return;
        Cue cue = switch (voice) {
            case RELEASE -> Cue.OVERWRITE_RELEASE;
            case ERASE -> Cue.ERASE_RELEASE;
            case NEGATE -> Cue.NEGATE;
            case REVIVE -> Cue.REVIVE;
            case NONE -> null;
        };
        if (cue != null) say(player, cue, target);
    }

    enum WriteSound {
        OFFENSE("overwrite_offense"), SUPPORT("overwrite_support"), NEGATE("overwrite_negate");

        final String event;

        WriteSound(String event) {
            this.event = event;
        }
    }

    static void overwriteSound(ServerLevel level, Vec3 position, WriteSound sound) {
        level.playSound(null, position.x, position.y, position.z,
                TheWorldOverHeavenAddon.sound(sound.event).get(), SoundSource.PLAYERS, 1, 1);
    }

    static void recordsZeroed(ServerPlayer player, LivingEntity zeroer) {
        say(player, Cue.COUNTERED, zeroer);
    }

    static void overwriteInterrupted(ServerPlayer player) {
        say(player, Cue.GUARD_BREAK);
    }

    static void noSouls(ServerPlayer player) {
        if (!player.getData(NO_SOULS_SAID)) {
            player.setData(NO_SOULS_SAID, true);
            say(player, Cue.NO_SOULS);
        }
    }

    /** Called when the ascension hold begins, after the diary, its star and the soul count have been validated. */
    public static void ascensionHold(ServerPlayer player) {
        if (hasStand(player, THE_WORLD) && StandPower.get(player).isSummoned()) {
            say(player, Cue.ASCENSION_HOLD);
        }
    }

    /** Returns the resolved line so cancellation also stops a sound substituted by the sound event hook. */
    static @Nullable Holder<SoundEvent> startAscensionPhrases(ServerPlayer player) {
        return JojoModUtil.sayVoiceLine(player, ASCENSION_PHRASES, 1.0F, 1.0F, 0, true)
                ? player.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get()).getLastSaid().sound() : null;
    }

    static void stopAscensionPhrases(ServerPlayer player, @Nullable Holder<SoundEvent> line) {
        if (line != null) {
            stopLine(player, line);
        }
    }

    /** Both the awakening and the rite play the sound now and the laugh at the end. */
    public static void ascensionFlash(ServerPlayer player) {
        if (TheWorldOverHeavenAddon.isTwoh(player)) {
            TheWorldOverHeavenAddon.play(player, "ascension");
            ASCENSIONS.put(player, player.server.getTickCount());
        }
    }

    public static void diaryCredit(ServerPlayer player, int previous, int current) {
        if (previous < 35 && current == 35) {
            say(player, Cue.DIARY_ONE_LEFT);
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        TwohExecutionVoice.tick(event.getServer());
        ASCENSIONS.entrySet().removeIf(entry -> {
            ServerPlayer player = entry.getKey();
            if (player.server != event.getServer()) {
                return false;
            }
            if (!player.isAlive() || player.isRemoved() || !TheWorldOverHeavenAddon.isTwoh(player)) {
                return true;
            }
            int elapsed = player.server.getTickCount() - entry.getValue();
            if (elapsed >= TwohAscension.DURATION_TICKS) {
                say(player, Cue.ASCENSION_LAUGH);
                return true;
            }
            return false;
        });
    }

    private static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity injured = event.getEntity();
        float amount = event.getNewDamage();
        if (!(injured.level() instanceof ServerLevel level) || amount <= 0.0F) {
            return;
        }
        LivingEntity attacker = attacker(event.getSource());
        LivingEntity opponent = standUser(injured);
        if (attacker != null && opponent != null && attacker != opponent) {
            long now = level.getGameTime();
            if (hasTwoh(attacker)) {
                recordContact(attacker, opponent, now, injured == opponent ? amount : 0.0F);
            }
            if (hasTwoh(opponent)) {
                recordContact(opponent, attacker, now, 0.0F);
            }
        }
        if (!combatSpeaker(injured) || !injured.isAlive()) {
            return;
        }
        CombatVoice voice = combat(injured);
        float health = injured.getHealth();
        float maxHealth = injured.getMaxHealth();
        if (health <= maxHealth * 0.25F && health + amount > maxHealth * 0.25F && voice.lowHealthArmed) {
            voice.lowHealthArmed = false;
            say(injured, Cue.LOW_HEALTH);
        }
        if (amount >= maxHealth * 0.30F) {
            say(injured, Cue.HURT_HEAVY);
        }
        else if (amount >= 4.0F) {
            say(injured, Cue.HURT);
        }
    }

    private static void recordContact(LivingEntity speaker, LivingEntity opponent, long now, float damageToOpponent) {
        Fight fight = combat(speaker).fights.computeIfAbsent(opponent.getUUID(),
                id -> new Fight(isLow(opponent, opponent.getHealth() + damageToOpponent)));
        fight.lastContact = now;
        if (!combatSpeaker(speaker) || !isStarPlatinum(opponent) || !opponent.isAlive()) {
            return;
        }
        if (now >= fight.engageReady) {
            fight.engageReady = now + OPPONENT_REPEAT;
            say(speaker, Cue.SP_ENGAGE);
        }
        checkOpponentHealth(speaker, opponent, fight, now, true);
    }

    private static void checkOpponentHealth(LivingEntity speaker, LivingEntity opponent, Fight fight,
            long now, boolean canSpeak) {
        boolean low = isLow(opponent, opponent.getHealth());
        if (canSpeak && low && !fight.wasLow && now - fight.lastContact <= RECENT_COMBAT && now >= fight.lowReady) {
            fight.lowReady = now + OPPONENT_REPEAT;
            say(speaker, Cue.SP_LOW);
        }
        fight.wasLow = low;
    }

    private static void onEffect(MobEffectEvent.Added event) {
        LivingEntity speaker = event.getEntity();
        if (!combatSpeaker(speaker)) {
            return;
        }
        Entity source = event.getEffectSource();
        Holder<MobEffect> effect = event.getEffectInstance().getEffect();
        boolean control = effect.is(ModStatusEffects.STUN) || effect.is(ModStatusEffects.IMMOBILIZE)
                || effect.is(ModStatusEffects.FREEZE) || effect.is(ModStatusEffects.HAMON_SHOCK);
        if (responsibleUser(source) != speaker
                && (control || source != null && effect.value().getCategory() == MobEffectCategory.HARMFUL)) {
            say(speaker, Cue.STATUS);
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || victim instanceof StandEntity) {
            return;
        }
        LivingEntity killer = attacker(event.getSource());
        if (killer == null) {
            killer = standUser(victim.getKillCredit());
        }
        if (hasTwoh(victim)) {
            say(victim, Cue.DEFEAT, killer);
        }
        // Execution owns its two voice cues. A normal kill reaction would cut the first one off.
        if (event.getSource().is(TwohExecution.DAMAGE) || killer == null || killer == victim || !combatSpeaker(killer)) {
            return;
        }
        CombatVoice voice = combat(killer);
        long now = level.getGameTime();
        voice.kills.addLast(now);
        while (voice.kills.size() > 3 || now - voice.kills.getFirst() > RAMPAGE_WINDOW) {
            voice.kills.removeFirst();
        }
        if (isStarPlatinum(victim)) {
            say(killer, Cue.KILL_SP);
        }
        else if (victim instanceof Player || hasStand(victim) || victim.getType().is(BOSSES)
                || victim.getType() == EntityType.ENDER_DRAGON || victim.getType() == EntityType.WITHER) {
            say(killer, Cue.KILL);
        }
        if (voice.kills.size() >= 3 && say(killer, Cue.RAMPAGE)) {
            voice.kills.clear();
        }
    }

    private static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity speaker) || !(speaker.level() instanceof ServerLevel level)) {
            return;
        }
        CombatVoice voice = COMBAT.get(speaker);
        if (voice == null) {
            return;
        }
        if (!hasTwoh(speaker)) {
            COMBAT.remove(speaker);
            return;
        }
        if (!(speaker instanceof Player) && !TimeStopState.shouldFreezeOnServer(speaker)) {
            voice.nonPlayerRepeat.tick();
        }
        if (speaker.getHealth() > speaker.getMaxHealth() * 0.5F) {
            voice.lowHealthArmed = true;
        }
        long now = level.getGameTime();
        boolean canSpeak = combatSpeaker(speaker);
        voice.fights.entrySet().removeIf(entry -> {
            Fight fight = entry.getValue();
            if (now - fight.lastContact > RECENT_COMBAT) {
                return now >= fight.engageReady && now >= fight.lowReady;
            }
            if (level.getEntity(entry.getKey()) instanceof LivingEntity opponent && opponent.isAlive()
                    && isStarPlatinum(opponent)) {
                checkOpponentHealth(speaker, opponent, fight, now, canSpeak);
            }
            return false;
        });
    }

    private static boolean hasNearbyEnemy(LivingEntity speaker) {
        long now = speaker.level().getGameTime();
        Map<UUID, Fight> fights = combat(speaker).fights;
        return !speaker.level().getEntitiesOfClass(LivingEntity.class, speaker.getBoundingBox().inflate(BLINK_RADIUS), candidate -> {
            if (candidate == speaker || !candidate.isAlive() || speaker.distanceToSqr(candidate) > BLINK_RADIUS * BLINK_RADIUS) {
                return false;
            }
            LivingEntity opponent = standUser(candidate);
            if (opponent == null || opponent == speaker) {
                return false;
            }
            Fight fight = fights.get(opponent.getUUID());
            return candidate instanceof Mob mob && mob.getTarget() == speaker
                    || fight != null && now - fight.lastContact <= RECENT_COMBAT
                    || opponent == speaker.getLastHurtMob() && speaker.tickCount - speaker.getLastHurtMobTimestamp() <= RECENT_COMBAT
                    || opponent == speaker.getLastHurtByMob() && speaker.tickCount - speaker.getLastHurtByMobTimestamp() <= RECENT_COMBAT;
        }).isEmpty();
    }

    private static void onStopAdded(TimeStopLifecycleEvent.Added event) {
        ServerLevel level = event.getLevel();
        TimeStopState.Instance instance = event.getInstance();
        if (level.getEntity(instance.userId()) instanceof LivingEntity speaker && hasTwoh(speaker)) {
            StopWatch watch = new StopWatch();
            TIME_STOPS.computeIfAbsent(level, ignored -> new HashMap<>()).put(instance.id(), watch);
            if (instance.isActive() && !instance.isStartupSettling()) {
                watch.sample(speaker, instance);
            }
        }
    }

    private static void onStopRemoved(TimeStopLifecycleEvent.Removed event) {
        Map<Integer, StopWatch> watches = TIME_STOPS.get(event.getLevel());
        if (watches != null) {
            watches.remove(event.getInstance().id());
        }
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Map<Integer, StopWatch> watches = TIME_STOPS.get(level);
        if (watches == null || watches.isEmpty()) {
            return;
        }
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        watches.forEach((id, watch) -> {
            TimeStopState.Instance instance = state.getInstance(id).orElse(null);
            if (!watch.spoken && instance != null && instance.isActive() && !instance.isStartupSettling()
                    && level.getEntity(instance.userId()) instanceof LivingEntity speaker && combatSpeaker(speaker)) {
                watch.sample(speaker, instance);
            }
            else {
                watch.anchors.clear();
            }
        });
    }

    private static boolean hasTwoh(LivingEntity speaker) {
        return !speaker.level().isClientSide() && hasStand(speaker) && TheWorldOverHeavenAddon.isTwoh(speaker);
    }

    private static boolean combatSpeaker(LivingEntity speaker) {
        return speaker.isAlive() && hasTwoh(speaker) && StandPower.get(speaker).isSummoned();
    }

    private static boolean hasStand(LivingEntity entity) {
        StandPower power = StandPower.get(entity);
        return power != null && power.hasPower();
    }

    private static boolean hasStand(@Nullable LivingEntity entity, ResourceLocation id) {
        return entity != null && hasStand(entity) && id.equals(StandPower.get(entity).getPowerType().getId());
    }

    private static boolean isStarPlatinum(@Nullable LivingEntity opponent) {
        return hasStand(opponent, STAR_PLATINUM);
    }

    private static boolean isLow(LivingEntity entity, float observedHealth) {
        return observedHealth <= entity.getMaxHealth() * 0.25F;
    }

    @Nullable
    private static LivingEntity attacker(DamageSource source) {
        StandDamageContext.Owner stand = StandDamageContext.attackerOf(source);
        if (stand != null) {
            return stand.power().getUser();
        }
        return responsibleUser(source.getEntity());
    }

    @Nullable
    private static LivingEntity standUser(@Nullable LivingEntity entity) {
        return entity instanceof StandEntity stand ? stand.getUser() : entity;
    }

    @Nullable
    private static LivingEntity responsibleUser(@Nullable Entity source) {
        if (source instanceof LivingEntity living) {
            return standUser(living);
        }
        Entity owner = source instanceof OwnableEntity ownable ? ownable.getOwner()
                : source instanceof TraceableEntity traceable ? traceable.getOwner() : null;
        return owner instanceof LivingEntity living ? standUser(living) : null;
    }

    static void forget(LivingEntity speaker) {
        COMBAT.remove(speaker);
    }

    private static CombatVoice combat(LivingEntity speaker) {
        return COMBAT.computeIfAbsent(speaker, ignored -> new CombatVoice());
    }

    private static boolean say(LivingEntity speaker, Cue cue) {
        return say(speaker, cue, null);
    }

    private static boolean say(LivingEntity speaker, Cue cue, @Nullable LivingEntity opponent) {
        Cue actualCue = isStarPlatinum(opponent) ? switch (cue) {
            case TAKEDOWN -> Cue.TAKEDOWN_SP;
            case ERASE_RELEASE -> Cue.ERASE_RELEASE_SP;
            case DEFEAT -> Cue.DEFEAT_SP;
            case TIME_STOP_INTRUDER -> Cue.TIME_STOP_INTRUDER_SP;
            default -> cue;
        } : cue;
        PlayerVoiceLineData data = speaker instanceof Player player
                ? player.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get()) : combat(speaker).nonPlayerRepeat;
        if (cue.repeatTicks > 0 && !data.checkNotRepeatingVoiceLine(EVENTS.get(cue), cue.repeatTicks)) {
            return false;
        }
        send(speaker, data, actualCue, actualCue.interrupt);
        return true;
    }

    private static void send(LivingEntity speaker, PlayerVoiceLineData data, Cue cue, boolean interrupt) {
        PlayVoiceLinePacket packet = new PlayVoiceLinePacket(EVENTS.get(cue), SoundSource.VOICE,
                speaker.getId(), 1.0F, 1.0F, interrupt);
        data.setLastSaid(packet);
        if (cue.holderOnly && speaker instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, packet);
        }
        else {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(speaker, packet);
        }
    }

    private static final class CombatVoice {
        private final PlayerVoiceLineData nonPlayerRepeat = new PlayerVoiceLineData();
        private final Map<UUID, Fight> fights = new HashMap<>();
        private final ArrayDeque<Long> kills = new ArrayDeque<>();
        private boolean lowHealthArmed = true;
    }

    private static final class Fight {
        private long lastContact;
        private long engageReady;
        private long lowReady;
        private boolean wasLow;

        private Fight(boolean wasLow) {
            this.wasLow = wasLow;
        }
    }

    private static final class StopWatch {
        private Map<UUID, Vec3> anchors = new HashMap<>();
        private boolean spoken;

        private void sample(LivingEntity speaker, TimeStopState.Instance instance) {
            Map<UUID, Vec3> current = new HashMap<>();
            for (Entity candidate : speaker.level().getEntities(speaker, speaker.getBoundingBox().inflate(INTRUDER_RADIUS),
                    entity -> entity.isAlive() && speaker.distanceToSqr(entity) <= INTRUDER_RADIUS * INTRUDER_RADIUS
                            && instance.covers(entity.chunkPosition()) && !TimeStopState.shouldFreezeOnServer(entity))) {
                LivingEntity opponent = responsibleUser(candidate);
                if (opponent == speaker) {
                    continue;
                }
                Vec3 anchor = anchors.getOrDefault(candidate.getUUID(), candidate.position());
                if (candidate.position().distanceToSqr(anchor) >= 1.0) {
                    say(speaker, Cue.TIME_STOP_INTRUDER, opponent);
                    spoken = true;
                    current.clear();
                    break;
                }
                current.put(candidate.getUUID(), anchor);
            }
            anchors = current;
        }
    }
}
