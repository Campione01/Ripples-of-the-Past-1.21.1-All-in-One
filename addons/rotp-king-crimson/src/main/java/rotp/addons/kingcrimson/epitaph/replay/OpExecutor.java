package rotp.addons.kingcrimson.epitaph.replay;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.PacketBytes;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.replay.PuppetBinder.Binding;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.creature.CreatureTurning;

/**
 * Carries the ops of one tick of the record out for real: through the real methods, with every event, once, in the
 * order they were made, with the bodies in the place of the phantoms. A block op is done only where the block is
 * still what the room saw; an op on something that has left the prediction is skipped and counted.
 */
@EventBusSubscriber(modid = KingCrimsonAddon.MOD_ID)
public final class OpExecutor {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean failureLogged;
    private static final int UNCAUSED_KINDS_AT_MOST = 64;
    private static final Set<String> UNCAUSED_KINDS = new LinkedHashSet<>();
    private static int uncaused;
    // The explosion of the record that is being set off: its blocks and its hold on bound bodies are the record's.
    @Nullable
    private static RecordedOp.Explode exploding;
    @Nullable
    private static EpitaphSession explodingIn;
    @Nullable
    private static EpitaphSession replaying;

    private OpExecutor() {}

    public static boolean isReplaying(EpitaphSession session) {
        return replaying == session;
    }

    public static void run(EpitaphSession session, int tick) {
        List<RecordedOp> ops = session.record().ops(tick);
        if (ops.isEmpty()) {
            return;
        }
        ItemMover.Claims claims = ItemMover.Claims.of(ops);
        EpitaphSandbox.setReplaying(true);
        replaying = session;
        try {
            for (int i = 0; i < ops.size(); i++) {
                RecordedOp op = ops.get(i);
                if (session.skips(op)) {
                    session.record().countSkipped();
                    letGoAtVoidBlow(session, op);
                    continue;
                }
                try {
                    if (!carryOut(session, tick, ops, i, op, claims)) {
                        session.record().countSkipped();
                    }
                    if (session.touchesWalked(op)) {
                        session.checkErase();
                    }
                }
                catch (RuntimeException failure) {
                    session.record().countSkipped();
                    session.record().countFailed();
                    if (!failureLogged) {
                        failureLogged = true;
                        LOGGER.error("Epitaph[op] a foreseen {} could not be carried out", op.getClass().getSimpleName(), failure);
                    }
                }
                if (session.ended() || session.endForTimeErase()) {
                    return;
                }
            }
        }
        finally {
            EpitaphSandbox.setReplaying(false);
            replaying = null;
            exploding = null;
            explodingIn = null;
        }
    }

    // The other answer to what becomes of a creature whose foreseen blow no longer lands (a setting): it is let go there.
    private static void letGoAtVoidBlow(EpitaphSession session, RecordedOp op) {
        if (op instanceof RecordedOp.Damage damage && KingCrimsonConfig.epitaphReleaseOnVoidBlow()
                && session.bodyOf(damage.victim()) instanceof LivingEntity struck && !(struck instanceof Player)) {
            session.letGo(struck);
        }
    }

    /** The source of a hit of the room, with the bodies in the place of the phantoms and what the core keeps on it. */
    public static DamageSource rebuild(EpitaphSession session, DamageSource source) {
        Entity direct = session.bodyOf(ActorKey.of(source.getDirectEntity()));
        Entity causing = session.bodyOf(ActorKey.of(source.getEntity()));
        return DamageSourceModified.copyModifications(source,
                new DamageSource(source.typeHolder(), direct, causing, source.sourcePositionRaw()));
    }

    @Nullable
    private static RecordedOp.Death deathAfter(List<RecordedOp> ops, int index, ActorKey victim) {
        for (int i = index + 1; i < ops.size(); i++) {
            if (ops.get(i) instanceof RecordedOp.Death death && death.victim().equals(victim)) {
                return death;
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        if (!EpitaphSessions.any) {
            return;
        }
        EpitaphSandbox.countPass();
        RecordedOp.Explode op = exploding;
        EpitaphSession session = explodingIn;
        Explosion explosion = event.getExplosion();
        if (op == null || session == null || explosion.radius() != op.radius()
                || !explosion.center().equals(new Vec3(op.x(), op.y(), op.z()))) {
            return;
        }
        exploding = null;
        explodingIn = null;
        List<BlockPos> blocks = event.getAffectedBlocks();
        blocks.clear();
        for (var taken : op.blocks().entrySet()) {
            BlockState now = event.getLevel().getBlockState(taken.getKey());
            if (now == taken.getValue()) {
                blocks.add(taken.getKey());
            } else {
                session.record().countSkipped();
            }
        }
        // Their hurt and their flight are ops and track. In a prediction of Epitaph no player on no track, and no creature
        // of the caster's, is touched by a blast it replays (R4-01): nothing foreseen happens to them.
        event.getAffectedEntities().removeIf(entity -> session.binder().of(entity) != null || session.sparedByReplay(entity));
    }

    @SubscribeEvent
    public static void onTurnedInRoom(CreatureTurnedEvent event) {
        if (EpitaphSandbox.depth == 0 || !EpitaphSandbox.sealed()) {
            return;
        }
        SandboxRoom room = EpitaphSandbox.room();
        if (room.owns(event.getFrom()) && room.owns(event.getInto())) {
            room.record(new RecordedOp.Turned(ActorKey.of(event.getFrom()), ActorKey.of(event.getInto())));
        }
    }

    // False when the op found nothing to act on.
    private static boolean carryOut(EpitaphSession session, int tick, List<RecordedOp> ops, int index, RecordedOp op,
            ItemMover.Claims claims) {
        ServerLevel level = session.level();
        switch (op) {
            case RecordedOp.SetBlock set -> {
                if (level.getBlockState(set.pos()) != set.expectedOld()) {
                    return false;
                }
                level.setBlock(set.pos(), set.state(), set.flags());
            }
            case RecordedOp.DestroyBlock destroy -> {
                if (level.getBlockState(destroy.pos()) != destroy.expectedOld()) {
                    return false;
                }
                level.destroyBlock(destroy.pos(), destroy.drop(), session.bodyOf(destroy.actor()), 512);
            }
            case RecordedOp.BlockEvent event -> level.blockEvent(event.pos(), event.block(), event.id(), event.param());
            case RecordedOp.Neighbours around -> {
                if (around.skip() == null) {
                    level.updateNeighborsAt(around.pos(), around.block());
                } else {
                    level.updateNeighborsAtExceptFromFacing(around.pos(), around.block(), around.skip());
                }
            }
            case RecordedOp.ScheduleTick due -> {
                if (due.block() != null) {
                    level.scheduleTick(due.pos(), due.block(), due.delay(), due.priority());
                } else if (due.fluid() != null) {
                    level.scheduleTick(due.pos(), due.fluid(), due.delay(), due.priority());
                }
            }
            case RecordedOp.Explode blast -> {
                if (!session.isFate() && !blast.origin().isNone() && (session.isGone(blast.origin())
                        || session.bodyOf(blast.origin()) instanceof LivingEntity source && source.isDeadOrDying())) {
                    // its source died or went before it (R4-01): it does not go off
                    return false;
                }
                exploding = blast;
                explodingIn = session;
                level.explode(session.bodyOf(blast.origin()), blast.source() != null ? rebuild(session, blast.source()) : null,
                        blast.calculator(), blast.x(), blast.y(), blast.z(), blast.radius(), blast.fire(), blast.interaction(),
                        blast.smallParticles(), blast.largeParticles(), blast.sound());
                exploding = null;
                explodingIn = null;
            }
            case RecordedOp.Spawn spawn -> {
                return claims.laidDown().contains(spawn.child()) || spawn(session, tick, ops, index, spawn);
            }
            case RecordedOp.Turned turned -> {
                if (!(session.bodyOf(turned.actor()) instanceof Mob from) || !(session.bodyOf(turned.into()) instanceof Mob into)) {
                    return false;
                }
                CreatureTurning.convertedTo(from, into);
            }
            case RecordedOp.StandSummon summon -> {
                return ActionMirror.summon(session, tick, summon);
            }
            case RecordedOp.Action action -> {
                return ActionMirror.apply(session, tick, action);
            }
            case RecordedOp.Cooldown cooldown -> {
                return ActionMirror.cooldown(session, cooldown);
            }
            case RecordedOp.Remove remove -> {
                Entity body = session.bodyOf(remove.actor());
                if (body == null) {
                    // Gone already: the action that took it away in the room has just run on its body.
                    return session.isGone(remove.actor());
                }
                if (claims.takenUp().contains(remove.actor())) {
                    return true;
                }
                // Orbs that become one, or have had their time, do so for real by themselves: the one that stays has it all.
                if (EpitaphProtectedItems.protectsCarrier(body)
                        || body instanceof ExperienceOrb && session.bodyOf(remove.by()) instanceof ExperienceOrb) {
                    return false;
                }
                if (!(body instanceof ItemEntity || body instanceof ExperienceOrb || body instanceof StandEntity)) {
                    warnIfUncaused(session, tick, ops, remove.actor(), body, "removal");
                }
                session.unbind(body);
                // A Stand is taken back by its power, which then knows that it has none out.
                if (!(body instanceof StandEntity stand) || !ActionMirror.recall(stand)) {
                    body.remove(remove.reason());
                }
            }
            case RecordedOp.Damage damage -> {
                if (!(session.bodyOf(damage.victim()) instanceof LivingEntity victim) || !victim.isAlive()) {
                    return false;
                }
                // What his own state does to a walked player his own tick does: carried out here too, it would land twice.
                if (EpitaphSessions.isWalked(victim) && FateRules.ofOwnState(damage.source())) {
                    return false;
                }
                // A player dies his own death, with what he really carries: only a creature drops the foreseen loot.
                RecordedOp.Death fatal = victim instanceof Player ? null : deathAfter(ops, index, damage.victim());
                if (fatal != null) {
                    session.expectDeath(victim, fatal);
                }
                victim.hurt(rebuild(session, damage.source()), damage.amount());
                Binding binding = session.binder().of(victim);
                if (binding != null) {
                    FateRules.settle(binding, damage.healthAfter());
                }
            }
            case RecordedOp.Death death -> {
                if (!(session.bodyOf(death.victim()) instanceof LivingEntity victim)) {
                    return false;
                }
                if (victim instanceof Player && !KingCrimsonConfig.epitaphForcePlayerDeath()) {
                    // His foreseen death was his last foreseen blow, and that has landed for real: what is really on
                    // him decided. Alive, the death did not happen, and neither does what follows from it.
                    session.livedThroughHisDeath(victim);
                    return true;
                }
                // The foreseen hit did not kill for real: the foreseen death happens all the same, as one death.
                if (victim.isAlive()) {
                    if (!(victim instanceof Player)) {
                        session.expectDeath(victim, death);
                    }
                    victim.setHealth(0.0F);
                    victim.die(rebuild(session, death.source()));
                    if (victim.getHealth() > 0.0F) {
                        LOGGER.warn("Epitaph[death-undone] a foreseen death was undone by something else; the creature is let go");
                    }
                }
                session.forgetDeath(victim);
                session.unbind(victim);
            }
            case RecordedOp.Effect effect -> {
                if (!(session.bodyOf(effect.victim()) instanceof LivingEntity victim) || !victim.isAlive()) {
                    return false;
                }
                victim.addEffect(new MobEffectInstance(effect.effect()), session.bodyOf(effect.actor()));
            }
            case RecordedOp.EffectRemoved gone -> {
                if (!(session.bodyOf(gone.victim()) instanceof LivingEntity victim)) {
                    return false;
                }
                warnIfUncaused(session, tick, ops, gone.victim(), victim, "taking off of " + gone.effect().getRegisteredName());
                victim.removeEffect(gone.effect());
            }
            case RecordedOp.ItemMoves moves -> {
                return ItemMover.carryOut(session, tick, ops, moves);
            }
            // The item flying to whoever takes it up: shown when it is taken up for real.
            case RecordedOp.Packets packets when claims.takenUp().contains(packets.about()) -> {
                return true;
            }
            case RecordedOp.Mount mount -> {
                Entity rider = session.bodyOf(mount.actor());
                Entity vehicle = session.bodyOf(mount.vehicle());
                if (rider == null) {
                    return false;
                }
                if (vehicle != null) {
                    rider.startRiding(vehicle, true);
                } else {
                    rider.stopRiding();
                }
            }
            default -> {
                return present(session, level, op);
            }
        }
        return true;
    }

    /**
     * A net for copies that acted on stale state (a record of an add-on keyed by the real one, an owner missing from the
     * room): a full-form replay takes a body that was there at the press, or an effect of it, with no death or hit of the
     * room behind it. Warned once per kind; carried out all the same.
     */
    private static void warnIfUncaused(EpitaphSession session, int tick, List<RecordedOp> ops, ActorKey key, Entity body,
            String what) {
        EntityTrack track = session.record().track(key);
        if (session.room().clipForm() || track == null || track.isChild() || causedInRoom(session, tick, ops, key)) {
            return;
        }
        uncaused++;
        String kind = what + " of a real " + BuiltInRegistries.ENTITY_TYPE.getKey(body.getType());
        if (UNCAUSED_KINDS.size() < UNCAUSED_KINDS_AT_MOST && UNCAUSED_KINDS.add(kind)) {
            LOGGER.warn("Epitaph[replay-uncaused] a foreseen {} has no death or hit behind it in the room: its copy may have"
                    + " acted on stale state; carried out as foreseen, more of this kind are counted, not logged", kind);
        }
    }

    // A hit it took or dealt, a blast it set off or a block it set (a falling block that lands), at this tick; or its
    // death up to it.
    private static boolean causedInRoom(EpitaphSession session, int tick, List<RecordedOp> ops, ActorKey key) {
        for (RecordedOp op : ops) {
            boolean cause = switch (op) {
                case RecordedOp.Damage hit -> key.equals(hit.victim()) || key.equals(hit.actor())
                        || key.equals(ActorKey.of(hit.source().getDirectEntity()));
                case RecordedOp.Death death -> key.equals(death.victim());
                case RecordedOp.Explode blast -> key.equals(blast.origin()) || key.equals(blast.actor());
                case RecordedOp.SetBlock set -> key.equals(set.actor());
                default -> false;
            };
            if (cause) {
                return true;
            }
        }
        for (int earlier = 0; earlier < tick; earlier++) {
            for (RecordedOp op : session.record().ops(earlier)) {
                if (op instanceof RecordedOp.Death death && key.equals(death.victim())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** How many replayed removals and effect removals had no cause in the room, and their kinds as logged. */
    public static int uncaused() {
        return uncaused;
    }

    public static List<String> uncausedKinds() {
        return List.copyOf(UNCAUSED_KINDS);
    }

    public static void resetUncaused() {
        uncaused = 0;
        UNCAUSED_KINDS.clear();
    }

    private static boolean spawn(EpitaphSession session, int tick, List<RecordedOp> ops, int index,
            RecordedOp.Spawn spawn) {
        ServerLevel level = session.level();
        Entity entity = spawn.type().create(level);
        if (entity == null) {
            return false;
        }
        if (entity instanceof LivingEntity && session.bodyOf(spawn.actor()) instanceof LivingEntity source
                && EpitaphProtectedItems.protectsCarrier(source)
                && removesItsSource(ops, index, spawn.actor())) {
            return false;
        }
        CompoundTag data = spawn.data().copy();
        data.remove("Passengers");
        session.room().uuids().toReals(data);
        if (EpitaphProtectedItems.protectsItself(entity, data)) {
            return false;
        }
        EpitaphProtectedItems.prepareEntityState(entity, data, new CompoundTag());
        entity.load(data);
        return join(session, tick, spawn, entity);
    }

    // The id and the UUID its phantom has: neither was ever in the world.
    private static boolean join(EpitaphSession session, int tick, RecordedOp.Spawn spawn, Entity entity) {
        entity.setId(spawn.child().id());
        if (!session.level().addFreshEntity(entity)) {
            return false;
        }
        session.bindNewBody(entity, spawn.free() ? null : session.record().track(spawn.child()), tick);
        return true;
    }

    /**
     * An item laid down as foreseen, with the stack that really is laid down.
     *
     * @return null when the world did not take it, and nobody else has it
     */
    @Nullable
    static ItemEntity layDown(EpitaphSession session, int tick, RecordedOp.Spawn spawn, ItemStack stack) {
        if (!(spawn.type().create(session.level()) instanceof ItemEntity item)) {
            return null;
        }
        CompoundTag data = spawn.data().copy();
        session.room().uuids().toReals(data);
        item.load(data);
        item.setItem(stack);
        // Whoever cancels its coming may have taken it over: then it is removed, or its stack is gone.
        return join(session, tick, spawn, item) || item.isRemoved() || item.getItem().isEmpty() ? item : null;
    }

    // A conversion spawns its successor, then records the source discarding itself.
    private static boolean removesItsSource(List<RecordedOp> ops, int index, ActorKey source) {
        for (int i = index + 1; i < ops.size(); i++) {
            if (ops.get(i) instanceof RecordedOp.Remove remove && remove.actor().equals(source)
                    && remove.by().equals(source) && remove.reason() == Entity.RemovalReason.DISCARDED) {
                return true;
            }
        }
        return false;
    }

    // Sounds, particles, events and packets: the same call for real.
    private static boolean present(EpitaphSession session, ServerLevel level, RecordedOp op) {
        switch (op) {
            case RecordedOp.Sound sound when sound.standHearersOnly() -> StandUtil.playSoundToStandHearers(level, null,
                    new Vec3(sound.x(), sound.y(), sound.z()), sound.sound(), sound.source(), sound.volume(), sound.pitch());
            case RecordedOp.Sound sound -> {
                Player except = session.bodyOf(sound.except()) instanceof Player player ? player : null;
                Entity on = session.bodyOf(sound.on());
                if (on != null) {
                    level.playSeededSound(except, on, sound.sound(), sound.source(), sound.volume(), sound.pitch(), sound.seed());
                } else {
                    level.playSeededSound(except, sound.x(), sound.y(), sound.z(), sound.sound(), sound.source(),
                            sound.volume(), sound.pitch(), sound.seed());
                }
            }
            case RecordedOp.Particles particles -> {
                if (particles.onlyTo().isNone()) {
                    level.sendParticles(particles.particle(), particles.x(), particles.y(), particles.z(), particles.count(),
                            particles.xSpread(), particles.ySpread(), particles.zSpread(), particles.speed());
                } else if (session.bodyOf(particles.onlyTo()) instanceof ServerPlayer player) {
                    level.sendParticles(player, particles.particle(), particles.longDistance(), particles.x(), particles.y(),
                            particles.z(), particles.count(), particles.xSpread(), particles.ySpread(), particles.zSpread(),
                            particles.speed());
                } else {
                    return false;
                }
            }
            case RecordedOp.LevelEvent event -> {
                if (event.global()) {
                    level.globalLevelEvent(event.type(), event.pos(), event.data());
                } else {
                    level.levelEvent(session.bodyOf(event.except()) instanceof Player player ? player : null, event.type(),
                            event.pos(), event.data());
                }
            }
            case RecordedOp.GameEventOp event -> level.gameEvent(event.event(), event.pos(),
                    new GameEvent.Context(session.bodyOf(event.source()), event.affected()));
            case RecordedOp.Packets packets -> {
                Entity about = session.bodyOf(packets.about());
                if (packets.viewOnly() || about == null) {
                    return false;
                }
                for (Packet<?> packet : PacketBytes.decode(packets.bytes(), level.registryAccess())) {
                    if (packet instanceof ClientboundSetEquipmentPacket) {
                        // What a body really holds and wears it tells by itself (PuppetTick).
                        continue;
                    }
                    if (packets.andSelf()) {
                        level.getChunkSource().broadcastAndSend(about, packet);
                    } else {
                        level.getChunkSource().broadcast(about, packet);
                    }
                }
            }
            case RecordedOp.AreaPackets packets -> {
                Player except = session.bodyOf(packets.except()) instanceof Player player ? player : null;
                for (Packet<?> packet : PacketBytes.decode(packets.bytes(), level.registryAccess())) {
                    level.getServer().getPlayerList().broadcast(except, packets.x(), packets.y(), packets.z(),
                            packets.radius(), level.dimension(), packet);
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }
}
