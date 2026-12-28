package rotp.addons.heyya;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSet;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

import static rotp.addons.heyya.WriteFixture.provider;
import static rotp.addons.heyya.WriteFixture.request;

@GameTestHolder(HeyYaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FortuneWriteGameTests {
    private static final String FORTUNE = "hey_ya_fortune";
    private static final String CURSE = "hey_ya_suppress";
    private static final String MOB = "mob_luck_state";
    private static final String FIELD = "fortune_field";
    private static final String BATCH = "hey_ya_written_fortune";

    private record Applied(OverwriteProvider provider, ApplyContext ctx, WritePlan.Ready ready, Receipt receipt) {
        RestoreOutcome undo() { return provider.restore(WriteFixture.undo(ctx, ready), receipt); }
    }

    private static Applied write(WriteRequest request) {
        var provider = OverwriteProviders.find(request.handlerId()).orElseThrow().provider();
        var plan = provider.plan(request);
        if (!(plan instanceof WritePlan.Ready ready)) throw new AssertionError("No plan for " + request.operationId() + plan);
        var context = WriteFixture.apply(request, ready);
        var result = provider.apply(context, ready);
        if (!(result instanceof Receipt receipt)) throw new AssertionError("No receipt for " + request.operationId() + result);
        return new Applied(provider, context, ready, receipt);
    }

    private static TierView tier(Map<String, Double> values) {
        return new TierView(Set.of(), values, Map.of(), false);
    }

    private static final class CountedLayer extends CompoundTag {
        int reads;

        @Override public String getString(String key) {
            reads++;
            return super.getString(key);
        }

        @Override public long getLong(String key) {
            reads++;
            return super.getLong(key);
        }
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void unrelatedLootAndTicksSkipPermanentLuck(GameTestHelper helper) {
        var owner = HeyYaGameTests.player(helper);
        var other = HeyYaGameTests.player(helper);
        var server = helper.getLevel().getServer();
        var world = server.overworld();
        var previous = world.getExistingDataOrNull(HeyYaMod.WRITES);
        try {
            var row = new CountedLayer();
            row.putString("Channel", FORTUNE);
            row.putUUID("Target", owner.getUUID());
            row.putLong("Until", Long.MAX_VALUE);
            row.putInt("Chance", 100);
            var list = new ListTag();
            list.add(row);
            var state = new CompoundTag();
            state.put("LuckLayers", list);
            world.setData(HeyYaMod.WRITES, state);
            helper.assertTrue(FortuneWrites.chance(owner) == 100 && row.reads > 0, "The permanent layer was not read");
            row.reads = 0;
            HeyYaFortune.chance(other, other.position(), true);
            LuckWrites.expire(new ServerTickEvent.Post(() -> true, server));
            helper.assertTrue(row.reads == 0, "An unrelated ore roll or server tick read permanent luck");
        } finally {
            if (previous == null) world.removeData(HeyYaMod.WRITES);
            else world.setData(HeyYaMod.WRITES, previous);
            HeyYaGameTests.remove(other);
            HeyYaGameTests.remove(owner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void providerExamplesMatchSetup(GameTestHelper helper) {
        var snapshot = OverwriteProviders.snapshot();
        for (String path : List.of(FORTUNE, CURSE, MOB, FIELD, "cheer_window", "private_foresight",
                "lucky_break", "detour", "borrowed_cheer")) {
            var reg = snapshot.find(HeyYaMod.id(path)).orElseThrow();
            var schema = reg.schemas().get(HeyYaMod.id("sbr/" + path));
            helper.assertTrue(reg.owner().equals(HeyYaMod.MOD_ID) && schema != null, "Missing " + path);
            schema.modes().forEach((key, mode) -> {
                var params = new WriteRequest.Parameters(0, key, "", false, Map.of());
                for (var kind : mode.targets()) helper.assertTrue(schema.accepts(kind, params), path + "/" + key);
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void peakFortuneSurvivesReloadUntilUndo(GameTestHelper helper) {
        var writer = HeyYaGameTests.player(helper);
        try {
            var boost = request(writer, FORTUNE, "boost", writer);
            helper.assertTrue(provider(FORTUNE).plan(request(writer, FORTUNE, "reset", writer)) instanceof Refusal
                    && !writer.hasData(HeyYaMod.SAVE_READY), "A missing cooldown was created");
            var peak = write(request(writer, FORTUNE, "boost", boost.target(), boost.route(),
                    tier(Map.of("luck", 10D, "chance", 100D, "duration_ticks", 0D))));
            var world = writer.getServer().overworld();
            var saved = CompoundTag.CODEC.encodeStart(NbtOps.INSTANCE, world.getData(HeyYaMod.WRITES)).getOrThrow();
            world.setData(HeyYaMod.WRITES, CompoundTag.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
            writer.getAttribute(Attributes.LUCK).removeModifier(HeyYaMod.id("written_luck"));
            var status = peak.provider.reconcile(WriteFixture.undo(peak.ctx, peak.ready), new Receipt(1, peak.receipt.data()));
            helper.assertTrue(status == RestoreOutcome.ACTIVE && peak.ctx.expiresAt().isEmpty() && writer.getLuck() == 10
                    && HeyYaFortune.chance(writer, writer.position(), false) == 1, "Peak was lost on reload");
            helper.assertTrue(peak.undo() == RestoreOutcome.RESTORED && writer.getLuck() == 0, "Peak survived undo");
            long now = writer.level().getGameTime();
            writer.setData(HeyYaMod.SAVE_READY, now + 400);
            var half = write(request(writer, FORTUNE, "halve", writer));
            helper.assertTrue(writer.getData(HeyYaMod.SAVE_READY) == now + 200 && half.undo() == RestoreOutcome.RESTORED
                    && writer.getData(HeyYaMod.SAVE_READY) == now + 400, "Wrong absolute cooldown");
            var reset = write(request(writer, FORTUNE, "reset", boost.target(), boost.route(),
                    new TierView(Set.of(), Map.of(), Map.of("reset", true), false)));
            writer.setData(HeyYaMod.SAVE_READY, now + 4000);
            helper.assertTrue(reset.undo() == RestoreOutcome.SUPERSEDED && writer.getData(HeyYaMod.SAVE_READY) == now + 4000,
                    "Undo overwrote a newer miracle");
        } finally { HeyYaGameTests.remove(writer); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void playerFortuneChangesOnlyTheSelectedCooldown(GameTestHelper helper) {
        var writer = HeyYaGameTests.player(helper);
        var other = HeyYaGameTests.player(helper);
        try {
            long now = helper.getLevel().getGameTime();
            writer.setData(HeyYaMod.SAVE_READY, now + 800);
            other.setData(HeyYaMod.SAVE_READY, now + 401);
            var halve = request(writer, FORTUNE, "halve", other);
            var half = write(halve);
            helper.assertTrue(half.ready.participants().getFirst().subject().equals(halve.target())
                    && half.ready.price().intent() == OperationSchema.Intent.BENEFICIAL
                    && half.receipt.data().getUUID("Target").equals(other.getUUID())
                    && other.getData(HeyYaMod.SAVE_READY) == now + 200 && writer.getData(HeyYaMod.SAVE_READY) == now + 800,
                    "Halving used the wrong player or deadline");
            helper.assertTrue(half.undo() == RestoreOutcome.RESTORED && other.getData(HeyYaMod.SAVE_READY) == now + 401,
                    "Undo lost the selected player's original deadline");

            var fortune = provider(FORTUNE);
            var alias = new SubjectRef.Entity(SubjectRef.Kind.SELF, halve.target().dimension(), other.getUUID());
            helper.assertTrue(fortune.plan(request(writer, FORTUNE, "halve", alias, halve.route(), halve.tier())) instanceof Refusal
                    && fortune.plan(request(writer, FORTUNE, "boost", other)) instanceof Refusal,
                    "Another player was treated as self");
            helper.assertTrue(fortune.plan(request(writer, FORTUNE, "reset", other)) instanceof Refusal denied
                    && denied.code() == Refusal.Code.PART_REQUIRED, "Player reset bypassed its part requirement");
            var reset = write(request(writer, FORTUNE, "reset", halve.target(), WriteRequest.Route.MARK,
                    new TierView(Set.of(), Map.of(), Map.of("reset", true), false)));
            helper.assertTrue(other.getData(HeyYaMod.SAVE_READY) == 0 && writer.getData(HeyYaMod.SAVE_READY) == now + 800
                    && fortune.plan(halve) instanceof Refusal missing && missing.code() == Refusal.Code.TARGET_LOST,
                    "A spent cooldown fell back to the writer");
            helper.assertTrue(reset.undo() == RestoreOutcome.RESTORED && other.getData(HeyYaMod.SAVE_READY) == now + 401,
                    "Undo failed to restore the player's reset cooldown");
        } finally {
            HeyYaGameTests.remove(other);
            HeyYaGameTests.remove(writer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void curseLeavesTheNativeStreakIntact(GameTestHelper helper) {
        var writer = HeyYaGameTests.player(helper);
        var other = HeyYaGameTests.summon(helper);
        try {
            var offer = request(writer, CURSE, "misfortune", other);
            helper.assertTrue(provider(CURSE).plan(offer) instanceof Refusal && other.getLuck() == 3, "Left Eye bypass");
            var curse = write(request(writer, CURSE, "misfortune", offer.target(), offer.route(),
                    new TierView(Set.of(), Map.of("duration_ticks", 1200D), Map.of("misfortune", true), false)));
            HeyYaState.tick(other, true);
            helper.assertTrue(curse.ready.durationTicks() == 600 && other.getLuck() == -2 && FortuneWrites.misfortune(other)
                    && HeyYaFortune.chance(other, other.position(), true) == 0, "Misfortune missed a native refresh");
            helper.assertTrue(curse.undo() == RestoreOutcome.RESTORED && other.getLuck() == 3
                    && !FortuneWrites.suppressed(other), "Undo removed native luck");
            var suppression = write(request(writer, CURSE, "suppress", other));
            helper.assertTrue(other.getLuck() == 1, "Suppression did not apply");
            other.hurt(other.damageSources().generic(), 80);
            helper.assertTrue(!other.isAlive() && !other.hasData(HeyYaMod.SAVE_READY), "Miracle broke suppression");
            suppression.undo();
        } finally {
            HeyYaGameTests.remove(other);
            HeyYaGameTests.remove(writer);
        }
        helper.succeed();
    }

    private static LootTable table(LootContextParamSet kind) {
        var table = LootTable.lootTable().setParamSet(kind)
                .withPool(LootPool.lootPool().add(LootItem.lootTableItem(Items.EMERALD))).build();
        table.setLootTableId(HeyYaMod.id("test/fortune_roll"));
        return table;
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void mobLuckRollsPoolsAndSpendsEachSaveOnce(GameTestHelper helper) {
        var writer = HeyYaGameTests.player(helper);
        var boss = helper.spawn(EntityType.WITHER, new BlockPos(4, 2, 4));
        var cow = helper.spawn(EntityType.COW, new BlockPos(1, 2, 4));
        try {
            boss.setNoAi(true);
            var save = request(writer, MOB, "save", boss);
            var denied = request(writer, MOB, "save", save.target(), WriteRequest.Route.DOMAIN, tier(Map.of()));
            helper.assertTrue(provider(MOB).plan(denied) instanceof Refusal, "Base applied a group");
            var group = write(request(writer, MOB, "save", save.target(), WriteRequest.Route.DOMAIN,
                    tier(Map.of("radius", 12D, "max_targets", 8D))));
            helper.assertTrue(group.ready.participants().size() >= 2 && group.ready.participants().size() <= 8
                    && group.ready.price().units() == group.ready.participants().size(), "Bad domain count");
            var strip = write(request(writer, MOB, "strip_save", cow));
            helper.assertTrue(strip.undo() == RestoreOutcome.RESTORED, "The removed rescue was not restored");
            cow.hurt(cow.damageSources().generic(), 80);
            helper.assertTrue(cow.getHealth() == 1 && group.undo() == RestoreOutcome.RESTORED
                    && MobLuckWrite.rescue(cow).isEmpty() && MobLuckWrite.rescue(boss).isEmpty(),
                    "A spent rescue was replayed or a live member was skipped");
            var extra = write(request(writer, MOB, "extra_rolls", boss));
            var loot = table(LootContextParamSets.ENTITY);
            var params = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.THIS_ENTITY, boss)
                    .withParameter(LootContextParams.ORIGIN, boss.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, boss.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            helper.assertTrue(loot.getRandomItems(params).size() == 3 && loot.getRandomItems(params).size() == 1
                    && extra.undo() == RestoreOutcome.FINISHED, "Expected two additional pool draws exactly once");
        } finally {
            boss.discard();
            cow.discard();
            HeyYaGameTests.remove(writer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void overlappingFieldsRespectOriginAndUndo(GameTestHelper helper) {
        ServerPlayer writer = HeyYaGameTests.player(helper);
        try {
            var area = new SubjectRef.Area(writer.level().dimension().location(), writer.blockPosition(), Optional.empty());
            var tier = tier(Map.of("radius", 12D, "duration_ticks", 3600D));
            var bad = request(writer, FIELD, "bounty", area, WriteRequest.Route.SELF, tier);
            helper.assertTrue(provider(FIELD).plan(bad) instanceof Refusal && FortuneField.bonus(helper.getLevel(),
                    writer.position()) == 0, "Bad route left a field");
            var field = write(request(writer, FIELD, "bounty", area, WriteRequest.Route.WORLD, tier));
            var nearer = write(request(writer, FIELD, "neutralize", area, WriteRequest.Route.WORLD, tier(Map.of())));
            helper.assertTrue(field.ready.durationTicks() == 3600 && HeyYaFortune.chance(writer, writer.position(), false) == 0
                    && HeyYaFortune.chance(writer, writer.position().add(10, 0, 0), true) == .7F
                    && nearer.undo() == RestoreOutcome.RESTORED, "Overlapping radii did not compose");
            for (var kind : List.of(LootContextParamSets.CHEST, LootContextParamSets.FISHING)) {
                var builder = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, writer.position());
                if (kind == LootContextParamSets.CHEST) builder.withParameter(LootContextParams.THIS_ENTITY, writer);
                else builder.withParameter(LootContextParams.ATTACKING_ENTITY, writer)
                        .withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD));
                var generated = table(kind).getRandomItems(builder.create(kind), 4100L);
                helper.assertTrue(generated.getFirst().getCount() > 1, "No fishing or chest bonus");
            }
            helper.assertTrue(field.undo() == RestoreOutcome.RESTORED
                    && HeyYaFortune.chance(writer, writer.position(), false) == 0, "Removed field still active");
        } finally { HeyYaGameTests.remove(writer); }
        helper.succeed();
    }
}
