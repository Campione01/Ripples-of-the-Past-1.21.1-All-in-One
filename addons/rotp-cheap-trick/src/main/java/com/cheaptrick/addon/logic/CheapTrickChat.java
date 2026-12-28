package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.text.CheapTrickPhrases;
import com.cheaptrick.addon.text.CheapTrickPhrases.Context;
import com.cheaptrick.addon.text.CheapTrickWhispers;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class CheapTrickChat {
    private static final Random RANDOM = new Random();
    private static final Map<UUID, Long> NEXT_PHRASE = new HashMap<>();
    private static final Map<UUID, Deque<String>> RECENT_PHRASES = new HashMap<>();
    private static final Deque<String> RECENT_WHISPERS = new ArrayDeque<>();
    private static final Map<UUID, Long> RECIPIENT_COOLDOWN_UNTIL = new HashMap<>();
    private static long nextWhisperTick = -1L;
    private static long whisperGlobalCooldownUntil;
    private static long lastAnyMessageTick = Long.MIN_VALUE / 2;

    private CheapTrickChat() {
    }

    public static void resetAll() {
        NEXT_PHRASE.clear();
        RECENT_PHRASES.clear();
        RECENT_WHISPERS.clear();
        RECIPIENT_COOLDOWN_UNTIL.clear();
        nextWhisperTick = -1L;
        whisperGlobalCooldownUntil = 0L;
        lastAnyMessageTick = Long.MIN_VALUE / 2;
    }

    public static void forgetPlayer(UUID id) {
        NEXT_PHRASE.remove(id);
    }

    public static void tickPhrases(MinecraftServer server, ServerPlayer carrier, long now) {
        if (!carrier.isAlive()) {
            return;
        }

        UUID carrierId = carrier.getUUID();
        Long scheduledTick = NEXT_PHRASE.get(carrierId);
        if (scheduledTick == null) {
            NEXT_PHRASE.put(carrierId, now + phraseDelay());
            return;
        }
        if (now < scheduledTick) {
            return;
        }
        if (onMessageCooldown(now)) {
            NEXT_PHRASE.put(carrierId, now + 100L);
            return;
        }

        Component phrase = Component.translatable(pickPhrase(carrier));
        if (CheapTrickConfig.globalChat()) {
            server.getPlayerList().broadcastSystemMessage(message(phrase), false);
        } else {
            tell(carrier, phrase);
        }

        lastAnyMessageTick = now;
        NEXT_PHRASE.put(carrierId, now + phraseDelay());
    }

    public static void tickWhispers(MinecraftServer server, LivingEntity carrier, long now) {
        if (nextWhisperTick < 0L) {
            nextWhisperTick = now + whisperDelay();
            return;
        }
        if (now < nextWhisperTick) {
            return;
        }
        if (RANDOM.nextDouble() >= CheapTrickConfig.whisperChance()) {
            nextWhisperTick = now + 1200L;
            return;
        }
        if (!carrier.isAlive() || carrier instanceof ServerPlayer host && !CheapTrickManager.isOnline(host)
                || now < whisperGlobalCooldownUntil || onMessageCooldown(now)) {
            nextWhisperTick = now + 600L;
            return;
        }

        List<ServerPlayer> eligible = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.getUUID().equals(carrier.getUUID()) && player.isAlive() && !player.isSpectator()
                    && CheapTrickManager.isOnline(player)) {
                Long until = RECIPIENT_COOLDOWN_UNTIL.get(player.getUUID());
                if (until == null || now >= until) {
                    eligible.add(player);
                }
            }
        }
        if (eligible.isEmpty()) {
            nextWhisperTick = now + 2400L;
            return;
        }

        Collections.shuffle(eligible, RANDOM);
        int count = Math.min(CheapTrickConfig.whisperMaxRecipients(), eligible.size());
        BlockPos carrierPos = carrier.blockPosition();
        Component body = Component.translatable(pickWhisper(), Component.translatable(CheapTrickWhispers.POSITION,
                carrierPos.getX(), carrierPos.getY(), carrierPos.getZ()));
        var dimension = carrier.level().dimension();
        for (int i = 0; i < count; i++) {
            ServerPlayer recipient = eligible.get(i);
            Component text = body;
            if (!recipient.serverLevel().dimension().equals(dimension)) {
                text = Component.translatable(CheapTrickWhispers.OTHER_DIMENSION, body, dimension.location().toString());
            }
            tell(recipient, text);
            RECIPIENT_COOLDOWN_UNTIL.put(recipient.getUUID(), now + 20L * CheapTrickConfig.whisperRecipientCooldownSeconds());
        }

        lastAnyMessageTick = now;
        whisperGlobalCooldownUntil = now + 20L * CheapTrickConfig.whisperGlobalCooldownSeconds();
        nextWhisperTick = now + whisperDelay();
    }

    static void tell(ServerPlayer player, Component text) {
        player.sendSystemMessage(message(text));
    }

    private static Component message(Component text) {
        return Component.translatable("cheaptrickaddon.chat.line", text).withStyle(ChatFormatting.WHITE);
    }

    private static boolean onMessageCooldown(long now) {
        return now - lastAnyMessageTick < 20L * CheapTrickConfig.globalMessageCooldownSeconds();
    }

    private static long phraseDelay() {
        return randomTicks(CheapTrickConfig.phraseMinSeconds(), CheapTrickConfig.phraseMaxSeconds());
    }

    private static long whisperDelay() {
        return randomTicks(CheapTrickConfig.whisperMinMinutes() * 60, CheapTrickConfig.whisperMaxMinutes() * 60);
    }

    private static long randomTicks(int minSeconds, int maxSeconds) {
        int lo = Math.min(minSeconds, maxSeconds);
        int hi = Math.max(minSeconds, maxSeconds);
        return 20L * (lo + RANDOM.nextInt(hi - lo + 1));
    }

    private static String pickPhrase(ServerPlayer carrier) {
        Deque<String> recent = RECENT_PHRASES.computeIfAbsent(carrier.getUUID(), id -> new ArrayDeque<>());
        List<Context> contexts = detectContexts(carrier);
        String chosen = null;

        for (int attempt = 0; attempt < 12 && chosen == null; attempt++) {
            Context context = !contexts.isEmpty() && RANDOM.nextInt(100) < 55
                    ? contexts.get(RANDOM.nextInt(contexts.size())) : Context.GENERIC;
            List<String> pool = CheapTrickPhrases.get(context);
            String candidate = pool.get(RANDOM.nextInt(pool.size()));
            if (!recent.contains(candidate)) {
                chosen = candidate;
            }
        }
        if (chosen == null) {
            List<String> pool = CheapTrickPhrases.get(Context.GENERIC);
            chosen = pool.get(RANDOM.nextInt(pool.size()));
        }

        recent.addLast(chosen);
        int memorySize = Math.max(CheapTrickConfig.phraseMemory(), 0);
        while (recent.size() > memorySize) {
            recent.removeFirst();
        }
        return chosen;
    }

    private static List<Context> detectContexts(ServerPlayer carrier) {
        List<Context> contexts = new ArrayList<>();
        ServerLevel level = carrier.serverLevel();
        BlockPos pos = carrier.blockPosition();
        if (level.isNight()) {
            contexts.add(Context.NIGHT);
        }

        boolean canSeeSky = level.canSeeSky(pos);
        if (level.isRaining() && canSeeSky) {
            contexts.add(Context.RAIN);
        }
        if (pos.getY() < 55 && !canSeeSky) {
            contexts.add(Context.CAVE);
        }
        if (carrier.isInWater() || carrier.isSwimming()) {
            contexts.add(Context.WATER);
        }
        if (carrier.isSprinting() || carrier.isFallFlying()) {
            contexts.add(Context.TRAVEL);
        }
        if (carrier.getHealth() <= 6.0F) {
            contexts.add(Context.LOW_HEALTH);
        }
        int hurtTimestamp = carrier.getLastHurtByMobTimestamp();
        if (hurtTimestamp != 0 && carrier.tickCount - hurtTimestamp < 200) {
            contexts.add(Context.COMBAT);
        }

        boolean othersNear = false;
        for (Player other : level.getEntitiesOfClass(Player.class, carrier.getBoundingBox().inflate(48.0),
                player -> player != carrier && !player.isSpectator())) {
            if (other.distanceToSqr(carrier) < 576.0) {
                othersNear = true;
                break;
            }
        }
        contexts.add(othersNear ? Context.OTHERS_NEAR : Context.ALONE);
        return contexts;
    }

    private static String pickWhisper() {
        List<String> all = CheapTrickWhispers.all();
        String chosen = all.get(RANDOM.nextInt(all.size()));
        for (int i = 0; i < 10 && RECENT_WHISPERS.contains(chosen); i++) {
            chosen = all.get(RANDOM.nextInt(all.size()));
        }
        RECENT_WHISPERS.addLast(chosen);
        while (RECENT_WHISPERS.size() > 8) {
            RECENT_WHISPERS.removeFirst();
        }
        return chosen;
    }
}
