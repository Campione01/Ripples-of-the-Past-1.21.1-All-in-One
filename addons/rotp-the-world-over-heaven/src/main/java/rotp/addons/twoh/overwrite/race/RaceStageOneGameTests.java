package rotp.addons.twoh.overwrite.race;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.TrainableAbility;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceStageOneGameTests {
    private RaceStageOneGameTests() {}

    @GameTest(template = "empty")
    public static void a57HamonWritesThreeValuesAndRestoresOnlyItsDelta(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceHamon")) {
            actor.author();
            actor.body().setPowerType(ModPlayerPowers.HAMON.get());
            var hamon = actor.body().getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            hamon.setEnergy(15);
            float energy = hamon.getEnergy();
            var order = new RaceOrder(Operation.HAMON, ModPlayerPowers.HAMON.get().getId(), 0, "",
                    Map.of(Field.STRENGTH, 30D, Field.CONTROL, 30D, Field.BREATHING, 50D));
            var quote = RaceOverwrites.preview(actor, actor, order);
            helper.assertTrue(quote.code() == Code.OK && quote.souls() == 1640 && quote.chargeTicks() == 141,
                    "A57_PRICE: the single atomic Hamon quote did not equal 1640 souls and 141 ticks: " + quote);
            helper.assertTrue(RaceOverwrites.release(actor, actor, order) == Code.OK
                    && hamon.getHamonStrengthLevel() == 30 && hamon.getHamonControlLevel() == 30
                    && hamon.getBreathingLevel() == 50 && TwohSoulEnergy.get(actor) == 20_000 - 1640,
                    "A57_HAMON: release did not apply the three native values and charge once");
            helper.assertTrue(hamon.getEnergy() == energy, "A57_RESOURCE: the training write also modified the Hamon energy pool");
            hamon.setHamonStatPoints(HamonStat.STRENGTH, hamon.getStatPoints(HamonStat.STRENGTH) + 25, true, true);
            var restore = new RaceJobs.RestoreTraining(Operation.HAMON);
            helper.assertTrue(RaceJobs.view(actor, actor).restores().contains(restore)
                    && RaceOverwrites.restore(actor, actor, Operation.HAMON) == Code.OK
                    && hamon.getStatPoints(HamonStat.STRENGTH) == 25 && hamon.getStatPoints(HamonStat.CONTROL) == 0
                    && hamon.getBreathingLevel() == 0 && TwohSoulEnergy.get(actor) == 20_000 - 1640,
                    "A57_HAMON_RESTORE: undo charged souls, ate later native practice or left a written bonus");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57VampireAndPillarmanKeepTheirNativeIdentity(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceStages")) {
            actor.author();
            actor.body().setPowerType(ModPlayerPowers.VAMPIRISM.get());
            var vampire = actor.body().getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow();
            vampire.setVampireFullPower(false, actor);
            actor.setHealth(9);
            var full = one(Operation.VAMPIRE, ModPlayerPowers.VAMPIRISM.get().getId(), Field.FULL_POWER, 1);
            helper.assertTrue(RaceOverwrites.release(actor, actor, full) == Code.OK && vampire.isVampireAtFullPower()
                    && actor.getHealth() == 9 && actor.body().getPowerType() == ModPlayerPowers.VAMPIRISM.get(),
                    "A57_VAMPIRE: full power was not written as native progress without switching or healing");
            actor.body().setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            var pillar = actor.body().getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
            pillar.setEvolutionStage(1, actor);
            var stage = new RaceOrder(Operation.PILLARMAN_STAGE, ModPlayerPowers.PILLAR_MAN.get().getId(), 0, "",
                    Map.of(Field.STAGE, 3D, Field.MODE, (double) PillarmanMode.WIND.ordinal()));
            helper.assertTrue(RaceOverwrites.release(actor, actor, stage) == Code.OK && pillar.getEvolutionStage() == 3
                    && pillar.getMode() == PillarmanMode.WIND, "A57_PILLARMAN: stage and mode were not written together");
            var lower = one(Operation.PILLARMAN_STAGE, ModPlayerPowers.PILLAR_MAN.get().getId(), Field.STAGE, 2);
            helper.assertTrue(RaceOverwrites.release(actor, actor, lower) == Code.OK && pillar.getEvolutionStage() == 2
                    && pillar.getMode() == PillarmanMode.NONE, "A57_PILLARMAN_MODE: below stage three the native mode must clear");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57SunlightAndHamonTraitsUseDistinctNativeChecks(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceTraits")) {
            actor.author();
            actor.body().setPowerType(ModPlayerPowers.VAMPIRISM.get());
            actor.addEffect(new MobEffectInstance(ModStatusEffects.VAMPIRE_SUN_BURN, 100));
            helper.assertTrue(RaceOverwrites.release(actor, actor, trait(Operation.SUNLIGHT)) == Code.OK
                    && actor.hasEffect(ModStatusEffects.SUN_RESISTANCE) && !actor.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                    "A57_SUNLIGHT: native resistance or existing sunburn cleanup was missing");
            helper.assertTrue(RaceOverwrites.release(actor, actor, trait(Operation.HAMON_HALF)) == Code.OK,
                    "A57_HAMON_HALF: the trait failed to write");
            var hamon = DamageUtil.make(helper.getLevel(), ModDamageTypes.HAMON);
            var hamonEvent = new LivingDamageEvent.Pre(actor, new DamageContainer(hamon, 8F));
            NeoForge.EVENT_BUS.post(hamonEvent);
            var ordinary = new LivingDamageEvent.Pre(actor, new DamageContainer(actor.damageSources().generic(), 8F));
            NeoForge.EVENT_BUS.post(ordinary);
            helper.assertTrue(hamonEvent.getNewDamage() == 4F && ordinary.getNewDamage() == 8F
                            && JojoDefinitions.isAffectedByHamon(actor),
                    "A57_HAMON_HALF: should halve only hamon damage without replacing the native weakness check");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57StandWritesUseTheSelectedStandAndNativeProgress(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "RaceStandActor"); Fixture target = new Fixture(helper, "RaceStandTarget")) {
            actor.author();
            StandPower power = target.stand(ModStands.THE_WORLD.get());
            var data = power.getCurTypeData();
            data._setSkillUnlocked("time_stop", true, false);
            helper.assertTrue(OverwriteMarks.contact(actor, target), "Fixture could not mark the other player");
            var xp = one(Operation.STAND_XP, ModStands.THE_WORLD.getId(), Field.XP, 100);
            helper.assertTrue(RaceOverwrites.release(actor, target, xp) == Code.OK && data.getExp() == 100,
                    "A57_STAND_XP: a marked other Stand did not gain skill experience");
            var ability = new RaceOrder(Operation.STAND_ABILITY, ModStands.THE_WORLD.getId(), 0, "time_stop",
                    Map.of(Field.TRAINING, 50D));
            float goal = ((TrainableAbility) power.getAbility("time_stop")).getMaxTrainingPoints(power) / 2;
            helper.assertTrue(RaceOverwrites.release(actor, target, ability) == Code.OK
                            && data.getAbilityLearningProgressPoints("time_stop") == goal,
                    "A57_STAND_ABILITY: the selected native skill did not reach the requested fraction");
            var resolve = one(Operation.STAND_RESOLVE, ModStands.THE_WORLD.getId(), Field.RESOLVE, 50);
            helper.assertTrue(RaceOverwrites.release(actor, target, resolve) == Code.OK
                            && power.resolveCounter.getResolveValue() == power.resolveCounter.getMaxResolveValue(power) / 2,
                    "A57_STAND_RESOLVE: native resolve was not raised to half its bar");
            helper.assertTrue(RaceOverwrites.authoredRecord(actor, target, Operation.STAND_XP).isEmpty(),
                    "A57_STAND_EVENT: spent experience would be restorable");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57StandSlotWriteLeavesTheOtherStandAlone(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        try (Fixture actor = new Fixture(helper, "RaceStandSlots")) {
            actor.author();
            var base = PowerClass.STAND.attachGet(mob);
            StandPower extra;
            var owner = TheWorldOverHeavenAddon.id("race_slots_test");
            try (var ignored = StandUniqueness.override()) {
                base.setStand(ModStands.MAGICIANS_RED.get());
                helper.assertTrue(StandSlots.enable(mob, owner, 1), "Fixture could not open Stand slot 1");
                extra = StandSlots.power(mob, 1);
                var context = new StandPowerTransitions.TransitionContext(owner, actor);
                helper.assertTrue(StandPowerTransitions.insert(extra, new StandInstance(ModStands.STAR_PLATINUM.get()), context).applied(),
                        "Fixture could not grant the second Stand");
            }
            base.getCurTypeData().setExp(19, base);
            helper.assertTrue(OverwriteMarks.contact(actor, mob), "Fixture could not mark the mob with two Stands");
            var order = new RaceOrder(Operation.STAND_XP, ModStands.STAR_PLATINUM.getId(), 1, "", Map.of(Field.XP, 100D));
            helper.assertTrue(RaceOverwrites.release(actor, mob, order) == Code.OK
                            && extra.getCurTypeData().getExp() == 100 && base.getCurTypeData().getExp() == 19,
                    "A57_STAND_SLOT: the write did not stay in the selected Stand's native progression");
        } finally { mob.discard(); }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57HostilePvpAndProtectionAreRecheckedBeforeCharge(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        try (Fixture actor = new Fixture(helper, "RacePvpActor"); Fixture target = new Fixture(helper, "RacePvpTarget")) {
            actor.author();
            target.body().setPowerType(ModPlayerPowers.HAMON.get());
            helper.assertTrue(OverwriteMarks.contact(actor, target), "Fixture could not mark the other player");
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            server.setPvpAllowed(false);
            var increase = new RaceOrder(Operation.HAMON, ModPlayerPowers.HAMON.get().getId(), 0, "",
                    Map.of(Field.STRENGTH, 5D, Field.CONTROL, 0D, Field.BREATHING, 0D));
            var decrease = new RaceOrder(Operation.HAMON, ModPlayerPowers.HAMON.get().getId(), 0, "",
                    Map.of(Field.STRENGTH, 0D, Field.CONTROL, 0D, Field.BREATHING, 0D));
            helper.assertTrue(RaceOverwrites.release(actor, target, increase) == Code.OK,
                    "A57_FORCE: beneficial marked write incorrectly required PvP or consent");
            long before = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceOverwrites.release(actor, target, decrease) == Code.PVP_OFF && TwohSoulEnergy.get(actor) == before,
                    "A57_PVP: hostile write with PvP off was committed or charged");
            server.setPvpAllowed(true);
            Consumer<RealityOverwriteEvent.Pre> deny = event -> {
                if (event.target() == target && event.operation().equals(Operation.HAMON.id())) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Pre.class, deny);
            try {
                helper.assertTrue(RaceOverwrites.release(actor, target, decrease) == Code.PROTECTED
                                && TwohSoulEnergy.get(actor) == before,
                        "A57_PROTECTED: release ignored the protected area hook or charged souls");
            } finally { NeoForge.EVENT_BUS.unregister(deny); }
            helper.assertTrue(RaceOverwrites.release(actor, target, decrease) == Code.OK
                            && RaceOverwrites.authoredRecord(target, target, Operation.HAMON).isEmpty(),
                    "A57_FORCE: legal hostile write still asked for consent or exposed self-withdrawal");
            PowerEffectImmunity.protect(target);
            try (var ignored = PowerEffectImmunity.register(TheWorldOverHeavenAddon.id("race_test_immunity"), 1_000,
                    new PowerEffectImmunity.Provider() {
                        @Override public PowerEffectImmunity.Mode mode() { return PowerEffectImmunity.Mode.VOID; }
                        @Override public boolean protects(net.minecraft.world.entity.Entity entity) { return entity == target; }
                        @Override public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                            return query.kind() == PowerEffectImmunity.Kind.POWER
                                    ? PowerEffectImmunity.Verdict.VOID : PowerEffectImmunity.Verdict.PASS;
                        }
                        @Override public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) { return test(query); }
                    })) {
                long funds = TwohSoulEnergy.get(actor);
                helper.assertTrue(RaceOverwrites.release(actor, target, increase) == Code.IMMUNE && TwohSoulEnergy.get(actor) == funds,
                        "A57_IMMUNE: POWER immunity failed to stop the write before money changed");
            } finally { PowerEffectImmunity.unprotect(target); }
        } finally {
            server.setPvpAllowed(pvp);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ReplacementTransfersOwnershipAndKeepsNativeDelta(GameTestHelper helper) {
        try (Fixture first = new Fixture(helper, "RaceOwnerFirst"); Fixture second = new Fixture(helper, "RaceOwnerNext");
                Fixture target = new Fixture(helper, "RaceReplaced")) {
            first.author();
            second.author();
            target.body().setPowerType(ModPlayerPowers.HAMON.get());
            var hamon = target.body().getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            helper.assertTrue(OverwriteMarks.contact(first, target) && OverwriteMarks.contact(second, target),
                    "Fixture could not mark the same target from both authors");
            var id = ModPlayerPowers.HAMON.get().getId();
            var one = new RaceOrder(Operation.HAMON, id, 0, "", Map.of(Field.STRENGTH, 5D, Field.CONTROL, 0D, Field.BREATHING, 0D));
            var two = new RaceOrder(Operation.HAMON, id, 0, "", Map.of(Field.STRENGTH, 10D, Field.CONTROL, 0D, Field.BREATHING, 0D));
            helper.assertTrue(RaceOverwrites.release(first, target, one) == Code.OK && RaceOverwrites.release(second, target, two) == Code.OK
                            && hamon.getHamonStrengthLevel() == 10,
                    "A57_REPLACE: a valid second author could not replace the ongoing write");
            helper.assertTrue(RaceOverwrites.restore(first, target, Operation.HAMON) == Code.OWNED_RECORD
                            && RaceOverwrites.restore(second, target, Operation.HAMON) == Code.OK
                            && hamon.getHamonStrengthLevel() == 0,
                    "A57_REPLACE: Restore Truth failed to enforce the latest author or retain the full written delta");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57CorpseRulesUseEngineCapsAndHeadGates(GameTestHelper helper) {
        var strength = Field.STRENGTH.limit();
        var ordinary = TwohCorpseLimits.forParts(strength, Set.of());
        var arm = TwohCorpseLimits.forParts(strength, Set.of(TwohCorpseLimits.part("right_arm")));
        var head = TwohCorpseLimits.forParts(strength, Set.of(TwohCorpseLimits.part("head")));
        var rightEye = TwohCorpseLimits.forParts(Field.TRAINING.limit(), Set.of(TwohCorpseLimits.part("right_eye")));
        helper.assertTrue(ordinary.clamp(60) == 30 && arm.clamp(60) == 60
                        && !ordinary.gates().get("marked_other").available() && head.gates().get("marked_other").available()
                        && rightEye.clamp(100) == 90, "A57_CORPSE: stage-one data did not select the expected native corpse-limits rows");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57ReleaseRechecksAfterPartLoss(GameTestHelper helper) {
        if (!ModList.get().isLoaded("rotp_d4c")) { helper.succeed(); return; }
        try (Fixture actor = new Fixture(helper, "RaceD4c")) {
            actor.author(false);
            actor.body().setPowerType(ModPlayerPowers.HAMON.get());
            var rightArm = TwohCorpseLimits.part("right_arm");
            actor.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(rightArm)));
            actor.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(actor));
            helper.assertTrue(CorpsePower.partIds(actor).contains(rightArm), "A57_CORPSE_PREMISE: D4C did not publish the right arm");
            var order = new RaceOrder(Operation.HAMON, ModPlayerPowers.HAMON.get().getId(), 0, "",
                    Map.of(Field.STRENGTH, 60D, Field.CONTROL, 0D, Field.BREATHING, 0D));
            var quote = RaceOverwrites.preview(actor, actor, order);
            helper.assertTrue(quote.code() == Code.OK && quote.values().get(Field.STRENGTH) == 60,
                    "A57_CORPSE_PREMISE: the right arm did not widen the live order");
            actor.getInventory().setItem(0, ItemStack.EMPTY);
            actor.tickCount = 40;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(actor));
            helper.assertTrue(!CorpsePower.partIds(actor).contains(rightArm), "A57_CORPSE_PREMISE: D4C retained a removed right arm");
            long souls = TwohSoulEnergy.get(actor);
            var hamon = actor.body().getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            helper.assertTrue(RaceOverwrites.release(actor, actor, order, quote) == Code.QUOTE_CHANGED
                            && hamon.getHamonStrengthLevel() == 0 && TwohSoulEnergy.get(actor) == souls,
                    "A57_CORPSE_LOSS: the charged high order survived losing its required part");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a57SpinLoweringAndRestorePreservePractice(GameTestHelper helper) {
        if (!ModList.get().isLoaded("rotp_spin")) {
            helper.succeed();
            return;
        }
        try (Fixture actor = new Fixture(helper, "RaceSpin")) {
            actor.author();
            var id = ResourceLocation.parse("rotp_spin:spin");
            var type = rotp.core.core.JojoRegistries.PLAYER_POWER_TYPES_REG.get(id);
            actor.body().setPowerType(type);
            var data = actor.body().getCurTypeData();
            var original = data.serializeNBT(actor.registryAccess());
            original.putInt("Lesson", 4);
            original.putInt("BallHits", 50);
            original.putInt("Hijacks", 18);
            original.putInt("GoldenHits", 2);
            data.deserializeNBT(actor.registryAccess(), original);
            helper.assertTrue(RaceOverwrites.release(actor, actor, one(Operation.SPIN, id, Field.LESSON, 1)) == Code.OK,
                    "A57_SPIN: lowering the actual Spin class failed");
            CompoundTag after = data.serializeNBT(actor.registryAccess());
            helper.assertTrue(after.getInt("Lesson") == 1 && after.getInt("BallHits") == 0 && after.getInt("GoldenHits") == 0,
                    "A57_SPIN: lowering did not clear native lesson practice");
            after.putInt("Lesson", 2);
            after.putInt("BallHits", 3);
            data.deserializeNBT(actor.registryAccess(), after);
            helper.assertTrue(RaceOverwrites.restore(actor, actor, Operation.SPIN) == Code.OK,
                    "A57_SPIN_RESTORE: the author could not restore the write");
            var restored = data.serializeNBT(actor.registryAccess());
            helper.assertTrue(restored.getInt("Lesson") == 4 && restored.getInt("BallHits") == 53 && restored.getInt("GoldenHits") == 2,
                    "A57_SPIN_RESTORE: native practice was lost or restoration skipped the golden lesson requirement");
        }
        helper.succeed();
    }

    private static RaceOrder one(Operation op, ResourceLocation id, Field field, double value) {
        return new RaceOrder(op, id, 0, "", Map.of(field, value));
    }

    private static RaceOrder trait(Operation op) { return new RaceOrder(op, null, 0, "", Map.of()); }

    static final class Fixture extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;

        Fixture(GameTestHelper helper, String name) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            var cookie = new CommonListenerCookie(getGameProfile(), 0, ClientInformation.createDefault(), false, ConnectionType.NEOFORGE);
            server.getPlayerList().placeNewPlayer(connection, this, cookie);
            setGameMode(GameType.SURVIVAL);
            setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        }

        void author() {
            author(true);
        }

        private void author(boolean allParts) {
            var power = stand(TheWorldOverHeavenAddon.TWOH.get());
            power.getPowerType().summon(this, power);
            TwohSoulEnergy.set(this, 20_000);
            if (allParts && ModList.get().isLoaded("rotp_d4c")) {
                var parts = List.of("ears", "left_eye", "head", "heart", "left_arm", "right_arm", "legs", "thorax", "spine", "right_eye");
                for (int index = 0; index < parts.size(); index++) {
                    var part = TwohCorpseLimits.part(parts.get(index));
                    getInventory().setItem(9 + index, new ItemStack(BuiltInRegistries.ITEM.get(part)));
                }
                tickCount = 20;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(this));
            }
        }

        StandPower stand(rotp.core.powersystem.standpower.type.StandType type) {
            var power = PowerClass.STAND.attachGet(this);
            try (var ignored = StandUniqueness.override()) { power.setStand(type); }
            return power;
        }

        PlayerPower body() { return PowerClass.PLAYER_POWER.attachGet(this); }

        @Override public void close() {
            var power = StandPower.get(this);
            if (power != null) power.setStand(null);
            server.getPlayerList().remove(this);
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
