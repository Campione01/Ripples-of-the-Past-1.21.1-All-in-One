package rotp.addons.sexpistols;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.contents.KeybindContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sexpistols.content.revolver.entity.RevolverBulletEntity;
import rotp.addons.sexpistols.content.revolver.item.RevolverButtonClaim;
import rotp.addons.sexpistols.content.revolver.item.RevolverItem;
import rotp.addons.sexpistols.content.revolver.item.RevolverStats;
import rotp.addons.sexpistols.content.revolver.state.RevolverMemberAttachments;
import rotp.addons.sexpistols.content.revolver.state.RevolverSpecialChambers.ShotType;
import rotp.addons.sexpistols.content.revolver.state.RevolverState;
import rotp.addons.sexpistols.content.revolver.state.RevolverState.Chamber;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsAim;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsCoordinator;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsEntity;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsTargetMode;
import rotp.addons.sexpistols.network.RevolverChamberControlPayload;
import rotp.addons.sexpistols.registry.SexPistolsAttachments;
import rotp.addons.sexpistols.registry.SexPistolsEntities;
import rotp.addons.sexpistols.registry.SexPistolsItems;
import rotp.addons.sexpistols.registry.SexPistolsStands;
import rotp.core.api.client.render.HeldItemButtonClaims;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.soul.SoulDescent;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * The server's half of Next Album's revolver controls (RevolverItem.java and RevolverClientEvents.java of 0.1.11): the
 * attack key fires, sneak and the attack key strike and swing only on a hit, the use key only aims, and the reload key
 * opens and closes the cylinder. Each press goes through the payload the client sends. The client's choice of payload is
 * read, not tested.
 */
@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RevolverControlsGameTests {
    private static final int TIMEOUT = 60 + GameTestChunkTickets.WAIT_TICKS;
    private static final short STAND_RELOAD_KEY = 75;

    private RevolverControlsGameTests() {}

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void rightClickOnlyAims(GameTestHelper helper) {
        run(helper, "aims", (owner, gun) -> {
            useKey(owner, gun);
            helper.assertTrue(owner.isUsingItem() && RevolverItem.state(gun).aiming(),
                    "The use key did not aim.");
            owner.releaseUsingItem();
            RevolverState state = RevolverItem.state(gun);
            helper.assertTrue(bullets(owner).isEmpty() && state.chamber(state.selectedChamber()) == Chamber.LIVE
                            && !state.aiming() && RevolverItem.shotCooldown(gun) == 0,
                    "Letting go of the use key must only end the aim: bullets=" + bullets(owner).size()
                            + ", state=" + state + ", cooldown=" + RevolverItem.shotCooldown(gun) + ".");
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void sneakingRightClickStillAims(GameTestHelper helper) {
        run(helper, "sneak-aims", (owner, gun) -> {
            owner.setShiftKeyDown(true);
            useKey(owner, gun);
            owner.setShiftKeyDown(false);
            RevolverState state = RevolverItem.state(gun);
            helper.assertTrue(!state.reloadMode() && state.aiming() && owner.isUsingItem(),
                    "Sneak and the use key with the cylinder closed aim in the donor; state=" + state + ".");
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void leftClickFiresOneShotPerCooldownForAnyUser(GameTestHelper helper) {
        run(helper, "fires", (owner, gun) -> {
            StandPower power = StandPower.get(owner);
            helper.assertTrue(power != null, "setup: no Stand power");
            pressDuringStop(helper, owner, gun, true, RevolverChamberControlPayload.FIRE);
            press(owner, RevolverChamberControlPayload.FIRE);
            helper.assertTrue(bullets(owner).size() == 1, "A user with no Stand must fire on the attack key; bullets="
                    + bullets(owner).size() + ".");
            helper.assertTrue(RevolverItem.state(gun).spentCount() == 1 && RevolverItem.state(gun).selectedChamber() == 1
                            && RevolverItem.shotCooldown(gun) == RevolverStats.MISTA.shotCooldownTicks()
                            && !RevolverItem.state(gun).aiming(),
                    "A hip shot spends a chamber, moves on and starts the cooldown; state="
                            + RevolverItem.state(gun) + ", cooldown=" + RevolverItem.shotCooldown(gun) + ".");
            press(owner, RevolverChamberControlPayload.FIRE);
            helper.assertTrue(bullets(owner).size() == 1 && RevolverItem.state(gun).spentCount() == 1,
                    "A second press inside the cooldown must do nothing; bullets=" + bullets(owner).size() + ".");

            RevolverBulletEntity.discardOwnedBy(owner.serverLevel(), owner.getUUID());
            power.setStand(ModStands.STAR_PLATINUM.get());
            ItemStack next = loadedGun(helper, owner, SexPistolsItems.REVOLVER.get().getDefaultInstance());
            press(owner, RevolverChamberControlPayload.FIRE);
            helper.assertTrue(bullets(owner).size() == 1 && RevolverItem.state(next).spentCount() == 1,
                    "Another Stand's user must fire on the attack key too; bullets=" + bullets(owner).size() + ".");
        });
    }

    // Made in Heaven refuses the item use of a jammed gun. The shot's own payload has to ask for that too.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void aJammedGunFiresNothing(GameTestHelper helper) {
        run(helper, "jam", (owner, gun) -> {
            List<PlayerInteractEvent.RightClickItem> uses = new ArrayList<>();
            Consumer<PlayerInteractEvent.RightClickItem> clicks = event -> {
                if (event.getEntity() == owner) uses.add(event);
            };
            Consumer<LivingEntityUseItemEvent.Tick> jam = event -> {
                if (event.getItem() == gun) event.setCanceled(true);
            };
            RevolverState loaded = RevolverItem.state(gun);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickItem.class, clicks);
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, LivingEntityUseItemEvent.Tick.class, jam);
            try {
                press(owner, RevolverChamberControlPayload.FIRE);
                helper.assertTrue(bullets(owner).isEmpty() && RevolverItem.state(gun).equals(loaded)
                                && RevolverItem.shotCooldown(gun) == 0,
                        "A jammed gun must fire and spend nothing; bullets=" + bullets(owner).size() + ", state="
                                + RevolverItem.state(gun) + ", cooldown=" + RevolverItem.shotCooldown(gun) + ".");
                NeoForge.EVENT_BUS.unregister(jam);
                press(owner, RevolverChamberControlPayload.FIRE);
                helper.assertTrue(bullets(owner).size() == 1 && RevolverItem.state(gun).spentCount() == 1,
                        "The gun must fire again after the jam; bullets=" + bullets(owner).size() + ".");
                helper.assertTrue(uses.isEmpty(), "A shot passed for a right click.");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(jam);
                NeoForge.EVENT_BUS.unregister(clicks);
            }
        });
    }

    // A right click is refused to these players. The payload has to ask for itself.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void aHandThatCannotActWorksNoRevolver(GameTestHelper helper) {
        run(helper, "hand", (owner, gun) -> {
            owner.setGameMode(GameType.SURVIVAL);
            try {
                helper.assertTrue(owner.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 100)), "setup: no stun");
                pressRefused(helper, owner, gun, "A stunned player");
                owner.removeEffect(ModStatusEffects.STUN);
                Refused.FROZEN.add(owner);
                helper.assertTrue(EntityTimeRates.isPersonallyFrozen(owner), "setup: the player's clock runs");
                pressRefused(helper, owner, gun, "A player whose own time stands still");
                Refused.FROZEN.remove(owner);
                Boat boat = helper.spawn(EntityType.BOAT, new BlockPos(1, 2, 1));
                helper.assertTrue(owner.startRiding(boat, true) && owner.getControlledVehicle() == boat, "setup: no boat to row");
                owner.zza = 1.0F;
                pressRefused(helper, owner, gun, "A rowing player");
                owner.zza = 0.0F;
                owner.stopRiding();
                boat.discard();
                helper.assertTrue(SoulDescent.begin(owner, SexPistolsIds.id("gametest_descent")), "setup: no descent");
                pressRefused(helper, owner, gun, "A player whose soul is coming down");
                SoulDescent.end(owner);

                useKey(owner, gun);
                helper.assertTrue(owner.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 100)), "setup: no stun");
                gun.onUseTick(owner.serverLevel(), owner, owner.getUseItemRemainingTicks());
                helper.assertTrue(!owner.isUsingItem() && !RevolverItem.state(gun).aiming(),
                        "A stunned player still aims; state=" + RevolverItem.state(gun) + ", using=" + owner.isUsingItem() + ".");
                owner.removeEffect(ModStatusEffects.STUN);
                Refused.HANDS.put(owner, InteractionHand.OFF_HAND);
                useKey(owner, gun);
                gun.onUseTick(owner.serverLevel(), owner, owner.getUseItemRemainingTicks());
                helper.assertTrue(owner.isUsingItem() && RevolverItem.state(gun).aiming(), "A blocked off hand must not end the aim.");
                owner.releaseUsingItem();

                Refused.HANDS.put(owner, InteractionHand.MAIN_HAND);
                pressRefused(helper, owner, gun, "A player with a blocked main hand");
                Refused.HANDS.put(owner, InteractionHand.OFF_HAND);
                press(owner, RevolverChamberControlPayload.FIRE);
                helper.assertTrue(bullets(owner).size() == 1, "A blocked off hand must not hold the main hand's gun.");
            }
            finally {
                SoulDescent.end(owner);
                Refused.FROZEN.remove(owner);
                Refused.HANDS.remove(owner);
            }
        });
    }

    private static void pressRefused(GameTestHelper helper, ServerPlayer owner, ItemStack gun, String who) {
        RevolverState before = RevolverItem.state(gun);
        for (int operation : List.of(RevolverChamberControlPayload.FIRE, RevolverChamberControlPayload.TOGGLE_CYLINDER,
                RevolverChamberControlPayload.MELEE)) {
            press(owner, operation);
            helper.assertTrue(bullets(owner).isEmpty() && RevolverItem.state(gun).equals(before)
                            && RevolverItem.shotCooldown(gun) == 0 && !owner.swinging,
                    who + " still used the gun, operation " + operation + "; bullets=" + bullets(owner).size()
                            + ", state=" + RevolverItem.state(gun) + ", swinging=" + owner.swinging + ".");
        }
    }

    private static final class Refused {
        static final Set<Entity> FROZEN = Collections.newSetFromMap(new WeakHashMap<>());
        static final Map<Entity, InteractionHand> HANDS = new WeakHashMap<>();

        static {
            EntityTimeRates.registerPersonalClock(SexPistolsIds.id("gametest_frozen"),
                    entity -> FROZEN.contains(entity) ? 0 : EntityTimeRates.NO_RATE);
            LivingHandUseBlockers.register(SexPistolsIds.id("gametest_blocked_hand"),
                    (entity, hand) -> HANDS.get(entity) == hand);
        }
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void aPlayerStoppedInTimeWorksNoRevolver(GameTestHelper helper) {
        run(helper, "stopped", (owner, gun) -> {
            pressDuringStop(helper, owner, gun, false, RevolverChamberControlPayload.FIRE);
            pressDuringStop(helper, owner, gun, false, RevolverChamberControlPayload.MELEE);
            pressDuringStop(helper, owner, gun, false, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            pressDuringStop(helper, owner, gun, true, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            helper.assertTrue(RevolverItem.state(gun).reloadMode(), "The cylinder must open after the stop.");
            pressDuringStop(helper, owner, gun, false, RevolverChamberControlPayload.SWITCH_FORWARD);
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void aimedShotKeepsTheAimAndWaitsForTheCooldown(GameTestHelper helper) {
        run(helper, "aimed", (owner, gun) -> {
            useKey(owner, gun);
            press(owner, RevolverChamberControlPayload.FIRE);
            helper.assertTrue(bullets(owner).size() == 1 && RevolverItem.state(gun).aiming() && owner.isUsingItem(),
                    "A shot with the use key held fires and stays aimed; bullets=" + bullets(owner).size()
                            + ", state=" + RevolverItem.state(gun) + ", using=" + owner.isUsingItem() + ".");
            press(owner, RevolverChamberControlPayload.FIRE);
            helper.assertTrue(bullets(owner).size() == 1, "The next aimed shot must wait for the cooldown.");
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void meleeHitsSwingsAndKnocksBack(GameTestHelper helper) {
        run(helper, "melee", (owner, gun) -> {
            pressDuringStop(helper, owner, gun, true, RevolverChamberControlPayload.MELEE);
            Cow cow = cow(helper, owner, 2.0D);
            float health = cow.getHealth();
            SexPistolsGameTests.forgetSentPackets(owner);
            press(owner, RevolverChamberControlPayload.MELEE);
            RevolverStats stats = RevolverStats.MISTA;
            Vec3 movement = cow.getDeltaMovement();
            RevolverState state = RevolverItem.state(gun);
            helper.assertTrue(Math.abs(health - cow.getHealth() - stats.meleeDamage()) < 0.001F,
                    "The blow does the gun's melee damage; took " + (health - cow.getHealth()) + ", the gun's "
                            + stats.meleeDamage() + ".");
            helper.assertTrue(movement.z >= stats.meleeKnockback() && movement.y >= 0.12D - 0.001D,
                    "The blow knocks the target along the look; movement=" + movement + ".");
            helper.assertTrue(owner.swinging && owner.swingingArm == InteractionHand.MAIN_HAND,
                    "A blow that lands swings the main arm; swinging=" + owner.swinging + ".");
            helper.assertTrue(bullets(owner).isEmpty() && state.spentCount() == 0
                            && state.chamber(state.selectedChamber()) == Chamber.LIVE,
                    "The blow fires nothing; bullets=" + bullets(owner).size() + ", state=" + state + ".");
            helper.assertTrue(heardTheBlow(owner), "The blow's sound was not sent: weak attack at 0.7 / 1.15.");
            cow.discard();
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void revolverDragonContact(GameTestHelper helper) {
        run(helper, "dragon", (owner, gun) -> {
            var dragon = EntityType.ENDER_DRAGON.create(helper.getLevel());
            try {
                dragon.setPos(owner.position().add(9, 0, 0));
                helper.assertTrue(helper.getLevel().addFreshEntity(dragon), "Could not add the dragon");
                for (var part : dragon.getSubEntities()) {
                    part.setPos(dragon.position());
                }
                Vec3 eye = owner.getEyePosition();
                dragon.head.setPos(eye.add(0, -.5, 2));
                dragon.getSubEntities()[3].setPos(eye.add(0, -.5, 2.6));
                float before = dragon.getHealth();
                press(owner, RevolverChamberControlPayload.MELEE);
                helper.assertTrue(Math.abs(before - dragon.getHealth() - RevolverStats.MISTA.meleeDamage()) < .001F,
                        "The nearer head must take one full blow, health lost " + (before - dragon.getHealth()));
                helper.assertTrue(dragon.getDeltaMovement().z >= RevolverStats.MISTA.meleeKnockback(),
                        "The blow must push the dragon");
                helper.assertTrue(SexPistolsAim.forcedLookTarget(owner) instanceof EntityHitResult hit
                                && hit.getEntity() == dragon && hit.getLocation().distanceTo(eye) < 2,
                        "The mark must identify the dragon at the head intersection");
                helper.assertTrue(SexPistolsAim.findAimTarget(owner) == dragon,
                        "The visible head must qualify the dragon for the aim cone");
            }
            finally {
                dragon.discard();
            }
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void revolverPiercingDragonContact(GameTestHelper helper) {
        run(helper, "pierce", (owner, gun) -> {
            var coordinator = SexPistolsAttachments.coordinator(owner);
            while (coordinator.targetMode() != SexPistolsTargetMode.ALL) {
                coordinator.cycleTargetMode(owner, false);
            }
            var level = helper.getLevel();
            var dragon = EntityType.ENDER_DRAGON.create(level);
            var bullet = new RevolverBulletEntity(SexPistolsEntities.REVOLVER_BULLET.get(), owner, level);
            try {
                dragon.setPos(owner.position().add(9, 0, 0));
                helper.assertTrue(level.addFreshEntity(dragon), "Could not add the dragon");
                for (var part : dragon.getSubEntities()) {
                    part.setPos(dragon.position());
                }
                Vec3 eye = owner.getEyePosition();
                dragon.head.setPos(eye.add(0, -.5, 3));
                dragon.getSubEntities()[3].setPos(eye.add(0, -.5, 4));
                bullet.setPos(eye);
                bullet.setDeltaMovement(0, 0, 5);
                bullet.setSpecialShotType(ShotType.PIERCING);
                float before = dragon.getHealth();
                bullet.tick();
                float damage = RevolverStats.MISTA.piercingDamage()
                        * (bullet.isSpecialCritical() ? RevolverBulletEntity.PIERCING_CRITICAL_MULTIPLIER : 1);
                helper.assertTrue(Math.abs(before - dragon.getHealth() - damage) < .001F,
                        "Piercing must hit the nearer head only once, health lost " + (before - dragon.getHealth()));
            }
            finally {
                bullet.discard();
                dragon.discard();
            }
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsStoppedDragon", timeoutTicks = TIMEOUT)
    public static void stoppedPointBlankShotHitsDragonHeadOnResume(GameTestHelper helper) {
        run(helper, "stopped-dragon", (owner, gun) -> {
            var level = owner.serverLevel();
            var stops = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            var bullet = new RevolverBulletEntity(SexPistolsEntities.REVOLVER_BULLET.get(), owner, level);
            var dragon = new ObservedDragon(level);
            try {
                Vec3 muzzle = owner.getEyePosition();
                dragon.placeHead(helper, muzzle);
                bullet.setPos(muzzle);
                bullet.setDeltaMovement(0, 0, RevolverStats.MISTA.bulletSpeed());
                float before = dragon.getHealth();
                var stop = TimeStopState.Instance.of(owner.getId(), 20, 20, owner.chunkPosition(), 1,
                        owner, "revolver_stopped_dragon");
                helper.assertTrue(stops.tryPutInstance(stop), "Could not start time stop");
                try {
                    bullet.tick();
                    helper.assertTrue(bullet.timeStopPhase() == RevolverBulletEntity.TimeStopPhase.FROZEN
                                    && bullet.isAlive() && dragon.head.getBoundingBox().contains(bullet.position())
                                    && dragon.hits == 0 && dragon.getHealth() == before,
                            "The first impact should leave the undamaged head and bullet overlapping in stopped time");
                }
                finally {
                    stops.removeInstance(owner.getId());
                }
                bullet.tick();
                dragon.assertOneHeadHit(helper, before, RevolverStats.MISTA.closeDamage(), "resumed shot");
                helper.assertTrue(bullet.isRemoved(), "The resumed shot must end at the head");
            }
            finally {
                bullet.discard();
                dragon.discard();
            }
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsEncircledZombie", timeoutTicks = TIMEOUT)
    public static void encirclementPulseHitsZombieWithSegmentAndBurst(GameTestHelper helper) {
        run(helper, "encircled-zombie", (owner, gun) -> {
            prepareEncirclement(owner);
            var level = owner.serverLevel();
            var zombie = EntityType.ZOMBIE.create(level);
            var bullet = new RevolverBulletEntity(SexPistolsEntities.REVOLVER_BULLET.get(), owner, level);
            try {
                Vec3 center = owner.getEyePosition().add(0, 0, 2);
                zombie.setPos(center.add(0, -1, 0));
                zombie.getAttribute(Attributes.ARMOR).setBaseValue(0);
                helper.assertTrue(level.addFreshEntity(zombie), "Could not add zombie");
                resumeEncirclement(bullet, center, 7);
                // Miss the direct ray by 0.6 blocks from the box but stay inside the 0.85 segment margin.
                bullet.setPos(center.add(.9, 0, 0));
                bullet.setDeltaMovement(0, 0, .1);
                float before = zombie.getHealth();
                bullet.tick();
                float lost = before - zombie.getHealth();
                helper.assertTrue(Math.abs(lost - 1.5F) < .001F,
                        "Zombie should take 0.75 from the segment and 0.75 from the burst, health lost=" + lost);
            }
            finally {
                bullet.discard();
                zombie.discard();
            }
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsStoppedEncirclement", timeoutTicks = TIMEOUT)
    public static void stoppedEncirclementKeepsZombieUpkeep(GameTestHelper helper) {
        run(helper, "stopped-encirclement", (owner, gun) -> {
            prepareEncirclement(owner);
            var level = owner.serverLevel();
            var stops = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            var zombie = EntityType.ZOMBIE.create(level);
            var bullet = new RevolverBulletEntity(SexPistolsEntities.REVOLVER_BULLET.get(), owner, level);
            try {
                Vec3 center = owner.getEyePosition().add(0, 0, 2);
                zombie.setPos(center.add(0, -1, 0));
                helper.assertTrue(level.addFreshEntity(zombie), "Could not add zombie");
                resumeEncirclement(bullet, center, 0);
                bullet.setPos(owner.getEyePosition());
                bullet.setDeltaMovement(0, 0, 3);
                var stop = TimeStopState.Instance.of(owner.getId(), 20, 20, owner.chunkPosition(), 1,
                        owner, "revolver_stopped_encirclement");
                helper.assertTrue(stops.tryPutInstance(stop), "Could not start time stop");
                try {
                    bullet.tick();
                    CompoundTag saved = bullet.saveWithoutId(new CompoundTag());
                    helper.assertTrue(bullet.timeStopPhase() == RevolverBulletEntity.TimeStopPhase.FROZEN
                                    && saved.getBoolean("TimeStopHitMotionPresent"),
                            "Expected an impact with the zombie in stopped time");
                    helper.assertTrue(saved.getInt("EncirclementTicks") == 1,
                            "The stopped zombie impact must still advance encirclement upkeep");
                }
                finally {
                    stops.removeInstance(owner.getId());
                }
            }
            finally {
                bullet.discard();
                zombie.discard();
            }
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsEncircledDragon", timeoutTicks = TIMEOUT)
    public static void encirclementHitsDragonPartsOncePerShot(GameTestHelper helper) {
        run(helper, "encircled-dragon", (owner, gun) -> {
            prepareEncirclement(owner);
            Vec3 head = owner.getEyePosition().add(0, 0, 2);
            Vec3 aside = head.add(2.5, 0, 0);
            checkEncirclement(helper, owner, head, head, head, 0, "direct");
            checkEncirclement(helper, owner, head, head, head, 7, "direct plus segment and burst");
            checkEncirclement(helper, owner, head, head.add(4.3, 0, 0), head.add(1.1, 0, 0), 7, "segment only");
            checkEncirclement(helper, owner, head, head, aside, 7, "burst only");
            checkEncirclement(helper, owner, head, head.add(0, -2.75, 0), aside,
                    RevolverBulletEntity.ENCIRCLEMENT_DURATION_TICKS - 1, "finisher only");
        });
    }

    private static void prepareEncirclement(ServerPlayer owner) {
        owner.setGameMode(GameType.CREATIVE);
        StandPower power = StandPower.get(owner);
        power.setStand(SexPistolsStands.SEX_PISTOLS.get());
        power.skipProgression();
        var coordinator = SexPistolsAttachments.coordinator(owner);
        while (coordinator.targetMode() != SexPistolsTargetMode.ALL) {
            coordinator.cycleTargetMode(owner, false);
        }
    }

    private static void resumeEncirclement(RevolverBulletEntity bullet, Vec3 center, int ticks) {
        // Resume a live shot between kicks, without randomized member positions or directions.
        bullet.setSpecialShotType(ShotType.ENCIRCLEMENT);
        CompoundTag data = bullet.saveWithoutId(new CompoundTag());
        data.putBoolean("EncirclementActive", true);
        data.putInt("EncirclementTicks", ticks);
        data.putDouble("EncirclementCenterX", center.x);
        data.putDouble("EncirclementCenterY", center.y);
        data.putDouble("EncirclementCenterZ", center.z);
        bullet.load(data);
    }

    private static void checkEncirclement(GameTestHelper helper, ServerPlayer owner, Vec3 head, Vec3 center,
            Vec3 from, int ticks, String phase) {
        var level = owner.serverLevel();
        var bullet = new RevolverBulletEntity(SexPistolsEntities.REVOLVER_BULLET.get(), owner, level);
        var dragon = new ObservedDragon(level);
        try {
            dragon.placeHead(helper, head);
            resumeEncirclement(bullet, center, ticks);
            bullet.setPos(from);
            bullet.setDeltaMovement(0, 0, .1);
            float before = dragon.getHealth();
            bullet.tick();
            if (ticks == 0) {
                bullet.tick(); // The same continuous overlap must not hit again.
            }
            boolean finish = ticks + 1 == RevolverBulletEntity.ENCIRCLEMENT_DURATION_TICKS;
            dragon.assertOneHeadHit(helper, before, finish ? RevolverBulletEntity.ENCIRCLEMENT_FINISH_DAMAGE
                    : RevolverBulletEntity.ENCIRCLEMENT_DAMAGE, phase);
            helper.assertTrue(bullet.isRemoved() == finish, "Unexpected bullet lifetime during " + phase);
        }
        finally {
            bullet.discard();
            dragon.discard();
        }
    }

    private static final class ObservedDragon extends EnderDragon {
        private int hits;
        private EnderDragonPart last;

        ObservedDragon(ServerLevel level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        void placeHead(GameTestHelper helper, Vec3 point) {
            setPos(point.add(0, 10, 0));
            helper.assertTrue(helper.getLevel().addFreshEntity(this), "Could not add dragon");
            for (var part : getSubEntities()) {
                part.setPos(position());
            }
            head.setPos(point.add(0, -.5, 0));
            getSubEntities()[3].setPos(point.add(-.9, -.5, 1.55));
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource source, float amount) {
            hits++;
            last = part;
            return super.hurt(part, source, amount);
        }

        void assertOneHeadHit(GameTestHelper helper, float before, float expected, String phase) {
            float lost = before - getHealth();
            helper.assertTrue(hits == 1 && last == head && Math.abs(lost - expected) < .001F,
                    phase + " expected one head hit for " + expected + ", calls=" + hits
                            + ", part=" + last + ", health lost=" + lost);
        }
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void meleeMissesGhastBeyondCenterRange(GameTestHelper helper) {
        run(helper, "ghast-miss", (owner, gun) -> {
            var ghast = EntityType.GHAST.create(helper.getLevel());
            helper.assertTrue(ghast != null, "Could not create the ghast");
            try {
                ghast.setNoAi(true);
                ghast.setNoGravity(true);
                ghast.setPos(owner.position().add(owner.getLookAngle().scale(3.5D)));
                helper.assertTrue(helper.getLevel().addFreshEntity(ghast), "Could not add the ghast");
                float health = ghast.getHealth();
                Vec3 motion = ghast.getDeltaMovement();
                press(owner, RevolverChamberControlPayload.MELEE);
                helper.assertTrue(!owner.swinging && ghast.getHealth() == health && ghast.getDeltaMovement().equals(motion),
                        "A ghast centered 3.5 blocks away is beyond melee range even when its box overlaps the swing.");
            }
            finally {
                ghast.discard();
            }
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void meleeSwingsOnlyOnAHit(GameTestHelper helper) {
        run(helper, "melee-miss", (owner, gun) -> {
            press(owner, RevolverChamberControlPayload.MELEE);
            helper.assertTrue(!owner.swinging, "A blow at nothing must not swing the arm.");
            Cow far = cow(helper, owner, RevolverStats.MISTA.meleeRange() + 3.0D);
            float health = far.getHealth();
            press(owner, RevolverChamberControlPayload.MELEE);
            helper.assertTrue(!owner.swinging && far.getHealth() == health,
                    "A target out of reach is neither hit nor swung at; swinging=" + owner.swinging + ".");
            far.discard();
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void noShotOrMeleeWithTheCylinderOpen(GameTestHelper helper) {
        run(helper, "open", (owner, gun) -> {
            Cow cow = cow(helper, owner, 2.0D);
            float health = cow.getHealth();
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            helper.assertTrue(RevolverItem.state(gun).reloadMode(), "The reload key did not open the cylinder.");
            helper.assertTrue(RevolverItem.state(gun).chamber(RevolverItem.state(gun).selectedChamber()) == Chamber.LIVE,
                    "setup: the live chamber is not up; state=" + RevolverItem.state(gun) + ".");
            press(owner, RevolverChamberControlPayload.FIRE);
            press(owner, RevolverChamberControlPayload.MELEE);
            helper.assertTrue(bullets(owner).isEmpty() && !owner.swinging && cow.getHealth() == health
                            && RevolverItem.state(gun).reloadMode() && RevolverItem.state(gun).liveCount() == 1
                            && RevolverItem.shotCooldown(gun) == 0,
                    "With the cylinder open the attack key does nothing, as in the donor; bullets="
                            + bullets(owner).size() + ", swinging=" + owner.swinging + ", state="
                            + RevolverItem.state(gun) + ".");
            cow.discard();
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void reloadKeyOpensAndCloses(GameTestHelper helper) {
        run(helper, "toggle", (owner, gun) -> {
            useKey(owner, gun);
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            RevolverState open = RevolverItem.state(gun);
            helper.assertTrue(open.reloadMode() && !open.aiming() && !owner.isUsingItem(),
                    "Opening the cylinder ends the aim; state=" + open + ", using=" + owner.isUsingItem() + ".");
            useKey(owner, gun);
            helper.assertTrue(!owner.isUsingItem() && !RevolverItem.state(gun).aiming(),
                    "With the cylinder open the use key loads and does not aim.");
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            helper.assertTrue(!RevolverItem.state(gun).reloadMode(), "The reload key did not close the cylinder.");
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void meleeSkipsTheOwnersOwnMembers(GameTestHelper helper) {
        run(helper, "members", (owner, gun) -> {
            StandPower power = SexPistolsGameTests.prepareSexPistols(helper, owner);
            SexPistolsCoordinator coordinator = SexPistolsAttachments.coordinator(owner);
            float memberHealth = memberHealth(owner, coordinator);
            Cow cow = cow(helper, owner, 2.0D);
            float health = cow.getHealth();
            press(owner, RevolverChamberControlPayload.MELEE);
            float memberHealthAfter = memberHealth(owner, coordinator);
            helper.assertTrue(memberHealth > 0.0F && cow.getHealth() < health && memberHealthAfter == memberHealth,
                    "The blow must pass the user's own members and land on the target; target took "
                            + (health - cow.getHealth()) + ", members took " + (memberHealth - memberHealthAfter)
                            + ", power=" + power.isSummoned() + ".");
            cow.discard();
            coordinator.cleanup(owner.serverLevel(), owner);
        });
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void aGunInTheOffHandTakesNoPress(GameTestHelper helper) {
        run(helper, "off-hand", (owner, gun) -> {
            owner.setItemSlot(EquipmentSlot.OFFHAND, gun);
            owner.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            press(owner, RevolverChamberControlPayload.FIRE);
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            helper.assertTrue(bullets(owner).isEmpty() && !RevolverItem.state(gun).reloadMode(),
                    "A gun in the off hand must take no attack or reload press.");
        });
    }

    // Donor 025 handleServerToggleReloadMode leaves the selection, and SexPistolsStandReloadAction.reloadSelected asks
    // for a bullet in the selected chamber.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void standReloadTakesTheChamberTheReloadKeyLeftUp(GameTestHelper helper) {
        run(helper, "stand-reload-open", (owner, gun) -> {
            StandPower power = SexPistolsGameTests.prepareSexPistols(helper, owner);
            SexPistolsCoordinator coordinator = SexPistolsAttachments.coordinator(owner);
            owner.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 400));
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            RevolverState open = RevolverItem.state(gun);
            helper.assertTrue(open.reloadMode() && open.selectedChamber() == 0 && open.chamber(0) == Chamber.LIVE,
                    "The reload key must leave the selection on the live chamber; state=" + open + ".");
            standReload(helper, owner, power, "on the live chamber");
            helper.assertTrue(coordinator.loadedMemberMask() == 1 && RevolverMemberAttachments.chamberMemberMask(gun, 0) == 1,
                    "Stand Reload after the reload key did not load a member on the round; loaded="
                            + coordinator.loadedMemberMask() + ".");
            coordinator.cleanup(owner.serverLevel(), owner);
        });
    }

    // What a player has to do: a round in the chamber first, then that chamber up. SexPistolsStandReloadAction refused
    // an empty one too, with only a click; the text is the port's.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void standReloadOnAnEmptyChamberSaysSoAndWorksOnceARoundIsUp(GameTestHelper helper) {
        run(helper, "stand-reload-empty", (owner, loaded) -> {
            StandPower power = SexPistolsGameTests.prepareSexPistols(helper, owner);
            SexPistolsCoordinator coordinator = SexPistolsAttachments.coordinator(owner);
            owner.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 400));
            ItemStack gun = new ItemStack(SexPistolsItems.REVOLVER.get());
            owner.setItemSlot(EquipmentSlot.MAINHAND, gun);
            owner.getInventory().add(new ItemStack(SexPistolsItems.REVOLVER_AMMO.get(), 2));
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            SexPistolsGameTests.forgetSentPackets(owner);
            standReload(helper, owner, power, "on an empty chamber");
            helper.assertTrue(coordinator.loadedMemberMask() == 0 && RevolverItem.state(gun).liveCount() == 0,
                    "Stand Reload on an empty chamber must take neither a member nor a round; loaded="
                            + coordinator.loadedMemberMask() + ", live=" + RevolverItem.state(gun).liveCount() + ".");
            List<String> said = actionBarKeys(owner);
            helper.assertTrue(said.contains("jojo.message.action_condition.sex_pistols_reload_no_round"),
                    "The refusal must say the selected chamber holds no round; said=" + said + ".");
            useKey(owner, gun);
            helper.assertTrue(RevolverItem.state(gun).chamber(0) == Chamber.LIVE
                            && RevolverItem.state(gun).selectedChamber() == 1,
                    "setup: the use key did not load chamber 0 and move on; state=" + RevolverItem.state(gun) + ".");
            standReload(helper, owner, power, "on the next chamber, still empty");
            helper.assertTrue(coordinator.loadedMemberMask() == 0,
                    "Stand Reload took a member with an empty chamber up.");
            press(owner, RevolverChamberControlPayload.SWITCH_BACKWARD);
            standReload(helper, owner, power, "with the round brought back up");
            helper.assertTrue(coordinator.loadedMemberMask() == 1 && RevolverMemberAttachments.chamberMemberMask(gun, 0) == 1,
                    "Stand Reload with the round up did not load a member on it; loaded="
                            + coordinator.loadedMemberMask() + ".");
            coordinator.cleanup(owner.serverLevel(), owner);
        });
    }

    // The in-game pass's state (EV-PASS2 REVOLVER#5): six members out, a new gun, the rounds in the off hand. Each X goes
    // the way the server takes an ability key (ClAbilityInputPacket.handlePress). SexPistolsStandReloadAction.reloadSelected
    // refused an empty selected chamber; handleServerFillChamber moved the selection past the round it loaded.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void standReloadKeyFromThePassStateLoadsOnceARoundIsUp(GameTestHelper helper) {
        run(helper, "stand-reload-key", (owner, loaded) -> {
            StandPower power = SexPistolsGameTests.prepareSexPistols(helper, owner);
            SexPistolsCoordinator coordinator = SexPistolsAttachments.coordinator(owner);
            // the test server's players are creative, whose loads take no round
            owner.setGameMode(GameType.SURVIVAL);
            owner.getInventory().clearContent();
            ItemStack gun = new ItemStack(SexPistolsItems.REVOLVER.get());
            owner.setItemSlot(EquipmentSlot.MAINHAND, gun);
            owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(SexPistolsItems.REVOLVER_AMMO.get(), 22));
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            SexPistolsGameTests.forgetSentPackets(owner);
            standReloadKey(helper, owner, power, "on the new gun's empty chamber");
            helper.assertTrue(coordinator.loadedMemberMask() == 0 && RevolverItem.state(gun).liveCount() == 0
                            && owner.getOffhandItem().getCount() == 22,
                    "X on an empty chamber must take neither a member nor a round; loaded="
                            + coordinator.loadedMemberMask() + ", state=" + RevolverItem.state(gun)
                            + ", off hand=" + owner.getOffhandItem().getCount() + ".");
            List<String> said = actionBarKeys(owner);
            helper.assertTrue(said.contains("jojo.message.action_condition.sex_pistols_reload_no_round"),
                    "The refusal must say the selected chamber holds no round; said=" + said + ".");
            useKey(owner, gun);
            helper.assertTrue(RevolverItem.state(gun).chamber(0) == Chamber.LIVE
                            && RevolverItem.state(gun).selectedChamber() == 1
                            && owner.getOffhandItem().getCount() == 21,
                    "The use key must load chamber 0 from the off hand and move on; state=" + RevolverItem.state(gun)
                            + ", off hand=" + owner.getOffhandItem().getCount() + ".");
            // the load started the gun's reload cooldown (1.16 applyReloadCooldown), which Stand Reload waits out (canReload)
            for (int tick = 0; tick < 40 && RevolverItem.reloadCooldown(gun) > 0; tick++) {
                owner.getInventory().tick();
            }
            helper.assertTrue(RevolverItem.reloadCooldown(gun) == 0,
                    "setup: the reload cooldown did not run out; left=" + RevolverItem.reloadCooldown(gun) + ".");
            press(owner, RevolverChamberControlPayload.SWITCH_BACKWARD);
            int firstNumber = SexPistolsIds.SEX_PISTOLS_NUMBERS[0];
            standReloadKey(helper, owner, power, "with the round brought back up");
            helper.assertTrue(coordinator.loadedMemberMask() == 1 && RevolverMemberAttachments.chamberMemberMask(gun, 0) == 1
                            && coordinator.member(owner.serverLevel(), firstNumber) == null
                            && RevolverItem.state(gun).liveCount() == 1,
                    "X with the round up must hang member No." + firstNumber + " on it; loaded="
                            + coordinator.loadedMemberMask() + ", on chamber 0="
                            + RevolverMemberAttachments.chamberMemberMask(gun, 0) + ".");
            coordinator.cleanup(owner.serverLevel(), owner);
        });
    }

    // OQ-C22: the HUD shows the gun on the buttons it takes. 1.16 (S02): the left button is the gun's; the right one too in
    // the main hand with no Stand out, open (loads) or closed (aims), since a Stand that is out keeps it.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void theGunClaimsTheLeftButtonAndTheRightWithNoStandOut(GameTestHelper helper) {
        run(helper, "button-claims", (owner, gun) -> {
            HeldItemButtonClaims.Button left = HeldItemButtonClaims.Button.LEFT;
            HeldItemButtonClaims.Button right = HeldItemButtonClaims.Button.RIGHT;
            helper.assertTrue(!RevolverItem.state(gun).reloadMode() && RevolverButtonClaim.claims(owner, gun, left)
                            && RevolverButtonClaim.claims(owner, gun, right),
                    "A closed gun with no Stand out aims on the right button, so it must claim both.");
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            helper.assertTrue(RevolverItem.state(gun).reloadMode() && RevolverButtonClaim.claims(owner, gun, right),
                    "An open gun with no Stand out must claim the right button.");
            owner.setItemSlot(EquipmentSlot.OFFHAND, gun);
            owner.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            helper.assertTrue(RevolverButtonClaim.claims(owner, gun, left) && !RevolverButtonClaim.claims(owner, gun, right),
                    "An open gun in the off hand loads nothing, so it must not claim the right button.");
            owner.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            owner.setItemSlot(EquipmentSlot.MAINHAND, gun);
            SexPistolsGameTests.prepareSexPistols(helper, owner);
            helper.assertTrue(RevolverButtonClaim.claims(owner, gun, left) && !RevolverButtonClaim.claims(owner, gun, right),
                    "With the Stand out the right button is the Stand's, as in 1.16; the left one stays the gun's.");
            press(owner, RevolverChamberControlPayload.TOGGLE_CYLINDER);
            helper.assertTrue(!RevolverItem.state(gun).reloadMode() && RevolverButtonClaim.claims(owner, gun, left)
                            && !RevolverButtonClaim.claims(owner, gun, right),
                    "A closed gun with the Stand out leaves the right button to the Stand.");
            ItemStack heavy = new ItemStack(SexPistolsItems.HEAVY_REVOLVER.get());
            helper.assertTrue(RevolverButtonClaim.claims(owner, heavy, left), "The heavy revolver must claim the left button.");
            ItemStack other = new ItemStack(net.minecraft.world.item.Items.STICK);
            helper.assertTrue(!RevolverButtonClaim.claims(owner, other, left) && !RevolverButtonClaim.claims(owner, other, right),
                    "Another item must claim no button.");
            SexPistolsAttachments.coordinator(owner).cleanup(owner.serverLevel(), owner);
        });
    }

    // Next Album's own tooltips: one line of controls with the gun's keys as bound; the hat's three effects and its count.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty",
            batch = "sexPistolsRevolverControls", timeoutTicks = TIMEOUT)
    public static void tooltipsAreTheAuthors(GameTestHelper helper) {
        run(helper, "author-tooltips", (owner, gun) -> {
            for (ItemStack stack : List.of(gun, new ItemStack(SexPistolsItems.HEAVY_REVOLVER.get()))) {
                List<String> keys = new ArrayList<>();
                for (TranslatableContents row : tooltip(stack)) {
                    if (row.getKey().equals("item.rotp_sex_pistols.revolver.tooltips")) {
                        for (Object arg : row.getArgs()) {
                            ComponentContents key = ((Component) arg).getContents();
                            keys.add(key instanceof KeybindContents bind ? bind.getName()
                                    : ((TranslatableContents) key).getKey());
                        }
                    }
                }
                helper.assertTrue(keys.equals(List.of("key.attack", "key.use", RevolverItem.RELOAD_KEY_NAME,
                                "key.mouse.middle")),
                        "The tooltip of " + stack.getItem() + " needs one line with the gun's four keys, but names " + keys);
                boolean quoted = tooltip(stack).stream()
                        .anyMatch(row -> row.getKey().equals("item.rotp_sex_pistols.revolver.reference_quote"));
                helper.assertTrue(quoted == (stack == gun),
                        "Only Mista's own gun has the quote; " + stack.getItem() + " shows it: " + quoted);
            }
            List<String> hat = tooltip(new ItemStack(SexPistolsItems.MISTA_SUIT_HAT.get())).stream()
                    .map(TranslatableContents::getKey).toList();
            helper.assertTrue(hat.equals(List.of(
                            "item.rotp_sex_pistols.suit.effect.line",
                            "item.rotp_sex_pistols.suit.effect.line.simple",
                            "item.rotp_sex_pistols.suit.effect.line.simple",
                            "item.rotp_sex_pistols.mista_suit_hat.ammo",
                            "item.rotp_sex_pistols.mista_suit_hat.reference_quote")),
                    "The hat shows its three effects, the count and the quote, but shows " + hat);
        });
    }

    private static List<TranslatableContents> tooltip(ItemStack stack) {
        List<Component> rows = new ArrayList<>();
        stack.getItem().appendHoverText(stack, Item.TooltipContext.EMPTY, rows, TooltipFlag.NORMAL);
        return rows.stream().map(row -> (TranslatableContents) row.getContents()).toList();
    }

    @FunctionalInterface
    private interface Body {
        void run(ServerPlayer owner, ItemStack gun);
    }

    private static void run(GameTestHelper helper, String name, Body body) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerPlayer owner = SexPistolsGameTests.makeCompatibleMockPlayer(h, "revolver-controls-" + name);
            try {
                SexPistolsGameTests.positionPlayer(h, owner, 1, 2, 1);
                owner.setNoGravity(true);
                owner.setYRot(0.0F);
                owner.setYHeadRot(0.0F);
                owner.setXRot(0.0F);
                ItemStack gun = loadedGun(h, owner, new ItemStack(SexPistolsItems.REVOLVER.get()));
                body.run(owner, gun);
                h.succeed();
            }
            finally {
                RevolverBulletEntity.discardOwnedBy(owner.serverLevel(), owner.getUUID());
                owner.connection.disconnect(net.minecraft.network.chat.Component.literal("Revolver controls test over"));
            }
        });
    }

    private static ItemStack loadedGun(GameTestHelper helper, ServerPlayer owner, ItemStack gun) {
        ServerLevel level = helper.getLevel();
        owner.setItemSlot(EquipmentSlot.MAINHAND, gun);
        owner.getInventory().add(new ItemStack(SexPistolsItems.REVOLVER_AMMO.get()));
        helper.assertTrue(RevolverItem.openForStandReload(level, owner, gun, true, true)
                        && RevolverItem.loadSelectedChamberIfEmpty(owner, gun)
                        && RevolverItem.closeReloadMode(level, owner, gun),
                "setup: the revolver could not be loaded");
        return gun;
    }

    private static void useKey(ServerPlayer owner, ItemStack gun) {
        ((RevolverItem) gun.getItem()).use(owner.serverLevel(), owner, InteractionHand.MAIN_HAND);
    }

    private static void press(ServerPlayer owner, int operation) {
        RevolverChamberControlPayload.apply(owner, operation);
    }

    private static void pressDuringStop(GameTestHelper helper, ServerPlayer owner, ItemStack gun, boolean absolute,
            int operation) {
        owner.setGameMode(GameType.SURVIVAL);
        var stops = owner.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        Cow stopper = cow(helper, owner, 2.0D);
        try {
            var stop = TimeStopState.Instance.of(stopper.getId(), 20, 20, owner.chunkPosition(), 1,
                    stopper, "revolver_controls_test").withAbsolute(absolute);
            RevolverState before = RevolverItem.state(gun);
            float health = stopper.getHealth();
            Vec3 motion = stopper.getDeltaMovement();
            try {
                helper.assertTrue(stops.tryPutInstance(stop) && stops.shouldFreeze(owner)
                        && TimeStopRestrictions.isHeldByAbsoluteStop(owner) == absolute, "Gun user was not frozen");
                press(owner, operation);
                if (absolute) {
                    RevolverItem revolver = (RevolverItem) gun.getItem();
                    revolver.fire(owner.serverLevel(), owner, gun);
                    revolver.meleeAttack(owner.serverLevel(), owner, gun);
                }
            }
            finally {
                stops.endAbsoluteStopForDepartingOwner(stopper);
                stops.removeInstance(stopper.getId());
            }
            helper.assertTrue(bullets(owner).isEmpty() && RevolverItem.state(gun).equals(before)
                            && RevolverItem.shotCooldown(gun) == 0,
                    "A frozen press fired, changed the cylinder or started a cooldown.");
            helper.assertTrue(!owner.swinging && stopper.getHealth() == health && motion.equals(stopper.getDeltaMovement()),
                    "A frozen press swung the revolver, damaged or knocked back the target.");
        }
        finally {
            stopper.discard();
        }
    }

    private static void standReload(GameTestHelper helper, ServerPlayer owner, StandPower power, String what) {
        SexPistolsGameTests.pressReload(helper, owner, power, SexPistolsIds.SEX_PISTOLS_STAND_RELOAD_PATH,
                STAND_RELOAD_KEY, "Stand Reload " + what);
    }

    // A plain X on the slot: the server resolves the slot's ability anew (the moves are cached once a tick), checks it for
    // a click and presses it under the slot's id.
    private static void standReloadKey(GameTestHelper helper, ServerPlayer owner, StandPower power, String what) {
        Ability base = power.getAbility(SexPistolsIds.SEX_PISTOLS_STAND_RELOAD_PATH);
        helper.assertTrue(base != null, "Sex Pistols has no Stand Reload.");
        owner.setShiftKeyDown(false);
        power._curAvailableMoves.update(power, power.getMoveset());
        AbilityConditionCheck container = power.updateAvailableMoves().getContextVariationContainer(base);
        helper.assertTrue(container != null && container.ability == base
                        && AbilityInput.withConditionCheck(container, owner, InputMethod.CLICK),
                "The server refused X on the Stand Reload slot " + what + " before the press: "
                        + (container == null ? "no ability" : container.ability.name() + " "
                                + container.conditionCheck.isPositive()) + ".");
        FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
        try {
            AbilityInput.keyPress(STAND_RELOAD_KEY, container.ability, owner, input, InputMethod.CLICK, 0.0F,
                    BufferingState.clickCanBuffer(), base.abilityId);
        }
        finally {
            input.release();
            AbilityInput.keyRelease(STAND_RELOAD_KEY, owner);
        }
    }

    private static List<String> actionBarKeys(ServerPlayer owner) {
        EmbeddedChannel channel = SexPistolsGameTests.sentPackets(owner);
        channel.flushOutbound();
        List<String> keys = new ArrayList<>();
        for (Object message : channel.outboundMessages()) {
            if (message instanceof ClientboundSystemChatPacket bar && bar.overlay()
                    && bar.content().getContents() instanceof TranslatableContents text) {
                keys.add(text.getKey());
            }
        }
        return keys;
    }

    private static List<RevolverBulletEntity> bullets(ServerPlayer owner) {
        return owner.serverLevel().getEntitiesOfClass(RevolverBulletEntity.class,
                new AABB(owner.blockPosition()).inflate(16.0D), bullet -> bullet.getOwner() == owner);
    }

    private static Cow cow(GameTestHelper helper, ServerPlayer owner, double ahead) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "setup: no cow");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        Vec3 at = owner.position().add(owner.getLookAngle().scale(ahead));
        cow.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "setup: the cow could not be added");
        return cow;
    }

    private static float memberHealth(ServerPlayer owner, SexPistolsCoordinator coordinator) {
        float health = 0.0F;
        for (int number : SexPistolsIds.SEX_PISTOLS_NUMBERS) {
            SexPistolsEntity member = coordinator.member(owner.serverLevel(), number);
            if (member != null) {
                health += member.getHealth();
            }
        }
        return health;
    }

    private static boolean heardTheBlow(ServerPlayer owner) {
        EmbeddedChannel channel = SexPistolsGameTests.sentPackets(owner);
        channel.flushOutbound();
        for (Object message : channel.outboundMessages()) {
            if (message instanceof ClientboundSoundPacket sound
                    && sound.getSound().value() == SoundEvents.PLAYER_ATTACK_WEAK
                    && sound.getVolume() == 0.7F
                    && sound.getPitch() == 1.15F) {
                return true;
            }
        }
        return false;
    }
}
