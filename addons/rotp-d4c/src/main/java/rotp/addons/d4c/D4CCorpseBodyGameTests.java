package rotp.addons.d4c;

import java.util.List;
import java.util.Set;

import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.ability.D4CCorpseExtractAbility;
import rotp.addons.d4c.entity.D4CCorpseRemainsEntity;
import rotp.addons.d4c.network.AbsorbedCorpsePartsPayload;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;

/**
 * Parts in the body (R773 corpse C1, C2, A4): sneak-hold absorption (a plain use stays Curios's), effects while absorbed,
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
            int mask = (1 << 5) | (1 << 2) | (1 << 9);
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
    public static void aSneakingHeldUseAbsorbsAndThePartWorksInTheBody(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-absorb", new Vec3(1.5D, 2.0D, 1.5D));
        ItemStack heart = new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, heart);
        SlotContext slot = new SlotContext(D4CCuriosAdapter.SAINT_CORPSE_SLOT, player, 0, false, true);
        boolean equipsStanding = CuriosApi.getCurio(heart).map(curio -> curio.canEquipFromUse(slot)).orElse(false);
        var plain = heart.use(player.serverLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(equipsStanding && !plain.getResult().consumesAction() && !player.isUsingItem(),
                "a plain use did not stay Curios's equip-from-use");
        player.setShiftKeyDown(true);
        boolean equipsSneaking = CuriosApi.getCurio(heart).map(curio -> curio.canEquipFromUse(slot)).orElse(true);
        heart.use(player.serverLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(!equipsSneaking && player.isUsingItem()
                        && heart.getUseDuration(player) == D4CConfig.absorbTicks(),
                "a sneaking use did not start the absorption");
        ItemStack left = heart.finishUsingItem(player.serverLevel(), player);
        player.setShiftKeyDown(false);
        helper.assertTrue(left.isEmpty() && D4CSaintCorpse.absorbed(player).contains(id(D4CAddon.SAINT_CORPSE_HEART.get())),
                "the heart did not sink into the body: " + D4CSaintCorpse.absorbed(player));
        player.setHealth(10.0F);
        D4CCorpseTestPlayers.hungry(player);
        D4CCorpseTestPlayers.ticks(player, 100);
        float health = player.getHealth();
        ItemStack second = new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get());
        D4CCorpseEvents.absorb(player, second);
        player.discard();
        helper.assertTrue(health >= 14.0F, "the absorbed heart healed 10 to " + health);
        helper.assertTrue(second.getCount() == 1, "a second heart was absorbed into the same body");
        helper.succeed();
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
            helper.assertTrue(D4CCorpseExtractAbility.extract(user, target), "the extraction failed");
            ItemStack taken = user.getInventory().getItem(0);
            helper.assertTrue(D4CSaintCorpse.absorbed(target).size() == 1 && D4CSaintCorpse.isPart(taken.getItem())
                            && registry.entry(taken.getItem()).state() == State.STACK
                            && user.getUUID().equals(registry.entry(taken.getItem()).holder())
                            && taken.has(D4CSaintCorpse.TOKEN.get()),
                    "not exactly one real part moved: " + taken + ", left " + D4CSaintCorpse.absorbed(target));
            helper.assertTrue(target.getHealth() <= 20.0F - D4CConfig.extractDamage() + 0.01F,
                    "the extraction did no damage: " + target.getHealth());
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
        int needed = D4CConfig.remainsDrawTicks();
        for (int tick = 0; tick <= needed; tick += 4) {
            int at = tick;
            helper.runAfterDelay(at + 1, () -> {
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
        D4CSaintCorpse.setAbsorbed(owner, Set.of(id(D4CAddon.SAINT_CORPSE_LEGS.get())));
        D4CCorpseRemainsEntity.spawn(owner, D4CSaintCorpse.absorbed(owner));
        D4CCorpseRemainsEntity remains = helper.getLevel().getEntitiesOfClass(D4CCorpseRemainsEntity.class,
                owner.getBoundingBox().inflate(1.0D)).stream().findFirst().orElseThrow();
        // the owner is not in the player list: he counts as away
        helper.assertTrue(remains.draw(drawer) && drawer.getInventory().getItem(0).is(D4CAddon.SAINT_CORPSE_LEGS.get()),
                "the legs were not drawn from the away owner's remains");
        helper.assertTrue(D4CSaintCorpse.absorbed(owner).size() == 1, "Setup: the away owner was changed at once");
        D4CCorpseEvents.scan(owner);
        helper.assertTrue(D4CSaintCorpse.absorbed(owner).isEmpty(),
                "the drawn legs stayed in the owner when he came back: " + D4CSaintCorpse.absorbed(owner));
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
        player.getInventory().setItem(1, new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        D4CCorpseEvents.scan(player);
        StandPower power = PowerClass.STAND.get(player);
        helper.assertTrue(D4CSaintCorpseAwakeningService.receivedBefore(player, "rotp_d4c:saint_corpse_heart")
                        && D4CSaintCorpseAwakeningService.receivedBefore(player, "complete_saint_corpse"),
                "the parts taken from a chest were not recorded");
        helper.assertTrue(D4CCorpseFinderService.hasObtainedThroughFinder(player, D4CAddon.SAINT_CORPSE_HEART.get())
                        && !D4CSaintCorpseXrayService.flag(player.getInventory().getItem(0),
                                D4CCorpseFinderService.FROM_FINDER_SYSTEM),
                "the finder's heart taken from its chest was not recorded for the finder");
        helper.assertTrue(power != null && power.hasPower(), "the first complete corpse awakened no Stand");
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
