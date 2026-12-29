package rotp.addons.d4c;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseDeflectionGameTests {
    private static final Vec3 POSITION = new Vec3(4.5, 3, 3.5);

    private D4CCorpseDeflectionGameTests() {}

    @GameTest(template = "empty", batch = "d4c_head_clock", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 250)
    public static void onlyOneArrowInTwelveServerSecondsEvenAcrossALoad(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerPlayer holder = D4CCorpseTestPlayers.silent(h, "HeadClock", POSITION);
            try {
                holder.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEAD.get()));
                fire(h, holder, arrow(holder), true, "first arrow");
                CompoundTag saved = holder.saveWithoutId(new CompoundTag());
                fire(h, holder, arrow(holder), false, "second arrow in the same tick");
                h.runAfterDelay(239, () -> afterLoad(h, holder, saved, false));
                h.runAfterDelay(240, () -> {
                    afterLoad(h, holder, saved, true);
                    h.succeed();
                });
            } finally {
                D4CCorpseTestPlayers.discardCreated();
            }
        });
    }

    private static void afterLoad(GameTestHelper helper, ServerPlayer original, CompoundTag saved, boolean ready) {
        ServerPlayer loaded = D4CCorpseTestPlayers.silent(helper, original.getGameProfile(), POSITION);
        try {
            loaded.load(saved.copy());
            if (ready) {
                ItemStack head = loaded.getInventory().removeItemNoUpdate(0);
                fire(helper, loaded, arrow(loaded), false, "head removed");
                loaded.getInventory().setItem(0, head);
            }
            fire(helper, loaded, arrow(loaded), ready, ready ? "tick 240" : "tick 239");
        } finally {
            D4CCorpseTestPlayers.discardCreated();
        }
    }

    @GameTest(template = "empty", batch = "d4c_head_friends", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void friendsMissesAndGoldenSpinLeaveTheWholeCorpseReady(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Wolf wolf = h.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(1, 3, 1));
            try {
                ServerPlayer holder = D4CCorpseTestPlayers.silent(h, "HeadFriends", POSITION);
                wolf.tame(holder);
                holder.getInventory().setItem(0, new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
                // Little Maid can cancel a pet's hit on its owner before the snowball breaks.
                Snowball friendly = new Snowball(h.getLevel(), wolf);
                aim(friendly, holder.getBoundingBox().getCenter());
                var impacts = new java.util.ArrayList<ProjectileImpactEvent>();
                Consumer<ProjectileImpactEvent> observe = event -> {
                    if (event.getProjectile() == friendly) impacts.add(event);
                };
                NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, ProjectileImpactEvent.class, observe);
                try {
                    h.assertTrue(h.getLevel().addFreshEntity(friendly), "Could not add the friendly shot");
                    friendly.tick();
                    h.assertTrue(impacts.size() == 1 && impacts.getFirst().getRayTraceResult() instanceof EntityHitResult hit
                            && hit.getEntity() == holder, "The wolf's shot did not reach its holder");
                    h.assertTrue(friendly.getOwner() == wolf && friendly.getDeltaMovement().x > 0,
                            "The head deflected a shot from its holder's wolf");
                    h.assertTrue(friendly.isRemoved() == !impacts.getFirst().isCanceled(),
                            "The snowball must break exactly when the impact goes through");
                } finally {
                    NeoForge.EVENT_BUS.unregister(observe);
                    friendly.discard();
                }
                Arrow golden = arrow(holder);
                Interplay.charge(golden, Element.SPIN, 2, 20, golden.getUUID());
                fire(h, holder, golden, false, "Golden Spin");
                Arrow wide = arrow(holder);
                wide.setPos(wide.position().add(0, 0, 2));
                try {
                    h.assertTrue(h.getLevel().addFreshEntity(wide), "Could not add the wide shot");
                    wide.tick();
                    h.assertTrue(wide.isAlive() && wide.getDeltaMovement().x > 0, "An arrow missing the holder turned");
                } finally {
                    wide.discard();
                }
                fire(h, holder, arrow(holder), true, "first ordinary hit on the whole corpse");
            } finally {
                wolf.discard();
                D4CCorpseTestPlayers.discardCreated();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "d4c_head_tusk", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void anActFourNailPassesAnAbsorbedHeadAndAnActThreeNailTurns(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            D4CCorpseUniquenessGameTests.enforced(h, registry -> {
                var owner = D4CCorpseTestPlayers.silent(h, "HeadOwner", new Vec3(4.5, 3, 5.5));
                var shooter = D4CCorpseTestPlayers.silent(h, "HeadTusk", new Vec3(1.5, 3, 3.5));
                Wolf wolf = h.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(4, 3, 3));
                var server = h.getLevel().getServer();
                boolean pvp = server.isPvpAllowed();
                try {
                    server.setPvpAllowed(true);
                    wolf.tame(owner);
                    PowerClass.STAND.attachGet(wolf).setStand(ModStands.STAR_PLATINUM.get());
                    ItemStack head = new ItemStack(D4CAddon.SAINT_CORPSE_HEAD.get());
                    h.assertTrue(registry.allocateForIssue(head, false, owner), "Could not issue the head");
                    owner.setItemInHand(InteractionHand.MAIN_HAND, head);
                    h.assertTrue(D4CCompanions.absorb(owner, wolf, head), "The wolf did not absorb the head");
                    var tusk = StandInstance.fromExistingStandId(D4CCorpseAwakenings.TUSK);
                    h.assertTrue(tusk != null && StandPowerTransitions.insert(PowerClass.STAND.attachGet(shooter), tusk)
                            .applied(), "The Tusk add-on must be present for this impact test");
                    fire(h, wolf, nail(shooter, wolf, 3), false, "Tusk ACT4");
                    fire(h, wolf, nail(shooter, wolf, 2), true, "Tusk ACT3");
                } finally {
                    server.setPvpAllowed(pvp);
                    wolf.discard();
                }
            });
            h.succeed();
        });
    }

    // Restore a real nail in flight. Its saved ACT is zero-based and independent of the shooter's current ACT.
    private static Projectile nail(ServerPlayer shooter, LivingEntity target, int act) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_t", "nail"))
                .orElseThrow();
        Projectile nail = (Projectile) type.create(shooter.level());
        var saved = nail.saveWithoutId(new CompoundTag());
        saved.putInt("TuskAct", act);
        nail.load(saved);
        nail.setOwner(shooter);
        aim(nail, target.getBoundingBox().getCenter());
        return nail;
    }

    private static Arrow arrow(LivingEntity target) {
        Arrow arrow = new Arrow(target.level(), 0, 0, 0, new ItemStack(Items.ARROW), null);
        aim(arrow, target.getBoundingBox().getCenter());
        return arrow;
    }

    private static void aim(Projectile shot, Vec3 center) {
        shot.setPos(center.add(-1.25, 0, 0));
        shot.setNoGravity(true);
        shot.shoot(1, 0, 0, 1.5F, 0.0F);
    }

    private static void fire(GameTestHelper helper, LivingEntity target, Projectile shot, boolean turns, String label) {
        var owner = shot.getOwner();
        float before = target.getHealth();
        target.invulnerableTime = 0;
        try {
            helper.assertTrue(helper.getLevel().addFreshEntity(shot), "Could not launch " + label);
            shot.tick();
            if (turns) {
                helper.assertTrue(shot.isAlive() && shot.getDeltaMovement().x < 0.0 && shot.getOwner() == owner
                        && target.getHealth() == before, label + " did not turn away cleanly");
            } else {
                helper.assertTrue(target.getHealth() < before, label + " did not hit");
            }
        } finally {
            shot.discard();
        }
    }
}
