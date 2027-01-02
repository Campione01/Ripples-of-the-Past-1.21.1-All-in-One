package rotp.addons.tubularbells;

import static rotp.addons.tubularbells.TubularBellsAddon.*;

import java.lang.reflect.Method;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class TubularBellsGameTests {
    private TubularBellsGameTests() {}

    private static Mob caster(GameTestHelper h, Item item) {
        Mob user = h.spawnWithNoFreeWill(EntityType.VILLAGER, 3, 2, 5);
        user.setYRot(0);
        user.setYHeadRot(0);
        user.setXRot(0);
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(STAND.get());
        power.setStamina(power.getMaxStamina());
        h.assertTrue(STAND.get().summon(user, power) && power.isSummoned()
                && power.getSummonedStandEntity() == null, "Expected an active bodyless Stand");
        return user;
    }

    private static Mob mark(GameTestHelper h, Mob user) {
        Mob victim = h.spawnWithNoFreeWill(EntityType.VILLAGER, 3, 2, 10);
        user.setTarget(victim);
        h.assertTrue(BellActions.tag(user, victim) && Scent.remaining(user) == 400
                && StandPower.get(user).isAbilityOnCooldown(SCENT.getPath()), "Scent not registered");
        return victim;
    }

    private static BalloonEntity release(GameTestHelper h, Mob user, BalloonForm form, Vec3 origin) {
        BalloonEntity b = new BalloonEntity(BALLOON.get(), h.getLevel());
        b.launch(user, form, origin);
        h.assertTrue(h.getLevel().addFreshEntity(b), "Could not launch fixture balloon");
        BellState.track(user, b);
        return b;
    }

    private static void finish(GameTestHelper h, Mob user, BalloonForm form, Vec3 aim) {
        h.assertTrue(BellActions.inflate(user, form, aim), "Could not begin inflation of " + form);
        BellState.get(user).releaseAt = h.getLevel().getGameTime();
        BellActions.tick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(user));
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aNarrowHallStillReleasesTheWholeFlock(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        user.setPos(h.absoluteVec(new Vec3(3.5, 2, 5.5)));
        mark(h, user);
        for (int x : new int[]{2, 4}) {
            for (int z = 4; z <= 7; z++) {
                for (int y = 2; y <= 5; y++) h.setBlock(x, y, z, Blocks.STONE);
            }
        }
        for (BalloonForm form : new BalloonForm[]{BalloonForm.DOG, BalloonForm.SWAN}) {
            user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_INGOT));
            finish(h, user, form, Vec3.ZERO);
            var group = BellState.active(user);
            h.assertTrue(group.size() == (form == BalloonForm.DOG ? 3 : 2), "Missing animals in the hall");
            for (BalloonEntity animal : group) {
                Vec3 start = animal.position();
                animal.tick();
                h.assertTrue(h.getLevel().noBlockCollision(animal, animal.getBoundingBox())
                                && !animal.position().equals(start), "A launched " + form + " stayed inside the wall");
                animal.discard();
            }
        }
        h.succeed();
    }

    // A trap is hung up to 8 blocks away at size 1; the user's body size scales it.
    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aTrapIsHungAsFarAsTheUsersBodySizeReaches(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        for (double size : new double[]{0.5, 1, 2}) {
            user.getAttribute(Attributes.SCALE).setBaseValue(size);
            boolean near = hangsTrap(user, 6);
            boolean far = hangsTrap(user, 10);
            h.assertTrue(near == size >= 1 && far == size > 1, "At size " + size
                    + " a trap was hung 6 blocks away: " + near + ", 10 blocks away: " + far);
        }
        h.succeed();
    }

    private static boolean hangsTrap(Mob user, double away) {
        boolean hung = BellActions.inflate(user, BalloonForm.PLATE, user.position().add(0, 0, away));
        BellState.get(user).breath = null;
        return hung;
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aSealedMouthCannotSpendTheSheet(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        user.setPos(h.absoluteVec(new Vec3(3.5, 2, 5.5)));
        for (int x = 2; x <= 4; x++) h.setBlock(x, 3, 6, Blocks.STONE);
        finish(h, user, BalloonForm.SWAN, Vec3.ZERO);
        h.assertTrue(BellState.active(user).isEmpty() && user.getMainHandItem().getCount() == 1
                        && !StandPower.get(user).isAbilityOnCooldown(SWANS.getPath()),
                "No clear launch point, but the swans still cost a sheet");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aPuncturedFlockReturnsOneSheetWithoutItsOwner(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_TRAPDOOR);
        finish(h, user, BalloonForm.SWAN, Vec3.ZERO);
        var birds = BellState.active(user);
        h.assertTrue(birds.size() == 2, "No paid flock");
        user.discard();
        for (BalloonEntity bird : birds) {
            bird.load(bird.saveWithoutId(new CompoundTag()));
            h.assertTrue(bird.getOwner() == null && bird.hurt(h.getLevel().damageSources().generic(), 5),
                    "The unowned swan could not be punctured");
            for (int tick = 0; tick < 5; tick++) bird.tick();
        }
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
        h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.IRON_TRAPDOOR)
                        && drops.getFirst().getItem().getCount() == 1,
                "Two unowned swans did not return exactly one paid trapdoor");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aVetoedBalloonCannotChargeOrGuard(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        StandPower power = StandPower.get(user);
        float stamina = power.getStamina();
        double speed = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> deny = event -> {
            if (event.getEntity() instanceof BalloonEntity balloon && balloon.ownedBy(user)) event.setCanceled(true);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(deny);
        try {
            finish(h, user, BalloonForm.SWAN, Vec3.ZERO);
            h.assertTrue(power.getStamina() == stamina && !power.isAbilityOnCooldown(SWANS.getPath())
                            && user.getMainHandItem().is(Items.IRON_INGOT) && BellState.active(user).isEmpty(),
                    "The rejected flock still spent metal, stamina or cooldown");
            finish(h, user, BalloonForm.CUSHION, Vec3.ZERO);
            h.assertTrue(!BellActions.guarding(user) && user.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed
                            && user.getMainHandItem().is(Items.IRON_INGOT),
                    "A rejected cushion still raised the guard");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(deny);
        }
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aRoofStopsTheTrapBeforePayment(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        for (int z = 5; z <= 11; z++) h.setBlock(3, 4, z, Blocks.STONE);
        finish(h, user, BalloonForm.PLATE, user.position().add(0, 0, 5));
        h.assertTrue(user.getMainHandItem().getCount() == 1 && BellState.active(user).isEmpty()
                        && !StandPower.get(user).isAbilityOnCooldown(TRAP.getPath()),
                "A plate rose through a solid roof");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aNewWallStopsARisingTrap(GameTestHelper h) {
        Mob user = caster(h, Items.CHAIN);
        finish(h, user, BalloonForm.PLATE, user.position().add(0, 0, 5));
        BalloonEntity trap = BellState.active(user).getFirst();
        trap.tick();
        for (int y = 2; y <= 6; y++) h.setBlock(3, y, 8, Blocks.STONE);
        for (int i = 0; i < 12 && !trap.isRemoved(); i++) trap.tick();
        h.assertTrue(trap.getZ() < h.absoluteVec(new Vec3(3, 2, 8)).z && BellState.active(user).isEmpty(),
                "A new obstruction did not stop the trap in flight");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void anUnloadedDogKeepsItsSlotUntilDestroyed(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_NUGGET);
        for (int i = 0; i < 3; i++) release(h, user, BalloonForm.DOG, user.position().add(i, 1, 1));
        BalloonEntity last = release(h, user, BalloonForm.DOG, user.position().add(0, 1, 2));
        CompoundTag saved = last.saveWithoutId(new CompoundTag());
        last.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
        h.assertTrue(BellState.active(user).size() == 3 && !BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO),
                "Unloading the fourth dog freed its slot");
        BalloonEntity restored = new BalloonEntity(BALLOON.get(), h.getLevel());
        restored.load(saved);
        h.assertTrue(h.getLevel().addFreshEntity(restored) && BellState.active(user).size() == 4,
                "The restored dog did not find its reservation");
        restored.discard();
        h.assertTrue(BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO),
                "Destroying the restored dog did not free its slot");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void absentOwnerDoesNotKeepSpentReservations(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_NUGGET);
        for (int i = 0; i < 4; i++) release(h, user, BalloonForm.DOG, user.position().add(i, 1, 1));
        var pack = BellState.active(user);
        user.discard();
        for (BalloonEntity dog : pack) dog.discard();
        h.assertTrue(!BellState.get(user).serializeNBT(h.getLevel().registryAccess()).hasUUID("Balloon0"),
                "Destroyed dogs left stale UUIDs on the absent owner");
        Mob returned = EntityType.VILLAGER.create(h.getLevel());
        returned.setUUID(user.getUUID());
        returned.setPos(user.position());
        returned.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_NUGGET));
        StandPower power = PowerClass.STAND.attachGet(returned);
        power.setStand(STAND.get());
        h.assertTrue(STAND.get().summon(returned, power) && BellActions.inflate(returned, BalloonForm.DOG, Vec3.ZERO),
                "The absent owner's next pack is locked out by destroyed dogs");
        h.succeed();
    }

    private static final TicketType<ChunkPos> ASKED_FOR = TicketType.create(MOD_ID + ":gametest_unfinished",
            (first, second) -> Long.compare(first.toLong(), second.toLong()));

    // A dog blown over the edge of land that is asked for and still being made. A look at its blocks holds the server up.
    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, timeoutTicks = 20)
    public static void landStillBeingMadeIsNotBlownInto(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerChunkCache chunks = level.getChunkSource();
        ChunkPos ground = new ChunkPos(h.absolutePos(BlockPos.ZERO).offset(0, 0, 65536));
        ChunkPos land = new ChunkPos(ground.x + 1, ground.z);
        level.getChunk(ground.x, ground.z);

        ServerPlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "tbb-edge"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(land.getMinBlockX() - 0.5, 100, land.getMiddleBlockZ() + 0.5);
        player.setYRot(-90);
        player.setYHeadRot(-90);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_NUGGET));
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(STAND.get());
        power.setStamina(power.getMaxStamina());
        h.assertTrue(STAND.get().summon(player, power), "Setup: the Stand is not out");
        float stamina = power.getStamina();
        chunks.addRegionTicket(ASKED_FOR, land, 0, land);
        try {
            Method update = ServerChunkCache.class.getDeclaredMethod("runDistanceManagerUpdates");
            update.setAccessible(true);
            update.invoke(chunks);
            h.assertTrue(chunks.hasChunk(land.x, land.z) && chunks.getChunkNow(land.x, land.z) == null,
                    "Setup: the land must be asked for and not there yet");
            blowDog(h, player);
            h.assertTrue(chunks.getChunkNow(land.x, land.z) == null, "The server waited for the land");
            h.assertTrue(BellState.active(player).isEmpty() && player.getMainHandItem().getCount() == 1
                            && power.getStamina() == stamina && !power.isAbilityOnCooldown(DOG.getPath()),
                    "No dog was blown, and it was paid for");

            level.getChunk(land.x, land.z);
            blowDog(h, player);
            h.assertTrue(BellState.active(player).size() == 1 && player.getMainHandItem().isEmpty(),
                    "At the same place no dog is blown once the land is there");
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ServerChunkCache.runDistanceManagerUpdates is not reachable", e);
        }
        finally {
            BellState.active(player).forEach(BalloonEntity::discard);
            chunks.removeRegionTicket(ASKED_FOR, land, 0, land);
        }
        h.succeed();
    }

    // The key press, then the end of the breath.
    private static void blowDog(GameTestHelper h, ServerPlayer player) {
        StandPower.get(player).getAbility(DOG.getPath()).onKeyPress(h.getLevel(), player, null,
                InputMethod.CLICK, 0, BufferingState.clickOnly());
        h.assertTrue(BellActions.inflating(player), "Setup: the breath did not begin");
        BellState.get(player).releaseAt = h.getLevel().getGameTime();
        BellActions.tick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(player));
    }

    private static HeldInput hold(Mob user, ResourceLocation key) {
        return StandPower.get(user).getAbility(key.getPath()).onKeyPress(user.level(), user, null,
                InputMethod.HOLD, 0, BufferingState.clickOnly());
    }

    // R775: a held trap whose release a time stop holds back ends unpaid, with its metal kept
    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aBlockedReleaseEndsTheHeldTrapUnpaid(GameTestHelper h) {
        Mob user = caster(h, Items.HEAVY_WEIGHTED_PRESSURE_PLATE);
        var hold = AbilityInput.keyPressMob(StandPower.get(user).getAbility(TRAP.getPath()), user, null, InputMethod.HOLD);
        h.assertTrue(hold != null && hold.action == BellState.get(user).breath && BellActions.inflating(user),
                "Fixture: no held trap breath");
        var server = h.getLevel().getServer();
        var stop = TimeFlowFields.add(server, new TimeFlowFields.Field(id("trap_test"),
                TimeFlowFields.Scope.area(user.level().dimension(), user.chunkPosition(), 0),
                TimeFlowFields.STILL_RATE, entity -> entity == user));
        try {
            h.assertTrue(EntityTimeRates.isPersonallyFrozen(user), "The trap user was not frozen");
            AbilityInput.keyRelease(hold.keyId, user);
        }
        finally {
            TimeFlowFields.remove(server, stop);
        }
        h.assertTrue(!user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.containsKey(hold.keyId)
                && !BellActions.inflating(user), "A withheld release left the trap held");
        h.runAfterDelay(15, () -> {
            h.assertTrue(!BellActions.inflating(user) && BellState.active(user).isEmpty()
                            && !user.getMainHandItem().isEmpty() && !StandPower.get(user).isAbilityOnCooldown(TRAP.getPath()),
                    "A blocked release left the trap breath held, or paid for it");
            h.succeed();
        });
    }

    // R775: a cured Cream Starter blindness takes its airway seal with it
    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aCuredBlindnessTakesItsAirwaySealAlong(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        BellState.get(user).sealedUntil = h.getLevel().getGameTime() + 400;
        user.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 400));
        h.assertTrue(Airway.blocked(user), "Fixture: the seal does not block the airway");
        user.removeEffect(MobEffects.BLINDNESS);
        user.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 400));
        h.assertTrue(!Airway.blocked(user), "An unrelated blindness after a cure blocked the airway");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void metalRequired(GameTestHelper h) {
        Mob user = caster(h, Items.STICK);
        for (BalloonForm form : BalloonForm.values()) {
            h.assertTrue(!BellActions.inflate(user, form, user.position()), "Free metal for " + form);
        }
        h.assertTrue(!BellActions.inflating(user) && BellState.active(user).isEmpty()
                && !BellActions.guarding(user), "A refused cast changed state");
        ItemStack gear = new ItemStack(Items.IRON_PICKAXE);
        user.setItemSlot(EquipmentSlot.MAINHAND, gear);
        h.assertTrue(BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO) && gear.getDamageValue() == 0,
                "Only completed inflation should remove metal");
        h.runAfterDelay(12, () -> {
            h.assertTrue(gear.getDamageValue() == 2, "A dog must remove two points of metal");
            h.assertTrue(BellActions.inflate(user, BalloonForm.SWAN, Vec3.ZERO), "Swans refused");
        });
        h.runAfterDelay(22, () -> {
            h.assertTrue(gear.getDamageValue() == 5, "Two swans must remove three points of metal");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void interruptedInflation(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        StandPower power = StandPower.get(user);
        h.assertTrue(BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO), "Cannot start breath");
        h.runAfterDelay(4, () -> user.knockback(0.1, 1, 0));
        h.runAfterDelay(12, () -> {
            h.assertTrue(!BellActions.inflating(user) && user.getMainHandItem().is(Items.IRON_INGOT)
                    && !power.isAbilityOnCooldown(DOG.getPath()) && BellState.active(user).isEmpty(),
                    "Knockback must cancel before payment or deployment");
            HeldInput guard = hold(user, GUARD);
            h.assertTrue(guard != null, "Could not begin cushion");
            guard.onKeyRelease(user);
            h.assertTrue(!BellActions.inflating(user) && !BellActions.guarding(user)
                    && user.getMainHandItem().getCount() == 1, "A short guard hold must leave the ingot intact");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void dogImpact(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_NUGGET);
        Mob victim = mark(h, user);
        StandPower power = StandPower.get(user);
        power.getAbility(DOG.getPath()).onKeyPress(user.level(), user, null,
                InputMethod.CLICK, 0, BufferingState.clickOnly());
        h.assertTrue(user.getMainHandItem().getCount() == 1 && !power.isAbilityOnCooldown(DOG.getPath())
                && BellState.remainingBreath(user) == 10, "Breath must start before payment");
        h.runAfterDelay(8, () -> h.assertTrue(BellState.active(user).isEmpty(), "Premature dog release"));
        h.runAfterDelay(12, () -> h.assertTrue(BellState.active(user).size() == 1
                && user.getMainHandItem().isEmpty() && power.isAbilityOnCooldown(DOG.getPath()),
                "The dog must consume the nail and start cooldown on release"));
        h.runAfterDelay(31, () -> {
            h.assertTrue(victim.getHealth() <= 11 && victim.hasEffect(ModStatusEffects.BLEEDING)
                    && victim.getEffect(ModStatusEffects.BLEEDING).getDuration() >= 65
                    && BellState.active(user).isEmpty(), "Expected piercing reversion and four seconds of bleeding");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void swanImpact(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        Mob victim = mark(h, user);
        for (int x = 1; x <= 5; x++) {
            for (int y = 2; y <= 4; y++) h.setBlock(x, y, 8, Blocks.STONE);
        }
        h.assertTrue(BellActions.inflate(user, BalloonForm.SWAN, Vec3.ZERO) && user.getMainHandItem().getCount() == 1
                && BellState.remainingBreath(user) == 8 && BellState.active(user).isEmpty(), "Swans need a breath");
        h.runAfterDelay(10, () -> h.assertTrue(user.getMainHandItem().isEmpty()
                && BellState.active(user).size() == 2 && StandPower.get(user).isAbilityOnCooldown(SWANS.getPath()),
                "One ingot must release two swans"));
        h.runAfterDelay(50, () -> {
            h.assertTrue(victim.getHealth() == 2 && BellState.active(user).isEmpty(),
                    "Both swans must clear the wall and cut for nine each");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void trapImpact(GameTestHelper h) {
        Mob user = caster(h, Items.HEAVY_WEIGHTED_PRESSURE_PLATE);
        Mob victim = mark(h, user);
        HeldInput hold = hold(user, TRAP);
        h.assertTrue(hold != null && BellState.remainingBreath(user) == 10, "Trap breath must start on hold");
        h.runAfterDelay(12, () -> {
            h.assertTrue(BellState.breathFrame(user, 0) == 7 && BellState.active(user).isEmpty()
                    && !user.getMainHandItem().isEmpty(), "Keep the pose and metal until release");
            hold.onKeyRelease(user);
        });
        h.runAfterDelay(14, () -> {
            BalloonEntity trap = BellState.active(user).getFirst();
            h.assertTrue(trap.form() == BalloonForm.PLATE && trap.rising()
                    && trap.position().distanceTo(user.getEyePosition()) < 2
                    && StandPower.get(user).isAbilityOnCooldown(TRAP.getPath()), "Plate must start at the mouth");
        });
        h.runAfterDelay(20, () -> {
            BalloonEntity trap = BellState.active(user).getFirst();
            h.assertTrue(trap.rising() && trap.getY() > user.getEyeY() && victim.getHealth() == 20,
                    "The floating trap must not trigger en route");
        });
        // The glass tests the cut on descent. Placing it in the ascent path now stops the plate.
        h.onEachTick(() -> {
            var deployed = BellState.active(user);
            if (deployed.isEmpty() || deployed.getFirst().rising()) return;
            h.setBlock(3, 4, 10, Blocks.GLASS);
            victim.setNoAi(false);
        });
        h.runAfterDelay(28, () -> {
            h.assertTrue(victim.getHealth() == 6 && victim.hasEffect(ModStatusEffects.STUN)
                    && victim.getEffect(ModStatusEffects.STUN).getDuration() >= 15
                    && h.getBlockState(new net.minecraft.core.BlockPos(3, 4, 10)).isAir(),
                    "The falling plate should break glass, hit for fourteen and stun for a second");
            h.succeed();
        });
    }

    // R775: a plate cuts a wooden door only where it may break both halves, as breaking one takes the other along
    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aPlateLeavesADoorWhoseOtherHalfItMayNotBreak(GameTestHelper h) {
        Mob user = caster(h, Items.HEAVY_WEIGHTED_PRESSURE_PLATE);
        Mob victim = mark(h, user);
        var lower = new net.minecraft.core.BlockPos(3, 2, 8);
        var upper = h.absolutePos(lower.above());
        h.setBlock(lower, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.NORTH));
        h.setBlock(lower.above(), Blocks.OAK_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.NORTH)
                .setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                        net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        BalloonEntity plate = BALLOON.get().create(h.getLevel());
        Vec3 aim = victim.getBoundingBox().getCenter();
        plate.launch(user, BalloonForm.PLATE, aim.add(0, 0, -4));
        plate.setPos(aim.add(0, -plate.getBbHeight() / 2.0D, -4));
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent> guard = event -> {
            if (event.getPos().equals(upper)) {
                event.setCanceled(true);
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(guard);
        try {
            h.assertTrue(!MetalReversion.reachable(h.getLevel(), plate, user, victim)
                            && h.getBlockState(lower).is(Blocks.OAK_DOOR) && h.getBlockState(lower.above()).is(Blocks.OAK_DOOR),
                    "The plate cut a door whose other half it may not break");
        }
        finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(guard);
        }
        h.assertTrue(MetalReversion.reachable(h.getLevel(), plate, user, victim) && h.getBlockState(lower).isAir(),
                "Fixture: the plate does not cut the lower half of the door");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void spikeTrap(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_BARS);
        Mob victim = mark(h, user);
        h.assertTrue(BellActions.inflate(user, BalloonForm.PLATE, victim.position().add(2.9, 0, 0)),
                "Cannot start spike trap");
        h.runAfterDelay(12, () -> {
            BalloonEntity trap = BellState.active(user).getFirst();
            h.assertTrue(trap.form() == BalloonForm.SPIKE && trap.material().is(Items.IRON_BARS),
                    "Bars must still be the metal in the inflated spike");
        });
        h.runAfterDelay(26, () -> {
            h.assertTrue(victim.getHealth() == 6, "Mine did not strike inside the three-block radius");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void spikeReturnsChain(GameTestHelper h) {
        Mob user = caster(h, Items.CHAIN);
        Vec3 anchor = user.position().add(0, 3, 6);
        h.assertTrue(BellActions.inflate(user, BalloonForm.PLATE, anchor.add(0, -3, 0)), "Cannot inflate chain");
        h.runAfterDelay(25, () -> {
            BalloonEntity trap = BellState.active(user).getFirst();
            h.assertTrue(!trap.rising() && trap.position().distanceTo(anchor) < 0.01 && trap.material().is(Items.CHAIN),
                    "Chain did not reach the designated anchor");
            trap.hurt(user.damageSources().generic(), 7);
            h.assertTrue(!trap.reverting(), "Trap should withstand seven damage");
            trap.hurt(user.damageSources().generic(), 1);
            h.assertTrue(trap.reverting() && trap.material().is(Items.CHAIN), "Broken chain changed material");
        });
        h.runAfterDelay(32, () -> {
            var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
            h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.CHAIN)
                    && drops.getFirst().getItem().getCount() == 1, "Return the paid chain once");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void swansShareOneSheet(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_TRAPDOOR);
        h.assertTrue(BellActions.inflate(user, BalloonForm.SWAN, Vec3.ZERO), "Cannot inflate sheet");
        h.runAfterDelay(10, () -> {
            var pair = BellState.active(user);
            h.assertTrue(pair.size() == 2, "Expected two swans");
            for (BalloonEntity bird : pair) {
                bird.hurt(user.damageSources().generic(), 4);
                h.assertTrue(!bird.reverting(), "Swan should withstand four damage");
                bird.hurt(user.damageSources().generic(), 1);
                h.assertTrue(bird.reverting(), "Swan should burst at five");
            }
        });
        h.runAfterDelay(17, () -> {
            var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
            h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.IRON_TRAPDOOR)
                    && drops.getFirst().getItem().getCount() == 1, "Two birds cannot duplicate one shutter");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void gapFlight(GameTestHelper h) {
        Mob user = caster(h, Items.AIR);
        Mob victim = mark(h, user);
        for (int x = 1; x <= 5; x++) {
            for (int y = 2; y <= 5; y++) h.setBlock(x, y, 8, Blocks.STONE);
        }
        h.setBlock(3, 2, 8, Blocks.IRON_BARS);
        release(h, user, BalloonForm.DOG, h.absoluteVec(new Vec3(3.5, 2.18, 6.5)));
        h.runAfterDelay(19, () -> {
            h.assertTrue(victim.hasEffect(ModStatusEffects.BLEEDING), "A dog must squeeze through barred gaps");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void remoteRevert(GameTestHelper h) {
        Mob user = caster(h, Items.AIR);
        Mob victim = mark(h, user);
        Vec3 point = victim.position().add(1.5, 0.5, 0);
        BalloonEntity first = release(h, user, BalloonForm.DOG, point);
        BalloonEntity second = release(h, user, BalloonForm.PLATE, point.add(0, 0, 1));
        Mob distant = h.spawnWithNoFreeWill(EntityType.VILLAGER, 11, 2, 10);
        h.assertTrue(BellActions.revert(user) && first.reverting() && second.reverting()
                && victim.getHealth() == 4 && distant.getHealth() == 20
                && StandPower.get(user).getAbilityCooldown(REVERT.getPath()) == 60,
                "Remote reversion must spend the whole swarm and deal local shard damage");
        h.runAfterDelay(7, () -> {
            h.assertTrue(first.isRemoved() && second.isRemoved() && BellState.active(user).isEmpty(),
                    "Spent shrapnel remained active");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void balloonExpiry(GameTestHelper h) {
        Mob user = caster(h, Items.AIR);
        BalloonEntity balloon = release(h, user, BalloonForm.DOG, user.position().add(0, 1, 1));
        CompoundTag saved = balloon.saveWithoutId(new CompoundTag());
        saved.putInt("Age", 599);
        balloon.load(saved);
        h.runAfterDelay(2, () -> {
            h.assertTrue(balloon.isRemoved() && BellState.active(user).isEmpty(), "Age 600 must retire the hunter");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void activeLimits(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        for (int i = 0; i < 4; i++) release(h, user, BalloonForm.DOG, user.position().add(i, 1, 1));
        h.assertTrue(!BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO), "Fifth dog");
        for (int i = 0; i < 2; i++) release(h, user, BalloonForm.SPIKE, user.position().add(i, 4, 1));
        h.assertTrue(!BellActions.inflate(user, BalloonForm.PLATE, user.position())
                && !BellActions.inflate(user, BalloonForm.SWAN, Vec3.ZERO)
                && user.getMainHandItem().getCount() == 1, "Full swarm must not consume a seventh slot");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void cushionGuard(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_NUGGET);
        Mob enemy = h.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 7);
        // ResolveCounter grants and applies mitigation on the same hit at 40% of max health.
        // Keep both eight-point blows below that threshold while starting at the usual 20 HP.
        user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(24);
        user.setHealth(20);
        h.assertTrue(user.getHealth() == 20 && 8 < user.getMaxHealth() * 0.4F, "Isolate cushion from Resolve");
        double speed = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
        HeldInput hold = hold(user, GUARD);
        h.assertTrue(hold != null && !BellActions.guarding(user) && BellState.remainingBreath(user) == 5
                && !user.getMainHandItem().isEmpty(), "Guard must inflate before blocking");
        h.runAfterDelay(7, () -> {
            h.assertTrue(BellActions.guarding(user) && user.getMainHandItem().isEmpty()
                    && user.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed * 0.5, "Paid guard must halve speed");
            user.setXRot(85);
            user.setYHeadRot(0);
            enemy.setPos(user.position().add(0, 3, 2));
            user.hurt(user.damageSources().mobAttack(enemy), 8);
            h.assertTrue(user.getHealth() == 16, "A high frontal hit must meet the horizontal guard");
            user.invulnerableTime = 0;
            enemy.setPos(user.position().add(0, -0.5, -2));
            user.hurt(user.damageSources().mobAttack(enemy), 8);
            h.assertTrue(user.getHealth() == 8, "A low rear hit must bypass the horizontal guard");
            hold.onKeyRelease(user);
            h.assertTrue(!BellActions.guarding(user) && user.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed,
                    "Release must end guard");
            h.succeed();
        });
    }

    // A living body is put back without leaving the world: once to before it had any breath, once to before its next guard.
    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aBodyPutBackToBeforeItsGuardWalksFreely(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_NUGGET);
        double speed = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
        h.assertTrue(!BellState.present(user), "Fixture: the user has breathed before");
        var unbreathed = EntityStateRestore.capture(user);
        h.assertTrue(hold(user, GUARD) != null, "The first guard did not begin");
        h.runAfterDelay(7, () -> {
            assertGuard(h, user, speed, true, "The first guard");
            EntityStateRestore.restore(user, unbreathed, ProofItems.STAY);
            h.assertTrue(!BellState.present(user), "The user put back still has the breath of since");
            assertGuard(h, user, speed, false, "The user put back to before the first guard");

            // A seal that has run out by then and is cured since: a creature whose saved breath is still that of then keeps
            // the one it has, its guard and the pace of it together.
            BellState.get(user).sealedUntil = h.getLevel().getGameTime();
            StandPower power = StandPower.get(user);
            h.assertTrue(power.isSummoned() || STAND.get().summon(user, power), "Fixture: the Stand is not out");
            var breathed = EntityStateRestore.capture(user);
            BellState.get(user).sealedUntil = 0;
            h.assertTrue(hold(user, GUARD) != null, "The second guard did not begin");
            h.runAfterDelay(7, () -> {
                assertGuard(h, user, speed, true, "The second guard");
                EntityStateRestore.restore(user, breathed, ProofItems.STAY);
                h.runAfterDelay(2, () -> {
                    h.assertTrue(BellState.present(user), "Fixture: the breath of then is gone");
                    assertGuard(h, user, speed, false, "The user put back to before the second guard");
                    StandPower again = StandPower.get(user);
                    h.assertTrue(again.isSummoned() || STAND.get().summon(user, again), "Fixture: the Stand is not out again");
                    h.assertTrue(hold(user, GUARD) != null, "The third guard did not begin");
                    h.runAfterDelay(7, () -> {
                        assertGuard(h, user, speed, true, "The third guard");
                        h.succeed();
                    });
                });
            });
        });
    }

    private static void assertGuard(GameTestHelper h, Mob user, double speed, boolean guarding, String who) {
        double now = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
        h.assertTrue(BellActions.guarding(user) == guarding && now == (guarding ? speed * 0.5 : speed),
                who + ": guarding " + BellActions.guarding(user) + ", speed " + now + " of " + speed);
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void pluggedBreath(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_NUGGET);
        Mob source = h.spawnWithNoFreeWill(EntityType.HUSK, 4, 2, 5);
        StandPower cream = PowerClass.STAND.attachGet(source);
        cream.setStand(JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath("rotp_zcs", "cream_starter")));
        h.assertTrue(cream.hasPower(), "Cream Starter fixture missing");
        try (var scope = StandDamageContext.enter(cream)) {
            user.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0, false, false, false));
        }
        h.assertTrue(!BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO) && user.getHealth() == 14
                && !BellActions.inflating(user) && user.getMainHandItem().getCount() == 1, "Plugged breath recoil");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void ordinaryBlindness(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_INGOT);
        user.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60));
        h.assertTrue(BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO) && user.getHealth() == 20,
                "Ordinary blindness is not a flesh plug");
        h.runAfterDelay(12, () -> {
            h.assertTrue(BellState.active(user).size() == 3, "One ingot must yield three dogs when space permits");
            h.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void drowningCancelsBreath(GameTestHelper h) {
        Mob user = caster(h, Items.IRON_NUGGET);
        h.assertTrue(BellActions.inflate(user, BalloonForm.DOG, Vec3.ZERO), "Initial breath refused");
        h.setBlock(3, 2, 5, Blocks.WATER);
        h.setBlock(3, 3, 5, Blocks.WATER);
        user.setAirSupply(0);
        h.runAfterDelay(4, () -> {
            h.assertTrue(user.getHealth() == 14 && !BellActions.inflating(user) && BellState.active(user).isEmpty()
                    && user.getMainHandItem().is(Items.IRON_NUGGET),
                    "Drowning during inflation must cancel the dog and deal six internal damage once");
            h.succeed();
        });
    }
}
