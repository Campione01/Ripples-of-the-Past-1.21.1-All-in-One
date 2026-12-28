package rotp.addons.twoh.worldrules;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.worldrules.TwohWorldRules.Limits;
import rotp.addons.twoh.worldrules.TwohWorldRules.Policy;
import rotp.addons.twoh.worldrules.TwohWorldRules.Request;
import rotp.addons.twoh.worldrules.TwohWorldRules.Settings;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/** An inscribed game rule through a stop and a start of the server, read from the files as they lie on the disk. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldRuleRestartGameTests {
    private static final String BATCH = "twoh_world_rule_restart";

    private WorldRuleRestartGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void inscribedGameRuleSurvivesRestartsUntilItsAuthorUndoesIt(GameTestHelper helper) {
        try (var world = new World(helper)) {
            var zone = world.inscribeNoMobLoot();
            world.save();
            world.start();
            helper.assertTrue(world.holds(zone) && !world.mobLoot.get(),
                    "A normal restart must keep the inscribed game rule and its value");

            world.mobLoot.set(true, world.server);
            world.start();
            helper.assertTrue(world.holds(zone) && !world.mobLoot.get(),
                    "A level.dat older than the inscription must get the inscribed value again");

            helper.assertTrue(TwohWorldRules.restore(world.author, zone.id()) == Code.OK
                            && !world.holds(zone) && world.mobLoot.get(),
                    "Undoing the inscription must give the world its own value back");
            world.save();
            world.start();
            helper.assertTrue(!world.holds(zone) && world.mobLoot.get(),
                    "An undone inscription must not come back at the next start");
        }
        helper.succeed();
    }

    /** The journal reaches the disk before the rule changes, so the start finds it although the inscription is lost. */
    @GameTest(template = "empty", batch = BATCH)
    public static void gameRuleInterruptedBeforeSavingGivesTheWorldItsOwnValueBack(GameTestHelper helper) {
        try (var world = new World(helper)) {
            world.save();
            var zone = world.inscribeNoMobLoot();
            var rules = world.data(TwohWorldRules.UNIVERSE_DATA_NAME);
            var journal = world.data(WorldRuleGamerules.DATA_NAME);
            try {
                world.start();
                helper.assertTrue(!world.holds(zone) && world.mobLoot.get(),
                        "A crash between the game rule and the save must leave the world's own value recoverable");
            } finally {
                var live = world.server.overworld().getDataStorage();
                live.set(TwohWorldRules.UNIVERSE_DATA_NAME, rules);
                live.set(WorldRuleGamerules.DATA_NAME, journal);
                TwohWorldRules.remove(world.server, zone.id());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void inscribedGameRuleWaitsWhileTheServerDoesNotAllowIt(GameTestHelper helper) {
        try (var world = new World(helper)) {
            var zone = world.inscribeNoMobLoot();
            var on = TwohWorldRules.settings();
            var switchedOff = settings(on, false, on.gameruleRules());
            var operatorsOnly = settings(on, true, Policy.ADMINS);
            for (var refusing : List.of(switchedOff, operatorsOnly)) {
                TwohWorldRules.configureSettings(() -> refusing);
                try {
                    TwohWorldRules.tick(world.server);
                    helper.assertTrue(world.holds(zone) && world.mobLoot.get() && !world.shown(zone),
                            "While the server does not allow it, the world has its own value and the inscription waits");
                } finally {
                    TwohWorldRules.configureSettings(() -> on);
                }
                TwohWorldRules.tick(world.server);
                helper.assertTrue(world.holds(zone) && !world.mobLoot.get() && world.shown(zone),
                        "Allowed again, the inscription must be back in force");
            }
            helper.assertTrue(TwohWorldRules.restore(world.author, zone.id()) == Code.OK
                            && !world.holds(zone) && world.mobLoot.get(),
                    "The inscription that waited must still give the world's own value back when undone");
        }
        helper.succeed();
    }

    /** Radius 128 could be inscribed until the approved table became the only measure. */
    @GameTest(template = "empty", batch = BATCH)
    public static void inscriptionWiderThanTodayShrinksInsteadOfVanishing(GameTestHelper helper) {
        try (var world = new World(helper)) {
            var level = helper.getLevel();
            var cast = TwohWorldRules.cast(world.author, new Request(TheWorldOverHeavenAddon.id("no_teleport"), "",
                    Scope.AREA, Form.INSCRIBED, 64));
            helper.assertTrue(cast.success() && cast.zone() != null, "Could not inscribe the area: " + cast);
            var zone = cast.zone();
            var saved = WorldRuleSavedData.local(level).save(new CompoundTag(), level.registryAccess());
            for (Tag row : saved.getList("Zones", Tag.TAG_COMPOUND)) ((CompoundTag) row).putInt("Radius", 128);
            level.getDataStorage().set(TwohWorldRules.LOCAL_DATA_NAME,
                    WorldRuleSavedData.FACTORY.deserializer().apply(saved, level.registryAccess()));

            helper.assertValueEqual(WorldRuleSavedData.local(level).get(zone.id()), zone,
                    "the wide inscription, with today's widest radius and everything else as it was");
            helper.assertTrue(zone.soulsPaid() > 0 && TwohWorldRules.restore(world.author, zone.id()) == Code.OK && !world.holds(zone),
                    "Its author must still be able to undo it");
        }
        helper.succeed();
    }

    private static Settings settings(Settings base, boolean enabled, Policy gamerules) {
        return new Settings(enabled, base.enabled(), enabled, base.dimensionRules(), base.universeRules(),
                base.inscribedRules(), base.maxRadius(), base.maxPerUser(), base.maxPerDimension(), base.maxUniverse(),
                base.blockedDimensions(), gamerules, base.realmCostFactor(), base.costMultiplier());
    }

    private static final class World implements AutoCloseable {
        private final GameTestHelper helper;
        private final MinecraftServer server;
        private final GameRules.BooleanValue mobLoot;
        private final boolean original;
        private final TwohMockPlayer author;
        private final Function<ServerPlayer, Limits> limits;
        private final Supplier<Settings> settings;

        World(GameTestHelper helper) {
            this.helper = helper;
            server = helper.getLevel().getServer();
            mobLoot = server.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
            original = mobLoot.get();
            mobLoot.set(true, server);
            author = new TwohMockPlayer(helper);
            PowerClass.STAND.attachGet(author).setStandInstance(Optional.of(
                    new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            TwohSoulEnergy.set(author, 50_000_000L);
            limits = TwohWorldRules.configureLimits(player -> Limits.UNRESTRICTED);
            settings = TwohWorldRules.configureSettings(() -> Settings.DEFAULT);
        }

        WorldRuleZone inscribeNoMobLoot() {
            var cast = TwohWorldRules.cast(author, new Request(WorldRuleGameRuleIndex.id("doMobLoot"), "false",
                    Scope.UNIVERSE, Form.INSCRIBED, 0));
            helper.assertTrue(cast.success() && cast.zone() != null && !mobLoot.get(),
                    "Could not inscribe the game rule: " + cast);
            return cast.zone();
        }

        boolean holds(WorldRuleZone zone) {
            return TwohWorldRules.allZones(server).stream().anyMatch(stored -> stored.id() == zone.id());
        }

        boolean shown(WorldRuleZone zone) {
            return TwohWorldRules.zones(author.serverLevel()).stream().anyMatch(row -> row.id() == zone.id());
        }

        SavedData data(String file) {
            var live = server.overworld().getDataStorage();
            return file.equals(WorldRuleGamerules.DATA_NAME) ? live.get(WorldRuleGamerules.FACTORY, file)
                    : live.get(WorldRuleSavedData.FACTORY, file);
        }

        void save() {
            server.overworld().getDataStorage().save();
            IOUtilities.waitUntilIOWorkerComplete();
        }

        void start() {
            var folder = server.getWorldPath(LevelResource.ROOT).resolve("data").toFile();
            var disk = new DimensionDataStorage(folder, DataFixers.getDataFixer(), server.registryAccess());
            var live = server.overworld().getDataStorage();
            live.set(TwohWorldRules.UNIVERSE_DATA_NAME,
                    disk.computeIfAbsent(WorldRuleSavedData.FACTORY, TwohWorldRules.UNIVERSE_DATA_NAME));
            live.set(WorldRuleGamerules.DATA_NAME,
                    disk.computeIfAbsent(WorldRuleGamerules.FACTORY, WorldRuleGamerules.DATA_NAME));
            TwohWorldRules.onServerStarted(new ServerStartedEvent(server));
        }

        @Override
        public void close() {
            TwohWorldRules.allZones(server).stream().filter(zone -> zone.owner().equals(author.getUUID()))
                    .forEach(zone -> TwohWorldRules.remove(server, zone.id()));
            TwohWorldRules.configureLimits(limits);
            TwohWorldRules.configureSettings(settings);
            mobLoot.set(original, server);
        }
    }
}
