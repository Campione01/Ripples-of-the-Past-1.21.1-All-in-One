package rotp.addons.d4c;

import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.entity.D4CAnnihilationCloneEntity;
import rotp.addons.d4c.entity.D4CMarkerEntity;
import rotp.addons.d4c.entity.D4CMinionEntity;
import rotp.addons.d4c.travel.D4CDimensionTargets;
import rotp.addons.d4c.travel.D4CDimensionTravelService;
import rotp.addons.d4c.travel.D4CParallelLevels;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CInfiniteSpinGameTests {
    private static final Vec3 FEET = new Vec3(4.5, 3, 3.5);
    private static final ResourceLocation SPIN = ResourceLocation.fromNamespaceAndPath("rotp_t", "infinite_spin");

    private D4CInfiniteSpinGameTests() {}

    @GameTest(template = "empty", batch = "d4c_spin_stand", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void aGoldenNailOnD4CHurtsItsUserThroughLoveTrain(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerPlayer user = player(h);
            StandPower power = StandPower.get(user);
            try {
                h.assertTrue(D4CAddon.D4C.get().summon(user, power), "D4C did not come out");
                var stand = power.getSummonedStandEntity();
                user.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200));
                D4CCorpseService.tickPlayer(user);
                h.assertTrue(stand.hasEffect(D4CAddon.LOVE_TRAIN), "Love Train did not cover the Stand");
                Spin hit = hit(h, shooter(h), stand);
                hit.check(h, user);
                D4CCorpseService.tickPlayer(user);
                pulse(h, user, hit);
                h.assertTrue(user.hasEffect(D4CAddon.LOVE_TRAIN), "The test lost Love Train before the pulse");
                h.assertTrue(Spin.read(user).equals(Spin.read(stand)), "The Stand's rotation diverged from its user's");
            } finally {
                clear(user);
                if (power.isSummoned()) D4CAddon.D4C.get().forceUnsummon(user, power);
                D4CCorpseTestPlayers.discardCreated();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "d4c_spin_swap", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void swappingWithEitherParallelSelfKeepsEachPersonsOwnSpin(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (var scene = new D4CGameTestScene(h, "SpinSwap", true)) {
                ServerPlayer user = scene.owner;
                D4CCorpseTestPlayers.unprotect(user);
                ServerPlayer caster = shooter(h);
                BlockPos floor = user.blockPosition().offset(0, -1, 4);
                BlockState old = h.getLevel().getBlockState(floor);
                try {
                    h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                    Spin own = pulse(h, user, hit(h, caster, user));
                    h.assertTrue(D4CPhase2BService.execute(Mode.SUMMON_MINION, h.getLevel(), user), "No parallel self");
                    var minion = scene.around(D4CMinionEntity.class).getFirst();
                    scene.spawned.add(minion);
                    swap(h, user, minion);
                    own.check(h, user);
                    h.assertTrue(Spin.read(minion).step() == -1 && !hasEffect(minion),
                            "A clean parallel self inherited its owner's spin");
                    user.getPersistentData().putUUID(D4CGameTestScene.ANNIHILATION_TARGET, caster.getUUID());
                    h.assertTrue(D4CPhase2BService.execute(Mode.ANNIHILATION, h.getLevel(), user), "No player clone");
                    var clone = scene.around(D4CAnnihilationCloneEntity.class).getFirst();
                    try {
                        Spin separate = hit(h, caster, clone);
                        swap(h, user, clone);
                        own.check(h, user);
                        separate.check(h, clone);
                    } finally {
                        clear(clone);
                    }
                } finally {
                    clear(user);
                    h.getLevel().setBlockAndUpdate(floor, old);
                }
            } finally {
                D4CCorpseTestPlayers.discardCreated();
            }
            h.succeed();
        });
    }

    private static void swap(GameTestHelper h, ServerPlayer user, LivingEntity other) {
        Vec3 here = user.position();
        Vec3 there = other.position();
        h.assertTrue(D4CPhase2BService.execute(Mode.SWAP_WITH_MINION, h.getLevel(), user)
                && user.position().equals(there) && other.position().equals(here), "Body Swap did not exchange places");
    }

    @GameTest(template = "empty", batch = "d4c_spin_rescue")
    public static void neitherTheSpineNorALostPartWashesOffTheSpin(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer user = player(helper);
            try {
                D4CCorpseTestPlayers.issueWhole(helper, registry, user, 0);
                Spin before = pulse(helper, user, hit(helper, shooter(helper), user));
                D4CWholeCorpseGameTests.spendTheSpine(helper, user);
                before.check(helper, user);
                D4CWholeCorpseGameTests.strike(user, user.damageSources().generic());
                helper.assertTrue(user.isAlive() && D4CWholeCorpse.wasJustSaved(user), "A part did not pay for the blow");
                before.check(helper, user);
            } finally {
                clear(user);
                D4CDeathRescueGameTests.fallen(user).forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_spin_body", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void aNewBodyTakesTheRotationWithItsCorpsePart(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, FEET);
            LivingEntity body = zombie;
            try {
                zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_LEG.get()));
                h.assertTrue(D4CNpcCustody.absorb(zombie, zombie.getMainHandItem()), "Could not take in the leg");
                Spin spin = pulse(h, zombie, hit(h, shooter(h), zombie));
                var drowned = zombie.convertTo(EntityType.DROWNED, true);
                h.assertTrue(drowned != null && zombie.isRemoved() && !zombie.getUUID().equals(drowned.getUUID()),
                        "The conversion did not replace the body");
                body = drowned;
                h.assertTrue(Spin.read(zombie).step() == -1 && !hasEffect(zombie), "The old body kept the rotation");
                h.assertTrue(D4CSaintCorpse.hasAbsorbed(body, D4CAddon.SAINT_CORPSE_LEFT_LEG.get()), "The leg stayed behind");
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(body));
                spin.check(h, body);
                pulse(h, body, spin);
            } finally {
                clear(body);
                D4CSaintCorpse.setAbsorbed(body, Set.of());
                body.discard();
                D4CCorpseTestPlayers.discardCreated();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "d4c_spin_turned_user", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void aUserOfD4CThatTurnsKeepsTheRotationWithTheStand(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, FEET);
            LivingEntity body = zombie;
            try {
                PowerClass.STAND.attachGet(zombie).setStand(D4CAddon.D4C.get());
                Spin spin = pulse(h, zombie, hit(h, shooter(h), zombie));
                body = zombie.convertTo(EntityType.DROWNED, true);
                h.assertTrue(StandPower.get(body) != null && StandPower.get(body).getPowerType() == D4CAddon.D4C.get()
                        && !StandPower.get(zombie).hasPower(), "The setup's D4C did not go over");
                h.assertTrue(Spin.read(zombie).step() == -1 && !hasEffect(zombie), "The old body kept the rotation");
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(body));
                spin.check(h, body);
                pulse(h, body, spin);
            } finally {
                clear(body);
                body.discard();
                D4CCorpseTestPlayers.discardCreated();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "d4c_spin_flag", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 40)
    public static void theFlagAndTheJourneyBackKeepTheNextPulse(GameTestHelper h) {
        withWorlds(h, trip -> {
            ServerPlayer user = trip.user();
            StandPower power = StandPower.get(user);
            h.assertTrue(D4CAddon.D4C.get().summon(user, power), "D4C did not come out");
            Spin before = pulse(h, user, hit(h, trip.caster(), user));
            h.assertTrue(D4CPhase2BService.execute(Mode.FLAG_TRAVEL, trip.end(), user), "No travel flag");
            var flag = trip.end().getEntitiesOfClass(D4CMarkerEntity.class, user.getBoundingBox().inflate(3),
                    marker -> marker.mode() == D4CMarkerEntity.Mode.FLAG && user.getUUID().equals(marker.ownerId())).getFirst();
            try {
                for (int i = 0; i < D4CPhase2BSpec.PORTAL_ARM_TICKS; i++) flag.tick();
                cross(user);
                h.assertTrue(user.level() == trip.parallel() && !power.isSummoned(), "The flag did not recall D4C and cross");
                user.hasChangedDimension();
                before.check(h, user);
                Spin away = pulse(h, user, before);
                var back = D4CDimensionTravelService.planTravel(user);
                h.assertTrue(back.successful() && D4CDimensionTravelService.executeTravel(user, power, back.plan())
                        && user.level() == trip.end(), "Travel between two blocks did not bring the player home");
                user.hasChangedDimension();
                away.check(h, user);
                pulse(h, user, away);
            } finally {
                flag.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = "d4c_spin_target", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void anotherTravelersTargetAndTheCorpseFinderKeepTheSpin(GameTestHelper h) {
        withWorlds(h, trip -> {
            var user = trip.user();
            var owner = D4CCorpseTestPlayers.silent(h, "SpinPull", FEET.add(0, 0, -2));
            enter(owner, trip.end(), user.blockPosition().north(2));
            PowerClass.STAND.attachGet(owner).setStand(D4CAddon.D4C.get());
            BlockPos home = BlockPos.containing(h.absoluteVec(FEET));
            Spin before = pulse(h, user, hit(h, trip.caster(), user));
            h.assertTrue(D4CDimensionTravelService.teleportTarget(owner, user) && user.level() == trip.parallel(),
                    "The selected target did not travel");
            user.hasChangedDimension();
            before.check(h, user);
            Spin away = pulse(h, user, before);
            D4CCorpseFinderService.setTarget(user, D4CAddon.SAINT_CORPSE_HEART.get(), home.below());
            user.server.getCommands().performPrefixedCommand(
                    user.createCommandSourceStack().withPermission(2).withSuppressedOutput(), "corpseadmin teleport");
            h.assertTrue(user.level() == h.getLevel() && user.blockPosition().equals(home), "The finder missed its target");
            user.hasChangedDimension();
            away.check(h, user);
            pulse(h, user, away);
        });
    }

    static void cross(LivingEntity body) {
        ServerLevel level = (ServerLevel) body.level();
        BlockPos feet = body.blockPosition();
        level.getBlockState(feet).entityInside(level, feet, body);
        D4CDimensionTravelService.tick();
    }

    record Journey(ServerLevel end, ServerLevel parallel, ServerPlayer user, ServerPlayer caster) {}

    private static void enter(ServerPlayer player, ServerLevel level, BlockPos feet) {
        player.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, Set.of(), 0, 0);
        player.hasChangedDimension();
        player.setNoGravity(true);
    }

    private static void withWorlds(GameTestHelper helper, Consumer<Journey> test) {
        withWorlds(helper, false, test);
    }

    static void withWorlds(GameTestHelper helper, boolean movingMob, Consumer<Journey> test) {
        var server = helper.getLevel().getServer();
        ServerLevel end = server.getLevel(D4CDimensionTargets.levelKey(D4CDimensionTargets.END));
        ServerLevel parallel = server.getLevel(D4CDimensionTargets.levelKey(
                D4CParallelLevels.parallelIdOf(D4CDimensionTargets.END)));
        helper.assertTrue(end != null && parallel != null, "The End and its parallel must be loaded");
        BlockPos origin = BlockPos.containing(helper.absoluteVec(FEET));
        BlockPos feet = new BlockPos(origin.getX(), 110, origin.getZ());
        new GameTestChunkTickets(helper, end).coverAround(feet, 16).whenTicking(() -> {}, () ->
                new GameTestChunkTickets(helper, parallel).coverAround(feet, 16).whenTicking(() -> {}, h -> {
                    if (movingMob) {
                        // A mob crossing also needs both entity indexes, which can lag the ticking chunks.
                        h.startSequence().thenWaitUntil(() -> ChunkPos.rangeClosed(new ChunkPos(feet), 1).forEach(chunk ->
                                h.assertTrue(end.areEntitiesLoaded(chunk.toLong()) && parallel.areEntitiesLoaded(chunk.toLong()),
                                        "Waiting for mob data in " + chunk)))
                                .thenExecute(() -> visit(h, end, parallel, feet, test));
                    } else {
                        visit(h, end, parallel, feet, test);
                    }
                }));
    }

    private static void visit(GameTestHelper h, ServerLevel end, ServerLevel parallel, BlockPos feet, Consumer<Journey> test) {
        BlockState[] here = passage(end, feet);
        BlockState[] there = passage(parallel, feet);
        ServerPlayer user = player(h);
        try {
            ServerPlayer caster = shooter(h);
            enter(user, end, feet);
            enter(caster, end, feet.east(2));
            test.accept(new Journey(end, parallel, user, caster));
        } finally {
            clear(user);
            D4CCorpseTestPlayers.discardCreated();
            for (int i = 0; i < here.length; i++) {
                end.setBlockAndUpdate(feet.above(i - 1), here[i]);
                parallel.setBlockAndUpdate(feet.above(i - 1), there[i]);
            }
        }
        h.succeed();
    }

    private static BlockState[] passage(ServerLevel level, BlockPos feet) {
        var before = new BlockState[4];
        for (int i = 0; i < before.length; i++) {
            BlockPos at = feet.above(i - 1);
            before[i] = level.getBlockState(at);
            level.setBlockAndUpdate(at, (i == 0 || i == 3 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        return before;
    }

    private static ServerPlayer player(GameTestHelper h) {
        var player = D4CCorpseTestPlayers.silent(h, "SpinUser", FEET);
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(D4CAddon.D4C.get());
        power.skipProgression();
        return player;
    }

    private static ServerPlayer shooter(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded("rotp_t"), "The Infinite Spin tests require Tusk");
        var caster = D4CCorpseTestPlayers.silent(h, "SpinCaster", FEET.add(2, 0, 0));
        var tusk = StandInstance.fromExistingStandId(D4CCorpseAwakenings.TUSK);
        h.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(caster), tusk).applied(), "No Tusk");
        return caster;
    }

    // The hit entry receives the nail's launch state even when its rider has spent the gauge.
    static Spin hit(GameTestHelper h, LivingEntity caster, LivingEntity target) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_t", "nail"))
                .orElseThrow();
        Projectile nail = (Projectile) type.create(caster.level());
        CompoundTag saved = nail.saveWithoutId(new CompoundTag());
        saved.putInt("TuskAct", 3);
        saved.putBoolean("InfiniteNail", true);
        saved.putBoolean("CarrierGolden", true);
        nail.load(saved);
        nail.setOwner(caster);
        try {
            Class.forName("rotp.addons.tusk.ability.Act4Nails").getMethod("impact", LivingEntity.class, Entity.class,
                    Entity.class).invoke(null, caster, nail, target);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Could not land the ACT4 nail", failure);
        }
        Spin spin = Spin.read(target);
        h.assertTrue(caster.getUUID().equals(spin.owner()) && spin.step() == 0, "The nail did not start the rotation");
        spin.check(h, target);
        return spin;
    }

    static Spin pulse(GameTestHelper h, LivingEntity body, Spin before) {
        float health = body.getHealth();
        var server = h.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            body.tickCount += 10 - body.tickCount % 10;
            if (body instanceof ServerPlayer player) player.doTick();
            else body.tick();
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(body));
        } finally {
            server.setPvpAllowed(pvp);
        }
        var damage = body.getLastDamageSource();
        h.assertTrue(body.getHealth() < health && damage != null && damage.is(ResourceKey.create(Registries.DAMAGE_TYPE, SPIN)),
                "No Infinite Spin damage in " + body.level().dimension().location());
        var next = new Spin(before.owner(), before.start(), before.step() + 1);
        next.check(h, body);
        return next;
    }

    static boolean hasEffect(LivingEntity body) {
        return body.hasEffect(BuiltInRegistries.MOB_EFFECT.getHolder(SPIN).orElseThrow());
    }

    static void clear(LivingEntity body) {
        effect("clear", body);
    }

    private static Object effect(String method, LivingEntity body) {
        try {
            return Class.forName("rotp.addons.tusk.effect.InfiniteSpinEffect").getMethod(method, LivingEntity.class)
                    .invoke(null, body);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(method, failure);
        }
    }

    record Spin(UUID owner, long start, int step) {
        static Spin read(LivingEntity body) {
            return new Spin((UUID) effect("owner", body), (long) effect("startedAt", body), (int) effect("step", body));
        }

        void check(GameTestHelper h, LivingEntity body) {
            Spin now = read(body);
            h.assertTrue(equals(now) && hasEffect(body) && (boolean) effect("isGolden", body),
                    "Expected the same golden rotation on " + body + " (" + this + "), found " + now);
        }
    }
}
