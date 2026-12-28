package rotp.addons.inasilentway;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import rotp.addons.inasilentway.construct.SoundMedium;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.itemtracking.ItemTracker;
import rotp.core.subsystems.itemtracking.ItemTracking;

/** A visible, persistent sound on one surface, living body or core item tracker. */
public final class SoundMark extends Entity implements rotp.core.customobjects.EntityStandVisibility {
    @Override
    public boolean onlyVisibleToStandUsers() {
        return true;
    }

    private static final EntityDataAccessor<Integer> SOUND =
            SynchedEntityData.defineId(SoundMark.class, EntityDataSerializers.INT);
    UUID owner;
    UUID body;
    UUID tracker;
    BlockPos block;
    Direction face = Direction.UP;
    long expires;
    private long nextContact;

    public SoundMark(EntityType<? extends SoundMark> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(SOUND, 0);
    }

    public SoundKind sound() {
        return SoundKind.values()[entityData.get(SOUND)];
    }

    void arm(LivingEntity user, SoundKind kind) {
        owner = user.getUUID();
        expires = level().getGameTime() + 2400;
        entityData.set(SOUND, kind.ordinal());
    }

    LivingEntity user() {
        return level() instanceof ServerLevel server && server.getEntity(owner) instanceof LivingEntity user
                ? user : null;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (tracker != null && level() instanceof ServerLevel server) {
            server.getData(SoundBank.ITEM_MARKS).put(tracker, this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        unindexItem();
        super.onRemovedFromLevel();
    }

    void unindexItem() {
        if (tracker != null && level() instanceof ServerLevel server) {
            server.getData(SoundBank.ITEM_MARKS).remove(tracker, this);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) return;
        LivingEntity user = user();
        if (user == null) {
            if (level().getGameTime() >= expires) SoundTraps.remove(null, this);
            return;
        }
        if (!SoundTraps.active(user, this) || !user.isAlive() || level().getGameTime() >= expires) {
            SoundTraps.remove(user, this);
            return;
        }
        if (block != null) {
            var chunk = server.getChunkSource().getChunkNow(block.getX() >> 4, block.getZ() >> 4);
            if (chunk == null) return;
            if (chunk.getBlockState(block).isAir()) {
                SoundTraps.remove(user, this);
                return;
            }
            touch(user, new AABB(block).inflate(0.03), null);
        } else if (body != null) {
            Entity found = server.getEntity(body);
            // A carrier that logged out, unloaded or changed dimension may come back before the mark expires.
            if (found == null) return;
            if (!(found instanceof LivingEntity carrier) || !carrier.isAlive() || !boundTo(carrier)) {
                SoundTraps.remove(user, this);
                return;
            }
            setPos(carrier.getX(), carrier.getY(1.0), carrier.getZ());
            StandPower power = InASilentWayAddon.power(user);
            if (power != null) power.consumeStamina(0.1F, true);
            if (carrier instanceof Mob mob) directMob(user, mob);
            touch(user, carrier.getBoundingBox().inflate(0.03), carrier);
        } else {
            ItemTracker item = ItemTracking.getItemTracker(tracker, server);
            if (item == null) {
                SoundTraps.remove(user, this);
                return;
            }
            Vec3 at = item.getPos(server, 1);
            if (at != null) setPos(at.add(0, 0.4, 0));
            if (item.getAtEntity(server) instanceof ItemEntity drop) {
                touch(user, drop.getBoundingBox().inflate(0.03), drop);
            }
        }
    }

    private boolean boundTo(LivingEntity carrier) {
        CompoundTag data = carrier.getPersistentData();
        return data.hasUUID(SoundTraps.CONTEXT) && data.getUUID(SoundTraps.CONTEXT).equals(getUUID());
    }

    private static void directMob(LivingEntity user, Mob mob) {
        if (mob.getTarget() == user || mob.getTarget() != null && SoundKind.friendly(user, mob.getTarget())) {
            mob.setTarget(null);
        }
        LivingEntity foe = user.getLastHurtMobTimestamp() > user.getLastHurtByMobTimestamp()
                ? user.getLastHurtMob() : user.getLastHurtByMob();
        if (foe != null && foe != mob && foe != user && foe.isAlive() && mob.canAttack(foe)
                && !SoundKind.friendly(user, foe) && mob.getTarget() != foe) mob.setTarget(foe);
    }

    private void touch(LivingEntity user, AABB contact, Entity carrier) {
        if (level().getGameTime() < nextContact) return;
        for (var hit : TargetContacts.partContacts(level(), contact, position(),
                (part, owner) -> owner instanceof LivingEntity living && owner != carrier && !owner.isSpectator()
                        && (block == null || touchesBlock(living, part)))) {
            if (trigger(user, (LivingEntity) hit.owner(), null, hit.contact())) {
                if (carrier instanceof ItemEntity) SoundTraps.remove(user, this);
                break;
            }
        }
    }

    private boolean touchesBlock(LivingEntity target, Entity contact) {
        var state = level().getBlockState(block);
        var context = CollisionContext.of(target);
        var shape = state.getCollisionShape(level(), block, context);
        // A non-solid stamp such as a torch can still be touched on its outline.
        if (shape.isEmpty()) shape = state.getShape(level(), block, context);
        AABB touch = contact.getBoundingBox().inflate(0.03).move(-block.getX(), -block.getY(), -block.getZ());
        for (AABB part : shape.toAabbs()) {
            if (part.intersects(touch)) return true;
        }
        return false;
    }

    boolean trigger(LivingEntity user, LivingEntity target) {
        return trigger(user, target, null);
    }

    boolean trigger(LivingEntity user, LivingEntity target, Entity shot) {
        return trigger(user, target, shot, target);
    }

    private boolean trigger(LivingEntity user, LivingEntity target, Entity shot, Entity contact) {
        if (level().getGameTime() < nextContact || !target.isAlive() || target.isSpectator()
                || !SoundBank.get(user).has(sound())
                || StandUtil.getStandUser(target) == user || target == user.getVehicle()
                || SoundKind.friendly(user, target) || !SoundKind.canHit(user, target) || !affordable(user)) return false;
        nextContact = level().getGameTime() + 20;
        fire(user, contact, shot);
        return true;
    }

    // consumeStamina empties a short bar and still lets the release through, so the price is weighed first.
    private boolean affordable(LivingEntity user) {
        return StandAbilityStamina.canPay(InASilentWayAddon.power(user), sound().stamina());
    }

    Vec3 strokeDirection(LivingEntity user, LivingEntity target) {
        if (block != null) return Vec3.atLowerCornerOf(face.getNormal());
        ServerLevel level = (ServerLevel) level();
        ItemTracker item = tracker == null ? null : ItemTracking.getItemTracker(tracker, level);
        Entity carrier = body != null ? level.getEntity(body) : item == null ? null : item.getAtEntity(level);
        if (carrier != null && carrier.getDeltaMovement().lengthSqr() > 0) return carrier.getDeltaMovement();
        return target.position().subtract(carrier == null ? user.position() : carrier.position());
    }

    private void fire(LivingEntity user, Entity contact, Entity shot) {
        BlockPos medium = block != null ? block : blockPosition();
        if (body != null && level() instanceof ServerLevel server && server.getEntity(body) instanceof LivingEntity host) {
            medium = host.blockPosition();
        }
        float scale = SoundMedium.at(level(), medium).damage();
        if (scale == 1 && TargetContacts.owner(contact).isInWater()) scale = SoundMedium.WATER.damage();
        Entity source = sound() == SoundKind.THRUST && shot != null ? shot : this;
        if (sound() == SoundKind.MACE && level() instanceof ServerLevel server) {
            ItemTracker item = tracker == null ? null : ItemTracking.getItemTracker(tracker, server);
            Entity carrier = body != null ? server.getEntity(body) : item != null ? item.getAtEntity(server) : null;
            source = carrier == null ? user : carrier;
        }
        sound().strikeContact(user, source, contact, scale);
        payForRelease(user);
    }

    private void payForRelease(LivingEntity user) {
        StandPower power = InASilentWayAddon.power(user);
        if (power != null) {
            power.consumeStamina(sound().stamina());
            power.addExp(0.02F);
        }
    }

    void detonate(LivingEntity user) {
        // A remote discharge spends the stamp, even on an empty surface.
        nextContact = Long.MAX_VALUE;
        if ((sound() == SoundKind.RESONATE || sound() == SoundKind.SHATTER) && SoundBank.get(user).has(sound())) {
            if (affordable(user)) {
                Entity host = body == null ? null : ((ServerLevel) level()).getEntity(body);
                Vec3 center = host == null ? position() : host.position();
                float scale = SoundMedium.at(level(), block == null ? BlockPos.containing(center) : block).damage();
                sound().pulse(user, this, center, scale);
                payForRelease(user);
            }
            SoundTraps.remove(user, this);
            return;
        }
        if (!affordable(user)) {
            SoundTraps.remove(user, this);
            return;
        }
        Entity nearest = null;
        double distance = Double.MAX_VALUE;
        for (var hit : TargetContacts.partContacts(level(), getBoundingBox().inflate(1.5 * StandUserSize.stand(user).moveSizeScale()), position(),
                (part, owner) -> owner instanceof LivingEntity)) {
            LivingEntity target = (LivingEntity) hit.owner();
            if (StandUtil.getStandUser(target) == user || !target.isAlive() || target.isSpectator()
                    || SoundKind.friendly(user, target) || !SoundKind.canHit(user, target)) continue;
            if (target.getUUID().equals(body)) {
                nearest = hit.contact();
                break;
            }
            if (distanceToSqr(hit.contact()) < distance) {
                nearest = hit.contact();
                distance = distanceToSqr(hit.contact());
            }
        }
        if (nearest != null && SoundBank.get(user).has(sound())) fire(user, nearest, null);
        SoundTraps.remove(user, this);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag data) {
        data.putUUID("owner", owner);
        data.putString("sound", sound().name());
        data.putLong("expires", expires);
        data.putLong("next", nextContact);
        if (body != null) data.putUUID("body", body);
        if (tracker != null) data.putUUID("item", tracker);
        if (block != null) data.putLong("block", block.asLong());
        data.putInt("face", face.get3DDataValue());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag data) {
        owner = data.getUUID("owner");
        entityData.set(SOUND, SoundKind.valueOf(data.getString("sound")).ordinal());
        expires = data.getLong("expires");
        nextContact = data.getLong("next");
        if (data.hasUUID("body")) body = data.getUUID("body");
        if (data.hasUUID("item")) tracker = data.getUUID("item");
        if (data.contains("block")) block = BlockPos.of(data.getLong("block"));
        if (data.contains("face")) face = Direction.from3DDataValue(data.getInt("face"));
    }
}
