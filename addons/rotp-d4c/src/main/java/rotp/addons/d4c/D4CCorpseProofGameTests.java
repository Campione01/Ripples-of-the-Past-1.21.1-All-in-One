package rotp.addons.d4c;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import rotp.addons.d4c.mixin.ItemEntityAgeAccess;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseProofGameTests {
    private D4CCorpseProofGameTests() {}

    @GameTest(template = "empty", batch = "d4c_corpse_proof_lava")
    public static void corpseSurvivesLava(GameTestHelper helper) {
        assertResists(helper, D4CAddon.SAINT_CORPSE_SPINE.get(), "lava", DamageSources::lava);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_fire")
    public static void corpseSurvivesFire(GameTestHelper helper) {
        assertResists(helper, D4CAddon.SAINT_CORPSE_HEART.get(), "fire", DamageSources::inFire);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_explosion")
    public static void corpseSurvivesExplosion(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var level = helper.getLevel();
            ItemEntity item = drop(helper, D4CAddon.SAINT_CORPSE_EARS.get());
            ItemEntity control = drop(helper, Items.STICK);
            var before = registry.save(new CompoundTag(), level.registryAccess());
            try {
                level.explode(null, item.getX() + 0.25D, item.getY(), item.getZ(), 2.0F,
                        Level.ExplosionInteraction.NONE);
                helper.assertTrue(control.isRemoved(), "setup: ordinary drop survived the explosion");
                unchanged(helper, registry, before, item, D4CAddon.SAINT_CORPSE_EARS.get(), "explosion");
            }
            finally {
                item.discard();
                control.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_cactus")
    public static void corpseSurvivesCactus(GameTestHelper helper) {
        assertResists(helper, D4CAddon.SAINT_CORPSE_LEGS.get(), "cactus", DamageSources::cactus);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_other_damage")
    public static void corpseSurvivesMagicLightningAndBypassDamage(GameTestHelper helper) {
        assertResists(helper, D4CAddon.COMPLETE_SAINT_CORPSE.get(), "magic",
                DamageSources::magic);
        assertResists(helper, D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), "lightning",
                DamageSources::lightningBolt);
        assertResists(helper, D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(), "lightning",
                DamageSources::lightningBolt);
        assertResists(helper, D4CAddon.SAINT_CORPSE_HEAD.get(), "bypass damage",
                DamageSources::fellOutOfWorld);
        helper.succeed();
    }

    private static void assertResists(GameTestHelper helper, Item part, String hazard,
            Function<DamageSources, DamageSource> damage) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ItemEntity item = drop(helper, part);
            var before = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
            try {
                boolean damaged = item.hurt(damage.apply(item.damageSources()), 100.0F);
                helper.assertTrue(!damaged, hazard + " dealt damage to the corpse drop");
                unchanged(helper, registry, before, item, part, hazard);
            }
            finally {
                item.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_void")
    public static void corpseReturnsFromTheVoid(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var level = helper.getLevel();
            Item part = D4CAddon.SAINT_CORPSE_THORAX.get();
            ItemEntity item = drop(helper, part);
            var before = registry.save(new CompoundTag(), level.registryAccess());
            double x = item.getX();
            double z = item.getZ();
            // Put the test surface above the GameTest structure's barrier ceiling.
            BlockPos top = item.blockPosition().above(16);
            BlockPos lower = top.below(2);
            Map<BlockPos, BlockState> terrain = new LinkedHashMap<>();
            BlockState originalLower = level.getBlockState(lower);
            BlockState originalTop = level.getBlockState(top);
            BlockState originalAbove = level.getBlockState(top.above());
            try {
                level.setBlockAndUpdate(lower, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(top, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(top.above(), Blocks.WATER.defaultBlockState());
                item.setPos(x, level.getMinBuildHeight() - 100.0D, z);
                item.setDeltaMovement(0.0D, -2.0D, 0.0D);
                item.tick();
                helper.assertTrue(item.getX() == x && item.getZ() == z
                                && Math.abs(item.getY() - (top.getY() + 1.01D)) < 0.001D,
                        "void did not return the drop above the highest standing surface in its column: "
                                + item.position() + ", expected " + new Vec3(x, top.getY() + 1.01D, z));
                unchanged(helper, registry, before, item, part, "void column rescue");

                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
                for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++) {
                    pos.set(top.getX(), y, top.getZ());
                    BlockState state = level.getBlockState(pos);
                    if (!state.isAir()) {
                        terrain.put(pos.immutable(), state);
                        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    }
                }
                item.setPos(x, level.getMinBuildHeight() - 100.0D, z);
                item.tick();
                Vec3 spawn = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
                helper.assertTrue(item.position().distanceToSqr(spawn) < 0.000001D,
                        "a void column without a standing surface did not return the drop to world spawn: "
                                + item.position() + ", expected " + spawn);
                unchanged(helper, registry, before, item, part, "void spawn rescue");
            }
            finally {
                terrain.forEach(level::setBlockAndUpdate);
                level.setBlockAndUpdate(lower, originalLower);
                level.setBlockAndUpdate(top, originalTop);
                level.setBlockAndUpdate(top.above(), originalAbove);
                item.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_despawn")
    public static void corpseSurvivesTheDespawnTimer(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var level = helper.getLevel();
            Item corpse = D4CAddon.COMPLETE_SAINT_CORPSE.get();
            ItemEntity item = drop(helper, corpse);
            ItemEntity loaded = null;
            try {
                ((ItemEntityAgeAccess) item).d4c$setAge(5999);
                item.setDefaultPickUpDelay();
                CompoundTag saved = new CompoundTag();
                item.addAdditionalSaveData(saved);
                item.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                loaded = new ItemEntity(level, item.getX(), item.getY(), item.getZ(), new ItemStack(corpse));
                loaded.setUUID(item.getUUID());
                loaded.setNoGravity(true);
                loaded.readAdditionalSaveData(saved);
                helper.assertTrue(level.addFreshEntity(loaded), "setup: could not reload the corpse drop");
                var before = registry.save(new CompoundTag(), level.registryAccess());

                for (int tick = 0; tick < 12; tick++) {
                    loaded.tick();
                    unchanged(helper, registry, before, loaded, corpse, "despawn timer");
                }
                helper.assertTrue(!loaded.hasPickUpDelay(), "pausing the expiry clock also froze pickup delay");
            }
            finally {
                item.discard();
                if (loaded != null) {
                    loaded.discard();
                }
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_tag")
    public static void standProofTagContainsExactlyTheD4CCorpses(GameTestHelper helper) {
        TagKey<Item> tag = TagKey.create(Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
        for (Item part : D4CSaintCorpse.parts()) {
            helper.assertTrue(new ItemStack(part).is(tag), "stand_proof is missing " + D4CSaintCorpse.id(part));
        }
        helper.assertTrue(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()).is(tag),
                "stand_proof is missing the complete corpse");
        helper.assertTrue(new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get()).is(tag)
                        && !new ItemStack(D4CAddon.SAINT_CORPSE_EYES.get()).is(tag),
                "D4C_EYES_PROTECTION_TAG_EXCLUDES_ONLY_LEGACY_EYES");
        helper.assertTrue(!new ItemStack(D4CAddon.SAINT_CORPSE_REPLICA.get()).is(tag),
                "stand_proof includes the replica");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_proof_disabled")
    public static void corpseDropsStayProtectedWithUniquenessDisabled(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            boolean original = D4CConfig.corpseUniqueness();
            ItemEntity damaged = null;
            ItemEntity expired = null;
            ItemEntity lost = null;
            try {
                expired = drop(helper, D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
                helper.assertTrue(expired.getAge() == Short.MIN_VALUE,
                        "setup: the original drop must have unlimited life");

                D4CConfig.CORPSE_UNIQUENESS.set(false);
                damaged = drop(helper, D4CAddon.SAINT_CORPSE_HEART.get());
                helper.assertTrue(!damaged.getItem().has(D4CSaintCorpse.TOKEN.get())
                                && !damaged.hurt(damaged.damageSources().lava(), 100.0F) && !damaged.isRemoved(),
                        "disabling uniqueness must leave ordinary corpse drops untracked and fireproof");
                expired.tick();
                helper.assertTrue(!expired.isRemoved() && expired.getAge() == Short.MIN_VALUE,
                        "an existing drop must retain its unlimited life when uniqueness is disabled");
                lost = drop(helper, D4CAddon.SAINT_CORPSE_SPINE.get());
                lost.setPos(lost.getX(), helper.getLevel().getMinBuildHeight() - 100.0D, lost.getZ());
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(lost));
                helper.assertTrue(!lost.isRemoved() && lost.getY() == helper.getLevel().getMinBuildHeight() + 4.0D,
                        "void rescue must keep working with uniqueness disabled");
            }
            finally {
                D4CConfig.CORPSE_UNIQUENESS.set(original);
                for (ItemEntity item : new ItemEntity[] {damaged, expired, lost}) {
                    if (item != null) {
                        item.discard();
                    }
                }
            }
        });
        helper.succeed();
    }

    private static ItemEntity drop(GameTestHelper helper, Item part) {
        if (D4CSaintCorpse.isComplete(part)) {
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-proof-issuer", new Vec3(1.5D, 2.0D, 1.5D));
            var registry = D4CCorpseRegistry.get(player.server);
            return D4CCorpseUniquenessGameTests.drop(helper, D4CCorpseUniquenessGameTests.issueComplete(helper, registry, player));
        }
        return D4CCorpseUniquenessGameTests.drop(helper, new ItemStack(part));
    }

    private static void unchanged(GameTestHelper helper, D4CCorpseRegistry registry, CompoundTag before,
            ItemEntity item, Item part, String hazard) {
        var entry = D4CSaintCorpse.isComplete(part) ? registry.completeEntry() : registry.entry(part);
        helper.assertTrue(!item.isRemoved() && item.getItem().is(part) && entry.token() != null
                        && entry.token().equals(item.getItem().get(D4CSaintCorpse.TOKEN.get())),
                hazard + " removed or replaced the real corpse drop");
        helper.assertTrue(before.equals(registry.save(new CompoundTag(), helper.getLevel().registryAccess())),
                hazard + " changed the corpse registry");
    }
}
