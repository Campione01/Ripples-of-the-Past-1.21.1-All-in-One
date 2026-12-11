package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.TimeImmunityPayload;
import rotp.addons.twoh.time.TwohPowerImmunity;
import rotp.addons.twoh.time.TwohTimeImmunity;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTimeInteractionGameTests {
    private static final String BATCH = "twoh_time_interaction";
    private static final ResourceLocation SOURCE = TheWorldOverHeavenAddon.id("time_interaction_test");

    private static final PowerSkillUnlocks.Owner TEST_UNLOCKS = PowerSkillUnlocks.register(SOURCE);

    private TwohTimeInteractionGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void o53ForeignTimeAndHud(GameTestHelper helper) {
        var holder = trackedPlayer(helper);
        var power = grant(helper, holder, TheWorldOverHeavenAddon.TWOH.get());
        helper.assertTrue(power.getPowerType().summon(holder, power), "TWOH summon failed");
        var stand = power.getSummonedStandEntity();
        stand.setPos(holder.position());
        var stopper = trackedPlayer(helper);
        var bystander = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        bystander.setPos(holder.position());
        var state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        List<TimeImmunityPayload> updates = new ArrayList<>();
        var previousSender = TwohTimeImmunity.setHudSender((player, payload) -> {
            if (player == holder) {
                updates.add(payload);
            }
        });
        try {
            installOrdinary(helper, state, stopper);
            helper.assertTrue(state.canPlayerSeeAndMove(holder).equals(TimeStopState.Awareness.FREE)
                    && state.isTimeStopped(stand) && !state.shouldFreeze(stand)
                    && !state.shouldFreeze(stopper) && state.shouldFreeze(bystander),
                    "Only the holder and his Stand should gain free movement and awareness");
            helper.assertTrue(TimeEraseWitnesses.seesEraser(holder, stopper)
                    && TimeEraseWitnesses.keepsPlace(holder, stopper) && TimeEraseWitnesses.actsFreely(holder, stopper)
                    && !TimeEraseWitnesses.actsFreely(stopper, holder) && !TimeEraseWitnesses.actsFreely(holder, holder),
                    "The three foreign-erase witness questions must prefer only the holder");
            long rewindPoint = helper.getLevel().getGameTime() - 1;
            helper.assertTrue(TimeImmunities.sharesAcceleration(holder) && TimeImmunities.sharesAcceleration(stand)
                    && TimeImmunities.exemptFromSlow(holder) && TimeImmunities.exemptFromSlow(stand)
                    && TimeImmunities.exemptFromRewind(holder, rewindPoint)
                    && TimeImmunities.exemptFromRewind(stand, rewindPoint)
                    && !TimeImmunities.sharesAcceleration(bystander) && !TimeImmunities.exemptFromSlow(bystander)
                    && !TimeImmunities.exemptFromRewind(bystander, rewindPoint),
                    "C5 questions must cover both bodies and leave an ordinary entity alone");
            postLevelTick(helper);
            postLevelTick(helper);
            var expected = new TimeImmunityPayload(List.of(new TimeImmunityPayload.Effect(
                    TimeImmunityPayload.Kind.TIME_STOP, stopper.getDisplayName().getString(), 1)));
            helper.assertTrue(updates.equals(List.of(expected)), "HUD must describe the foreign stop once");
            var previousSetting = TwohTimeImmunity.setEnabled(() -> false);
            try {
                helper.assertTrue(!TimeEraseWitnesses.keepsPlace(holder, stopper)
                        && !TimeImmunities.sharesAcceleration(holder) && !TimeImmunities.exemptFromSlow(holder)
                        && !TimeImmunities.exemptFromRewind(holder, rewindPoint) && state.shouldFreeze(holder),
                        "The time immunity switch must disable all protections");
                postLevelTick(helper);
                helper.assertTrue(updates.equals(List.of(expected, TimeImmunityPayload.EMPTY)),
                        "The HUD must clear after immunity stops");
            }
            finally {
                TwohTimeImmunity.setEnabled(previousSetting);
            }
            assertWireRoundTrip(helper, new TimeImmunityPayload(List.of(expected.effects().getFirst(),
                    new TimeImmunityPayload.Effect(TimeImmunityPayload.Kind.TIME_ACCELERATION, "Accelerator", 3.25F))));
        }
        finally {
            state.removeInstance(stopper.getId());
            TwohTimeImmunity.setHudSender(previousSender);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o55NativeTrueStopIntrusion(GameTestHelper helper) {
        var holder = trackedPlayer(helper);
        var power = grant(helper, holder, TheWorldOverHeavenAddon.TWOH.get());
        helper.assertTrue(power.getPowerType().summon(holder, power), "TWOH summon failed");
        var stopper = trackedPlayer(helper);
        var bystander = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        bystander.setPos(holder.position());
        var state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        helper.assertTrue(TimeStopBehaviorPolicies.isAbsolute(power), "TWOH's registered stop policy is ordinary");
        List<LivingEntity> fx = new ArrayList<>();
        var previousSender = TwohTimeStop.setIntrusionFx((intruder, interrupted) -> {
            if (intruder == holder) {
                fx.add(interrupted);
            }
        });
        try {
            installOrdinary(helper, state, stopper);
            helper.assertTrue(state.getInstance(stopper.getId()).isPresent() && !state.shouldFreeze(stopper)
                    && !state.shouldFreeze(holder), "Entering an ordinary stop must leave it running");
            castNativeStop(helper, holder, power);
            for (int tick = 0; tick < 8; tick++) {
                state.tickLifecycle();
            }
            var absolute = state.getInstance(holder.getId()).orElseThrow();
            helper.assertTrue(absolute.absolute() && absolute.isActive() && state.getInstance(stopper.getId()).isEmpty()
                    && state.shouldFreeze(stopper) && state.shouldFreeze(bystander) && !state.shouldFreeze(holder)
                    && fx.equals(List.of(stopper)), "The native true stop must interrupt and freeze its original stopper");
            state.removeInstance(holder.getId());
            helper.assertTrue(state.getInstance(holder.getId()).isPresent(), "Ability-driven removal ended the true stop");
        }
        finally {
            state.removeInstance(stopper.getId());
            state.endAbsoluteStopForDepartingOwner(holder);
            TwohTimeStop.setIntrusionFx(previousSender);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o56ContactPurgesPrivateStates(GameTestHelper helper) {
        var holder = trackedPlayer(helper);
        var power = grant(helper, holder, TheWorldOverHeavenAddon.TWOH.get());
        helper.assertTrue(power.getPowerType().summon(holder, power), "TWOH summon failed");
        var stand = power.getSummonedStandEntity();
        stand.setPos(holder.position().add(4, 0, 0));
        var bystander = helper.spawn(EntityType.PIG, new BlockPos(4, 2, 4));
        var source = trackedPlayer(helper);
        var privateState = new ArrayList<LivingEntity>(List.of(holder, stand, bystander));
        List<List<LivingEntity>> phases = new ArrayList<>();
        List<Kind> fx = new ArrayList<>();
        Consumer<StandNullificationEvent.Others> others = event -> {
            if (event.getCaster() == holder && event.isContact()) {
                phases.add(event.getContactBodies());
                privateState.removeIf(event.getContactBodies()::contains);
            }
        };
        Consumer<StandNullificationEvent.PlayerPowers> playerPowers = event -> {
            if (event.getCaster() == holder && event.isContact()) {
                phases.add(event.getContactBodies());
            }
        };
        var previousSender = TwohPowerImmunity.setContactFx((body, kind) -> {
            if (body == holder || body == stand) {
                fx.add(kind);
            }
        });
        NeoForge.EVENT_BUS.addListener(others);
        NeoForge.EVENT_BUS.addListener(playerPowers);
        try {
            holder.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Pre(holder));
            helper.assertTrue(phases.equals(List.of(List.of(holder, stand), List.of(holder, stand)))
                    && privateState.equals(List.of(bystander)), "Both contact phases must be confined to the two bodies");
            helper.assertTrue(PowerEffectImmunity.test(query(stand, source, PowerClass.STAND, Kind.DISPLACEMENT, false))
                    == Verdict.VOID && phases.size() == 2 && fx.isEmpty(), "A preview produced contact side effects");
            PowerEffectImmunity.resolve(query(stand, source, PowerClass.STAND, Kind.DISPLACEMENT, false));
            PowerEffectImmunity.resolve(query(holder, source, PowerClass.PLAYER_POWER, Kind.STATE, false));
            helper.assertTrue(phases.size() == 6 && fx.equals(List.of(Kind.DISPLACEMENT)),
                    "Each committed effect must post contact but share one holder FX per second");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(others);
            NeoForge.EVENT_BUS.unregister(playerPowers);
            TwohPowerImmunity.setContactFx(previousSender);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o71PowerVerdictsAndGuard(GameTestHelper helper) {
        var holder = trackedPlayer(helper);
        var power = grant(helper, holder, TheWorldOverHeavenAddon.TWOH.get());
        helper.assertTrue(power.getPowerType().summon(holder, power), "TWOH summon failed");
        var stand = power.getSummonedStandEntity();
        var source = trackedPlayer(helper);
        var bystander = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        helper.assertTrue(PowerEffectImmunity.isProtected(holder) && PowerEffectImmunity.isProtected(stand)
                && !PowerEffectImmunity.isProtected(bystander), "Only the holder's two bodies should be marked");
        for (PowerClass<?> sourceClass : PowerClass.VALUES) {
            for (Kind kind : Kind.values()) {
                Verdict expected = kind == Kind.RESTORE ? Verdict.PASS : Verdict.VOID;
                for (LivingEntity target : List.of(holder, stand)) {
                    helper.assertTrue(PowerEffectImmunity.resolve(query(target, source, sourceClass, kind, false)) == expected,
                            "Wrong protected verdict for " + sourceClass + " " + kind);
                }
                helper.assertTrue(PowerEffectImmunity.resolve(query(bystander, source, sourceClass, kind, false))
                        == Verdict.PASS, "A bystander inherited immunity");
            }
        }
        helper.assertTrue(PowerEffectImmunity.resolve(query(stand, holder, PowerClass.PLAYER_POWER, Kind.STATE, false))
                == Verdict.PASS
                && PowerEffectImmunity.resolve(query(holder, source, PowerClass.STAND, Kind.DISPLACEMENT, true)) == Verdict.PASS
                && PowerEffectImmunity.resolve(query(holder, source, PowerClass.STAND, Kind.POWER, true)) == Verdict.VOID,
                "Own actions and consented displacement must pass while consent to other kinds does not");
        Vec3 previous = holder.position();
        Vec3 destination = bystander.position().add(3, 0, 0);
        PowerAbilityScope.run(source, PowerClass.PLAYER_POWER, SOURCE, () -> {
            holder.teleportTo(destination.x, destination.y, destination.z);
            bystander.teleportTo(destination.x, destination.y, destination.z);
        });
        helper.assertTrue(holder.position().equals(previous) && bystander.position().equals(destination),
                "Automatic guarding must block only the protected target's foreign teleport");
        var grab = source.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
        try {
            grab.setGrabTarget(bystander);
            grab.setGrabTarget(holder);
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(source) == bystander,
                    "Core grab must keep its previous target when the holder refuses it");
        }
        finally {
            grab.setGrabTarget(null);
        }
        power.getPowerType().forceUnsummon(holder, power);
        helper.assertTrue(PowerEffectImmunity.resolve(query(holder, source, PowerClass.STAND, Kind.STATE, false)) == Verdict.VOID,
                "Recalling TWOH must not drop the holder's protection");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o57HitAnswerAttribution(GameTestHelper helper) {
        var holder = trackedPlayer(helper);
        var power = grant(helper, holder, TheWorldOverHeavenAddon.TWOH.get());
        helper.assertTrue(power.getPowerType().summon(holder, power), "TWOH summon failed");
        var stand = power.getSummonedStandEntity();
        var ordinary = trackedPlayer(helper);
        var target = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        helper.assertTrue(HitAnswerExemptions.isExempt(target, holder.damageSources().playerAttack(holder))
                && HitAnswerExemptions.isExempt(target, null, stand)
                && !HitAnswerExemptions.isExempt(target, ordinary.damageSources().playerAttack(ordinary)),
                "C7 source attribution must identify the holder and his Stand, without admitting other players");
        for (String key : List.of("overwrite", "erase")) {
            var type = helper.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id(key)));
            helper.assertTrue(HitAnswerExemptions.isExempt(target, new DamageSource(type)),
                    "A TWOH damage type must remain exempt when its original owner is absent: " + key);
        }
        helper.succeed();
    }

    private static TwohMockPlayer trackedPlayer(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not track the mock player");
        return player;
    }

    private static StandPower grant(GameTestHelper helper, TwohMockPlayer player, StandType type) {
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Could not grant " + type.getId());
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static Query query(Entity target, LivingEntity source, PowerClass<?> powerClass, Kind kind, boolean consented) {
        return new Query(target, source, powerClass, SOURCE, kind, Intent.HARMFUL, consented, null);
    }

    private static void installOrdinary(GameTestHelper helper, TimeStopState state, TwohMockPlayer stopper) {
        trainTimeStop(helper, grant(helper, stopper, ModStands.THE_WORLD.get()));
        stopper.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 100, 0, false, false, true));
        var stop = TimeStopState.Instance.of(stopper.getId(), 100, 100, stopper.chunkPosition(), 1, stopper,
                "the_world_time_stop");
        helper.assertTrue(state.tryPutInstance(stop), "Could not install the ordinary stop");
        for (int tick = 0; tick < 6; tick++) {
            state.tickLifecycle();
        }
    }

    private static void castNativeStop(GameTestHelper helper, TwohMockPlayer holder, StandPower power) {
        trainTimeStop(helper, power);
        Consumer<TimeStopLifecycleEvent.PreStart> isolate = event -> {
            if (event.getLevel() == helper.getLevel() && event.getInstance().userId() == holder.getId()) {
                event.setInstance(event.getInstance().withArea(holder.chunkPosition(), 1));
            }
        };
        NeoForge.EVENT_BUS.addListener(isolate);
        LivingComponentAction component = LivingComponentAction.getComponent(holder, PowerClass.STAND);
        try {
            var ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
            var action = ability.initActionOnAbilityUse(helper.getLevel(), holder, holder, null);
            helper.assertTrue(action != null, "The native TWOH stop did not create its charge action");
            component.setAction(action, holder, SyncType.NO_SYNC);
            for (int tick = 0; tick < 60 && component.getAction() == action && !action.isOver(); tick++) {
                component.tick();
            }
        }
        finally {
            component.setAction(null, SyncType.NO_SYNC);
            NeoForge.EVENT_BUS.unregister(isolate);
        }
    }

    private static void trainTimeStop(GameTestHelper helper, StandPower power) {
        power.setResolveLevel(3);
        TEST_UNLOCKS.forceUnlock(power, TimeStopLearning.TIME_STOP);
        float maximum = TimeStopLearning.getMaxTrainingPoints(power);
        power.getCurTypeData().setAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP, maximum, maximum, power);
        var ability = power.getAbility(TimeStopLearning.TIME_STOP);
        helper.assertTrue(ability instanceof TimeStopAbility && ability.isAbilityUnlocked(power),
                "Fixture time stop must be unlocked");
    }

    private static void postLevelTick(GameTestHelper helper) {
        NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, helper.getLevel()));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void o56ContactEffectWireUsesOneCategoryByte(GameTestHelper helper) {
        var kinds = Kind.values();
        for (int ordinal = 0; ordinal < Kind.RESTORE.ordinal(); ordinal++) {
            var payload = new rotp.addons.twoh.net.OverwriteFxPayload(
                    rotp.addons.twoh.net.OverwriteWire.FxKind.CONTACT_NEGATED, kinds[ordinal].name(), 9,
                    List.of(), 1, null, false, Vec3.ZERO);
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                rotp.addons.twoh.net.OverwriteFxPayload.STREAM_CODEC.encode(buffer, payload);
                buffer.markReaderIndex();
                buffer.readVarInt();
                helper.assertTrue(buffer.readUnsignedByte() == ordinal && buffer.readVarInt() == 9,
                        "The wire category must be exactly one byte before the caster ID");
                buffer.resetReaderIndex();
                var decoded = rotp.addons.twoh.net.OverwriteFxPayload.STREAM_CODEC.decode(buffer);
                helper.assertTrue(decoded.equals(payload) && decoded.contactKind() == kinds[ordinal] && !buffer.isReadable(),
                        "The negation cue lost its C12 category");
            } finally {
                buffer.release();
            }
        }
        helper.succeed();
    }

    private static void assertWireRoundTrip(GameTestHelper helper, TimeImmunityPayload payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            TimeImmunityPayload.STREAM_CODEC.encode(buffer, payload);
            helper.assertTrue(payload.equals(TimeImmunityPayload.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(),
                    "The HUD payload did not preserve effect kind, owner and shared rate");
        }
        finally {
            buffer.release();
        }
    }
}
