package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.mojang.logging.LogUtils;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.stand.StandSlots;

/**
 * Gives a being another shape. It stays the same being: whoever knows it by its number, marked it, holds its lead or wrote
 * something on it finds it again. Server thread.
 */
final class PastShapes {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final float YOUNG_SIZE = 0.5F;
    /** What a villager holds in its village, and must give back when it is none any more. */
    private static final List<MemoryModuleType<GlobalPos>> PLACES = List.of(MemoryModuleType.HOME, MemoryModuleType.JOB_SITE,
            MemoryModuleType.POTENTIAL_JOB_SITE, MemoryModuleType.MEETING_POINT);

    private PastShapes() {}

    /** One of this kind as the game makes it where this being stands. */
    static PastShape fresh(Mob at, EntityType<? extends Mob> kind) {
        return PastShape.of(create(at, kind));
    }

    /** The villager that somebody was who has been a zombie as long as anybody knows: without a trade, in the clothes they wear. */
    static PastShape villager(ZombieVillager zombie) {
        Villager villager = create(zombie, EntityType.VILLAGER);
        villager.setVillagerData(zombie.getVillagerData().setProfession(VillagerProfession.NONE).setLevel(VillagerData.MIN_VILLAGER_LEVEL));
        return PastShape.of(villager);
    }

    private static <T extends Mob> T create(Mob at, EntityType<T> kind) {
        ServerLevel level = (ServerLevel) at.level();
        T made = Objects.requireNonNull(kind.create(level));
        made.moveTo(at.position());
        made.finalizeSpawn(level, level.getCurrentDifficultyAt(at.blockPosition()), MobSpawnType.CONVERSION, null);
        return made;
    }

    /** Whether there is room for one of this kind where it is, or next to that. */
    static boolean hasRoom(Mob mob, EntityType<?> kind) {
        EntityDimensions grown = kind.getDimensions();
        return room(mob, mob.isBaby() ? grown.scale(YOUNG_SIZE) : grown) != null;
    }

    @Nullable
    private static Vec3 room(Mob mob, EntityDimensions size) {
        ServerLevel level = (ServerLevel) mob.level();
        // Whoever rides sits where the seat is.
        if (mob.isPassenger() || level.noBlockCollision(mob, size.makeBoundingBox(mob.position()))) return mob.position();
        return OverwritePosition.find(level, mob.position(), size.makeBoundingBox(Vec3.ZERO), mob);
    }

    /**
     * @param writer whose write turns it, null for an undo
     * @return the body it has now, in the place of the old one, which is out of the world; null when there is no room or
     *         nothing can be made of the shape, and then it is as it was
     */
    @Nullable
    static Mob turn(Mob present, PastShape shape, @Nullable UUID writer) {
        if (present instanceof AbstractVillager trader && trader.getTradingPlayer() instanceof ServerPlayer customer) customer.closeContainer();
        StandSlots.unsummonAll(present);
        Mob made = make(present, shape);
        Vec3 place = made == null ? null : room(present, made.getDimensions(Pose.STANDING));
        if (place == null) return null;

        Optional<PastTrade> trade = made instanceof Villager villager ? Optional.of(PastTrade.of(villager)) : Optional.empty();
        // Others may hold those places by now. Its workplace is asked for again below.
        if (trade.isPresent()) PLACES.forEach(made.getBrain()::eraseMemory);
        made.moveTo(place.x, place.y, place.z, present.getYRot(), present.getXRot());
        made.setYBodyRot(present.yBodyRot);
        made.setYHeadRot(present.getYHeadRot());
        made.setDeltaMovement(present.getDeltaMovement());
        if (!replace(present, made)) return null;

        trade.ifPresent(kept -> kept.put((Villager) made));
        if (present instanceof Villager villager) PLACES.forEach(villager::releasePoi);
        PastLog log = PastLogs.rewritten(made);
        if (log != null && log.tie() != null) PastWatch.later(() -> PastTies.changed(made));
        TwohRewindJournal.recordTouched(made.getServer(), made.getUUID(), writer);
        return made;
    }

    @Nullable
    private static Mob make(Mob present, PastShape shape) {
        if (!(PastBodies.make((ServerLevel) present.level(), shape.on(present)) instanceof Mob made)) return null;
        bringEffects(present, made);
        boolean knowsYouth = PastAge.canBecome(present, !present.isBaby());
        if (knowsYouth && made.isBaby() != present.isBaby()) made.setBaby(present.isBaby());
        made.refreshDimensions();
        OverwriteStates.attachMaxHealth(made);
        made.setHealth((float) ((double) made.getMaxHealth() * present.getHealth() / present.getMaxHealth()));
        return made;
    }

    /** The effects that it has now, without the events of an effect that begins. Those of its former life are long over. */
    private static void bringEffects(Mob present, Mob made) {
        for (MobEffectInstance former : made.getActiveEffects()) former.getEffect().value().removeAttributeModifiers(made.getAttributes());
        made.getActiveEffectsMap().clear();
        for (MobEffectInstance effect : present.getActiveEffects()) {
            if (!made.canBeAffected(effect)) continue;
            made.getActiveEffectsMap().put(effect.getEffect(), new MobEffectInstance(effect));
            effect.getEffect().value().addAttributeModifiers(made.getAttributes(), effect.getAmplifier());
        }
    }

    private static boolean replace(Mob present, Mob made) {
        ServerLevel level = (ServerLevel) present.level();
        List<ServerPlayer> marked = level.players().stream().filter(player -> OverwriteMarks.hasMark(player, present)).toList();
        PastLeash leash = PastLeash.of(present);
        Entity vehicle = present.getVehicle();
        Vec3 here = present.position();
        present.stopRiding();
        // Whoever keeps something about it must not take this for its end, and the game itself has no word for a new body.
        present.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION);
        boolean arrived = level.addFreshEntity(made);
        if (!arrived) {
            present.revive();
            present.moveTo(here);
            if (!level.addFreshEntity(present)) LOGGER.error("{} was kept out of the world after it could not be changed", present);
        }
        Mob now = arrived ? made : present;
        if (vehicle != null) now.startRiding(vehicle, true);
        leash.put(now);
        marked.forEach(player -> OverwriteMarks.carry(player, now));
        return arrived;
    }
}
