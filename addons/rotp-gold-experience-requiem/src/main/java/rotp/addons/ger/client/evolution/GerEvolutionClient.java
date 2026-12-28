package rotp.addons.ger.client.evolution;

import java.util.Collection;
import java.util.Iterator;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.evolution.GerEvolutionRise.Rise;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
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
    /** Requiem's own clip: its start is the tick at which the shell breaks, and it goes on past the evolution's end. */
    static final String EMERGE = ANIMATION + "_emerge";
    static final net.minecraft.resources.ResourceLocation ANIMATION_SET = GoldExperienceRequiemAddon.id(ANIMATION);
    static final String USER_ANIMATION = ANIMATION + "_user";
    static final net.minecraft.resources.ResourceLocation USER_ANIMATION_SET = GoldExperienceRequiemAddon.id(USER_ANIMATION);
    /** The tick of the evolution at which the user's clip has its start. */
    private static final int USER_CLIP_FROM = 200;
    /** Until then they may walk, and the clip leaves them alone. */
    private static final int USER_GATHERS_FROM = GerEvolutionTimeline.RISE - 5;
    private static final float BODY_TURNS_PER_TICK = 0.35F;
    private static final float NECK_DEGREES = 80.0F;
    private static final int[] CHIME_TICKS = {56, 70, 82, 92, 100, 106, 110, 114, 117};
    private static final int AURA_COLOR = 0xFFD040;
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

    // ---- the clip on Gold Experience (AddonStandAnimations) ----

    static boolean isGoldExperience(StandEntity stand) {
        return ModStands.GOLD_EXPERIENCE.getId().equals(stand.getStandType());
    }

    /**
     * The stab clip, on the user's own GE out now and not being recalled (a preview: only the GE it started on), until
     * the burst; null on an interruption, a recall, a replacement or once the shell has burst. And Requiem's own clip on
     * her who has just been summoned out of it, until she is at her usual place or has an order.
     */
    @Nullable
    static StandAnimationState animation(StandEntity stand, float partialTick) {
        if (stand instanceof GerStandEntity requiem) {
            float risen = requiem.risenTime(partialTick);
            if (risen >= 0.0F) {
                return new StandAnimationState(ANIMATION_SET, EMERGE,
                        GerEvolutionTimeline.TOTAL - GerEvolutionTimeline.SHATTER + risen);
            }
            EvolutionView repeated = requiem.isComingIn() && requiem.getUser() != null ? VIEWS.get(requiem.getUser().getId()) : null;
            float turns = repeated != null ? repeated.turnsAwayTime(partialTick) : -1.0F;
            return turns >= 0.0F ? new StandAnimationState(ANIMATION_SET, EMERGE, turns) : null;
        }
        if (!isGoldExperience(stand) || !(stand.getUser() instanceof Player user)) {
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
        if (!isGoldExperience(stand) || !(stand.getUser() instanceof Player user)) {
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

    /**
     * Asks the core's aura for every Gold Experience whose wound is open, and for what {@link EvolutionPicture} will need.
     * Each frame before the entities are drawn, where the answers ask for theirs: the Stand's aura layer comes before any
     * layer of an add-on.
     */
    public static void beforeEntities(float partialTick) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        EvolutionPicture.ask(level);
        for (EvolutionView view : VIEWS.values()) {
            float t = view.time(partialTick);
            LivingEntity user = view.userIn(level);
            if (t < GerEvolutionTimeline.IMPACT || t >= GerEvolutionTimeline.SHATTER
                    || view.aura(partialTick) <= 0.0F || user == null) {
                continue;
            }
            StandPower power = StandPower.get(user);
            if (power != null && power.getSummonedStandEntity() instanceof StandEntity stand && isGoldExperience(stand)
                    && view.drives(stand.getId(), usersCurrentStand(user, stand))) {
                StandAuraFx.renderAura(stand, AURA_COLOR);
            }
        }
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
            LivingEntity user = view.userIn(level);
            if (user == null || user.isRemoved()) {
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
            holdBody(view, user);
        }
    }

    // ---- the user in the air ----

    /**
     * While the user is up their body keeps the turn they were taken up with, as Requiem's place beside them goes by it; the
     * look stays theirs, and their head follows it as far as a neck does.
     */
    private static void holdBody(EvolutionView view, LivingEntity user) {
        Rise rise = !view.ended() && user instanceof Player player ? GoldExperienceRequiemAddon.playerState(player).rise() : null;
        view.risen |= rise != null || view.preview && view.time() >= GerEvolutionTimeline.RISE;
        if (rise == null || view.frozen()) {
            return;
        }
        user.yBodyRot = user.yBodyRotO + Mth.wrapDegrees(rise.yaw() - user.yBodyRotO) * BODY_TURNS_PER_TICK;
        user.yHeadRot = user.yBodyRot + Mth.clamp(Mth.wrapDegrees(user.yHeadRot - user.yBodyRot), -NECK_DEGREES, NECK_DEGREES);
    }

    /** The user's own clip, for others and for their own third person: from just before they are taken up until they land. */
    @Nullable
    static PlayerAnimationState userAnimation(Player user, float partialTick) {
        EvolutionView view = VIEWS.get(user.getId());
        float after = view != null ? view.after(partialTick) : -1.0F;
        if (view == null || view.repeat || view.ended() && (!view.risen || after < 0.0F || user.onGround())) {
            return null;
        }
        // they gather themselves for it in the last ticks on the ground, before the server's word comes
        if (!view.risen && (view.time(partialTick) < USER_GATHERS_FROM || view.time(partialTick) > GerEvolutionTimeline.RISE + 3
                || user.isPassenger())) {
            return null;
        }
        float ticks = (after >= 0.0F ? GerEvolutionTimeline.TOTAL + after : view.time(partialTick)) - USER_CLIP_FROM;
        AnimationSet clips = AnimationLoader.getInstance().getAnimSet(USER_ANIMATION_SET);
        RotpAnimDefinition clip = clips != null ? clips.getNamedAnim(new ActionAnimIdentifier(USER_ANIMATION, 0, false)) : null;
        return clip != null && ticks >= 0.0F && ticks <= clip.lengthInSeconds * 20.0F
                ? new PlayerAnimationState(USER_ANIMATION_SET, USER_ANIMATION, ticks) : null;
    }

    /** Whether this frame is seen with that user's own eyes. */
    static boolean ownEyes(LivingEntity user) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return camera.getEntity() == user && !camera.isDetached();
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
                VIEWS.put(id, new EvolutionView(id, sequence, state.evolutionElapsed(), false, state.hasEvolved(), 1.0F));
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
        boolean hear = hearsDetached(user);
        float t = view.time();
        Vec3 wound = wound(view, user);
        if (hear) {
            for (int i = 0; i < CHIME_TICKS.length; i++) {
                if (view.crossed(CHIME_TICKS[i])) {
                    sound(level, wound, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.8F + i * 0.1F);
                }
            }
        }
        if (!view.shattered && shatterDue(level, view, t)) {
            view.shattered = true;
            if (hear) {
                sound(level, wound, SoundEvents.GLASS_BREAK, 1.2F, 0.8F);
                sound(level, wound, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2F, 0.7F);
            }
        }
        if (view.crossed(GerEvolutionTimeline.FLASH) && hear) {
            sound(level, wound, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 1.6F);
        }
    }

    // the clock reached the shatter, or Gold Experience's entity went away close to it (the server removed it)
    private static boolean shatterDue(ClientLevel level, EvolutionView view, float t) {
        if (t >= GerEvolutionTimeline.SHATTER) {
            // a preview from a later tick waits until Gold Experience has been drawn once, for his place
            return !view.preview || EvolutionPicture.knowsPlace(view) || ++view.ticksSinceShatterDue > 3;
        }
        if (t >= GerEvolutionTimeline.SHATTER - 8 && view.standId >= 0) {
            Entity stand = level.getEntity(view.standId);
            return stand == null || stand.isRemoved();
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

    // ---- sounds ----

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
    }
}
