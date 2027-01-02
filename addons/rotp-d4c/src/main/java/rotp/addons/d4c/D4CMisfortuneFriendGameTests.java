package rotp.addons.d4c;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

/**
 * Owner 2026-11-25 (gap 8.3, 「排除友方」): Love Train's misfortune never goes to the D4C user's friends: himself, his
 * vessel, his team, players he may not harm, what he owns and, on a core with the creature layer, the beings friendly
 * to him. With nobody else near, the hit on D4C is still cancelled and the misfortune is gone. Each test has its own
 * batch, so the misfortune can only go to the beings it places.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CMisfortuneFriendGameTests {
    private static final int TIMEOUT = 60 + GameTestChunkTickets.WAIT_TICKS;
    private static final int TRIALS = 40;
    private static final String BOND = "rotp_d4c_test.misfortune_bond";
    private static boolean bondProviderRegistered;

    private D4CMisfortuneFriendGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_misfortune_team_wolf")
    public static void aTeammateAndATamedWolfBesideAHostileMobLeaveOnlyTheMob(GameTestHelper helper) {
        run(helper, h -> {
            ServerLevel level = h.getLevel();
            ServerPlayer user = player(h, "d4c_mf_user", 0.0D);
            ServerPlayer teammate = player(h, "d4c_mf_mate", 2.0D);
            PlayerTeam team = team(level, user, teammate);
            try {
                Wolf wolf = tamedWolf(h, user, 3.0D);
                Husk husk = mob(h, EntityType.HUSK, 4.0D);
                List<LivingEntity> chosen = misfortunes(level, user, user, user, teammate, wolf, husk);
                h.assertTrue(chosen.stream().allMatch(c -> c == husk),
                        "The misfortune went to " + names(chosen, husk) + "; only the hostile husk may take it");
                h.assertTrue(teammate.getHealth() == teammate.getMaxHealth() && wolf.getHealth() == wolf.getMaxHealth(),
                        "A friend lost health: teammate " + teammate.getHealth() + ", wolf " + wolf.getHealth());
            }
            finally {
                level.getScoreboard().removePlayerTeam(team);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_misfortune_friends_only")
    public static void withOnlyFriendsNearTheMisfortuneIsGoneAndD4CTakesNothing(GameTestHelper helper) {
        run(helper, h -> {
            ServerLevel level = h.getLevel();
            ServerPlayer user = player(h, "d4c_mf_alone", 0.0D);
            ServerPlayer teammate = player(h, "d4c_mf_alone_mate", 2.0D);
            PlayerTeam team = team(level, user, teammate);
            try {
                Wolf wolf = tamedWolf(h, user, 3.0D);
                h.assertTrue(user.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200, 0, false, false, true)),
                        "fixture: Love Train could not be applied");
                float userBefore = user.getHealth();
                boolean hurt = user.hurt(level.damageSources().mobAttack(wolf), 4.0F);
                h.assertTrue(!hurt && user.getHealth() == userBefore,
                        "The hit on the Love Train user was not cancelled (" + userBefore + " -> " + user.getHealth() + ")");
                h.assertTrue(teammate.getHealth() == teammate.getMaxHealth() && wolf.getHealth() == wolf.getMaxHealth(),
                        "A friend took the misfortune: teammate " + teammate.getHealth() + ", wolf " + wolf.getHealth());
                List<LivingEntity> chosen = misfortunes(level, user, user, teammate, wolf);
                h.assertTrue(chosen.stream().allMatch(c -> c == null),
                        "With only friends near the misfortune went to " + names(chosen, null));
            }
            finally {
                level.getScoreboard().removePlayerTeam(team);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_misfortune_pvp")
    public static void withPvpOffAnotherPlayerIsNeverChosen(GameTestHelper helper) {
        run(helper, h -> {
            ServerLevel level = h.getLevel();
            MinecraftServer server = level.getServer();
            boolean pvp = server.isPvpAllowed();
            ServerPlayer user = player(h, "d4c_mf_pvp_user", 0.0D);
            ServerPlayer other = player(h, "d4c_mf_pvp_other", 2.0D);
            Husk husk = mob(h, EntityType.HUSK, 4.0D);
            try {
                server.setPvpAllowed(false);
                List<LivingEntity> off = misfortunes(level, user, user, other, husk);
                h.assertTrue(off.stream().allMatch(c -> c == husk),
                        "With PvP off the misfortune went to " + names(off, husk));
                server.setPvpAllowed(true);
                List<LivingEntity> on = misfortunes(level, user, user, other, husk);
                h.assertTrue(on.contains(other),
                        "With PvP on the other player was never chosen in " + TRIALS + " misfortunes");
            }
            finally {
                server.setPvpAllowed(pvp);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_misfortune_vessel")
    public static void theUsersVesselIsNeverChosen(GameTestHelper helper) {
        run(helper, h -> {
            ServerLevel level = h.getLevel();
            ServerPlayer user = player(h, "d4c_mf_vessel_user", 0.0D);
            Cow vessel = mob(h, EntityType.COW, 2.0D);
            Husk husk = mob(h, EntityType.HUSK, 4.0D);
            List<LivingEntity> unbound = misfortunes(level, user, user, vessel, husk);
            h.assertTrue(unbound.contains(vessel), "fixture: the cow is never chosen even before it is the vessel");
            user.getPersistentData().putUUID(D4CLoveTrainManga.VESSEL, vessel.getUUID());
            try {
                List<LivingEntity> bound = misfortunes(level, user, user, vessel, husk);
                h.assertTrue(bound.stream().allMatch(c -> c == husk),
                        "The misfortune went to " + names(bound, husk) + "; the vessel must be spared");
            }
            finally {
                user.getPersistentData().remove(D4CLoveTrainManga.VESSEL);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_misfortune_self")
    public static void theUserIsNeverChosenForAHitOnWhatHeProtects(GameTestHelper helper) {
        run(helper, h -> {
            ServerLevel level = h.getLevel();
            ServerPlayer user = player(h, "d4c_mf_self_user", 0.0D);
            Cow protectedOne = mob(h, EntityType.COW, 2.0D);
            protectedOne.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200, 0, false, false, true));
            Husk husk = mob(h, EntityType.HUSK, 4.0D);
            List<LivingEntity> chosen = misfortunes(level, protectedOne, user, user, husk);
            h.assertTrue(chosen.stream().allMatch(c -> c == husk),
                    "The misfortune went to " + names(chosen, husk) + "; the D4C user himself must be spared");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_misfortune_stand")
    public static void aHitOnTheStandSparesWhatItsUserOwns(GameTestHelper helper) {
        run(helper, h -> {
            ServerLevel level = h.getLevel();
            try (D4CGameTestScene scene = new D4CGameTestScene(h, "d4c_mf_stand_user", true)) {
                Wolf wolf = tamedWolf(h, scene.owner, 3.0D);
                Husk husk = mob(h, EntityType.HUSK, 4.0D);
                List<LivingEntity> chosen = misfortunes(level, scene.stand, scene.stand, wolf, husk);
                h.assertTrue(chosen.stream().allMatch(c -> c == husk),
                        "A hit on the Stand passed the misfortune to " + names(chosen, husk)
                                + "; its user's wolf must be spared");
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_misfortune_creature")
    public static void aCreatureFriendlyToTheUserIsNeverChosen(GameTestHelper helper) {
        run(helper, h -> {
            ServerLevel level = h.getLevel();
            if (!D4CMisfortuneFilter.hasCreatureLayer()) {
                // The workspace's core predates the creature layer; the rule runs on a core that has it.
                h.assertTrue(!classPresent("rotp.core.api.creature.CreatureBonds"),
                        "The core has the creature layer but D4C does not see it");
                return;
            }
            ServerPlayer user = player(h, "d4c_mf_bond_user", 0.0D);
            ServerPlayer mate = player(h, "d4c_mf_bond_mate", 1.0D);
            PlayerTeam team = team(level, user, mate);
            try {
                registerBondProvider();
                Husk own = mob(h, EntityType.HUSK, 2.0D, user.getUUID());
                // the core's relation alone spares it: a teammate's creature is neither the user's nor his ally
                Husk matesCreature = mob(h, EntityType.HUSK, 3.0D, mate.getUUID());
                Husk wild = mob(h, EntityType.HUSK, 4.0D);
                List<LivingEntity> chosen = misfortunes(level, user, user, own, matesCreature, wild);
                h.assertTrue(chosen.stream().allMatch(c -> c == wild), "The misfortune went to " + names(chosen, wild)
                        + "; the user's own creature and his teammate's must be spared");
            }
            finally {
                level.getScoreboard().removePlayerTeam(team);
            }
        });
    }

    // Owner #856: the Love Train turns away what would take hold of its holder; however often it is tried in a row, it is
    // one misfortune. Without the Love Train the same grab takes.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_love_train_ward")
    public static void aGrabIsTurnedAwayAndIsOneMisfortune(GameTestHelper helper) {
        run(helper, h -> {
            ServerPlayer user = player(h, "d4c_ward_user", 0.0D);
            Husk husk = mob(h, EntityType.HUSK, 4.0D);
            user.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200, 0, false, false, true));
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(user));
            h.assertTrue(!grabs(husk, user), "The grab took hold of a Love Train user");
            h.assertTrue(husk.getHealth() < husk.getMaxHealth(), "Nobody near had the misfortune");
            husk.setHealth(husk.getMaxHealth());
            husk.invulnerableTime = 0;
            h.assertTrue(!grabs(husk, user) && husk.getHealth() == husk.getMaxHealth(),
                    "The same harm, tried again, took hold or was a second misfortune: " + husk.getHealth());
            user.removeEffect(D4CAddon.LOVE_TRAIN);
            h.assertTrue(grabs(husk, user), "Without the Love Train the grab was refused");
        });
    }

    private static boolean grabs(Mob grabber, LivingEntity target) {
        grabber.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(target);
        return LivingComponentGrab.getEntityGrabbing(target) == grabber;
    }

    // ------------------------------------------------------------------ fixtures

    // PvP on, so that each rule is seen alone: with it off every player is spared as one he may not harm
    private static void run(GameTestHelper helper, Consumer<GameTestHelper> body) {
        GameTestChunkTickets.forTest(helper).coverAround(helper.absolutePos(BlockPos.ZERO), 8).whenTicking(() -> {}, h -> {
            MinecraftServer server = h.getLevel().getServer();
            boolean pvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            try {
                body.accept(h);
                h.succeed();
            }
            finally {
                server.setPvpAllowed(pvp);
                SPAWNED.forEach(Entity::discard);
                SPAWNED.clear();
                D4CCorpseTestPlayers.discardCreated();
            }
        });
    }

    private static final List<Entity> SPAWNED = new ArrayList<>();

    private static ServerPlayer player(GameTestHelper helper, String name, double x) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, name, new Vec3(1.5D + x, 2.0D, 1.5D));
        player.setNoGravity(true);
        return player;
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, double x) {
        return mob(helper, type, x, null);
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, double x, UUID owner) {
        T mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "fixture: no " + type);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        Vec3 at = helper.absoluteVec(new Vec3(1.5D + x, 2.0D, 3.5D));
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        // Stand-Bearing Creatures reads and caches the bond during the join event.
        if (owner != null) mob.getPersistentData().putUUID(BOND, owner);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "fixture: the " + type + " could not join");
        SPAWNED.add(mob);
        return mob;
    }

    private static Wolf tamedWolf(GameTestHelper helper, LivingEntity owner, double x) {
        Wolf wolf = mob(helper, EntityType.WOLF, x);
        wolf.setTame(true, false);
        wolf.setOwnerUUID(owner.getUUID());
        helper.assertTrue(wolf.isTame() && owner.getUUID().equals(wolf.getOwnerUUID()), "fixture: the wolf is not tamed");
        return wolf;
    }

    private static PlayerTeam team(ServerLevel level, ServerPlayer... members) {
        Scoreboard scoreboard = level.getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam("d4c_mf_" + UUID.randomUUID().toString().substring(0, 8));
        for (ServerPlayer member : members) {
            scoreboard.addPlayerToTeam(member.getScoreboardName(), team);
        }
        return team;
    }

    // who took each of TRIALS misfortunes passed on from the target, everyone watched healed before each
    private static List<LivingEntity> misfortunes(ServerLevel level, LivingEntity target, LivingEntity user,
            LivingEntity... watched) {
        List<LivingEntity> chosen = new ArrayList<>();
        for (int i = 0; i < TRIALS; i++) {
            for (LivingEntity living : watched) {
                living.setHealth(living.getMaxHealth());
                living.invulnerableTime = 0;
            }
            chosen.add(D4CCorpseService.redirectMisfortune(level, target, user));
        }
        for (LivingEntity living : watched) {
            living.setHealth(living.getMaxHealth());
        }
        return chosen;
    }

    private static String names(List<LivingEntity> chosen, LivingEntity expected) {
        List<String> others = new ArrayList<>();
        for (LivingEntity living : chosen) {
            if (living != expected) {
                others.add(living == null ? "nobody" : living.getName().getString());
            }
        }
        return others.isEmpty() ? "only the expected one" : others.size() + " times another: " + others.subList(0,
                Math.min(5, others.size()));
    }

    private static boolean classPresent(String name) {
        try {
            Class.forName(name);
            return true;
        }
        catch (ClassNotFoundException absent) {
            return false;
        }
    }

    // A creature carrying BOND is bonded to the UUID it holds, through the core's own provider registry.
    private static synchronized void registerBondProvider() {
        if (bondProviderRegistered) {
            return;
        }
        try {
            Class<?> bonds = Class.forName("rotp.core.api.creature.CreatureBonds");
            Class<?> providerType = Class.forName("rotp.core.api.creature.BondProvider");
            Class<?> bondType = Class.forName("rotp.core.api.creature.Bond");
            var bond = bondType.getConstructor(UUID.class, ResourceLocation.class);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(D4CAddon.MOD_ID, "test_misfortune_bond");
            Object provider = Proxy.newProxyInstance(providerType.getClassLoader(), new Class<?>[] {providerType},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "bondOf" -> args[0] instanceof Mob mob && mob.getPersistentData().hasUUID(BOND)
                                ? bond.newInstance(mob.getPersistentData().getUUID(BOND), id) : null;
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        case "toString" -> "D4C misfortune test bonds";
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            bonds.getMethod("registerProvider", ResourceLocation.class, providerType).invoke(null, id, provider);
            bondProviderRegistered = true;
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The core's creature bond fixture failed", e);
        }
    }
}
