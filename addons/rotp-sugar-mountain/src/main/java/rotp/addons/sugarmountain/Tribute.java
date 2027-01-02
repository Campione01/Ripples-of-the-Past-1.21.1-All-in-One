package rotp.addons.sugarmountain;

import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Short combat trials live on their subject, independently of the Great Tree's saved inventory debt. */
final class Tribute {
    private static final DeferredRegister<AttachmentType<?>> DATA =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, SugarMountainAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Tribute>> TRIAL =
            DATA.register("combat_trial", () -> AttachmentType.builder(Tribute::new).serialize(new Saved()).build());

    private UUID creditor;
    private long due;
    private float stamina;
    private Vec3 start;
    private UUID examiner;
    private long until;
    private Vec3 bait;

    private Tribute() {}

    // Somebody frozen gets data ticks but no entity events. Read the current trial even after a rewind.
    private record TrialClock(LivingEntity tried) implements TickingEntityData {
        @Override
        public void tick() {
            Tribute trial = tried.getExistingDataOrNull(TRIAL.get());
            if (trial == null || !StoppedTime.holds(tried)) {
                return;
            }
            if (trial.creditor != null) {
                trial.due++;
            }
            if (trial.examiner != null) {
                trial.until++;
            }
        }
    }

    /** A target that logs out or is unloaded mid-trial meets the same absolute deadlines when it comes back. */
    private static final class Saved implements IAttachmentSerializer<CompoundTag, Tribute> {
        @Override
        public Tribute read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider provider) {
            Tribute trial = new Tribute();
            Vec3 start = vec(tag, "Start");
            if (tag.hasUUID("Creditor") && start != null) {
                trial.creditor = tag.getUUID("Creditor");
                trial.due = tag.getLong("Due");
                trial.stamina = tag.getFloat("Stamina");
                trial.start = start;
            }
            Vec3 bait = vec(tag, "Bait");
            if (tag.hasUUID("Examiner") && bait != null) {
                trial.examiner = tag.getUUID("Examiner");
                trial.until = tag.getLong("Until");
                trial.bait = bait;
            }
            if (holder instanceof LivingEntity tried) {
                new TrialClock(tried).addTicking(tried);
            }
            return trial;
        }

        @Override
        public CompoundTag write(Tribute trial, HolderLookup.Provider provider) {
            CompoundTag tag = new CompoundTag();
            if (trial.creditor != null) {
                tag.putUUID("Creditor", trial.creditor);
                tag.putLong("Due", trial.due);
                tag.putFloat("Stamina", trial.stamina);
                tag.put("Start", newDoubleList(trial.start));
            }
            if (trial.examiner != null) {
                tag.putUUID("Examiner", trial.examiner);
                tag.putLong("Until", trial.until);
                tag.put("Bait", newDoubleList(trial.bait));
            }
            return tag.isEmpty() ? null : tag;
        }

        private static ListTag newDoubleList(Vec3 vec) {
            ListTag list = new ListTag();
            list.add(DoubleTag.valueOf(vec.x));
            list.add(DoubleTag.valueOf(vec.y));
            list.add(DoubleTag.valueOf(vec.z));
            return list;
        }

        @Nullable
        private static Vec3 vec(CompoundTag tag, String key) {
            ListTag list = tag.getList(key, Tag.TAG_DOUBLE);
            return list.size() == 3 ? new Vec3(list.getDouble(0), list.getDouble(1), list.getDouble(2)) : null;
        }
    }

    static void register(IEventBus bus) {
        DATA.register(bus);
        NeoForge.EVENT_BUS.addListener(Tribute::beforeTick);
        NeoForge.EVENT_BUS.addListener(Tribute::tick);
        NeoForge.EVENT_BUS.addListener(Tribute::damage);
        NeoForge.EVENT_BUS.addListener(Tribute::consume);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Tribute::shot);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Tribute::attack);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Tribute::incoming);
    }

    private static boolean hostile(LivingEntity user, LivingEntity target) {
        if (user == target || !user.isAlive() || !target.isAlive() || !target.isAttackable()
                || target.isSpectator() || target instanceof Player player && player.isCreative()
                || user.isAlliedTo(target) || target.isAlliedTo(user)
                || CreatureBonds.isFriendlyFire(user, target) || CreatureBonds.isFriendlyFire(target, user)
                || user instanceof Mob mob && CreatureBonds.refusesTarget(mob, target)) {
            return false;
        }
        return !(user instanceof Player source && target instanceof Player victim)
                || source.canHarmPlayer(victim) && user.level() instanceof ServerLevel level
                && level.getServer().isPvpAllowed();
    }

    static boolean cast(LivingEntity user, LivingEntity target) {
        if (!hostile(user, target)) {
            return false;
        }
        Tribute trial = target.getData(TRIAL);
        if (trial.creditor != null) {
            return false;
        }
        trial.creditor = user.getUUID();
        trial.due = target.level().getGameTime() + 160;
        new TrialClock(target).addTicking(target);
        trial.stamina = stamina(target);
        trial.start = user.getEyePosition().add(0, -0.25, 0);
        VineEffects.coin((ServerLevel) target.level(), trial.start, target, 0);
        return true;
    }

    /** Whether only an unpaid coin, anybody's, keeps the user from sending the target another. */
    static boolean stillOwes(LivingEntity user, LivingEntity target) {
        return hostile(user, target) && target.hasData(TRIAL) && target.getData(TRIAL).creditor != null;
    }

    static boolean test(LivingEntity user, LivingEntity target) {
        if (!hostile(user, target)) {
            return false;
        }
        Tribute trial = target.getData(TRIAL);
        if (trial.examiner != null) {
            return false;
        }
        trial.examiner = user.getUUID();
        trial.until = target.level().getGameTime() + 40;
        new TrialClock(target).addTicking(target);
        // A phantom pickup has no stack that a hopper, an unrelated player or another trial could collect.
        Vec3 forward = Vec3.directionFromRotation(0, target.getYRot());
        trial.bait = target.position().add(forward.scale(target.getBbWidth() * 0.5 + 0.95)).add(0, 0.25, 0);
        VineEffects.lure((ServerLevel) target.level(), trial.bait);
        return true;
    }

    static int remaining(LivingEntity target) {
        if (!target.isAlive() || !target.hasData(TRIAL)) {
            return 0;
        }
        Tribute trial = target.getData(TRIAL);
        return trial.creditor == null ? 0 : (int) Math.max(0, trial.due - target.level().getGameTime());
    }

    private static float stamina(LivingEntity entity) {
        StandPower power = StandPower.get(entity);
        return power != null && power.hasPower() ? power.getStamina() : 0;
    }

    private static void beforeTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity living && !living.level().isClientSide()
                && living.hasData(TRIAL)) {
            living.getData(TRIAL).checkStamina(living);
        }
    }

    private void checkStamina(LivingEntity target) {
        if (creditor != null && target.level().getGameTime() < due) {
            float current = stamina(target);
            if (current < stamina) {
                creditor = null;
            }
            stamina = current;
        }
    }

    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity target) || !(target.level() instanceof ServerLevel level)) {
            return;
        }
        if (target.tickCount % 6 == 0 && SugarStand.active(target)) {
            VineEffects.ledger(level, target);
        }
        if (!target.hasData(TRIAL)) {
            return;
        }
        Tribute trial = target.getData(TRIAL);
        trial.update(level, target);
        if (trial.creditor == null && trial.examiner == null) {
            target.removeData(TRIAL);
        }
    }

    private void update(ServerLevel level, LivingEntity target) {
        long now = level.getGameTime();
        checkStamina(target);
        if (creditor != null) {
            if (!(level.getEntity(creditor) instanceof LivingEntity user) || !hostile(user, target)) {
                creditor = null;
            }
            else {
                // The coin hangs still and the term waits while a stop of time holds its user.
                if (StoppedTime.holds(user)) {
                    due = Math.max(due, now) + 1;
                }
                if (now >= due) {
                    creditor = null;
                    VineEffects.root(user, target, 12.0F, 60, false);
                }
                else {
                    VineEffects.coin(level, start, target, (int) (now - due + 160));
                }
            }
        }
        if (examiner != null) {
            LivingEntity user = level.getEntity(examiner) instanceof LivingEntity living ? living : null;
            if (StoppedTime.holds(user)) {
                until++;
            }
            if (now >= until || user == null || !hostile(user, target)) {
                examiner = null;
            }
            else if (target.getBoundingBox().inflate(0.35).contains(bait)) {
                springTrap(target);
            }
            else if (now % 3 == 0) {
                VineEffects.lure(level, bait);
            }
        }
    }

    private static void pay(LivingEntity actor) {
        if (remaining(actor) > 0) {
            actor.getData(TRIAL).creditor = null;
        }
    }

    private static void springTrap(LivingEntity actor) {
        if (!(actor.level() instanceof ServerLevel level) || !actor.hasData(TRIAL)) {
            return;
        }
        Tribute trial = actor.getData(TRIAL);
        UUID source = trial.examiner;
        if (source != null && level.getGameTime() < trial.until
                && level.getEntity(source) instanceof LivingEntity user && hostile(user, actor)
                && !StoppedTime.holds(user)) {
            trial.examiner = null;
            VineEffects.root(user, actor, 8.0F, 40, true);
        }
    }

    private static void attack(AttackEntityEvent event) {
        if (event.getTarget() instanceof LivingEntity) {
            springTrap(event.getEntity());
        }
    }

    private static void incoming(LivingIncomingDamageEvent event) {
        LivingEntity origin = CreatureBonds.attackOrigin(event.getSource());
        if (origin != null && origin != event.getEntity() && event.getSource().getDirectEntity() instanceof LivingEntity) {
            springTrap(origin);
        }
    }

    private static void damage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && event.getEntity().level() instanceof ServerLevel) {
            LivingEntity origin = CreatureBonds.attackOrigin(event.getSource());
            if (origin != null && origin != event.getEntity()) {
                pay(origin);
            }
        }
    }

    private static void shot(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && !event.loadedFromDisk()
                && event.getEntity() instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            if (owner instanceof StandEntity stand) {
                owner = stand.getUser();
            }
            if (owner instanceof LivingEntity actor) {
                pay(actor);
                springTrap(actor);
            }
        }
    }

    private static void consume(LivingEntityUseItemEvent.Finish event) {
        UseAnim animation = event.getItem().getUseAnimation();
        if (animation == UseAnim.EAT || animation == UseAnim.DRINK) {
            pay(event.getEntity());
        }
    }
}
