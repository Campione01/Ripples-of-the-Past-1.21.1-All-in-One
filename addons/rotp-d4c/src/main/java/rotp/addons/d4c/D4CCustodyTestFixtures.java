package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.addons.d4c.network.CustodyViewPayload;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/** Native fixtures for the optional host's GameTests. All work runs synchronously in one test tick. */
public final class D4CCustodyTestFixtures {
    private final GameTestHelper helper;
    private final D4CCorpseRegistry registry;
    private final D4CRecordingServerPlayer author;
    private final D4CRecordingServerPlayer witness;
    private final List<Mob> mobs = new ArrayList<>();
    private final GlobalPos edge;
    private Wolf pet;

    private D4CCustodyTestFixtures(GameTestHelper helper, D4CCorpseRegistry registry,
            D4CRecordingServerPlayer author, D4CRecordingServerPlayer witness) {
        this.helper = helper;
        this.registry = registry;
        this.author = author;
        this.witness = witness;
        edge = GlobalPos.of(helper.getLevel().dimension(), writer().blockPosition().east(64));
    }

    public static void run(GameTestHelper helper, Consumer<D4CCustodyTestFixtures> test) {
        var level = helper.getLevel();
        var server = level.getServer();
        var storage = server.overworld().getDataStorage();
        var prior = D4CCorpseRegistry.get(server);
        var isolated = D4CCorpseRegistry.load(new CompoundTag(), level.registryAccess());
        boolean loaded = D4CLoveTrainManga.testTicketToRideLoaded;
        var stand = D4CLoveTrainManga.testVesselStand;
        var anchor = helper.absolutePos(BlockPos.ZERO);
        var chunk = new ChunkPos(anchor);
        var origin = new Vec3(chunk.getMinBlockX() + 5.5, anchor.getY() + 9.5, chunk.getMinBlockZ() + 5.5);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        try (var scope = D4CCorpseRegistry.enforceForGameTest()) {
            storage.set(D4CCorpseRegistry.NAME, isolated);
            try (var author = new D4CRecordingServerPlayer(helper, "Author" + suffix, origin);
                    var witness = new D4CRecordingServerPlayer(helper, "Witness" + suffix, origin.add(0, 0, 1))) {
                var scene = new D4CCustodyTestFixtures(helper, isolated, author, witness);
                author.player.getInventory().clearContent();
                witness.player.getInventory().clearContent();
                try {
                    test.accept(scene);
                    scene.privateToWriter();
                } finally {
                    if (witness.player.hasEffect(D4CAddon.LOVE_TRAIN)) {
                        D4CPhase2BService.deactivateLoveTrain(witness.player);
                    }
                    // A discarded holder leaves its originals on the ground; they belong to this isolated registry.
                    for (Mob mob : scene.mobs) {
                        var site = mob.getBoundingBox().inflate(3);
                        mob.discard();
                        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, site,
                                drop -> D4CSaintCorpse.isCorpse(drop.getItem())).forEach(Entity::discard);
                    }
                    author.player.getInventory().clearContent();
                    witness.player.getInventory().clearContent();
                }
            }
        } finally {
            D4CLoveTrainManga.testTicketToRideLoaded = loaded;
            D4CLoveTrainManga.testVesselStand = stand;
            storage.set(D4CCorpseRegistry.NAME, prior);
        }
    }

    public ServerPlayer writer() { return author.player; }
    public ServerPlayer observer() { return witness.player; }

    public CustomPacketPayload lastPayload(Class<? extends CustomPacketPayload> type) {
        var packets = author.payloads(type);
        helper.assertFalse(packets.isEmpty(), "Missing host payload " + type.getSimpleName());
        return packets.getLast();
    }

    /** Include wrapper IDs, child IDs, versions, holders and spring trials in comparisons. */
    public CompoundTag custody() {
        var result = new CompoundTag();
        var kinds = new ArrayList<>(D4CSaintCorpse.parts());
        kinds.add(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
        kinds.add(D4CAddon.COMPLETE_SAINT_CORPSE.get());
        for (Item item : kinds) {
            for (var entry : registry.instances(item)) {
                var tag = entry.save();
                tag.remove("Verified");
                tag.remove("Since");
                if (entry.state() != D4CCorpseRegistry.State.SPRING) tag.remove("Pos");
                result.put(D4CSaintCorpse.id(item) + "/" + entry.token(), tag);
            }
        }
        for (Mob mob : mobs) {
            var data = new CompoundTag();
            data.put("main", mob.getMainHandItem().saveOptional(mob.registryAccess()));
            data.put("off", mob.getOffhandItem().saveOptional(mob.registryAccess()));
            D4CSaintCorpse.absorbed(mob).forEach(id -> data.putBoolean(id.toString(), true));
            result.put(mob.getUUID().toString(), data);
        }
        return result;
    }

    private <T extends Mob> T spawn(T mob, Vec3 offset) {
        helper.assertTrue(mob != null, "Could not create the custody holder");
        mobs.add(mob);
        mob.setPos(writer().position().add(offset));
        mob.setNoGravity(true);
        mob.setNoAi(true);
        // Stand-Bearing Creatures rolls on join, before wolf() can insert the fixture Stand.
        if (mob instanceof Wolf) mob.getPersistentData().putBoolean("rotp_mwp:processed", true);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not spawn the custody holder");
        return mob;
    }

    private Wolf wolf(ServerPlayer owner, Vec3 offset) {
        Wolf wolf = spawn(EntityType.WOLF.create(helper.getLevel()), offset);
        wolf.tame(owner);
        // Keep random corpse awakenings out of the fixture. The vessel suite uses the same stand-in.
        giveStand(wolf, ResourceLocation.parse("jojo_ripples:star_platinum"));
        return wolf;
    }

    private void giveStand(LivingEntity subject, ResourceLocation id) {
        var power = PowerClass.STAND.attachGet(subject);
        var result = StandPowerTransitions.insert(power, StandInstance.fromExistingStandId(id));
        helper.assertTrue(result.applied(), "Could not give the fixture Stand " + id + ": " + result.status());
    }

    private ItemStack issue(Item item) {
        var stack = new ItemStack(item);
        helper.assertTrue(registry.allocateFromExternal(stack, writer()) && registry.activeStack(stack),
                "Failed to issue an original " + item);
        return stack;
    }

    private void absorb(ServerPlayer owner, Wolf wolf, Item item) {
        var stack = issue(item);
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(D4CCompanions.absorb(owner, wolf, stack) && owner.getMainHandItem().isEmpty(),
                "Companion could not absorb " + item);
    }

    private void carry(ServerPlayer player, Item item) {
        ItemStack stack = issue(item);
        var entry = registry.instance(item, stack.get(D4CSaintCorpse.TOKEN.get()));
        registry.moveOriginal(entry, player, stack);
        player.getInventory().setItem(player.getInventory().getFreeSlot(), stack);
        D4CCorpseEvents.refreshHeld(player);
    }

    private void hold(Mob mob, ItemStack stack) {
        var entry = registry.instance(stack.getItem(), stack.get(D4CSaintCorpse.TOKEN.get()));
        registry.moveOriginal(entry, mob, stack);
        mob.setItemSlot(EquipmentSlot.MAINHAND, stack);
        helper.assertTrue(registry.npcStack(mob, mob.getMainHandItem()) == entry, "Unregistered NPC item");
    }

    private ItemStack eyeBundle() {
        var eyes = List.of(issue(D4CAddon.SAINT_CORPSE_LEFT_EYE.get()), issue(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()));
        var bundle = new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
        helper.assertTrue(registry.assemble(eyes, bundle, writer(), helper.getLevel(), writer().blockPosition()) != null,
                "Failed to assemble the two original eyes");
        return bundle;
    }

    public void springs() {
        var circulating = GlobalPos.of(edge.dimension(), writer().blockPosition().south(4));
        Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
        Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
        var trial = UUID.randomUUID();
        var original = registry.issueAtSpring(edge, ears, observer(), trial);
        helper.assertTrue(original != null && registry.returnToSource(writer().server, original, trial)
                        && registry.issueAtSpring(circulating, arm, observer(), UUID.randomUUID()) != null
                        && registry.entry(arm).state() == D4CCorpseRegistry.State.STACK
                        && registry.entry(arm).trial() != null && registry.entry(ears).state() == D4CCorpseRegistry.State.SPRING,
                "Expected one returned original and one circulating trial reward");
    }

    public void claimSpring() {
        Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
        UUID token = registry.entry(ears).token();
        helper.assertTrue(token.equals(registry.claimReturned(edge, ears, observer(), UUID.randomUUID())),
                "The next spring trial did not award the original");
    }

    public LivingEntity unrelatedCarrier() {
        var zombie = spawn(EntityType.ZOMBIE.create(helper.getLevel()), new Vec3(2, 0, 1));
        hold(zombie, eyeBundle());
        helper.assertFalse(D4CCompanions.isCompanion(zombie), "Unexpected companion in the negative case");
        return zombie;
    }

    private static final class OwnedWither extends WitherBoss implements OwnableEntity {
        private final UUID owner;

        OwnedWither(ServerPlayer player) {
            super(EntityType.WITHER, player.level());
            owner = player.getUUID();
        }

        @Override public UUID getOwnerUUID() { return owner; }
    }

    private void passBundle(Mob from, Mob to) {
        var bundle = from.getMainHandItem();
        from.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        hold(to, bundle);
    }

    public LivingEntity bossCarrier() {
        var from = mobs.getLast();
        var wither = spawn(new OwnedWither(writer()), new Vec3(3, 0, 1));
        passBundle(from, wither);
        helper.assertTrue(D4CCompanions.isCompanion(wither) && BossLikeEntities.is(wither),
                "The marked boss must also qualify as a companion");
        return wither;
    }

    public LivingEntity tenParts() {
        var from = mobs.getLast();
        pet = wolf(writer(), new Vec3(2, 0, 0));
        passBundle(from, pet);
        pet.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.APPLE));
        for (Item item : D4CSaintCorpse.parts()) {
            if (!D4CSaintCorpse.isEye(item)) absorb(writer(), pet, item);
        }
        helper.assertTrue(D4CCompanions.activeParts(pet).size() == 8, "Expected eight body blessings");
        return pet;
    }

    public void staleEyes() {
        var stale = pet.getMainHandItem().copy();
        stale.set(D4CSaintCorpse.VERSION.get(), stale.getOrDefault(D4CSaintCorpse.VERSION.get(), 0) + 1);
        pet.setItemSlot(EquipmentSlot.MAINHAND, stale);
        helper.assertFalse(registry.activeStack(stale), "The stale eye bundle still matched the registry");
    }

    public LivingEntity missingEyes() {
        var farther = wolf(writer(), new Vec3(0, 0, 5));
        absorb(writer(), farther, D4CAddon.SAINT_CORPSE_HEART.get());
        pet = wolf(writer(), new Vec3(2, 0, 0));
        hold(pet, eyeBundle());
        helper.assertTrue(registry.setLimit(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), 2)
                        && registry.setLimit(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(), 2), "Could not issue a second pair");
        carry(writer(), D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
        return pet;
    }

    public void completeEyes() { carry(writer(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()); }

    public LivingEntity heartCarrier() {
        pet = wolf(writer(), new Vec3(2, 0, 0));
        absorb(writer(), pet, D4CAddon.SAINT_CORPSE_HEART.get());
        carry(observer(), D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
        carry(observer(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
        helper.assertTrue(heartActive(), "The allied companion lacks its heart blessing");
        return pet;
    }

    public boolean heartActive() { return D4CCorpseService.hasHeartOrComplete(pet); }

    /** The Love Train user has the complete corpse, the companion none of it. */
    public LivingEntity eligibleVessel() {
        D4CLoveTrainManga.testTicketToRideLoaded = true;
        D4CLoveTrainManga.testVesselStand = ResourceLocation.parse("jojo_ripples:star_platinum");
        giveStand(observer(), D4CAddon.D4C.getId());
        pet = wolf(observer(), new Vec3(2, 0, 0));
        carry(observer(), D4CAddon.COMPLETE_SAINT_CORPSE.get());
        helper.assertTrue(D4CSaintCorpse.absorbed(pet).isEmpty() && D4CLoveTrainVessel.canServe(pet, observer()).ok()
                        && !D4CLoveTrainVessel.isCarrying(pet), "The idle companion is not an eligible vessel");
        return pet;
    }

    /** The user's complete corpse goes into the companion, which stays an eligible vessel. */
    public void vesselTakesTheCorpse() {
        var items = observer().getInventory().items;
        int slot = 0;
        while (slot < items.size() && !items.get(slot).is(D4CAddon.COMPLETE_SAINT_CORPSE.get())) slot++;
        helper.assertTrue(D4CCompanions.absorbInventory(observer(), pet, slot) && D4CSaintCorpse.absorbedAll(pet)
                        && D4CLoveTrainVessel.canServe(pet, observer()).ok(), "The companion did not take the corpse from slot " + slot);
    }

    public void startLink() {
        helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), observer())
                        && D4CLoveTrainVessel.servingUser(pet).filter(observer().getUUID()::equals).isPresent(),
                "Love Train did not bind the eligible vessel");
    }

    public void endLink() {
        helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), observer())
                        && !D4CLoveTrainVessel.isCarrying(pet), "The vessel link survived deactivation");
    }

    private void privateToWriter() {
        helper.assertTrue(witness.payloads(CustodyViewPayload.class).isEmpty(), "A bystander received a custody view");
    }

    public void tickViews() {
        writer().tickCount += 10 - writer().tickCount % 10;
        D4CCustodyViews.tick(writer());
        privateToWriter();
    }

    public void noView() {
        privateToWriter();
        helper.assertTrue(author.payloads(CustodyViewPayload.class).isEmpty(), "Preview leaked a private view");
    }

    private CustodyViewPayload view(UUID id) {
        privateToWriter();
        var messages = author.payloads(CustodyViewPayload.class);
        helper.assertFalse(messages.isEmpty(), "No private custody view for " + id);
        var last = messages.getLast();
        helper.assertValueEqual(last.recordId(), id, "Wrong private view record");
        author.clear();
        return last;
    }

    public void cleared(UUID id) {
        var packet = view(id);
        helper.assertTrue(packet.remainingTicks() == 0 && packet.parts().isEmpty() && packet.springs().isEmpty()
                        && packet.direction().equals(Vec3.ZERO) && packet.linkedUser().equals(Component.empty()),
                "The private display survived release");
    }

    public void springView(UUID id) {
        var packet = view(id);
        helper.assertTrue(packet.springs().equals(List.of(edge.pos())) && packet.remainingTicks() == 1200,
                "Expected just the returned original exactly 64 blocks away for 60 seconds");
    }

    public void noSprings(UUID id) {
        helper.assertTrue(view(id).springs().isEmpty(), "Saw a claimed, out-of-range or circulating original");
    }

    public void allPartsView(UUID id) { checkParts(view(id), true); }
    public void bodyView(UUID id) { checkParts(view(id), false); }

    private void checkParts(CustodyViewPayload packet, boolean eyes) {
        var rows = packet.parts();
        helper.assertTrue(rows.size() == (eyes ? 10 : 8) && packet.remainingTicks() == 300,
                "Wrong number of visible parts or duration " + rows);
        for (var item : D4CSaintCorpse.parts()) {
            if (!eyes && D4CSaintCorpse.isEye(item)) continue;
            var id = D4CSaintCorpse.id(item);
            boolean blessing = !D4CSaintCorpse.isEye(item);
            String source = blessing ? "body/" + id.getPath() : EquipmentSlot.MAINHAND.getName();
            helper.assertTrue(rows.stream().filter(row -> row.part().equals(id) && row.source().equals(source)
                    && row.active() == blessing).count() == 1, "Wrong source or blessing for " + id);
        }
    }

    public void directionView(UUID id) {
        var packet = view(id);
        Vec3 expected = pet.position().subtract(writer().position()).normalize();
        helper.assertTrue(packet.direction().distanceToSqr(expected) < 1.0E-8 && packet.remainingTicks() == 300,
                "Direction did not follow the chosen companion");
    }

    public void linkView(UUID id) {
        var packet = view(id);
        helper.assertTrue(packet.linkedUser().equals(observer().getName()) && packet.remainingTicks() == 200,
                "The display did not identify the actual Love Train user for ten seconds");
    }
}
