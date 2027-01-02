package rotp.addons.d4c;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.ability.D4CCorpseExtractAbility;
import rotp.addons.d4c.entity.D4CCorpseRemainsEntity;
import rotp.addons.d4c.network.AbsorbedCorpsePartsPayload;
import rotp.addons.d4c.network.OpenCompanionCorpsePayload;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_useitem.ServerSideLivingClick;
import rotp.core.subsystems.uniqueness.StandUniqueness;

/**
 * Parts in the body (R773 corpse C1, C2, A4): held-use absorption, effects while absorbed,
 * D4C's corpse_extract, the remains of a dead holder, the guidance line, and first receipt from any route.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseBodyGameTests {
    private D4CCorpseBodyGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60, batch = "d4c_corpse_body_sync")
    public static void absorbedCorpsePartsAreSyncedOnlyToTheirHolder(GameTestHelper helper) {
        Vec3 position = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        try (var holder = new D4CRecordingServerPlayer(helper, "d4c-absorb-sync", position);
                var observer = new D4CRecordingServerPlayer(helper, "d4c-absorb-view", position.add(0, 0, 2))) {
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(holder.player));
            helper.assertTrue(holder.payloads(AbsorbedCorpsePartsPayload.class).equals(List.of(new AbsorbedCorpsePartsPayload(0))),
                    "Login did not give the holder one empty snapshot");
            holder.clear();
            observer.clear();
            holder.player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            Set<ResourceLocation> parts = Set.of(id(D4CAddon.SAINT_CORPSE_LEFT_ARM.get()),
                    id(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()), id(D4CAddon.SAINT_CORPSE_SPINE.get()));
            int mask = 0;
            for (Item part : List.of(D4CAddon.SAINT_CORPSE_LEFT_ARM.get(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(),
                    D4CAddon.SAINT_CORPSE_SPINE.get())) mask |= 1 << D4CSaintCorpse.parts().indexOf(part);
            var snapshot = new AbsorbedCorpsePartsPayload(mask);
            D4CSaintCorpse.setAbsorbed(holder.player, parts);
            D4CSaintCorpse.setAbsorbed(holder.player, parts);
            helper.assertTrue(holder.payloads(AbsorbedCorpsePartsPayload.class).equals(List.of(snapshot)),
                    "Absorption sent duplicate data or included the unabsorbed heart");
            holder.clear();
            D4CCorpseEvents.onRespawn(new PlayerEvent.PlayerRespawnEvent(holder.player, false));
            helper.assertTrue(holder.payloads(AbsorbedCorpsePartsPayload.class).equals(List.of(snapshot)),
                    "Respawn did not send exactly one absorbed mask");
            holder.clear();
            D4CCorpseEvents.onChangedDimension(new PlayerEvent.PlayerChangedDimensionEvent(
                    holder.player, Level.NETHER, holder.player.level().dimension()));
            helper.assertTrue(holder.payloads(AbsorbedCorpsePartsPayload.class).equals(List.of(snapshot)),
                    "Changing dimension did not send exactly one absorbed mask");
            holder.clear();
            D4CSaintCorpse.setAbsorbed(holder.player, Set.of());
            helper.assertTrue(holder.payloads(AbsorbedCorpsePartsPayload.class).equals(List.of(new AbsorbedCorpsePartsPayload(0))),
                    "Removing the absorbed parts did not clear the mask");
            helper.assertTrue(observer.payloads(AbsorbedCorpsePartsPayload.class).isEmpty(),
                    "The nearby observer received another player's absorbed parts");
        }
        helper.succeed();
    }

    private static ResourceLocation id(net.minecraft.world.item.Item item) {
        return D4CSaintCorpse.id(item);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_absorb")
    public static void aStandingHeldUseAbsorbsAndThePartWorksInTheBody(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-absorb", new Vec3(1.5D, 2.0D, 1.5D));
        ItemStack heart = new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, heart);
        var plain = heart.use(player.serverLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(!player.isShiftKeyDown() && plain.getResult().consumesAction() && player.isUsingItem()
                        && player.getUseItemRemainingTicks() == D4CConfig.absorbTicks()
                        && D4CSaintCorpse.absorbed(player).isEmpty(),
                "a standing use must start the full absorption hold");
        D4CCorpseTestPlayers.ticks(player, D4CConfig.absorbTicks());
        helper.assertTrue(player.getMainHandItem().isEmpty()
                        && D4CSaintCorpse.hasAbsorbed(player, D4CAddon.SAINT_CORPSE_HEART.get()),
                "the heart did not sink into the body: " + D4CSaintCorpse.absorbed(player));
        player.setHealth(10.0F);
        D4CCorpseTestPlayers.hungry(player);
        D4CCorpseTestPlayers.ticks(player, 100);
        float health = player.getHealth();
        int cooldown = PowerClass.STAND.attachGet(player).getAbilityCooldownShare(100);
        ItemStack second = new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get());
        D4CCorpseEvents.absorb(player, second);
        player.discard();
        helper.assertTrue(health == 10.0F && cooldown == 85,
                "The absorbed heart should shorten cooldowns without healing: " + health + ", " + cooldown);
        helper.assertTrue(second.getCount() == 1, "a second heart was absorbed into the same body");
        helper.succeed();
    }

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_host_renamed")
    public static void thePartsStayWithTheHostUnderAnotherName(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            Vec3 place = new Vec3(1.5D, 2.0D, 1.5D);
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            Item leg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
            ServerPlayer before = D4CCorpseTestPlayers.silent(helper, "d4c-host-before", place);
            ItemStack absorbed = new ItemStack(heart);
            ItemStack carried = new ItemStack(leg);
            helper.assertTrue(registry.allocateFromExternal(absorbed, before) && registry.allocateFromExternal(carried, before)
                    && D4CCorpseEvents.absorb(before, absorbed).isEmpty(), "setup: the parts are not theirs");
            before.getInventory().setItem(0, carried);
            D4CCorpseEvents.scan(before);
            CompoundTag world = before.saveWithoutId(new CompoundTag());
            before.discard();

            ServerPlayer host = D4CCorpseTestPlayers.silent(helper, "d4c-host-now", place);
            host.load(world);
            helper.assertTrue(!host.getUUID().equals(before.getUUID()), "setup: the host has no UUID of their own");
            StandUniqueness.hostGoesOn(host, world);
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(host));
            helper.assertTrue(D4CSaintCorpse.hasAbsorbed(host, heart) && registry.body(heart, host.getUUID()) != null,
                    "The absorbed heart went with the name the host had before: " + D4CSaintCorpse.absorbed(host));
            helper.assertTrue(host.getInventory().getItem(0).is(leg)
                            && registry.instances(leg).stream().allMatch(entry -> host.getUUID().equals(entry.holder())),
                    "The leg in the bag is not booked to the host");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_all_loose")
    public static void allPartsEnterTogetherInSilence(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var holder = new D4CRecordingServerPlayer(helper, "d4c-all-loose",
                    helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)))) {
                ServerPlayer player = holder.player;
                PowerClass.STAND.attachGet(player).setStand(D4CAddon.D4C.get());
                int slot = 0;
                for (Item part : D4CSaintCorpse.parts()) {
                    ItemStack stack = new ItemStack(part);
                    if (stack.is(D4CAddon.SAINT_CORPSE_HEART.get())) stack = D4CCorpseFinderService.finderStack(stack);
                    if (stack.is(D4CAddon.SAINT_CORPSE_SPINE.get())) D4CCorpseEvents.keepUntilInventorySpace(player, stack);
                    else player.getInventory().setItem(slot++, stack);
                }
                D4CCorpseEvents.reconcileGivenCorpse(player);
                holder.clear();
                helper.assertTrue(D4CCorpseEvents.absorbAllSilently(player), "the loose parts were refused");
                wholeBody(helper, registry, player);
                helper.assertTrue(holder.payloads(AbsorbedCorpsePartsPayload.class).equals(
                                List.of(new AbsorbedCorpsePartsPayload((1 << D4CSaintCorpse.parts().size()) - 1)))
                                && D4CCorpseFinderService.hasObtainedThroughFinder(player, D4CAddon.SAINT_CORPSE_HEART.get()),
                        "the single full mask or the Finder's receipt was missing");
                silent(helper, holder);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_all_complete")
    public static void theLastPartEntersFromTheCursor(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-all-cursor", new Vec3(1.5D, 2.0D, 1.5D));
            PowerClass.STAND.attachGet(player).setStand(D4CAddon.D4C.get());
            var tokens = D4CCorpseTestPlayers.issueWhole(helper, registry, player, 0);
            player.containerMenu.setCarried(player.getInventory().removeItemNoUpdate(tokens.size() - 1));
            helper.assertTrue(D4CCorpseEvents.absorbAllSilently(player), "the whole corpse was refused");
            wholeBody(helper, registry, player);
            helper.assertTrue(player.containerMenu.getCarried().isEmpty()
                            && D4CSaintCorpseAwakeningService.receivedBefore(player, D4CSaintCorpseAwakeningService.WHOLE_RECORD_ID),
                    "the cursor kept its part or the whole corpse was not recorded");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_all_partial")
    public static void theOtherPartsJoinTheAbsorbedHeart(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-all-heart", new Vec3(1.5D, 2.0D, 1.5D));
            PowerClass.STAND.attachGet(player).setStand(D4CAddon.D4C.get());
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            helper.assertTrue(D4CCorpseEvents.absorb(player, new ItemStack(heart)).isEmpty(), "setup: no heart in the body");
            var original = registry.body(heart, player.getUUID());
            int version = original.version();
            int slot = 0;
            for (Item part : D4CSaintCorpse.parts()) {
                if (part != heart) player.getInventory().setItem(slot++, new ItemStack(part));
            }
            helper.assertTrue(D4CCorpseEvents.absorbAllSilently(player), "the remaining parts were refused");
            wholeBody(helper, registry, player);
            helper.assertTrue(registry.body(heart, player.getUUID()) == original && original.version() == version,
                    "the heart moved a second time");
            long revision = registry.revision();
            helper.assertTrue(D4CCorpseEvents.absorbAllSilently(player) && registry.revision() == revision,
                    "the already whole body was refused or taken in again");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_all_refused")
    public static void aRefusedLastEyeLeavesEveryPartInPlace(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var holder = new D4CRecordingServerPlayer(helper, "d4c-all-refuse",
                    helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)))) {
                ServerPlayer player = holder.player;
                PowerClass.STAND.attachGet(player).setStand(D4CAddon.D4C.get());
                Item left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
                int slot = 0;
                for (Item part : D4CSaintCorpse.parts()) {
                    if (part != left) player.getInventory().setItem(slot++, new ItemStack(part));
                }
                ItemStack eye = new ItemStack(left);
                helper.assertTrue(registry.allocateFromExternal(eye, player), "setup: no left eye");
                player.getInventory().setItem(slot, eye);
                player.containerMenu.setCarried(eye.copy());
                refused(helper, holder, registry);
                player.containerMenu.setCarried(ItemStack.EMPTY);
                var donor = D4CCorpseTestPlayers.silent(helper, "d4c-all-donor", new Vec3(3.5D, 2.0D, 1.5D));
                StandPower power = PowerClass.STAND.attachGet(donor);
                power.setStand(ModStands.CRAZY_DIAMOND.get());
                helper.assertTrue(D4CCorpseAwakenings.seal(power, donor, eye), "setup: the eye did not seal a Stand");
                var token = eye.get(D4CSaintCorpse.TOKEN.get());
                ItemStack stripped = eye.copy();
                stripped.remove(D4CSaintCorpse.SEALED_STAND.get());
                player.getInventory().setItem(slot, stripped);
                refused(helper, holder, registry);
                player.getInventory().setItem(slot, eye);
                holder.clear();
                helper.assertTrue(D4CCorpseEvents.absorbAllSilently(player), "the rite refused the genuine sealed eye");
                wholeBody(helper, registry, player);
                var absorbed = registry.body(left, player.getUUID());
                helper.assertTrue(token != null && token.equals(absorbed.token()) && !absorbed.sealed()
                                && absorbed.sealPayload == null,
                        "the rite did not dissolve the sealed Stand on the original left eye");
                silent(helper, holder);
            }
        });
        helper.succeed();
    }

    private static void refused(GameTestHelper helper, D4CRecordingServerPlayer holder, D4CCorpseRegistry registry) {
        ServerPlayer player = holder.player;
        var before = player.getInventory().items.stream().map(ItemStack::copy).toList();
        var cursor = player.containerMenu.getCarried().copy();
        long revision = registry.revision();
        holder.clear();
        helper.assertTrue(!D4CCorpseEvents.absorbAllSilently(player) && D4CSaintCorpse.absorbed(player).isEmpty()
                        && registry.revision() == revision && ItemStack.matches(cursor, player.containerMenu.getCarried())
                        && holder.payloads(AbsorbedCorpsePartsPayload.class).isEmpty(),
                "a refused eye changed the body, registry or cursor");
        for (int slot = 0; slot < before.size(); slot++) {
            helper.assertTrue(ItemStack.matches(before.get(slot), player.getInventory().getItem(slot)),
                    "a refused eye changed slot " + slot);
        }
        for (Item part : D4CSaintCorpse.parts()) {
            helper.assertFalse(D4CSaintCorpseAwakeningService.receivedBefore(player, id(part).toString()),
                    "a refused eye gave a receipt for " + part);
        }
        silent(helper, holder);
    }

    private static void silent(GameTestHelper helper, D4CRecordingServerPlayer holder) {
        helper.assertTrue(holder.particles().isEmpty() && holder.count(ClientboundSoundPacket.class) == 0
                        && holder.count(ClientboundSystemChatPacket.class) == 0
                        && holder.payloads(rotp.addons.d4c.network.ReleasedStandPayload.class).isEmpty(),
                "the absorption sent particles, a sound or a message");
    }

    private static void wholeBody(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player) {
        helper.assertTrue(PowerClass.STAND.get(player).getStandInstance()
                        .filter(stand -> D4CAddon.D4C.getId().equals(stand.getStandId())).isPresent(),
                "a receipt replaced the holder's Stand");
        helper.assertTrue(D4CSaintCorpse.absorbedAll(player) && player.containerMenu.getCarried().isEmpty()
                        && player.getInventory().items.stream().noneMatch(D4CSaintCorpse::isCorpse)
                        && D4CCorpseEvents.corpseReturns(player).isEmpty()
                        && D4CSaintCorpse.absorbed(player).equals(player.getExistingDataOrNull(D4CSaintCorpse.HELD)),
                "the parts did not move from their slots to the body");
        for (Item part : D4CSaintCorpse.parts()) {
            var entry = registry.body(part, player.getUUID());
            helper.assertTrue(entry != null && entry.state() == State.ABSORBED
                            && D4CSaintCorpseAwakeningService.receivedBefore(player, id(part).toString()),
                    "missing body entry or receipt for " + part);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_extract")
    public static void d4cPullsOnePartOutOfAPlayerInReach(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer user = D4CCorpseTestPlayers.silent(helper, "d4c-extract-user", new Vec3(1.5D, 2.0D, 1.5D));
            ServerPlayer target = D4CCorpseTestPlayers.silent(helper, "d4c-extract-target", new Vec3(4.0D, 2.0D, 1.5D));
            user.moveTo(user.getX(), user.getY(), user.getZ(), -90.0F, 0.0F);
            user.setYHeadRot(-90.0F);
            for (var part : java.util.List.of(D4CAddon.SAINT_CORPSE_HEART.get(), D4CAddon.SAINT_CORPSE_SPINE.get())) {
                target.getInventory().setItem(0, new ItemStack(part));
                D4CCorpseEvents.scan(target);
                D4CCorpseEvents.absorb(target, target.getInventory().getItem(0));
            }
            helper.assertTrue(D4CCorpseExtractAbility.findTarget(user) == target,
                    "the target 2.5 blocks ahead was not found");
            target.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 100));
            helper.assertTrue(!D4CCorpseExtractAbility.extract(user, target)
                            && D4CSaintCorpse.absorbed(target).size() == 2,
                    "a part was pulled out of a Love Train user");
            target.removeEffect(D4CAddon.LOVE_TRAIN);
            // Extraction now credits its player. Allow that player-to-player hit in this mock server.
            var server = helper.getLevel().getServer();
            boolean pvp = server.isPvpAllowed();
            try {
                server.setPvpAllowed(true);
                helper.assertTrue(D4CCorpseExtractAbility.extract(user, target), "the extraction failed");
            }
            finally {
                server.setPvpAllowed(pvp);
            }
            ItemStack taken = user.getInventory().getItem(0);
            helper.assertTrue(D4CSaintCorpse.absorbed(target).size() == 1 && D4CSaintCorpse.isPart(taken.getItem())
                            && registry.entry(taken.getItem()).state() == State.STACK
                            && user.getUUID().equals(registry.entry(taken.getItem()).holder())
                            && taken.has(D4CSaintCorpse.TOKEN.get()),
                    "not exactly one real part moved: " + taken + ", left " + D4CSaintCorpse.absorbed(target));
            helper.assertTrue(target.getHealth() <= 20.0F - D4CConfig.extractDamage() + 0.01F,
                    "the extraction did no damage: " + target.getHealth());
            helper.assertTrue(target.getLastDamageSource() != null && target.getLastDamageSource().getEntity() == user,
                    "the extraction must credit the D4C user");
            // 6 blocks ahead: a long look ray sees him, the extraction's reach does not
            target.moveTo(user.getX() + 6.0D, target.getY(), user.getZ(), 0.0F, 0.0F);
            helper.assertTrue(D4CPhase2BService.findLookTarget(user, 16.0D, true) == target,
                    "Setup: a 16-block look ray does not see the player 6 blocks ahead: "
                            + D4CPhase2BService.findLookTarget(user, 16.0D, true));
            helper.assertTrue(D4CCorpseExtractAbility.findTarget(user) == null, "a target 6 blocks away was found");
            user.discard();
            target.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_extract")
    public static void loveTrainProtectsAWildHuskUntilD4CCanPullTheOriginalOut(GameTestHelper helper) {
        var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 1);
        try {
            D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                var user = extractorAimingAt(helper, husk);
                Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
                double safe = husk.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
                ItemStack stack = registry.issueArchaeology(leg, helper.getLevel(), husk.blockPosition());
                var token = stack.get(D4CSaintCorpse.TOKEN.get());
                var name = husk.getName();
                stack.set(DataComponents.CUSTOM_NAME, name);
                husk.setItemInHand(InteractionHand.MAIN_HAND, stack);
                helper.assertTrue(token != null && stack.finishUsingItem(helper.getLevel(), husk).isEmpty()
                                && husk.getMainHandItem().isEmpty() && D4CSaintCorpse.hasAbsorbed(husk, leg)
                                && husk.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) > safe,
                        "The wild husk did not absorb the original leg");
                var original = registry.body(leg, husk.getUUID());
                float health = husk.getHealth();
                helper.assertTrue(original != null && D4CCorpseExtractAbility.findTarget(user) == husk,
                        "The husk with an absorbed part was not a target");
                husk.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 100));
                helper.assertTrue(husk.hasEffect(D4CAddon.LOVE_TRAIN) && !D4CCorpseExtractAbility.extract(user, husk)
                                && registry.body(leg, husk.getUUID()) == original && D4CSaintCorpse.hasAbsorbed(husk, leg)
                                && user.getInventory().isEmpty() && husk.getHealth() == health,
                        "Love Train did not protect the husk and its leg");
                husk.removeEffect(D4CAddon.LOVE_TRAIN);
                helper.assertTrue(D4CCorpseExtractAbility.extract(user, husk), "Extraction from the wild husk failed");
                ItemStack taken = user.getInventory().getItem(0);
                helper.assertTrue(taken.is(leg) && token.equals(taken.get(D4CSaintCorpse.TOKEN.get()))
                                && name.equals(taken.get(DataComponents.CUSTOM_NAME))
                                && registry.observedStack(user, taken) == original && registry.body(leg, husk.getUUID()) == null
                                && D4CSaintCorpse.absorbed(husk).isEmpty() && D4CNpcCustody.countParts(husk) == 0
                                && husk.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) == safe,
                        "The original leg, their components or their fall protection stayed with the husk");
                helper.assertTrue(husk.getHealth() < health && husk.getLastDamageSource() != null
                                && husk.getLastDamageSource().getEntity() == user,
                        "The extraction did not damage the husk on behalf of the user");
            });
        } finally {
            husk.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_extract")
    public static void extractingFromAnotherPlayersWolfRefreshesTheOwnersOpenPage(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var owner = new D4CRecordingServerPlayer(helper, "WolfOwner", helper.absoluteVec(new Vec3(3.5, 2, 3.5)))) {
                owner.player.getInventory().clearContent();
                var wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, 3, 2, 1);
                try {
                    wolf.tame(owner.player);
                    PowerClass.STAND.attachGet(wolf).setStand(ModStands.STAR_PLATINUM.get());
                    var user = extractorAimingAt(helper, wolf);
                    Item thorax = D4CAddon.SAINT_CORPSE_THORAX.get();
                    ItemStack stack = new ItemStack(thorax);
                    helper.assertTrue(registry.allocateFromExternal(stack, owner.player), "Could not issue the thorax");
                    var token = stack.get(D4CSaintCorpse.TOKEN.get());
                    owner.player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    helper.assertTrue(D4CCompanions.absorb(owner.player, wolf, stack)
                                    && D4CCorpseSlots.openCompanion(owner.player, wolf),
                            "The owner could not open the wolf's page after absorption");
                    var opened = owner.payloads(OpenCompanionCorpsePayload.class).getLast();
                    helper.assertTrue(!opened.refresh() && opened.petId().equals(wolf.getUUID()) && opened.mask()
                                    == 1 << D4CSaintCorpse.parts().indexOf(D4CAddon.SAINT_CORPSE_THORAX.get()),
                            "The owner's page did not show the wolf's thorax");
                    owner.clear();
                    helper.assertTrue(D4CCorpseExtractAbility.findTarget(user) == wolf
                                    && D4CCorpseExtractAbility.extract(user, wolf),
                            "D4C could not extract from another player's wolf");
                    var updates = owner.payloads(OpenCompanionCorpsePayload.class);
                    helper.assertTrue(updates.size() == 1 && updates.getFirst().refresh()
                                    && updates.getFirst().petId().equals(wolf.getUUID()) && updates.getFirst().mask() == 0
                                    && owner.actionBarMessages().isEmpty(),
                            "The owner's open page did not clear the wolf's thorax silently in the same tick");
                    ItemStack taken = user.getInventory().getItem(0);
                    helper.assertTrue(taken.is(thorax) && token != null && token.equals(taken.get(D4CSaintCorpse.TOKEN.get()))
                                    && registry.observedStack(user, taken) != null && owner.player.getInventory().isEmpty()
                                    && D4CSaintCorpse.absorbed(wolf).isEmpty() && registry.body(thorax, wolf.getUUID()) == null,
                            "The original thorax did not move from the wolf to the extractor");
                } finally {
                    wolf.discard();
                }
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_extract")
    public static void d4cCannotExtractFromACowWithoutParts(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
            try {
                var user = extractorAimingAt(helper, cow);
                float health = cow.getHealth();
                long revision = registry.revision();
                helper.assertTrue(D4CPhase2BService.findLookTarget(user, D4CConfig.extractRange(), true) == cow,
                        "Setup: the cow was not in sight");
                helper.assertTrue(D4CCorpseExtractAbility.findTarget(user) == null && !D4CCorpseExtractAbility.extract(user, cow)
                                && cow.getHealth() == health && user.getInventory().isEmpty() && registry.revision() == revision,
                        "An empty cow was targeted, hurt or gave up a part");
            } finally {
                cow.discard();
            }
        });
        helper.succeed();
    }

    // The owner, R776: D4C draws nothing out of the holder of a Requiem or of The World Over Heaven, creature or player.
    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_extract")
    public static void aRequiemAndTheWorldOverHeavenKeepTheirPartsFromD4C(GameTestHelper helper) {
        ResourceLocation requiem = ResourceLocation.parse("geraddon:ger_stand");
        helper.assertTrue(ModList.get().isLoaded("geraddon"), "setup: Gold Experience Requiem is not on this server");
        for (ResourceLocation stand : List.of(requiem, D4CCompanionAwakening.TWOH)) {
            var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 1);
            try {
                D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                    Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
                    ItemStack stack = registry.issueArchaeology(leg, helper.getLevel(), husk.blockPosition());
                    husk.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    stack.finishUsingItem(helper.getLevel(), husk);
                    assertExtractionIsRefused(helper, registry, husk, leg, stand);
                });
            } finally {
                husk.discard();
            }
            D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                var target = D4CCorpseTestPlayers.silent(helper, "BodyKeeper", new Vec3(4.0, 2, 1.5));
                try {
                    Item spine = D4CAddon.SAINT_CORPSE_SPINE.get();
                    target.getInventory().setItem(0, new ItemStack(spine));
                    D4CCorpseEvents.scan(target);
                    D4CCorpseEvents.absorb(target, target.getInventory().getItem(0));
                    assertExtractionIsRefused(helper, registry, target, spine, stand);
                } finally {
                    target.discard();
                }
            });
        }
        helper.succeed();
    }

    private static void assertExtractionIsRefused(GameTestHelper helper, D4CCorpseRegistry registry, LivingEntity target,
            Item part, ResourceLocation stand) {
        // The saved Stand keeps its id even when its add-on is absent from this server.
        CompoundTag saved = new CompoundTag();
        saved.putString("stand_type", stand.toString());
        PowerClass.STAND.attachGet(target).setStandInstance(
                Optional.of(StandInstance.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow()));
        var user = extractorAimingAt(helper, target);
        PowerClass.STAND.attachGet(user).setStand(D4CAddon.D4C.get());
        try {
            StandPower power = StandPower.get(user);
            var ability = power.getAbility("corpse_extract");
            var original = registry.body(part, target.getUUID());
            float health = target.getHealth();
            helper.assertTrue(original != null && D4CCorpseExtractAbility.findTarget(user) == target,
                    "setup: the holder of " + stand + " is no target");
            var refusal = ability.checkSpecificConditions(power);
            helper.assertTrue(!refusal.isPositive() && refusal.getWarning() != null
                            && refusal.getWarning().getContents() instanceof TranslatableContents text
                            && text.getKey().equals("message.rotp_d4c.corpse_extract.immune"),
                    stand + " was not refused at the press: " + refusal.getWarning());
            helper.assertTrue(!D4CCorpseExtractAbility.extract(user, target)
                            && registry.body(part, target.getUUID()) == original && D4CSaintCorpse.hasAbsorbed(target, part)
                            && user.getInventory().isEmpty() && target.getHealth() == health,
                    "D4C drew a part out of the holder of " + stand + " or hurt them");
        } finally {
            user.discard();
        }
    }

    private static ServerPlayer extractorAimingAt(GameTestHelper helper, LivingEntity target) {
        var user = D4CCorpseTestPlayers.silent(helper, "BodyExtractor", new Vec3(1.5, 2, 1.5));
        user.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
        return user;
    }

    // The extraction reaches 4 blocks at size 1; the user's body size scales it.
    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_extract")
    public static void d4cPullsAPartOutAsFarAsTheUsersBodySizeReaches(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer user = D4CCorpseTestPlayers.silent(helper, "d4c-reach-user", new Vec3(1.5D, 2.0D, 1.5D));
            ServerPlayer target = D4CCorpseTestPlayers.silent(helper, "d4c-reach-target", new Vec3(4.0D, 2.0D, 1.5D));
            user.moveTo(user.getX(), user.getY(), user.getZ(), -90.0F, 0.0F);
            user.setYHeadRot(-90.0F);
            target.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            D4CCorpseEvents.scan(target);
            D4CCorpseEvents.absorb(target, target.getInventory().getItem(0));
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                user.getAttribute(Attributes.SCALE).setBaseValue(size);
                target.moveTo(user.getX() + 3.2D, user.getY(), user.getZ(), 0.0F, 0.0F);
                boolean near = D4CCorpseExtractAbility.findTarget(user) == target;
                target.moveTo(user.getX() + 5.5D, user.getY(), user.getZ(), 0.0F, 0.0F);
                boolean far = D4CCorpseExtractAbility.findTarget(user) == target;
                helper.assertTrue(near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                        + " the extraction reached a player 3.2 blocks ahead: " + near + ", 5.5 blocks ahead: " + far);
            }
            user.discard();
            target.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "d4c_corpse_body_remains")
    public static void theRemainsGiveOnePartToAHeldUse(GameTestHelper helper) {
        D4CRecordingServerPlayer owner = new D4CRecordingServerPlayer(helper, "d4c-remains-owner",
                helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)));
        ServerPlayer drawer = D4CCorpseTestPlayers.silent(helper, "d4c-remains-drawer", new Vec3(3.5D, 2.0D, 1.5D));
        D4CSaintCorpse.setAbsorbed(owner.player, Set.of(id(D4CAddon.SAINT_CORPSE_EARS.get()),
                id(D4CAddon.SAINT_CORPSE_LEFT_EYE.get())));
        D4CCorpseRemainsEntity.spawn(owner.player, D4CSaintCorpse.absorbed(owner.player));
        D4CCorpseRemainsEntity remains = helper.getLevel().getEntitiesOfClass(D4CCorpseRemainsEntity.class,
                owner.player.getBoundingBox().inflate(1.0D)).stream().findFirst().orElse(null);
        helper.assertTrue(remains != null && remains.parts().size() == 2, "the remains did not appear");
        helper.assertTrue(remains.interact(owner.player, InteractionHand.MAIN_HAND) == InteractionResult.PASS,
                "the dead player could draw from his own remains");
        var steered = EntityType.ZOMBIE.create(helper.getLevel());
        steered.moveTo(drawer.position());
        int needed = D4CConfig.remainsDrawTicks();
        for (int tick = 0; tick <= needed; tick += 4) {
            int at = tick;
            helper.runAfterDelay(at + 1, () -> {
                // a creature steered by the drawer holds use as well, and gets nothing
                ServerSideLivingClick.rightClick(steered, drawer, new EntityHitResult(remains), InteractionHand.MAIN_HAND);
                remains.interact(drawer, InteractionHand.MAIN_HAND);
                if (at + 4 <= needed) {
                    helper.assertTrue(drawer.getInventory().isEmpty(),
                            "a part came out after " + at + " ticks of the " + needed);
                }
            });
        }
        helper.runAfterDelay(needed + 6, () -> {
            boolean drawn = D4CSaintCorpse.isPart(drawer.getInventory().getItem(0).getItem());
            int left = D4CSaintCorpse.absorbed(owner.player).size();
            owner.close();
            drawer.discard();
            remains.discard();
            helper.assertTrue(drawn && left == 1, "a held use did not draw exactly one part: drawn " + drawn
                    + ", left in the owner " + left);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_remains_offline")
    public static void aPartDrawnFromAnOfflineOwnerLeavesHimWhenHeReturns(GameTestHelper helper) {
        ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-remains-away", new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer drawer = D4CCorpseTestPlayers.silent(helper, "d4c-remains-taker", new Vec3(3.5D, 2.0D, 1.5D));
        D4CSaintCorpse.setAbsorbed(owner, Set.of(id(D4CAddon.SAINT_CORPSE_RIGHT_LEG.get())));
        D4CCorpseRemainsEntity.spawn(owner, D4CSaintCorpse.absorbed(owner));
        D4CCorpseRemainsEntity remains = helper.getLevel().getEntitiesOfClass(D4CCorpseRemainsEntity.class,
                owner.getBoundingBox().inflate(1.0D)).stream().findFirst().orElseThrow();
        // the owner is not in the player list: he counts as away
        helper.assertTrue(remains.draw(drawer) && drawer.getInventory().getItem(0).is(D4CAddon.SAINT_CORPSE_RIGHT_LEG.get()),
                "the leg were not drawn from the away owner's remains");
        helper.assertTrue(D4CSaintCorpse.absorbed(owner).size() == 1, "Setup: the away owner was changed at once");
        D4CCorpseEvents.scan(owner);
        helper.assertTrue(D4CSaintCorpse.absorbed(owner).isEmpty(),
                "the drawn leg stayed in the owner when he came back: " + D4CSaintCorpse.absorbed(owner));
        owner.discard();
        drawer.discard();
        remains.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_guidance")
    public static void aHolderFeelsTheNearestOtherPart(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer holder = D4CCorpseTestPlayers.silent(helper, "d4c-guide-a", new Vec3(1.5D, 2.0D, 1.5D));
            ServerPlayer other = D4CCorpseTestPlayers.silent(helper, "d4c-guide-b", new Vec3(1.5D, 2.0D, 1.5D));
            other.moveTo(holder.getX() + 100.0D, holder.getY(), holder.getZ());
            holder.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEAD.get()));
            other.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_THORAX.get()));
            D4CCorpseEvents.scan(holder);
            D4CCorpseEvents.scan(other);
            D4CCorpseGuidance.forget(holder.getUUID());
            D4CCorpseGuidance.Pull pull = D4CCorpseGuidance.update(holder);
            helper.assertTrue(pull != null && pull.direction().equals("east") && pull.band() == 1,
                    "the head's holder did not feel the thorax east and close: " + pull);
            helper.assertTrue(D4CCorpseGuidance.update(holder) == null,
                    "the same pull was shown twice at once");
            other.moveTo(holder.getX() - 3000.0D, holder.getY(), holder.getZ());
            D4CCorpseEvents.scan(other);
            helper.assertTrue(D4CCorpseGuidance.update(holder) == null,
                    "a changed pull was shown before the minimum gap");
            D4CCorpseGuidance.forget(holder.getUUID());
            holder.discard();
            other.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_body_receipt")
    public static void firstReceiptFromAChestRecordsAndAwakens(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-receipt", new Vec3(1.5D, 2.0D, 1.5D));
        ItemStack heart = D4CCorpseFinderService.finderStack(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.getInventory().setItem(0, heart);
        int slot = 1;
        for (Item part : D4CSaintCorpse.parts()) {
            if (part != heart.getItem()) player.getInventory().setItem(slot++, new ItemStack(part));
        }
        D4CCorpseEvents.scan(player);
        StandPower power = PowerClass.STAND.get(player);
        helper.assertTrue(D4CSaintCorpseAwakeningService.receivedBefore(player, "rotp_d4c:saint_corpse_heart")
                        && D4CSaintCorpseAwakeningService.receivedBefore(player, D4CSaintCorpseAwakeningService.WHOLE_RECORD_ID),
                "the parts taken from a chest were not recorded");
        helper.assertTrue(D4CCorpseFinderService.hasObtainedThroughFinder(player, D4CAddon.SAINT_CORPSE_HEART.get())
                        && !D4CCorpseFinderService.isFinderStack(player.getInventory().getItem(0)),
                "the finder's heart taken from its chest was not recorded for the finder");
        helper.assertTrue(power != null && power.hasPower(), "the first whole corpse awakened no Stand");
        ServerPlayer creative = D4CCorpseTestPlayers.silent(helper, "d4c-receipt-creative", new Vec3(3.5D, 2.0D, 1.5D));
        creative.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        creative.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        D4CCorpseEvents.scan(creative);
        helper.assertTrue(!D4CSaintCorpseAwakeningService.receivedBefore(creative, "rotp_d4c:saint_corpse_heart"),
                "a creative player's receipt was recorded");
        player.discard();
        creative.discard();
        helper.succeed();
    }
}
