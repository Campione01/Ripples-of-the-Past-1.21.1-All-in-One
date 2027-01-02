package rotp.addons.twoh;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/** D4C's real Love Train: what The World Over Heaven's user does crosses it, and its light and misfortune leave him alone. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohLoveTrainGameTests {
    private static final int SPAWN_GRACE_WAIT = 70;

    private TwohLoveTrainGameTests() {}

    @GameTest(template = "empty", batch = "twoh_love_train", timeoutTicks = 160)
    public static void loveTrainNeitherTurnsHimAwayNorTouchesHim(GameTestHelper helper) {
        var loveTrain = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "love_train"));
        helper.assertTrue(loveTrain.isPresent(), "This test needs D4C");
        var user = joined(helper, false);
        var author = joined(helper, true);
        helper.runAfterDelay(SPAWN_GRACE_WAIT, () -> {
            var level = helper.getLevel();
            boolean pvp = level.getServer().isPvpAllowed();
            var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
            TwohTestIsolation.of(helper).allow(husk);
            List<Arrow> arrows = new ArrayList<>();
            try {
                level.getServer().setPvpAllowed(true);
                Vec3 centre = user.position();
                author.setPos(centre.add(1.5, 0, 0));
                husk.setPos(centre.add(-1.5, 0, 0));
                helper.assertTrue(user.addEffect(new MobEffectInstance(loveTrain.get(), 400)), "Fixture Love Train");

                // Two beings near: twenty misfortunes that never chose him mean he cannot be chosen.
                for (int hit = 0; hit < 20; hit++) {
                    husk.setHealth(husk.getMaxHealth());
                    husk.invulnerableTime = 0;
                    author.invulnerableTime = 0;
                    helper.assertTrue(!user.hurt(level.damageSources().mobAttack(husk), 4) && user.getHealth() == user.getMaxHealth(),
                            "The husk's hit went through Love Train");
                    helper.assertTrue(author.getHealth() == author.getMaxHealth() && husk.getHealth() < husk.getMaxHealth(),
                            "The misfortune of hit " + hit + " went to him");
                }
                helper.assertTrue(user.hurt(level.damageSources().playerAttack(author), 4) && user.getHealth() < user.getMaxHealth(),
                        "Love Train turned his hit away");
                helper.assertTrue(author.getHealth() == author.getMaxHealth(), "His own hit came back as misfortune");

                helper.assertTrue(!user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200), husk)
                        && user.addEffect(new MobEffectInstance(MobEffects.POISON, 200), author), "Of two effects only his must take");
                for (LivingEntity shooter : List.of(author, husk)) {
                    var arrow = new Arrow(EntityType.ARROW, level);
                    arrow.setOwner(shooter);
                    arrow.setPos(centre.add(0, 1, 1));
                    helper.assertTrue(level.addFreshEntity(arrow), "Fixture arrow");
                    arrows.add(arrow);
                }
                EventHooks.firePlayerTickPost(user);
                helper.assertTrue(user.hasEffect(MobEffects.POISON), "Love Train purged his effect");
                helper.assertTrue(!arrows.get(0).isRemoved() && arrows.get(1).isRemoved(), "Of two arrows only the husk's must go");
                helper.assertTrue(author.position().equals(centre.add(1.5, 0, 0)), "Love Train moved him to " + author.position());
                helper.assertTrue(!husk.position().equals(centre.add(-1.5, 0, 0)), "Love Train did not move the husk");

                for (LivingEntity source : List.of(author, husk)) {
                    var blast = new Explosion(level, source, centre.x, centre.y, centre.z, 2, false, Explosion.BlockInteraction.KEEP);
                    var affected = new ArrayList<Entity>(List.of(user));
                    EventHooks.onExplosionDetonate(level, blast, affected, 4);
                    helper.assertValueEqual(affected.contains(user), source == author, "Reached by the blast of " + source.getType());
                }
            } finally {
                level.getServer().setPvpAllowed(pvp);
                arrows.forEach(Entity::discard);
                husk.discard();
            }
            helper.succeed();
        });
    }

    /** The Corpse in it is still his (owner, R775: nobody overwrites whoever has the whole Corpse), and his again once it ends. */
    @GameTest(template = "empty", batch = "twoh_love_train_erase")
    public static void theStandOfWhoeverHasTheCorpseInLoveTrainIsNotErased(GameTestHelper helper) throws ReflectiveOperationException {
        var loveTrain = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "love_train"));
        helper.assertTrue(loveTrain.isPresent(), "This test needs D4C");
        var d4c = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "d4c");
        var scene = new TwohAuthorScene(helper);
        var joined = scene.victim(TwohAuthorScene.OTHER);
        var user = joined.player();
        var power = PowerClass.STAND.attachGet(user);
        helper.assertTrue(StandPowerTransitions.insert(power, StandInstance.fromExistingStandId(d4c)).applied(), "Fixture D4C");
        try (var fixture = new TwohCorpseInterventionGameTests.IssuedCorpse(user)) {
            fixture.carry(helper, CorpsePower.PART_IDS);
            helper.assertTrue(d4cSkill(user, "LOVE_TRAIN") && user.hasEffect(loveTrain.get()) && carriedParts(user).isEmpty(),
                    "Fixture Love Train: the Corpse is in it");

            long souls = TwohSoulEnergy.get(scene.author());
            scene.orderStandErased(user);
            var target = TwohOverwriteRuntime.Bound.stand(new StandOverwriteMarks.Key(user.getUUID(), d4c));
            helper.assertValueEqual(TwohOverwriteChecks.check(scene.author(), target, TwohAuthorScene.order("stand_erase")).code(),
                    Code.PROTECTED, "Quote of the erasing");
            joined.tick();
            helper.assertTrue(power.hasPower() && d4c.equals(power.getPowerType().getId()) && power.isSummoned()
                    && StandOverwrites.records(user).isEmpty(), "His Stand was written on");
            helper.assertValueEqual(TwohSoulEnergy.get(scene.author()), souls, "The writer's souls after the refusal");
            helper.assertTrue(user.hasEffect(loveTrain.get()) && carriedParts(user).isEmpty(), "The refused erasing ended Love Train");

            helper.assertTrue(d4cSkill(user, "LOVE_TRAIN_DEACTIVATE") && !user.hasEffect(loveTrain.get()), "Love Train did not end");
            joined.tick();
            var back = carriedParts(user);
            helper.assertTrue(back.size() == CorpsePower.PART_COUNT && Set.copyOf(back).equals(CorpsePower.allPartIds())
                    && user.level().getEntitiesOfClass(ItemEntity.class, user.getBoundingBox().inflate(4)).isEmpty(),
                    "He must have the Corpse again, each part once: " + back);
        }
        helper.succeed();
    }

    private static boolean d4cSkill(ServerPlayer user, String name) throws ReflectiveOperationException {
        var modes = Class.forName("rotp.addons.d4c.ability.D4CPhase2BAbility$Mode");
        var execute = MethodHandles.publicLookup().findStatic(Class.forName("rotp.addons.d4c.D4CPhase2BService"), "execute",
                MethodType.methodType(boolean.class, modes, ServerLevel.class, LivingEntity.class));
        var skill = Arrays.stream(modes.getEnumConstants()).filter(mode -> mode.toString().equals(name)).findFirst().orElseThrow();
        return (boolean) TwohCorpseInterventionGameTests.IssuedCorpse.invoke(execute, skill, user.serverLevel(), user);
    }

    private static List<ResourceLocation> carriedParts(ServerPlayer user) {
        return user.getInventory().items.stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()))
                .filter(CorpsePower.PART_IDS::contains).toList();
    }

    private static TwohMockPlayer joined(GameTestHelper helper, boolean author) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        if (author) {
            PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        }
        helper.getLevel().addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }
}
