package rotp.addons.twoh;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.DiaryPaths.Path;
import rotp.addons.twoh.item.DioDiaryItem;
import rotp.addons.twoh.net.DiaryCuePayload;
import rotp.core.api.sinner.SinnerSoulCreditedEvent;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

public final class TwohDiaryProgress {
    private static final int WATCH_INTERVAL_TICKS = 20;
    private static final long CUE_COOLDOWN_TICKS = 6000;
    private static final int OVER_HEAVEN = 0;
    private static final int WHITESNAKE = 1;
    private static final ResourceLocation C_MOON_RITE = ResourceLocation.parse("rotp_waytoheaven:cmoon_heaven");
    private static final Map<UUID, PlayerProgress> PLAYERS = new HashMap<>();

    private TwohDiaryProgress() {}

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ServerTickEvent.Post.class, TwohDiaryProgress::onTick);
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> PLAYERS.remove(event.getEntity().getUUID()));
        bus.addListener(ServerStoppedEvent.class, event -> PLAYERS.clear());
    }

    private static void onTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (server.getTickCount() % WATCH_INTERVAL_TICKS == 0) {
            long tick = server.overworld().getGameTime();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                observe(player, tick);
            }
        }
    }

    static void observe(ServerPlayer player, long tick) {
        var progress = PLAYERS.computeIfAbsent(player.getUUID(), ignored -> new PlayerProgress());
        Observation previous = progress.last;
        StandPower power = StandPower.get(player);
        ResourceLocation standId = standId(power);
        Path path = DiaryPaths.pathOf(standId);
        boolean bothOffPath = path == Path.NONE && (previous == null || previous.path() == Path.NONE);
        Diaries diaries = bothOffPath ? Diaries.EMPTY : scan(player, path, DiaryPaths.THE_WORLD.equals(standId));
        boolean atPlace = path == Path.OVER_HEAVEN && HeavenPlace.atPlace(player);
        boolean atNewMoon = atPlace && HeavenPlace.needsMoon() && HeavenPlace.isNewMoonNight(player);
        boolean isCMoon = DiaryPaths.C_MOON.equals(standId);
        boolean inRite = path == Path.WHITESNAKE && isCMoon && isRiteRunning(power);
        Observation current = new Observation(standId, path, atPlace, atNewMoon, diaries.canAscend(), inRite);
        progress.last = current;

        if (previous != null && diaries.carries() && TwohConfig.diaryProgressVoice()) {
            if (path == Path.OVER_HEAVEN) {
                overHeavenCues(player, tick, progress, previous, current, diaries.complete());
            }
            else if (path == Path.WHITESNAKE) {
                whitesnakeCues(player, tick, progress, previous, current);
            }
        }
        if (!isCMoon) {
            progress.riteCued = false;
        }
    }

    public static void credited(SinnerSoulCreditedEvent event) {
        if (!(event.killer() instanceof ServerPlayer player) || !TwohConfig.diaryProgressVoice()
                || (event.result() != SinnerSoulLedger.Result.CREDITED_KIND
                        && event.result() != SinnerSoulLedger.Result.CREDITED_WILDCARD)
                || !SinnerSoulLedger.isComplete(event.stack())) {
            return;
        }
        boolean diary = event.stack().is(TwohItems.DIO_DIARY.get());
        Path path = DiaryPaths.pathOf(standId(StandPower.get(player)));
        TimedCue cue = switch (path) {
            case OVER_HEAVEN -> diary ? TimedCue.DIARY_COMPLETE : null;
            case WHITESNAKE -> diary ? null : TimedCue.BONE_COMPLETE;
            case NONE -> null;
        };
        if (cue != null && TwohAwakening.carriesDiary(player)) {
            var progress = PLAYERS.computeIfAbsent(player.getUUID(), ignored -> new PlayerProgress());
            sendTimed(player, player.server.overworld().getGameTime(), progress, cue);
        }
    }

    @Nullable
    private static ResourceLocation standId(@Nullable StandPower power) {
        var stand = power == null ? null : power.getPowerType();
        return stand == null ? null : stand.getId();
    }

    private static Diaries scan(ServerPlayer player, Path path, boolean theWorld) {
        Inventory inventory = player.getInventory();
        boolean carries = false;
        boolean complete = false;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.is(TwohItems.DIO_DIARY.get())) {
                continue;
            }
            carries = true;
            if (path != Path.OVER_HEAVEN) {
                break;
            }
            if (SinnerSoulLedger.isComplete(stack)) {
                complete = true;
                if (!theWorld) {
                    break;
                }
                if (DioDiaryItem.canAscend(player, stack)) {
                    return new Diaries(true, true, true);
                }
            }
        }
        return new Diaries(carries, complete, false);
    }

    private static boolean isRiteRunning(@Nullable StandPower power) {
        var stand = power == null ? null : power.getSummonedStandEntity();
        var action = LivingComponentAction.getCurEntityAction(stand);
        return action != null && action.ability instanceof Ability ability && ability.abilityType != null
                && C_MOON_RITE.equals(ability.abilityType.registryKey);
    }

    private static void overHeavenCues(ServerPlayer player, long tick, PlayerProgress progress,
            Observation previous, Observation current, boolean complete) {
        if (DiaryPaths.THE_WORLD.equals(current.standId()) && !DiaryPaths.THE_WORLD.equals(previous.standId())) {
            send(player, OVER_HEAVEN, List.of(1));
        }
        if (complete && current.atPlace() && !previous.atPlace()) {
            sendTimed(player, tick, progress, TimedCue.PLACE);
        }
        if (current.atNewMoon() && !previous.atNewMoon()) {
            sendTimed(player, tick, progress, TimedCue.NEW_MOON);
        }
        if (current.canAscend() && !previous.canAscend()) {
            sendTimed(player, tick, progress, TimedCue.CAN_ASCEND);
        }
    }

    private static void whitesnakeCues(ServerPlayer player, long tick, PlayerProgress progress,
            Observation previous, Observation current) {
        if (!Objects.equals(current.standId(), previous.standId())) {
            if (DiaryPaths.WHITESNAKE.equals(current.standId())) {
                send(player, WHITESNAKE, List.of(2));
            }
            else if (DiaryPaths.C_MOON.equals(current.standId()) && DiaryPaths.WHITESNAKE.equals(previous.standId())) {
                send(player, WHITESNAKE, List.of(4, 5, 6));
            }
            else if (DiaryPaths.MADE_IN_HEAVEN.equals(current.standId()) && DiaryPaths.C_MOON.equals(previous.standId())) {
                send(player, WHITESNAKE, progress.riteCued ? List.of(10) : List.of(7, 8, 9, 10));
            }
        }
        if (current.inRite() && !previous.inRite() && sendTimed(player, tick, progress, TimedCue.RITE)) {
            progress.riteCued = true;
        }
    }

    private static boolean sendTimed(ServerPlayer player, long tick, PlayerProgress progress, TimedCue cue) {
        Long last = progress.lastCue.get(cue);
        if (last != null && tick - last < CUE_COOLDOWN_TICKS) {
            return false;
        }
        send(player, cue.path, cue.notes);
        progress.lastCue.put(cue, tick);
        return true;
    }

    private static void send(ServerPlayer player, int path, List<Integer> notes) {
        TwohPayloads.send(player, new DiaryCuePayload(path, notes));
    }

    private static final class PlayerProgress {
        @Nullable Observation last;
        final Map<TimedCue, Long> lastCue = new EnumMap<>(TimedCue.class);
        boolean riteCued;
    }

    private record Observation(@Nullable ResourceLocation standId, Path path, boolean atPlace, boolean atNewMoon,
                               boolean canAscend, boolean inRite) {}

    private record Diaries(boolean carries, boolean complete, boolean canAscend) {
        static final Diaries EMPTY = new Diaries(false, false, false);
    }

    private enum TimedCue {
        DIARY_COMPLETE(OVER_HEAVEN, 3, 5, 6),
        PLACE(OVER_HEAVEN, 7, 8),
        NEW_MOON(OVER_HEAVEN, 9),
        CAN_ASCEND(OVER_HEAVEN, 10),
        BONE_COMPLETE(WHITESNAKE, 3),
        RITE(WHITESNAKE, 7, 8, 9);

        final int path;
        final List<Integer> notes;

        TimedCue(int path, Integer... notes) {
            this.path = path;
            this.notes = List.of(notes);
        }
    }
}
