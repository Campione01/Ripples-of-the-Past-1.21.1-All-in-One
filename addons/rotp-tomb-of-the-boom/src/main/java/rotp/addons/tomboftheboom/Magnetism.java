package rotp.addons.tomboftheboom;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.addons.tomboftheboom.SandLinks.Link;

/** Each caster owns their field. Transient references end with the entity's lifetime. */
public final class Magnetism {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TombOfTheBoomAddon.MOD_ID);
    private static final Supplier<AttachmentType<Magnetism>> FIELD = TYPES.register("field",
            () -> AttachmentType.builder(Magnetism::new).build());
    private static final Supplier<AttachmentType<CompoundTag>> VIEW = TYPES.register("magnetic_targets",
            () -> AttachmentType.builder(() -> new CompoundTag())
                    .sync((holder, player) -> holder == player, ByteBufCodecs.COMPOUND_TAG).build());
    private static final Supplier<AttachmentType<Boolean>> CURVE = TYPES.register("projectile_magnets",
            () -> AttachmentType.builder(() -> true).serialize(com.mojang.serialization.Codec.BOOL)
                    .copyOnDeath().sync((holder, player) -> holder == player, ByteBufCodecs.BOOL).build());
    private static final Supplier<AttachmentType<Boolean>> SHARE = TYPES.register("projectile_share_magnetism",
            () -> AttachmentType.builder(() -> false).serialize(com.mojang.serialization.Codec.BOOL).build());

    // A pre-existing dry cast can outlast the stain. Blood by itself never creates a permanent dry field.
    private record Mark(long dryUntil, int tier) {
        double range() { return TombConfig.tier(tier).range().get(); }

        double falloff(LivingEntity user, LivingEntity target) {
            return StandStatFormulas.rangeStrengthFactor(TombCombat.range(user, TombConfig.tier(tier).effective().get()),
                    TombCombat.range(user, range()), user.distanceTo(target));
        }
    }

    private final Map<LivingEntity, Mark> marks = new LinkedHashMap<>();
    private final Map<LivingEntity, IronSandCoating> sand = new LinkedHashMap<>();
    private final List<Link> links = new ArrayList<>();
    private LivingEntity selected;
    private boolean dirty;

    private Magnetism() {}

    static void register(IEventBus bus) {
        MagneticMetal.register(bus);
        TYPES.register(bus);
        bus.addListener(LinkSandPayload::register);
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener(Magnetism::tick);
        game.addListener(Magnetism::launch);
        // Last and only for impacts that stand, so a protection that cancels the hit also prevents the mark.
        game.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, ProjectileImpactEvent.class, Magnetism::impact);
        game.addListener(Magnetism::leave);
        game.addListener(Magnetism::endHarm);
    }

    /** The user's magnets as their own client knows them: from 0 up, "markN" is the magnet's UUID and "tierN" its blood stacks. */
    public static CompoundTag snapshot(LivingEntity user) {
        return user.getData(VIEW).copy();
    }

    public static boolean curvesShots(LivingEntity user) { return user.getData(CURVE); }
    public static void toggleShots(LivingEntity user) { user.setData(CURVE, !curvesShots(user)); }

    private void publish(LivingEntity user) {
        CompoundTag view = new CompoundTag();
        int index = 0;
        for (var entry : marks.entrySet()) {
            view.putUUID("mark" + index, entry.getKey().getUUID());
            view.putInt("tier" + index, entry.getValue().tier);
            index++;
        }
        user.setData(VIEW, view);
        dirty = false;
    }

    private static boolean active(LivingEntity user, LivingEntity target, double range) {
        return target.isAlive() && target.level() == user.level()
                && target.distanceToSqr(user) <= Mth.square(TombCombat.range(user, range));
    }

    static LivingEntity drawTarget(LivingEntity user, TombStandEntity stand) {
        LivingEntity nearest = null;
        LivingEntity looker = ActionTargetRange.standLooker(stand, user);
        double reach = stand.getMaxRangeForMovement(user);
        double best = reach * reach;
        for (LivingEntity target : user.getData(FIELD).marks.keySet()) {
            double distance = target.distanceToSqr(user);
            if (distance <= best && target.level() == user.level() && stand.canAttackEntity(target)
                    && !TombCombat.protectedFromMob(user, target) && looker.hasLineOfSight(target)
                    && looker.getLookAngle().dot(target.getEyePosition().subtract(looker.getEyePosition()).normalize())
                            >= Math.cos(Math.toRadians(45))) {
                nearest = target;
                best = distance;
            }
        }
        return nearest;
    }

    public static boolean isMarked(LivingEntity user, LivingEntity target) {
        return user.hasData(FIELD) && user.getData(FIELD).marks.containsKey(target);
    }

    static double maxAimRange() {
        double distance = TombConfig.magnetRange();
        for (int i = 1; i <= 3; i++) distance = Math.max(distance, TombConfig.tier(i).range().get());
        return distance;
    }

    public static boolean mark(LivingEntity user, LivingEntity target) {
        return add(user, target, Long.MAX_VALUE, false);
    }

    static boolean castMark(LivingEntity user, LivingEntity target) {
        // A free reactivation expires with the stain. A deliberate cast still has to pass immunity.
        return add(user, target, Blood.tier(user, target) > 0 ? 0L : Long.MAX_VALUE, false);
    }

    public static void bloodMark(LivingEntity user, LivingEntity target) {
        add(user, target, 0L, true);
    }

    public static void touch(LivingEntity user, LivingEntity target) {
        // Zero turns claw marks off; an instantly expiring mark would still evict a held one.
        if (TombConfig.TOUCH_TICKS.get() <= 0) return;
        add(user, target, user.level().getGameTime() + TombConfig.TOUCH_TICKS.get(), false);
    }

    private static boolean add(LivingEntity user, LivingEntity target, long dryUntil, boolean fromSplash) {
        if (!(user.level() instanceof ServerLevel level) || user == target || TombCombat.protectedFromMob(user, target)) return false;
        int tier = Blood.tier(user, target);
        if (!active(user, target, TombConfig.tier(tier).range().get())) return false;
        // Staining already committed the core immunity decision for this target.
        if (!fromSplash && PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.STATE)) return false;
        Magnetism field = user.getData(FIELD);
        Mark previous = field.marks.remove(target);
        if (previous != null) dryUntil = Math.max(dryUntil, previous.dryUntil);
        while (field.marks.size() >= TombConfig.maxMarks()) {
            LivingEntity oldest = field.marks.entrySet().stream().filter(e -> e.getValue().tier == 0)
                    .map(Map.Entry::getKey).findFirst().orElseGet(() -> field.marks.keySet().iterator().next());
            field.marks.remove(oldest);
        }
        field.marks.put(target, new Mark(dryUntil, tier));
        field.dirty = true;
        if (previous == null || previous.tier != tier) {
            level.playSound(null, target.blockPosition(), tier == 0 ? SoundEvents.BEACON_AMBIENT
                    : tier == 3 ? SoundEvents.ANVIL_LAND : SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.36F, 0.8F + tier * 0.22F);
        }
        return true;
    }

    public static boolean cancelMarks(LivingEntity user, LivingEntity target) {
        Magnetism field = user.getData(FIELD);
        boolean removed = field.marks.keySet().removeIf(e -> target == null || target == e);
        field.dirty |= removed;
        return removed;
    }

    public static boolean select(LivingEntity user, LivingEntity target) {
        Magnetism field = user.getData(FIELD);
        LivingEntity previous = field.selected;
        field.selected = target;
        if (previous == null || previous == target || !active(user, previous, ChainConfig.range())) return false;
        return field.link(user, previous, target, false);
    }

    /** Whether the user's next binding would tie its target to {@code target}. */
    public static boolean isChosen(LivingEntity user, LivingEntity target) {
        return user.hasData(FIELD) && user.getData(FIELD).selected == target;
    }

    public static void lash(LivingEntity user, LivingEntity victim, TombStandEntity stand) {
        user.getData(FIELD).link(user, victim, stand, true);
    }

    private boolean link(LivingEntity user, LivingEntity a, LivingEntity b, boolean chase) {
        if (TombCombat.protectedFromMob(user, a) || (!(b instanceof TombStandEntity) && TombCombat.protectedFromMob(user, b))
                || links.stream().anyMatch(link -> link.has(a) && link.has(b))
                // The tether drops ends farther apart than this on its first tick; never accept and charge for one.
                || rotp.core.util.functions.MathUtil.getAABBDistance(a.getBoundingBox(), b.getBoundingBox())
                        > TombCombat.range(user, ChainConfig.effectiveRange.getAsDouble())
                || PowerEffectImmunity.isImmune(a, user, PowerEffectImmunity.Kind.CONTROL)
                || PowerEffectImmunity.isImmune(b, user, PowerEffectImmunity.Kind.CONTROL)) return false;
        links.add(SandLinks.pair(a, b, chase));
        return true;
    }

    public static boolean pin(LivingEntity user, LivingEntity victim) {
        if (!active(user, victim, ChainConfig.range()) || TombCombat.protectedFromMob(user, victim)
                || PowerEffectImmunity.isImmune(victim, user, PowerEffectImmunity.Kind.CONTROL)) return false;
        Link anchor = SandLinks.pin(victim);
        double range = TombCombat.range(user, ChainConfig.range());
        // The tether drops a ground point out of the user's reach on its first tick.
        if (anchor == null || user.distanceToSqr(anchor.anchor()) > range * range) return false;
        Magnetism field = user.getData(FIELD);
        field.selected = null;
        field.links.removeIf(link -> link.anchor() != null && link.first() == victim);
        field.links.add(anchor);
        return true;
    }

    public static boolean bound(LivingEntity user, LivingEntity target) {
        return user.hasData(FIELD) && user.getData(FIELD).links.stream().anyMatch(link -> link.has(target));
    }

    public static boolean unbind(LivingEntity user, LivingEntity target) {
        Magnetism field = user.getData(FIELD);
        if (target == null || field.selected == target) field.selected = null;
        return field.links.removeIf(link -> target == null || link.has(target));
    }

    public static boolean coat(LivingEntity user, LivingEntity target) {
        Magnetism field = user.getData(FIELD);
        if (TombCombat.protectedFromMob(user, target) || !active(user, target, TombConfig.coatingRange())
                || field.sand.size() >= TombConfig.COATING_LIMIT.get() || field.sand.containsKey(target)
                || PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.CONTROL)) return false;
        field.sand.put(target, new IronSandCoating(user.getUUID()));
        return true;
    }

    public static boolean clean(LivingEntity user, LivingEntity target) {
        return user.getData(FIELD).sand.entrySet().removeIf(entry -> {
            if (target != null && entry.getKey() != target) return false;
            entry.getValue().remove(entry.getKey());
            return true;
        });
    }

    static void onRecall(LivingEntity user, TombStandEntity stand) {
        if (user.hasData(FIELD)) {
            Magnetism field = user.getData(FIELD);
            field.selected = null;
            field.links.removeIf(link -> link.has(stand));
        }
    }

    private static void endHarm(StandNullificationEvent.Others event) {
        if (!event.sparesHelp()) return;
        LivingEntity target = event.getTarget();
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (entity instanceof LivingEntity user && user.hasData(FIELD) && !event.isCastersOwn(user)) {
                cancelMarks(user, target);
                unbind(user, target);
                clean(user, target);
            }
        }
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity user && !event.getLevel().isClientSide() && user.hasData(FIELD)) {
            clear(user);
        }
    }

    private static void clear(LivingEntity user) {
        clean(user, null);
        user.removeData(FIELD);
        user.removeData(VIEW);
    }

    private static void impact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (!shot.level().isClientSide() && shot.hasData(SHARE) && shot.getData(SHARE)
                && shot.getOwner() instanceof LivingEntity shooter
                && event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity victim) {
            LivingEntity user = StandUtil.getStandUser(shooter);
            if (TombOfTheBoomAddon.hasStand(user)) mark(user, StandUtil.getStandUser(victim));
        }
    }

    static boolean biological(Projectile shot) {
        ResourceLocation type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(shot.getType());
        return type.getNamespace().equals("rotp_t") && type.getPath().startsWith("nail");
    }

    private static void launch(EntityJoinLevelEvent event) {
        // A reloaded shot keeps the decision saved at launch instead of rereading its owner's current skills.
        if (!event.getLevel().isClientSide() && !event.loadedFromDisk() && event.getEntity() instanceof Projectile shot
                && !(shot instanceof SandProjectile) && shot.getOwner() instanceof LivingEntity shooter) {
            LivingEntity owner = StandUtil.getStandUser(shooter);
            if (TombOfTheBoomAddon.hasStand(owner) && learned(owner, "projectile_share_magnetism")
                    && Iron.metal(shot)) shot.setData(SHARE, true);
        }
    }

    private static void tick(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) return;
        if (!(entity instanceof LivingEntity user) || !user.hasData(FIELD)) return;
        if (!user.isAlive() || !TombOfTheBoomAddon.hasStand(user)) {
            clear(user);
            return;
        }
        user.getData(FIELD).advance(level, user, StandPower.get(user));
    }

    static boolean learned(LivingEntity user, String skill) {
        var data = StandPower.get(user).getCurTypeData();
        return data != null && data.isSkillUnlocked(skill);
    }

    private void advance(ServerLevel level, LivingEntity user, StandPower power) {
        long now = level.getGameTime();
        if (selected != null && !active(user, selected, ChainConfig.range())) selected = null;
        List<LivingEntity> targets = new ArrayList<>();
        for (var it = marks.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            LivingEntity target = entry.getKey();
            Mark mark = entry.getValue();
            int tier = Blood.tier(user, target);
            if (tier != mark.tier) {
                mark = new Mark(mark.dryUntil, tier);
                entry.setValue(mark);
                dirty = true;
            }
            if (!target.isAlive() || target.level() != level || TombCombat.protectedFromMob(user, target)
                    || tier == 0 && (mark.dryUntil <= now || !active(user, target, mark.range()))) {
                it.remove();
                dirty = true;
            } else if (active(user, target, mark.range())) {
                targets.add(target);
            }
        }
        for (int i = 0; i < targets.size(); i++) {
            LivingEntity target = targets.get(i);
            Mark mark = marks.get(target);
            if (mark == null) continue;
            double factor = mark.falloff(user, target);
            MagneticMetal.attract(level, user, target, mark.tier, factor);
            for (int n = i + 1; n < targets.size(); n++) {
                LivingEntity other = targets.get(n);
                Mark second = marks.get(other);
                if (second == null || target.distanceTo(other)
                        > TombCombat.range(user, Math.max(mark.range(), second.range()))) continue;
                double scale = Math.min(factor, second.falloff(user, other));
                // A pair with either end activated by blood never charges upkeep. A dry pair pulls only when paid.
                if (mark.tier == 0 && second.tier == 0
                        && !power.consumeStamina(TombConfig.PAIR_COST.get().floatValue(), true)) continue;
                MagneticMetal.pullPair(user, target, other, mark.tier, second.tier, scale);
                power.addExp(TombConfig.PAIR_XP.get().floatValue());
            }
            if (now % 3 == 0) filings(level, target, mark.tier);
        }
        sand.entrySet().removeIf(e -> {
            LivingEntity target = e.getKey();
            // The coat holds only while the user can pay for it; exhausted stamina lets it fall away.
            if (!active(user, target, TombConfig.coatingRange()) || TombCombat.protectedFromMob(user, target)
                    || !power.consumeStamina(TombConfig.COATING_COST.get().floatValue(), true)) {
                e.getValue().remove(target);
                return true;
            }
            e.getValue().tick(level, user, target);
            return false;
        });
        links.removeIf(link -> !SandLinks.tether(level, user, link, power));
        StandEntity stand = power.getSummonedStandEntity();
        if (now % 3 == 0 && selected != null && stand != null && user instanceof ServerPlayer player
                && links.stream().noneMatch(link -> link.has(selected))) {
            SandLinks.drawHeld(player, stand, selected);
        }
        if (dirty) publish(user);
    }

    private static void filings(ServerLevel level, LivingEntity target, int tier) {
        Vec3 center = target.getBoundingBox().getCenter();
        double phase = level.getGameTime() * 0.15 + target.getId();
        double radius = target.getBbWidth() * 0.7 + 0.15;
        // Uneven handfuls of iron follow the field. Higher tiers carry more iron up the body.
        for (int i = 0; i < 5 + tier * 2; i++) {
            double angle = phase + i * 2.4;
            double reach = radius * (1 + 0.11 * Math.sin(phase + i * 1.7));
            double height = target.getBbHeight() * (0.09 + 0.06 * tier) * Math.sin(angle * 1.5 + phase);
            Vec3 p = center.add(Math.sin(angle) * reach, height, Math.cos(angle) * reach);
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), p.x, p.y, p.z, 1, 0.035, 0.025, 0.035, 0.008);
            if (i < tier) {
                level.sendParticles(TombOfTheBoomAddon.BLOOD_FLECK.get(), p.x, p.y + 0.08, p.z,
                        tier == 3 ? 2 : 1, 0.04, 0.05, 0.04, 0.01);
            }
        }
    }
}
