package rotp.addons.twoh;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.TargetDescriptor;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.time.TwohPowerImmunity;
import rotp.addons.twoh.time.TwohZeroing;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.power.OutsideForces;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;

final class TwohTimeIntegration {
    private TwohTimeIntegration() {}

    static void register() {
        TwohTimeStop.configure(TwohConfig::trueTimeStop, TwohConfig::timeImmunity,
                TwohConfig::contactNegation, TwohConfig::standEffectImmunity);
        TwohTimeStop.setIntrusionFx((intruder, interrupted) -> sendCue(
                interrupted, fx(FxKind.STOP_INTRUDED, "time", intruder, interrupted)));
        TwohPowerImmunity.setContactFx((body, kind) -> sendCue(
                body, fx(FxKind.CONTACT_NEGATED, kind.name(), body, body)));
        OutsideForces.register(TheWorldOverHeavenAddon.id("power_immunity"), new TwohOutsideShelter());
        TwohZeroing.register(new TwohZeroing.Hooks(TwohTimeIntegration::zeroMarks, TwohTimeIntegration::zeroReleasedSkills,
                TwohRealm::escapeFormingRealm, TwohTimeIntegration::zeroingSealed, TwohTimeIntegration::restoreOtherSelfRecords,
                TwohTimeIntegration::publishZeroing));
        ZeroingSpectatorAccess.register(TheWorldOverHeavenAddon.id("player_erasure"), DisplacedPlayers::canZeroErasure);
        AbilityRefusals.register(TheWorldOverHeavenAddon.id("zeroing_seal"),
                (ability, power, user) -> power instanceof StandPower stand && StandOverwrites.isZeroingSealed(stand, ability)
                        ? ConditionCheck.NEGATIVE : null, true);
        // The answer to a hit is Return to Zero acting by itself, so its seal holds the answer back too.
        HitAnswerExemptions.register(TheWorldOverHeavenAddon.id("zeroing_sealed_victim"),
                (victim, source) -> StandOverwrites.isZeroingSealed(victim));
    }

    static boolean zeroingSealed(LivingEntity user) {
        return StandOverwrites.isZeroingSealed(user) || !StandSlots.holdsAnyStand(user);
    }

    private static Map<UUID, Integer> zeroMarks(ZeroingEvent event) {
        var removed = new LinkedHashMap<>(OverwriteMarks.zeroMarks(event));
        StandOverwriteMarks.zeroMarks(event).forEach((author, count) -> removed.merge(author, count, Integer::sum));
        return removed;
    }

    static Map<UUID, Integer> restoreOtherSelfRecords(ServerPlayer player) {
        var restored = new LinkedHashMap<UUID, Integer>();
        DisplacedPlayers.restoreAfterZeroing(player).ifPresent(author -> restored.merge(author, 1, Integer::sum));
        ConversionService.restoreAfterZeroing(player).ifPresent(author -> restored.merge(author, 1, Integer::sum));
        StandOverwrites.restoreSelfRecords(player).forEach((author, count) -> restored.merge(author, count, Integer::sum));
        return restored;
    }

    /** What has been released and not ended yet, and what is still being charged on the zeroer. */
    static Set<UUID> zeroReleasedSkills(ZeroingEvent event) {
        LivingEntity zeroer = event.getUser();
        ServerLevel level = event.getLevel();
        AABB region = event.getRegion();
        Set<UUID> authors = new LinkedHashSet<>(BlackHoleRuntime.zeroInRegion(level, region, zeroer));
        TwohKnifeAttack.zeroInRegion(level, region, zeroer, authors);
        authors.addAll(TwohAttacks.stopFieldsIn(level, region, zeroer));
        authors.addAll(TwohArmament.stopTornadoesIn(level, region, zeroer));
        authors.addAll(TwohOverwriteCharges.spare(zeroer, writer -> ZeroingContest.mayStop(zeroer, writer, () -> true)));
        return authors;
    }

    private static void publishZeroing(ZeroingEvent event, Map<UUID, TwohZeroing.Outcome> outcomes) {
        LivingEntity zeroer = event.getUser();
        outcomes.forEach((authorId, outcome) -> {
            ServerPlayer author = event.getLevel().getServer().getPlayerList().getPlayer(authorId);
            if (author == null) {
                return;
            }
            if (outcome.restoredRecords() > 0) {
                author.displayClientMessage(Component.translatable("message.rotp_twoh.records_zeroed",
                        zeroer.getDisplayName(), outcome.restoredRecords()), true);
                TwohPayloads.send(author, fx(FxKind.RECORDS_ZEROED, "life", author, zeroer));
            } else if (outcome.marks() > 0) {
                author.displayClientMessage(Component.translatable("message.rotp_twoh.marks_zeroed", outcome.marks()), true);
            } else if (outcome.releasedSkills()) {
                author.displayClientMessage(Component.translatable("message.rotp_twoh.skill_zeroed"), true);
            } else if (outcome.escapedRealm()) {
                author.displayClientMessage(Component.translatable("message.rotp_twoh.realm_escaped"), true);
            }
            TwohVoice.recordsZeroed(author, zeroer);
        });
    }

    private static void sendCue(LivingEntity anchor, OverwriteFxPayload payload) {
        if (anchor instanceof ServerPlayer player) {
            TwohPayloads.broadcast(player, payload);
        } else {
            PacketDistributor.sendToPlayersTrackingEntity(anchor, payload);
        }
    }

    private static OverwriteFxPayload fx(FxKind kind, String group, LivingEntity source, LivingEntity target) {
        var descriptor = new TargetDescriptor(TargetRef.NONE, target.getId(), target.getDisplayName(), null);
        return new OverwriteFxPayload(kind, group, source.getId(), List.of(descriptor), 1, null, false, Vec3.ZERO);
    }
}
