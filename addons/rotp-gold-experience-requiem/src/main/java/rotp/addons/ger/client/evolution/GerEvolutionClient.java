package rotp.addons.ger.client.evolution;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.client.ClientGlobals;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModParticles;
import rotp.core.init.power.ModStands;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Gold Experience's evolution on this client (DESIGN-ger-evo.md 5, 7.3): one view per evolving player, read from the
 * synced {@link GerPlayerState} each tick, and everything the views drive that is not drawn by a renderer: the beats'
 * particles and sounds, the shell bursting, the clip's state, and the preview the client command plays.
 */
public final class GerEvolutionClient {
    public static final String ANIMATION = "ger_evolution";
    static final net.minecraft.resources.ResourceLocation ANIMATION_SET = GoldExperienceRequiemAddon.id(ANIMATION);
    private static final int[] CHIME_TICKS = {56, 70, 82, 92, 100, 106, 110, 114, 117};
    private static final DustParticleOptions GOLD_DUST = new DustParticleOptions(new Vector3f(1.0F, 0.82F, 0.25F), 0.6F);
    private static final double SHARD_RANGE = 48.0D;
    private static final Int2ObjectMap<EvolutionView> VIEWS = new Int2ObjectOpenHashMap<>();

    private static int previewStandId = -1;
    @Nullable private static EquipmentSlot previewSlot;
    private static ItemStack previewSaved = ItemStack.EMPTY;

    private GerEvolutionClient() {}

    @Nullable
    static EvolutionView view(int userId) {
        return VIEWS.get(userId);
    }

    static Collection<EvolutionView> views() {
        return VIEWS.values();
    }

    /** Whether this player's evolution is running here (its field is drawn without a summoned Stand). */
    public static boolean evolving(@Nullable Player player) {
        EvolutionView view = player != null ? VIEWS.get(player.getId()) : null;
        return view != null && !view.ended();
    }

    // ---- the clip on Gold Experience (AddonStandAnimations) ----

    /**
     * The stab clip, on the user's own GE out now and not being recalled (a preview: only the GE it started on), until
     * the burst; null on an interruption, a recall, a replacement or once the shell has burst.
     */
    @Nullable
    static StandAnimationState animation(StandEntity stand, float partialTick) {
        if (stand.getType() != ModEntityTypes.GOLD_EXPERIENCE_STAND.get()
                || !(stand.getUser() instanceof Player user)) {
            return null;
        }
        EvolutionView view = VIEWS.get(user.getId());
        if (view == null || !view.drives(stand.getId(), usersCurrentStand(user, stand))) {
            return null;
        }
        return new StandAnimationState(ANIMATION_SET, ANIMATION, view.clipTime(partialTick));
    }

    /**
     * After the shell burst, Gold Experience is not drawn until the server takes it away (a preview: its own GE, until
     * the preview ends).
     */
    static boolean hidden(StandEntity stand) {
        if (stand.getType() != ModEntityTypes.GOLD_EXPERIENCE_STAND.get()
                || !(stand.getUser() instanceof Player user)) {
            return false;
        }
        EvolutionView view = VIEWS.get(user.getId());
        return view != null && !view.ended() && view.shattered
                && (!view.preview || stand.getId() == view.boundStandId);
    }

    /** The user's Stand out now, not on its way back: an outgoing or replaced GE is not the evolving one. */
    static boolean usersCurrentStand(LivingEntity user, StandEntity stand) {
        StandPower power = StandPower.get(user);
        if (power == null || power.getSummonedStandEntity() != stand || stand.isRemoved() || stand.isBeingRetracted()) {
            return false;
        }
        EntityActionInstance action = stand.getCurStandAction();
        return action == null || action.ability != ModSpecialActions.STAND_UNSUMMON.get();
    }

    // ---- the clock ----

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            reset();
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            readState(player);
        }
        Iterator<EvolutionView> iterator = VIEWS.values().iterator();
        while (iterator.hasNext()) {
            EvolutionView view = iterator.next();
            Entity entity = level.getEntity(view.userId);
            if (!(entity instanceof LivingEntity user) || user.isRemoved()) {
                if (view.preview) {
                    restorePreviewArrow(level);
                }
                iterator.remove();
                continue;
            }
            if (view.preview && !previewStandStays(level, user, view)) {
                // the preview's GE was recalled or replaced: the preview ends with it
                restorePreviewArrow(level);
                iterator.remove();
                continue;
            }
            boolean wasEnded = view.ended();
            if (!view.advance(TimeStopState.shouldFreezeClientEntity(user))) {
                if (view.preview) {
                    restorePreviewArrow(level);
                }
                iterator.remove();
                continue;
            }
            if (!view.ended()) {
                beats(level, view, user);
                if (view.preview) {
                    previewArrow(level, user, view);
                }
            }
            else if (!wasEnded && view.outcome() == Outcome.COMPLETED && seesDetached(user)) {
                ring(level, user.position());
            }
        }
        GerEvolutionShards.tick(level, shardsPaused());
    }

    private static void readState(AbstractClientPlayer player) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        if (state == null) {
            return;
        }
        int id = player.getId();
        EvolutionView view = VIEWS.get(id);
        if (state.isEvolving()) {
            int sequence = state.evolutionSequence();
            if (view == null || view.preview || view.sequence != sequence) {
                if (view != null && view.preview) {
                    restorePreviewArrow(player.clientLevel);
                }
                VIEWS.put(id, new EvolutionView(id, sequence, state.evolutionElapsed(), false, 1.0F));
            }
            else if (!view.ended()) {
                view.sync(state.evolutionElapsed());
            }
        }
        else if (view != null && !view.preview && !view.ended()) {
            Outcome outcome = state.evolutionOutcome();
            view.end(outcome != null ? outcome : Outcome.NONE);
        }
    }

    // ---- the beats ----

    private static void beats(ClientLevel level, EvolutionView view, LivingEntity user) {
        boolean see = seesDetached(user);
        boolean hear = hearsDetached(user);
        RandomSource random = level.random;
        float t = view.time();
        Vec3 wound = wound(view, user);
        if (view.crossed(GerEvolutionTimeline.IMPACT) && see) {
            burst(level, wound, ModParticles.HAMON_SPARK_YELLOW.get(), 14, 0.25D);
            burst(level, wound, ParticleTypes.END_ROD, 6, 0.18D);
        }
        if (view.crossed(GerEvolutionTimeline.ABSORB) && see) {
            burst(level, wound, ParticleTypes.END_ROD, 8, 0.05D);
        }
        if (see && !view.frozen() && t >= GerEvolutionTimeline.IMPACT && t < GerEvolutionTimeline.SHATTER) {
            int count = t < GerEvolutionTimeline.CRACKS ? 1 : 2;
            float reachBefore = EvolutionCracks.reach(view.prevTime());
            float reachNow = EvolutionCracks.reach(t);
            for (int i = 0; i < count; i++) {
                Vec3 from = wound;
                if (t >= GerEvolutionTimeline.CRACKS) {
                    Vec3 point = newCrackPoint(view, reachBefore, reachNow, random);
                    if (point != null) {
                        from = point;
                    }
                }
                ParticleOptions type = random.nextBoolean() ? ModParticles.HAMON_SPARK_YELLOW.get() : GOLD_DUST;
                level.addParticle(type, from.x, from.y, from.z, (random.nextDouble() - 0.5D) * 0.02D,
                        0.02D + random.nextDouble() * 0.03D, (random.nextDouble() - 0.5D) * 0.02D);
            }
        }
        if (hear) {
            for (int i = 0; i < CHIME_TICKS.length; i++) {
                if (view.crossed(CHIME_TICKS[i])) {
                    sound(level, wound, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.8F + i * 0.1F);
                }
            }
        }
        if (!view.shattered && shatterDue(level, view, t)) {
            shatter(level, view, user, wound, see, hear, t);
        }
        if (view.crossed(GerEvolutionTimeline.FLASH) && hear) {
            sound(level, wound, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 1.6F);
        }
        if (see && !view.frozen() && t >= GerEvolutionTimeline.EFFECTS) {
            double angle = random.nextDouble() * Math.PI * 2.0D;
            double radius = random.nextDouble() * 1.2D;
            level.addParticle(GOLD_DUST, user.getX() + Math.cos(angle) * radius,
                    user.getY() + random.nextDouble() * 2.0D, user.getZ() + Math.sin(angle) * radius, 0.0D, 0.03D,
                    0.0D);
        }
    }

    // the clock reached the shatter, or Gold Experience's entity went away close to it (the server removed it)
    private static boolean shatterDue(ClientLevel level, EvolutionView view, float t) {
        if (t >= GerEvolutionTimeline.SHATTER) {
            // a preview from a later tick waits a few frames for the shell to be captured first
            return !view.preview || view.shell != null || ++view.ticksSinceShatterDue > 3;
        }
        if (t >= GerEvolutionTimeline.SHATTER - 8 && view.standId >= 0) {
            Entity stand = level.getEntity(view.standId);
            return stand == null || stand.isRemoved();
        }
        return false;
    }

    private static void shatter(ClientLevel level, EvolutionView view, LivingEntity user, Vec3 wound, boolean see,
            boolean hear, float t) {
        view.shattered = true;
        ShellSnapshot shell = view.shell;
        view.shell = null;
        if (see) {
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            if (shell != null && camera.distanceTo(wound) <= SHARD_RANGE) {
                GerEvolutionShards.burst(shell, wound, level.random,
                        Mth.clamp((int) (t - GerEvolutionTimeline.SHATTER), 0, 20));
            }
            burst(level, wound, ModParticles.HAMON_SPARK_YELLOW.get(), 40, 0.35D);
            burst(level, wound, ParticleTypes.END_ROD, 20, 0.25D);
            level.addParticle(ParticleTypes.FLASH, wound.x, wound.y, wound.z, 0.0D, 0.0D, 0.0D);
        }
        if (hear) {
            sound(level, wound, SoundEvents.GLASS_BREAK, 1.2F, 0.8F);
            sound(level, wound, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2F, 0.7F);
        }
    }

    private static boolean shardsPaused() {
        for (EvolutionView view : VIEWS.values()) {
            if (view.preview && view.frozen()) {
                return true;
            }
        }
        return false;
    }

    // ---- positions ----

    /** The wound as the last frame drew it, or where it would be: 3.2 blocks before the user, at chest height. */
    static Vec3 wound(EvolutionView view, LivingEntity user) {
        if (view.woundWorld != null) {
            return view.woundWorld;
        }
        Vec3 forward = Vec3.directionFromRotation(0.0F, user.getYHeadRot());
        return user.position().add(forward.scale(GerEvolutionTimeline.STAND_FRONT_DISTANCE)).add(0.0D, 1.3D, 0.0D);
    }

    @Nullable
    private static Vec3 newCrackPoint(EvolutionView view, float reachBefore, float reachNow, RandomSource random) {
        if (view.cameraAtCapture == null || view.bonePoses.isEmpty()) {
            return null;
        }
        List<EvolutionCracks.Point> fresh = new ArrayList<>();
        List<EvolutionCracks.Point> born = new ArrayList<>();
        for (EvolutionCracks.Point point : EvolutionCracks.points()) {
            if (point.birth() <= reachNow) {
                born.add(point);
                if (point.birth() > reachBefore) {
                    fresh.add(point);
                }
            }
        }
        List<EvolutionCracks.Point> from = fresh.isEmpty() ? born : fresh;
        if (from.isEmpty()) {
            return null;
        }
        EvolutionCracks.Point point = from.get(random.nextInt(from.size()));
        Matrix4f pose = view.bonePoses.get(point.bone());
        if (pose == null) {
            return null;
        }
        Vector3f p = pose.transformPosition(point.x() / 16.0F, point.y() / 16.0F, point.z() / 16.0F, new Vector3f());
        return view.cameraAtCapture.add(p.x(), p.y(), p.z());
    }

    // ---- particles and sounds ----

    private static void burst(ClientLevel level, Vec3 at, ParticleOptions type, int count, double speed) {
        RandomSource random = level.random;
        for (int i = 0; i < count; i++) {
            Vec3 direction = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
            direction = direction.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 1.0D, 0.0D) : direction.normalize();
            double s = speed * (0.4D + random.nextDouble() * 0.6D);
            level.addParticle(type, at.x, at.y, at.z, direction.x * s, direction.y * s, direction.z * s);
        }
    }

    static void goldSpark(ClientLevel level, Vec3 at, double speed) {
        RandomSource random = level.random;
        level.addParticle(ModParticles.HAMON_SPARK_YELLOW.get(), at.x, at.y, at.z,
                (random.nextDouble() - 0.5D) * speed, random.nextDouble() * speed, (random.nextDouble() - 0.5D) * speed);
    }

    private static void ring(ClientLevel level, Vec3 feet) {
        for (int i = 0; i < 16; i++) {
            double angle = Math.PI * 2.0D * i / 16;
            level.addParticle(ModParticles.HAMON_SPARK_YELLOW.get(), feet.x + Math.cos(angle) * 0.8D, feet.y + 0.1D,
                    feet.z + Math.sin(angle) * 0.8D, Math.cos(angle) * 0.08D, 0.02D, Math.sin(angle) * 0.08D);
        }
    }

    private static void sound(ClientLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    // ---- visibility (DESIGN 5.9) ----

    static boolean seesDetached(LivingEntity user) {
        return user == Minecraft.getInstance().player || ClientGlobals.canSeeStands;
    }

    static boolean hearsDetached(LivingEntity user) {
        return user == Minecraft.getInstance().player || ClientGlobals.canHearStands;
    }

    // ---- the preview (client command) ----

    /** Plays the presentation on the local player's summoned Gold Experience; null when started, else the reason. */
    @Nullable
    public static String startPreview(int fromTick, float speed) {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return "no level";
        }
        EvolutionView current = VIEWS.get(player.getId());
        if (current != null && !current.preview && !current.ended()) {
            return "your evolution is running";
        }
        StandPower power = StandPower.get(player);
        if (power == null || !power.hasPower() || power.getPowerType() != ModStands.GOLD_EXPERIENCE.get()
                || !power.isSummoned() || !(power.getSummonedStandEntity() instanceof StandEntity stand)
                || !usersCurrentStand(player, stand)) {
            return "summon Gold Experience first";
        }
        restorePreviewArrow(minecraft.level);
        GerEvolutionShards.clear();
        EvolutionView view = new EvolutionView(player.getId(), -1, Mth.clamp(fromTick, 0,
                GerEvolutionTimeline.TOTAL - 1), true, Math.max(0.0F, speed));
        view.boundStandId = stand.getId();
        VIEWS.put(player.getId(), view);
        return null;
    }

    private static boolean previewStandStays(ClientLevel level, LivingEntity user, EvolutionView view) {
        return level.getEntity(view.boundStandId) instanceof StandEntity stand && usersCurrentStand(user, stand);
    }

    public static boolean stopPreview() {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        EvolutionView view = player != null ? VIEWS.get(player.getId()) : null;
        if (view == null || !view.preview) {
            return false;
        }
        VIEWS.remove(player.getId());
        if (minecraft.level != null) {
            restorePreviewArrow(minecraft.level);
        }
        GerEvolutionShards.clear();
        return true;
    }

    // the server puts the real arrow in Gold Experience's hand; the preview lends this client's copy of the entity one
    private static void previewArrow(ClientLevel level, LivingEntity user, EvolutionView view) {
        StandEntity stand = level.getEntity(view.boundStandId) instanceof StandEntity entity ? entity : null;
        boolean holding = view.time() < GerEvolutionTimeline.ABSORB && !view.shattered;
        if (stand == null || !holding) {
            restorePreviewArrow(level);
            return;
        }
        if (previewStandId == stand.getId()) {
            return;
        }
        restorePreviewArrow(level);
        EquipmentSlot slot = stand.getMainArm() == HumanoidArm.RIGHT ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        previewSaved = stand.getItemBySlot(slot).copy();
        previewSlot = slot;
        previewStandId = stand.getId();
        stand.setItemSlot(slot, new ItemStack(ModItems.STAND_ARROW_BEETLE.get()));
    }

    private static void restorePreviewArrow(@Nullable ClientLevel level) {
        if (previewStandId >= 0 && previewSlot != null && level != null
                && level.getEntity(previewStandId) instanceof StandEntity stand) {
            stand.setItemSlot(previewSlot, previewSaved);
        }
        previewStandId = -1;
        previewSlot = null;
        previewSaved = ItemStack.EMPTY;
    }

    public static void reset() {
        restorePreviewArrow(Minecraft.getInstance().level);
        VIEWS.clear();
        GerEvolutionShards.clear();
    }
}
