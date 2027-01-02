package rotp.addons.ger.client.evolution;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerStandRenderer;
import rotp.addons.ger.client.evolution.air.AirPass;
import rotp.addons.ger.client.evolution.real.EvoModel;
import rotp.addons.ger.client.evolution.real.EvoPass;
import rotp.addons.ger.client.evolution.real.EvoPlates;
import rotp.addons.ger.client.evolution.real.EvoShell;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.evolution.GerEvolutionRise;
import rotp.addons.ger.evolution.GerEvolutionRise.Rise;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.OpaqueScene;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.api.stand.StandUserSize;
import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.StandSkinPresets;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.StandPower;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipBlockStateContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The light of the evolution, the shell that breaks open and Requiem under it, in the game: the one class that hands the
 * world to {@link EvoPass}, once a frame over the finished picture. Until the shell breaks the core draws Gold Experience and
 * only the light on him comes from here; from then on, until Requiem is summoned, both are drawn here, without a shader pack
 * among the blocks and bodies of the world.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID, value = Dist.CLIENT)
public final class EvolutionPicture {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LAST_CRACK_STAGE = 19;
    private static final int LIGHTMAP_TEXELS = 16;
    private static final int LIGHTMAP_UNIT = 2;
    private static final double FAR_BLOCKS = 64.0D;
    private static final double LIGHT_REACH_BLOCKS = 9.0D;
    private static final double GROUND_BELOW_BLOCKS = 24.0D;
    /** The middle of the haze over the feet, in blocks. */
    private static final float HEART_BLOCKS = 1.35F;
    /** Where a Stand's model has its feet, in the model's space (y down, blocks). */
    private static final float FEET = 1.501F;
    /** The wound lies on the skin; the light comes from a hair before it. */
    private static final float WOUND_OUT = 0.6F / 16.0F;
    private static final int LIGHT_PASSES_FROM = 150;
    private static final int LIGHT_PASSED_AT = 190;
    /** Requiem is posed a little before the first plate lifts. */
    private static final int UNDER_FROM = GerEvolutionTimeline.SHATTER - 4;
    /** So long the place where the core last drew Gold Experience holds; then he is taken to stand before the user. */
    private static final int PLACE_HOLDS_TICKS = 3;
    /** Requiem starts on her way to the user's side a little before they leave the ground. */
    private static final int GLIDES_FROM = GerEvolutionTimeline.RISE - 5;
    /** In a preview no server says how much higher than the user she stands: as in the open ({@link Rise#requiemUp}). */
    private static final float PREVIEW_UP_BLOCKS = 0.32F;
    /** Her model for the summon is made ready at this tick. */
    private static final int READY_FROM = 40;
    /** Under a shader pack the picture is brighter than vanilla's, and the warm light is laid on by so much more. */
    private static final float PACK_LIGHT = 1.3F;
    /** The share of the way to the user's turn that hers beside them goes in a tick. */
    private static final float YAW_FOLLOWS = 0.35F;
    /** To the user's left, up, and before them, in blocks. */
    private static final Vec3 OWN_EYES_ASIDE = new Vec3(0.85D, 0.0D, 1.75D);
    /** The share of a body the game's water leaves to be seen: about 0.3 through one face of it, 0.1 through two. */
    private static final float SEEN_THROUGH_WATER = 0.2F;
    /** A Stand of this opacity or more has all of its light. */
    private static final float FULL_LIGHT_OPACITY = 0.75F;

    /** What the picture keeps of one view while it runs. */
    private static final class Scene {
        /** From Gold Experience's model space into one whose origin goes with the user and which does not turn. */
        @Nullable Matrix4f root;
        float rootTick;
        /**
         * The server's word on who holds the user in the air, null for nobody. It ends with the evolution, a little before the
         * picture does: that one keeps the last.
         */
        @Nullable Rise rise;
        /** The user's turn as they were taken up, in degrees; null until Requiem is on her way beside them. */
        @Nullable Float risenYaw;
        float yawTick;
        @Nullable StandSkin skin;
        /** The looks it was last drawn in while the evolution ran. */
        @Nullable Looks looks;
        /** Where the space of the falling plates stands still. */
        @Nullable Vec3 still;
        final EvoPlates.Flight[] flights = new EvoPlates.Flight[EvoPlates.TABLE.size()];
    }

    /** The look Gold Experience wears and the one Requiem will be summoned in. */
    private record Looks(StandSkin from, StandSkin to) {}

    private record Shell(Looks looks, EvolutionRig ge, EvolutionRig ger, EvoShell plates, float[] plateMesh,
            EvoShell.Under underMesh) {}

    /** One view in this frame, all worked out: {@code head} is the bone of Requiem's head, null while he is not there. */
    private record Prepared(EvolutionView view, LivingEntity user, Shell shell, EvoPass.Frame frame, Vec3 still, Scene scene,
            @Nullable Matrix4f head) {}

    /**
     * What this client has last drawn of an evolution; {@link #renderPlain}, which is Requiem without any of it, does not count.
     *
     * @param user      whose evolution it was, null before the first
     * @param sequence  how many such pictures there have been since the game was started
     * @param gameTime  the level's game time then, in ticks
     * @param triangles how much of the shell, Requiem, the smoke and the dust there was in it
     */
    public record Receipt(@Nullable UUID user, long sequence, long gameTime, int triangles) {}

    private static Receipt receipt = new Receipt(null, 0L, 0L, 0);

    /** Those whose figure stands in the world itself in this frame, under the water and glass before it. */
    private static final Map<EvolutionView, Prepared> IN_WORLD = new HashMap<>();
    private static final Map<EvolutionView, Scene> SCENES = new WeakHashMap<>();
    /** For as long as the looks that are loaded now; one that cannot be made is kept as null, so it is told once. */
    private static final Map<Looks, CompletableFuture<Shell>> SHELLS = new HashMap<>();
    private static final AnimFramePose PLAIN_POSE = new AnimFramePose();
    private static final Vector3f PLAIN_BETWEEN = new Vector3f();
    @Nullable private static GerStandRenderer requiemRenderer;
    @Nullable private static EvoPass pass;
    /** Null when it has failed: the evolution goes on without mist, flame, clouds and splinters. */
    @Nullable private static AirPass air;
    /** The one whose meshes the pass holds. */
    @Nullable private static Shell loaded;
    private static boolean failed;

    private EvolutionPicture() {}

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) IN_WORLD.values().removeIf(frame -> frame.user.level() == event.getLevel());
    }

    // ---- what it is made of ----

    /** A resource reload: the programs are built anew, and what was made of the old skins goes. */
    static void reload() {
        failed = false;
        SHELLS.clear();
        loaded = null;
        guarded("building its programs", () -> {
            if (pass != null) {
                pass.close();
            }
            pass = new EvoPass();
            pass.build(shaders(EvoPass.ROOT));
            withoutAir("building its programs", () -> {
                if (air != null) {
                    air.close();
                }
                air = new AirPass();
                air.build(shaders(AirPass.ROOT));
            });
        });
    }

    private static Function<String, String> shaders(String root) {
        return PostFxProgram.resources(Minecraft.getInstance().getResourceManager(), GoldExperienceRequiemAddon.MOD_ID, root);
    }

    /** Every frame before the world is drawn: asks for what an evolution that runs will need. */
    static void ask(ClientLevel level) {
        IN_WORLD.clear();
        if (pass != null) {
            pass.dropDepth();
        }
        for (EvolutionView view : GerEvolutionClient.views()) {
            LivingEntity user = view.userIn(level);
            if (failed || user == null) {
                continue;
            }
            SceneDepth.request();
            Looks looks = looks(view, user);
            if (looks != null) {
                SHELLS.computeIfAbsent(looks, EvolutionPicture::make);
                if (requiemRenderer != null && view.time() >= READY_FROM) {
                    // baked and checked at its first use: here, not in the frame in which she is summoned
                    requiemRenderer.getEntityModel(looks.to);
                }
            }
        }
    }

    /**
     * At AFTER_BLOCK_ENTITIES, before water and glass come over the blocks and bodies: has their depth kept, and without a
     * shader pack puts the plates and Requiem among them. A pack lights and colours the world after this, so with one the
     * figure is laid over the finished picture instead.
     */
    public static void beforeTranslucents(RenderLevelStageEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (failed || pass == null || level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        boolean runs = false;
        // an upscaler draws the world into a corner of the picture and enlarges it later
        boolean plain = !ClientRenderCompatibility.snapshot().irisShaderPackInUse()
                && SceneDepth.extentX() == 1.0F && SceneDepth.extentY() == 1.0F;
        List<Prepared> figures = new ArrayList<>();
        for (EvolutionView view : GerEvolutionClient.views()) {
            runs |= view.time(partialTick) >= GerEvolutionTimeline.IMPACT && view.fade(partialTick) > 0.0F;
            // until the shell breaks the core draws him, and he is posed too late for this
            if (plain && broken(view, partialTick)) {
                Prepared prepared = prepare(event, level, view, partialTick);
                if (prepared != null) {
                    figures.add(prepared);
                }
            }
        }
        if (!runs) {
            return;
        }
        OpaqueScene.whenDrawn(() -> guarded("the figure in the world", () -> {
            var main = Minecraft.getInstance().getMainRenderTarget();
            PostFxGl.plain();
            pass.keepDepth(main.getDepthTextureId(), main.width, main.height);
            for (Prepared prepared : figures) {
                prepared.frame.sceneDepth = prepared.frame.frontDepth = pass.keptDepth();
                load(prepared.shell);
                pass.intoWorld(prepared.frame);
                IN_WORLD.put(prepared.view, prepared);
            }
        }));
    }

    private static boolean broken(EvolutionView view, float partialTick) {
        return view.shattered || view.time(partialTick) >= GerEvolutionTimeline.SHATTER;
    }

    private static void load(Shell shell) {
        if (loaded != shell) {
            pass.load(shell.plates, shell.plateMesh, shell.underMesh);
            loaded = shell;
        }
    }

    /**
     * Gold Experience's as he was last drawn, or as his user has him; Requiem's as the summon will choose it. The server's
     * word on her look ends with the evolution, a little before the picture does: that one keeps what it had.
     */
    @Nullable
    private static Looks looks(EvolutionView view, LivingEntity user) {
        Scene scene = SCENES.computeIfAbsent(view, v -> new Scene());
        if (scene.looks == null || view.preview
                || user instanceof Player player && GoldExperienceRequiemAddon.playerState(player).isEvolving()) {
            StandSkin from = scene.skin != null ? scene.skin : StandSkinsLoader.getInstance().getSkin(StandPower.get(user));
            StandSkin to = requiemSkin(user);
            scene.looks = from != null && to != null ? new Looks(from, to) : null;
        }
        return scene.looks;
    }

    @Nullable
    private static StandSkin requiemSkin(LivingEntity user) {
        ResourceLocation id = GoldExperienceRequiemAddon.GER_STAND.getId();
        Optional<ResourceLocation> chosen = user instanceof Player player
                ? GoldExperienceRequiemAddon.playerState(player).requiemLook() : Optional.empty();
        if (chosen.isEmpty() && user == Minecraft.getInstance().player) {
            // picked ahead for a Stand not had yet: the server learns of it once she is there (the core's StandSkinPresetWatcher)
            chosen = StandSkinPresets.of(id);
        }
        return StandSkinsLoader.getInstance().getSkinFromId(id, chosen);
    }

    // about a fifth of a second of work: off the render thread, in the ticks before the stab
    private static CompletableFuture<Shell> make(Looks looks) {
        ResourceLocation his = looks.from.getStandTexture(null);
        ResourceLocation hers = GerStandRenderer.texture(looks.to);
        ResourceLocation cracks = EvolutionCracks.glow(LAST_CRACK_STAGE, looks.from.isDefault);
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        return CompletableFuture.supplyAsync(() -> {
            try {
                EvolutionRig ge = new EvolutionRig(looks.from, his, cracks, resources);
                EvolutionRig ger = new EvolutionRig(looks.to, hers, null, resources);
                EvoShell shell = new EvoShell(ge.model, ge.texels, EvoPlates.TABLE);
                return new Shell(looks, ge, ger, shell, shell.plateMesh(), shell.underMesh(ger.model, ger.texels));
            }
            catch (IOException | RuntimeException failure) {
                LOGGER.warn("The evolution's light: no shell of {} round {}; Requiem is drawn without it.", looks.from.skinId,
                        looks.to.skinId, failure);
                return null;
            }
        }, Util.backgroundExecutor());
    }

    /** Null while it is being made, and when it cannot be. */
    @Nullable
    private static Shell shell(EvolutionView view, LivingEntity user) {
        CompletableFuture<Shell> making = SHELLS.get(looks(view, user));
        return making != null ? making.getNow(null) : null;
    }

    // ---- where Gold Experience stands ----

    /** From his own renderer, posed as the core draws him: {@code pose} is the model's, from the camera. */
    static void standsAt(EvolutionView view, LivingEntity user, PoseStack pose, Vec3 camera, @Nullable StandSkin skin, float tick,
            float partialTick) {
        Scene scene = SCENES.computeIfAbsent(view, v -> new Scene());
        Vec3 feet = user.getPosition(partialTick);
        scene.root = new Matrix4f().translation((float) (camera.x - feet.x), (float) (camera.y - feet.y),
                (float) (camera.z - feet.z)).mul(pose.last().pose());
        scene.rootTick = tick;
        scene.skin = skin;
    }

    /**
     * Whether this view is drawn from here. If not, Gold Experience's own layer draws the cracks as light over his skin, and
     * once he is gone {@link #renderPlain} shows Requiem.
     */
    static boolean draws(EvolutionView view, LivingEntity user) {
        return !failed && pass != null && shell(view, user) != null;
    }

    /** Whether the place of this view's Gold Experience is known. */
    static boolean knowsPlace(EvolutionView view) {
        Scene scene = SCENES.get(view);
        return scene != null && scene.root != null;
    }

    private static Matrix4f root(Scene scene, LivingEntity user, float tick, float partialTick) {
        boolean stale = tick < GerEvolutionTimeline.SHATTER && tick > scene.rootTick + PLACE_HOLDS_TICKS;
        if (scene.root == null || stale) {
            float yaw = user.getViewYRot(partialTick);
            Vec3 before = Vec3.directionFromRotation(0.0F, yaw).scale(GerEvolutionTimeline.STAND_FRONT_DISTANCE);
            scene.root = new Matrix4f().translation((float) before.x, 0.0F, (float) before.z)
                    .rotateY((180.0F - yaw) * Mth.DEG_TO_RAD).scale(-1.0F, -1.0F, 1.0F).translate(0.0F, -FEET, 0.0F);
            scene.rootTick = tick;
        }
        return scene.root;
    }

    /** She goes from before the user to beside them, a little ahead of them on the way up, to where she is summoned at the end. */
    private static Matrix4f beside(Matrix4f root, Scene scene, EvolutionView view, LivingEntity user, float tick,
            float partialTick) {
        if (view.repeat || tick <= GLIDES_FROM) {
            return root;
        }
        // nobody has taken them up in the first ticks, nor in a preview, nor off a mount: then it goes by their look
        if (user instanceof Player player && GoldExperienceRequiemAddon.playerState(player).isEvolving()) {
            scene.rise = GoldExperienceRequiemAddon.playerState(player).rise();
        }
        Rise rise = scene.rise;
        float yaw = rise != null ? rise.yaw() : user.getViewYRot(partialTick);
        float follows = 1.0F - (float) Math.pow(1.0F - YAW_FOLLOWS, Math.max(tick - scene.yawTick, 0.0F));
        scene.risenYaw = scene.risenYaw == null ? yaw : Mth.rotLerp(follows, scene.risenYaw, yaw);
        scene.yawTick = tick;
        float way = between(GLIDES_FROM, GerEvolutionTimeline.RISE_TOP, tick);
        Vec3 there = GerEvolutionRise.requiemOffset(user, scene.risenYaw,
                rise != null ? rise.requiemUp() : view.preview ? PREVIEW_UP_BLOCKS : 0.0F);
        if (GerEvolutionClient.ownEyes(user)) {
            there = there.add(fromOwnEyes(user, scene.risenYaw));
        }
        Vector3f feet = root.transformPosition(0.0F, FEET, 0.0F, new Vector3f());
        float turn = Mth.wrapDegrees(scene.risenYaw - yaw(root)) * way;
        // the user's rise carries her, too, but hers has begun with her way
        float height = rise != null ? rise.height() : 0.0F;
        float ahead = height * (rises(tick - GLIDES_FROM, GerEvolutionTimeline.RISE_TOP - GLIDES_FROM)
                - rises(tick - GerEvolutionTimeline.RISE, GerEvolutionTimeline.RISE_TOP - GerEvolutionTimeline.RISE));
        Vector3f place = new Vector3f(feet).lerp(there.toVector3f(), way).add(0.0F, ahead, 0.0F);
        return new Matrix4f().translation(place).rotateY(-turn * Mth.DEG_TO_RAD).translate(feet.negate()).mul(root);
    }

    /** The share of its height a rise of so many ticks has after some of them: the curve of {@link Rise#at}. */
    private static float rises(float since, int ticks) {
        float way = Mth.clamp(since / ticks, 0.0F, 1.0F);
        float back = 2.0F - 2.0F * way;
        return way < 0.5F ? 4.0F * way * way * way : 1.0F - back * back * back / 2.0F;
    }

    /** So much farther off she stands when the user looks with their own eyes: else she covers half of what they see. */
    private static Vec3 fromOwnEyes(LivingEntity user, float yaw) {
        return OWN_EYES_ASIDE.yRot(-yaw * Mth.DEG_TO_RAD).scale(StandUserSize.of(user).visualScale());
    }

    /**
     * What {@link #fromOwnEyes} still is for the one who has just been summoned, until she is at her usual place; zero for
     * everybody else's eyes.
     */
    public static Vec3 shiftOf(GerStandEntity requiem, float partialTick) {
        float risen = requiem.risenTime(partialTick);
        LivingEntity user = requiem.getUser();
        if (risen < 0.0F || user == null || !GerEvolutionClient.ownEyes(user)) {
            return Vec3.ZERO;
        }
        EvolutionView view = GerEvolutionClient.view(user.getId());
        Scene scene = view != null ? SCENES.get(view) : null;
        if (scene == null || scene.risenYaw == null || view.after(partialTick) < 0.0F) {
            return Vec3.ZERO;
        }
        return fromOwnEyes(user, scene.risenYaw).scale(1.0F - between(0, EvolutionView.AFTER_TICKS, risen));
    }

    /** Whether she has just been summoned out of an evolution this client has seen. */
    public static boolean comesOutOfIt(GerStandEntity requiem) {
        LivingEntity user = requiem.getUser();
        return user != null && GerEvolutionClient.view(user.getId()) != null;
    }

    /** The chosen look she was last drawn in by such an evolution, null for none and for her usual one. */
    @Nullable
    public static StandSkin lookOf(GerStandEntity requiem) {
        Scene scene = comesOutOfIt(requiem) ? SCENES.get(GerEvolutionClient.view(requiem.getUser().getId())) : null;
        return scene != null && scene.looks != null && !scene.looks.to.isDefault ? scene.looks.to : null;
    }

    /** The turn of a Stand whose model stands so, in degrees. */
    private static float yaw(Matrix4f root) {
        Vector3f facing = root.transformDirection(0.0F, 0.0F, -1.0F, new Vector3f());
        return (float) Mth.atan2(-facing.x, facing.z) * Mth.RAD_TO_DEG;
    }

    // ---- Requiem alone ----

    /** Her own renderer, as the game has just made it. */
    public static void useRequiemRenderer(@Nullable GerStandRenderer renderer) {
        requiemRenderer = renderer;
    }

    /** With the entities: Requiem as her own renderer draws her, wherever the picture with the shell cannot be had. */
    public static void renderPlain(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || requiemRenderer == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        for (EvolutionView view : GerEvolutionClient.views()) {
            LivingEntity user = view.userIn(level);
            if (broken(view, partialTick) && user != null && GerEvolutionClient.seesDetached(user) && !draws(view, user)) {
                renderPlain(event, requiemRenderer, level, view, user, view.time(partialTick), partialTick);
            }
        }
    }

    private static void renderPlain(RenderLevelStageEvent event, GerStandRenderer renderer, ClientLevel level,
            EvolutionView view, LivingEntity user, float tick, float partialTick) {
        float opacity = EvolutionOpacity.of(view, user, partialTick) * view.fade(partialTick);
        Looks looks = looks(view, user);
        StandSkin skin = looks != null ? looks.to : requiemSkin(user);
        if (opacity <= 0.0F || skin == null) {
            return;
        }
        Scene scene = SCENES.computeIfAbsent(view, v -> new Scene());
        float drawn = ClientUtil.partialTick(user);
        Matrix4f root = beside(root(scene, user, tick, drawn), scene, view, user, tick, drawn);
        Vector3f feet = root.transformPosition(0.0F, FEET, 0.0F, new Vector3f());
        Vec3 place = user.getPosition(drawn).add(feet.x, feet.y, feet.z);
        Vec3 camera = event.getCamera().getPosition();
        float size = root.getScale(new Vector3f()).y;
        float[] scale = skin.getModelScale();
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(place.x, place.y + HEART_BLOCKS, place.z));
        var buffers = WorldRenderBuffers.ordered(Minecraft.getInstance().renderBuffers().bufferSource());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(place.x - camera.x, place.y - camera.y, place.z - camera.z);
            pose.scale(size * scale[0], size * scale[1], size * scale[0]);
            renderer.renderWithRenderState(state -> {
                renderer.extractSkinMenuRenderState(state, skin, skin.standTypeId, user.tickCount + drawn, -1,
                        StandEntityRenderer.MenuType.STAND_SKINS);
                state.alpha = opacity;
                RotpAnimDefinition emerge = clip(GerEvolutionClient.EMERGE);
                if (emerge != null) {
                    state.action.pose = emerge.calcAnimPose(AnimMolangVariables.set(0.0F, 0.0F, 0.0F), null,
                            Math.max(EvolutionView.emergeTime(tick, view.repeat), 0.0F) / 20.0F, 1.0F, PLAIN_POSE, PLAIN_BETWEEN);
                }
            }, yaw(root), pose, buffers, light);
        }
        finally {
            pose.popPose();
        }
        buffers.endBatch(RenderType.entityTranslucent(GerStandRenderer.texture(skin)));
    }

    // ---- the frame ----

    public static void render(RenderLevelStageEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (failed || pass == null || level == null || pass.keptDepth() == 0) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        for (EvolutionView view : GerEvolutionClient.views()) {
            Prepared inWorld = IN_WORLD.get(view);
            Prepared prepared = inWorld != null ? inWorld : prepare(event, level, view, partialTick);
            if (prepared != null && !failed) {
                finish(level, prepared);
            }
        }
    }

    /** Null when there is nothing of this view to be drawn, or nothing to draw it with. */
    @Nullable
    private static Prepared prepare(RenderLevelStageEvent event, ClientLevel level, EvolutionView view, float partialTick) {
        LivingEntity user = view.userIn(level);
        if (user == null || !GerEvolutionClient.seesDetached(user)) {
            return null;
        }
        float tick = view.time(partialTick);
        float opacity = EvolutionOpacity.of(view, user, partialTick);
        float fade = view.fade(partialTick);
        Vec3 camera = event.getCamera().getPosition();
        float drawn = ClientUtil.partialTick(user);
        Vec3 feet = user.getPosition(drawn);
        if (tick < GerEvolutionTimeline.IMPACT || opacity <= 0.0F || fade <= 0.0F || feet.distanceTo(camera) > FAR_BLOCKS
                || !event.getFrustum().isVisible(new AABB(feet, feet).inflate(LIGHT_REACH_BLOCKS))) {
            return null;
        }
        Shell shell = shell(view, user);
        RotpAnimDefinition stab = clip(GerEvolutionClient.ANIMATION);
        RotpAnimDefinition emerge = clip(GerEvolutionClient.EMERGE);
        if (shell == null || stab == null) {
            return null;
        }
        Scene scene = SCENES.computeIfAbsent(view, v -> new Scene());
        if (scene.still == null) {
            scene.still = feet;
        }
        Vec3 still = scene.still;
        float age = user.tickCount + drawn;
        Matrix4f root = new Matrix4f().translation((float) (feet.x - still.x), (float) (feet.y - still.y),
                (float) (feet.z - still.z))
                .mul(beside(root(scene, user, tick, drawn), scene, view, user, tick, drawn));
        Clips clips = new Clips(root, stab, emerge, age, view.repeat);
        Posed posed = pose(shell, clips, tick);

        EvoPass.Frame f = new EvoPass.Frame();
        var main = Minecraft.getInstance().getMainRenderTarget();
        f.width = main.width;
        f.height = main.height;
        f.target = main.frameBufferId;
        f.extentX = SceneDepth.extentX();
        f.extentY = SceneDepth.extentY();
        f.viewProjection.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        f.origin.set((float) (still.x - camera.x), (float) (still.y - camera.y), (float) (still.z - camera.z));
        f.tick = tick;
        f.drawn = broken(view, partialTick);
        f.opacity = opacity * fade;
        f.strength = fade * view.goesOut(partialTick) * Math.min(opacity / FULL_LIGHT_OPACITY, 1.0F);
        f.parts = posed.shell;
        f.bones = posed.requiem;
        f.wound.set(wound(posed.chest()));
        if (posed.requiem != null) {
            // the light that was his is Requiem's by the time he straightens up
            f.wound.lerp(wound(posed.requiem[shell.ger.model.carrier(EvoModel.Part.CHEST)]),
                    between(LIGHT_PASSES_FROM, LIGHT_PASSED_AT, tick));
        }
        root.transformPosition(0.0F, FEET - HEART_BLOCKS, 0.0F, f.heart);
        root.transformPosition(0.0F, FEET, 0.0F, f.stand);
        f.user.set((float) (feet.x - still.x), (float) (feet.y - still.y), (float) (feet.z - still.z));
        f.rises = !view.repeat;
        f.warm = ClientRenderCompatibility.snapshot().irisShaderPackInUse() ? PACK_LIGHT : 1.0F;
        f.flights = flights(level, scene, shell, clips, tick, view.repeat);
        f.skin = texture(shell.ge.texture);
        f.underSkin = texture(shell.ger.texture);
        f.cracks = texture(EvolutionCracks.glow(Math.max(EvolutionCracks.stage(EvolutionCracks.reach(tick)), 0),
                shell.looks.from.isDefault));
        light(level, f, still);
        // water takes more of what stands behind it than glass does
        if (level.isBlockInLine(new ClipBlockStateContext(camera, still.add(f.heart.x, f.heart.y, f.heart.z),
                state -> state.getFluidState().is(FluidTags.WATER))).getType() != HitResult.Type.MISS) {
            f.seenThrough = SEEN_THROUGH_WATER;
        }
        return new Prepared(view, user, shell, f, still, scene,
                posed.requiem != null ? posed.requiem[shell.ger.model.carrier(EvoModel.Part.HEAD)] : null);
    }

    /** For checks while the game runs, on its client thread; never null. */
    public static Receipt receipt() {
        return receipt;
    }

    /** At the end of the level: the light, the air about them, and the figure where it is not in the world already. */
    private static void finish(ClientLevel level, Prepared prepared) {
        EvoPass.Frame f = prepared.frame;
        f.sceneDepth = pass.keptDepth();
        int finished = SceneDepth.depthB();
        f.frontDepth = finished != 0 ? finished : f.sceneDepth;
        AirPass.Surroundings around = air == null || !f.rises ? null : EvolutionAir.around(prepared.view, level, prepared.user, f,
                prepared.still, prepared.scene.risenYaw, prepared.head);
        guarded("its picture", () -> {
            layStands(f.drawn);
            load(prepared.shell);
            PostFxGl.plain();
            pass.draw(f);
            receipt = new Receipt(prepared.user.getUUID(), receipt.sequence + 1L, level.getGameTime(), f.triangles());
            if (around != null) {
                withoutAir("its picture", () -> air.draw(f, pass.figureDepth(), around));
            }
        });
    }

    /** @param root from the models' space into the one that stands still; {@code age} as {@link EvolutionRig#pose} takes it */
    private record Clips(Matrix4f root, RotpAnimDefinition stab, @Nullable RotpAnimDefinition emerge, float age, boolean repeat) {}

    /** The shell by part, wherever it sits by then, and Requiem's bones, null before he is there. */
    private record Posed(Matrix4f[] shell, @Nullable Matrix4f[] requiem) {
        Matrix4f chest() {
            return shell[EvoModel.Part.CHEST.ordinal()];
        }
    }

    private static Posed pose(Shell shell, Clips clips, float tick) {
        Matrix4f[] own = shell.ge.pose(clips.root, clips.stab, tick, clips.age);
        Matrix4f[] requiem = null;
        if (clips.emerge != null && tick >= UNDER_FROM) {
            float[] scale = shell.ger.scale;
            Matrix4f his = new Matrix4f(clips.root).translate(0.0F, FEET, 0.0F).scale(scale[0], scale[1], scale[0])
                    .translate(0.0F, -FEET, 0.0F);
            requiem = shell.ger.pose(his, clips.emerge, EvolutionView.emergeTime(tick, clips.repeat), clips.age);
        }
        return new Posed(EvoPlates.worn(shell.ge.model, own, shell.ger.model, requiem, tick), requiem);
    }

    /** 0 until {@code from}, 1 from {@code to} on, and softly from one to the other. */
    private static float between(int from, int to, float tick) {
        return (float) Mth.smoothstep(Mth.clamp((tick - from) / (to - from), 0.0F, 1.0F));
    }

    private static Vector3f wound(Matrix4f chest) {
        float[] pixels = EvolutionCracks.wound();
        return chest.transformPosition(new Vector3f(pixels[0], pixels[1], pixels[2]).div(16.0F).sub(0.0F, 0.0F, WOUND_OUT));
    }

    /** Each plate that has come loose by now, with its fall worked out once from the pose it let go in. */
    private static EvoPlates.Flight[] flights(ClientLevel level, Scene scene, Shell shell, Clips clips, float tick,
            boolean brief) {
        EvoPlates.Flight[] now = new EvoPlates.Flight[scene.flights.length];
        for (int i = 0; i < now.length; i++) {
            int loose = EvoPlates.loose(i, brief);
            EvoShell.Seat seat = shell.plates.seat(i);
            if (tick < loose || seat == null) {
                continue;
            }
            if (scene.flights[i] == null) {
                Posed then = pose(shell, clips, loose);
                Matrix4f part = then.shell[seat.part().ordinal()];
                Vector3f middle = part.transformPosition(seat.middle(), new Vector3f());
                scene.flights[i] = EvoPlates.flight(part, seat, i, wound(then.chest()), ground(level, scene.still, middle), brief);
            }
            now[i] = scene.flights[i];
        }
        return now;
    }

    /** The height of the ground under a point, from {@code still}; far below when there is none near. */
    private static float ground(ClientLevel level, Vec3 still, Vector3f under) {
        Vec3 from = still.add(under.x, under.y, under.z);
        HitResult hit = level.clip(new ClipContext(from, from.subtract(0.0D, GROUND_BELOW_BLOCKS, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        double y = hit.getType() == HitResult.Type.MISS ? from.y - GROUND_BELOW_BLOCKS * 4.0D : hit.getLocation().y;
        return (float) (y - still.y);
    }

    private static void light(ClientLevel level, EvoPass.Frame f, Vec3 still) {
        int packed = LevelRenderer.getLightColor(level, BlockPos.containing(still.x + f.heart.x, still.y + f.heart.y,
                still.z + f.heart.z));
        f.lightU = (LightTexture.block(packed) + 0.5F) / LIGHTMAP_TEXELS;
        f.lightV = (LightTexture.sky(packed) + 0.5F) / LIGHTMAP_TEXELS;
        f.lightmap = lightmap();
        if (level.effects().constantAmbientLight()) {
            // the Nether's second light comes from below
            f.sky1.y = -f.sky1.y;
        }
    }

    // the game names the texture only by binding it for its own shaders
    private static int lightmap() {
        int before = RenderSystem.getShaderTexture(LIGHTMAP_UNIT);
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        int id = RenderSystem.getShaderTexture(LIGHTMAP_UNIT);
        RenderSystem.setShaderTexture(LIGHTMAP_UNIT, before);
        return id;
    }

    /** Under a shader pack the Stands are laid over the picture only after this: the light on one needs him in it now. */
    private static void layStands(boolean drawnHere) {
        ModShaders shaders = ModShaders.getInstance();
        if (!drawnHere && shaders != null && shaders.standTranslucencyFramebuffer != null) {
            shaders.standTranslucencyFramebuffer.compositeIfPending();
        }
    }

    @Nullable
    private static RotpAnimDefinition clip(String name) {
        AnimationSet set = AnimationLoader.getInstance().getAnimSet(GerEvolutionClient.ANIMATION_SET);
        return set != null ? set.getNamedAnim(new ActionAnimIdentifier(name, 0, false)) : null;
    }

    private static int texture(ResourceLocation id) {
        return Minecraft.getInstance().getTextureManager().getTexture(id).getId();
    }

    private static void guarded(String what, Runnable step) {
        try {
            PostFxGl.saving(step);
        }
        catch (RuntimeException | LinkageError failure) {
            fail(what, failure);
        }
    }

    /** Within {@link #guarded}, which keeps the GL's state: a failure here costs the air alone. */
    private static void withoutAir(String what, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | LinkageError failure) {
            air = null;
            LOGGER.warn("The air about the evolution: {} failed; it is not drawn until the next resource reload.", what, failure);
        }
    }

    private static void fail(String what, Throwable failure) {
        failed = true;
        LOGGER.warn("The evolution's light: {} failed; it is not drawn until the next resource reload.", what, failure);
    }
}
