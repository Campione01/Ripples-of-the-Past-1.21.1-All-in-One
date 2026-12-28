package rotp.addons.twoh;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.entity.LivingRevivalBlocker;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRevivalBlockerGameTests {
    private static final Set<UUID> BLOCKED = new HashSet<>();
    private static final Set<UUID> DEAD_WOLVES = new HashSet<>();

    static {
        LivingRevivalBlockers.register(id("test/revival"), new LivingRevivalBlocker() {
            @Override
            public boolean isBlocked(LivingEntity target, LivingRevivalKind kind) {
                return (kind == LivingRevivalKind.LETHAL_DAMAGE_RESCUE || kind == LivingRevivalKind.OTHER)
                        && BLOCKED.contains(target.getUUID());
            }

            @Override
            public boolean isBlocked(MinecraftServer server, UUID identity, EntityType<?> type, LivingRevivalKind kind) {
                return kind == LivingRevivalKind.OTHER && type == EntityType.WOLF && DEAD_WOLVES.contains(identity);
            }
        });
    }

    private TwohRevivalBlockerGameTests() {}

    @GameTest(template = "empty", batch = "twoh_revival_blocker")
    public static void undyingRespectsRevivalBlocker(GameTestHelper helper) {
        var author = caster(helper);
        if (TwohCorpseLimits.restrictionsEnabled()) {
            TwohCorpsePartIdsGameTests.publishHeldParts(author, Set.of(TwohCorpseLimits.part("heart")));
        }
        var undying = OverwriteDefinitions.current().operation(id("undying"));
        for (boolean veto : new boolean[] {false, true}) {
            var wolf = helper.spawn(EntityType.WOLF, new Vec3(1.5, 1, 1.5));
            try {
                helper.assertTrue(LivingOverwriteHandlers.apply(author, wolf, undying, "", 0, null, 1000),
                        "Could not write Undying to the target");
                var record = OverwriteStates.records(wolf).getFirst();
                if (veto) BLOCKED.add(wolf.getUUID());
                wolf.hurt(wolf.damageSources().generic(), 1000);
                boolean retained = OverwriteStates.find(wolf, record.id()) != null;
                helper.assertTrue(veto ? wolf.isDeadOrDying() && retained
                                : wolf.getHealth() == wolf.getMaxHealth() * 0.5F && !retained,
                        "Undying should only spend the overwrite and restore health without a veto, veto=" + veto);
            } finally {
                BLOCKED.remove(wolf.getUUID());
                wolf.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_revival_blocker")
    public static void auraArmorRespectsRevivalBlocker(GameTestHelper helper) {
        var player = caster(helper);
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(TheWorldOverHeavenAddon.TWOH.get().summon(player, power), "Could not summon TWOH");
        helper.assertTrue(incoming(player, 30).isCanceled() && incoming(player, 40).getAmount() == 32,
                "Expected the summoned aura to block a small hit and reduce a larger one");
        BLOCKED.add(player.getUUID());
        try {
            for (int amount : new int[] {30, 40}) {
                var hit = incoming(player, amount);
                helper.assertTrue(!hit.isCanceled() && hit.getAmount() == amount,
                        "The aura canceled or reduced a vetoed hit of " + amount);
            }
        } finally {
            BLOCKED.remove(player.getUUID());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_revival_blocker")
    public static void worldRuleDamageRespectsRevivalBlocker(GameTestHelper helper) {
        var author = caster(helper);
        TwohSoulEnergy.set(author, 20_000_000);
        var cast = TwohWorldRules.cast(author,
                new TwohWorldRules.Request(id("no_fall_damage"), "", Scope.AREA, Form.HELD, 16));
        helper.assertTrue(cast.success() && cast.zone() != null, "Could not create the damage rule " + cast.code());
        try {
            var wolf = helper.spawn(EntityType.WOLF, new Vec3(1.5, 1, 1.5));
            try {
                var source = wolf.damageSources().fall();
                float before = wolf.getHealth();
                helper.assertTrue(!wolf.hurt(source, 1000) && wolf.getHealth() == before,
                        "The active damage-type rule did not protect an ordinary target");
                BLOCKED.add(wolf.getUUID());
                wolf.hurt(source, 1000);
                helper.assertTrue(wolf.isDeadOrDying(), "The damage-type rule still protected a vetoed target");
            } finally {
                BLOCKED.remove(wolf.getUUID());
                wolf.discard();
            }
        } finally {
            TwohWorldRules.remove(helper.getLevel().getServer(), cast.zone().id());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_revival_blocker")
    public static void reviveCheckRespectsRevivalBlocker(GameTestHelper helper) {
        helper.setBlock(BlockPos.ZERO, Blocks.STONE);
        var author = caster(helper);
        var level = helper.getLevel();
        var records = ReviveRecords.get(level.getServer());
        var wolf = helper.spawn(EntityType.WOLF, new Vec3(0.5, 1, 1.5));
        UUID identity = wolf.getUUID();
        try {
            wolf.setTame(true, true);
            wolf.setOwnerUUID(author.getUUID());
            BLOCKED.add(identity);
            helper.assertValueEqual(ReviveService.registerRevive(author, wolf), ReviveService.Check.DISABLED,
                    "A live revival veto must prevent registration");
            BLOCKED.remove(identity);
            DEAD_WOLVES.add(identity);
            helper.assertValueEqual(ReviveService.registerRevive(author, wolf), ReviveService.Check.DISABLED,
                    "A veto by identity must also prevent registration");
            DEAD_WOLVES.remove(identity);
            helper.assertTrue(!records.hasSnapshots(identity), "A refused registration left a snapshot");
            helper.assertValueEqual(ReviveService.registerRevive(author, wolf), ReviveService.Check.OK,
                    "Could not register the owned wolf after both vetoes cleared");
            wolf.kill();
            wolf.discard();
            var row = records.deadFor(author.getUUID()).getFirst();
            helper.assertTrue(identity.equals(row.identity()) && level.getEntity(identity) == null
                            && ReviveService.check(author, row) == ReviveService.Check.OK,
                    "The removed follower should be eligible for revival before the veto");
            DEAD_WOLVES.add(identity);
            helper.assertValueEqual(ReviveService.check(author, row), ReviveService.Check.DISABLED,
                    "The dead follower's identity must veto the revival preview");
            helper.assertValueEqual(ReviveService.restore(author, row), ReviveService.Check.DISABLED,
                    "The dead follower's identity must veto the revival itself");
            DEAD_WOLVES.remove(identity);
            helper.assertTrue(level.getEntity(identity) == null && ReviveService.check(author, row) == ReviveService.Check.OK,
                    "Refusing revival must leave the body absent and the original record usable");
        } finally {
            BLOCKED.remove(identity);
            DEAD_WOLVES.remove(identity);
            wolf.discard();
            records.forgetLiveSnapshot(author.getUUID(), identity);
            records.dropDeadForIdentity(identity);
        }
        helper.succeed();
    }

    private static TwohMockPlayer caster(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(TheWorldOverHeavenAddon.TWOH.get())).applied(),
                "Could not give the caster TWOH");
        return player;
    }

    private static LivingIncomingDamageEvent incoming(LivingEntity target, float amount) {
        return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(target,
                new DamageContainer(target.damageSources().generic(), amount)));
    }
}
