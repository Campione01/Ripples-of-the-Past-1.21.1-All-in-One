package rotp.addons.twoh.blackhole;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleOpenPacGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String API = "xaero.pac.common.server.api.OpenPACServerAPI";
    private static final String CONFIG = "xaero.pac.common.server.player.config.api.v2.";
    private static final String PARTY = "xaero.pac.common.server.parties.party.api.";
    private static final MethodHandles.Lookup PUBLIC = MethodHandles.publicLookup();

    private BlackHoleOpenPacGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleOpenPac")
    public static void openPacTerrainMatchesNativeClaimAndExplosion(GameTestHelper helper) throws Throwable {
        if (!ModList.get().isLoaded("openpartiesandclaims")) {
            helper.assertFalse(Boolean.getBoolean("rotp.twoh.gametest.requireOpenPac"),
                    "The black hole terrain test needs Open Parties and Claims");
            helper.succeed();
            return;
        }

        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        var chunk = new ChunkPos(pos);
        var dimension = level.dimension().location();
        var original = level.getBlockState(pos);
        var apiType = Class.forName(API);
        var configManagerType = Class.forName(CONFIG + "IPlayerConfigManagerAPI");
        var configType = Class.forName(CONFIG + "IPlayerConfigAPI");
        var setResult = Class.forName(CONFIG + "IPlayerConfigAPI$SetResult");
        var opac = PUBLIC.findStatic(apiType, "get", MethodType.methodType(apiType, MinecraftServer.class))
                .invoke(level.getServer());
        var config = method(apiType, "getPlayerConfigManager", configManagerType).invoke(opac);
        var wilderness = method(configManagerType, "getWildernessConfig", configType).invoke(config);
        var defaultClaim = method(configManagerType, "getDefaultConfig", configType).invoke(config);
        var optionType = Class.forName(CONFIG + "IPlayerConfigOptionSpecAPI");
        var options = Class.forName(CONFIG + "PlayerConfigOptions");
        var option = PUBLIC.findStaticGetter(options, "PROTECT_CLAIMED_CHUNKS", optionType).invoke();
        var playerBreaks = PUBLIC.findStaticGetter(options, "CLAIM_EXCEPTION_BLOCKS_BY_PLAYERS", optionType).invoke();
        var explosions = PUBLIC.findStaticGetter(options, "CLAIM_EXCEPTION_BLOCKS_BY_EXPLOSIONS", optionType).invoke();
        var fullAccess = PUBLIC.findStaticGetter(options, "FULL_ACCESS", optionType).invoke();
        var getRaw = method(configType, "getRaw", Object.class, optionType);
        var set = method(configType, "tryToSet", setResult, optionType, Object.class);
        var reset = method(configType, "tryToReset", setResult, optionType);
        var effective = method(configType, "getEffective", Object.class, optionType);
        var oldWilderness = getRaw.invoke(wilderness, option);
        var oldDefault = getRaw.invoke(defaultClaim, option);
        var oldPlayerBreaks = getRaw.invoke(wilderness, playerBreaks);
        var oldExplosions = getRaw.invoke(wilderness, explosions);
        var oldFullAccess = getRaw.invoke(defaultClaim, fullAccess);
        var oldClaimPlayerBreaks = getRaw.invoke(defaultClaim, playerBreaks);
        var claimApi = Class.forName("xaero.pac.common.server.claims.api.IServerClaimsManagerAPI");
        var claimType = Class.forName("xaero.pac.common.claims.player.api.IPlayerChunkClaimAPI");
        var claims = method(apiType, "getServerClaimsManager", claimApi).invoke(opac);
        var claim = method(claimApi, "claim", claimType, ResourceLocation.class, UUID.class,
                int.class, int.class, int.class, boolean.class);
        var getClaim = method(claimApi, "get", claimType, ResourceLocation.class, int.class, int.class);
        var unclaim = method(claimApi, "unclaim", void.class, ResourceLocation.class, int.class, int.class);
        var protectionType = Class.forName("xaero.pac.common.server.claims.protection.api.IChunkProtectionAPI");
        var protection = method(apiType, "getChunkProtection", protectionType).invoke(opac);
        var breaks = method(protectionType, "onBlockInteraction", boolean.class,
                Entity.class, InteractionHand.class, ItemStack.class, ServerLevel.class, BlockPos.class, Direction.class,
                boolean.class, boolean.class);
        var partiesType = Class.forName(PARTY + "IPartyManagerAPI");
        var parties = method(apiType, "getPartyManager", partiesType).invoke(opac);
        var partyType = Class.forName(PARTY + "IServerPartyAPI");
        Object party = null;
        boolean claimed = false;

        try (var owner = new Caster(level, pos, "twoh-owner"); var guest = new Caster(level, pos, "twoh-guest")) {
            helper.assertTrue(getClaim.invoke(claims, dimension, chunk.x, chunk.z) == null,
                    "OPAC wilderness fixture already has a claim at " + chunk);
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            set.invoke(wilderness, option, false);
            helper.assertTrue(Boolean.FALSE.equals(effective.invoke(wilderness, option)), "Failed to allow wilderness");
            matches(helper, pos, guest, protection, breaks, true, true, "Unprotected wilderness");

            set.invoke(wilderness, option, true);
            helper.assertTrue(Boolean.TRUE.equals(effective.invoke(wilderness, option)), "Failed to protect wilderness");
            set.invoke(wilderness, playerBreaks, "N");
            set.invoke(wilderness, explosions, false);
            matches(helper, pos, guest, protection, breaks, false, false, "Protected wilderness");

            set.invoke(wilderness, playerBreaks, "E");
            helper.assertTrue("E".equals(effective.invoke(wilderness, playerBreaks)),
                    "Failed to exempt player breaks in wilderness");
            matches(helper, pos, guest, protection, breaks, true, false, "Wilderness break-only exemption");

            set.invoke(defaultClaim, option, true);
            set.invoke(defaultClaim, fullAccess, "P");
            set.invoke(defaultClaim, playerBreaks, "N");
            // OPAC takes the sub-config index before the two chunk coordinates.
            claimed = claim.invoke(claims, dimension, owner.getUUID(), 0, chunk.x, chunk.z, false) != null;
            helper.assertTrue(claimed, "Could not place the OPAC claim fixture");
            var targetClaim = getClaim.invoke(claims, dimension, chunk.x, chunk.z);
            helper.assertTrue(targetClaim != null
                            && owner.getUUID().equals(method(claimType, "getPlayerId", UUID.class).invoke(targetClaim)),
                    "OPAC fixture owner does not own the target chunk " + chunk + " in " + dimension);
            var claimConfig = method(protectionType, "getConfig", configType, claimType, ResourceLocation.class)
                    .invoke(protection, targetClaim, dimension);
            var claimProtected = effective.invoke(claimConfig, option);
            var claimFullAccess = effective.invoke(claimConfig, fullAccess);
            var claimPlayerBreaks = effective.invoke(claimConfig, playerBreaks);
            helper.assertTrue(Boolean.TRUE.equals(claimProtected) && "P".equals(claimFullAccess)
                            && "N".equals(claimPlayerBreaks),
                    "Unexpected OPAC claim policy at " + chunk + ": protect=" + claimProtected
                            + ", full access=" + claimFullAccess + ", player break exception=" + claimPlayerBreaks);
            matches(helper, pos, owner, protection, breaks, true, null, "Claim owner");
            matches(helper, pos, guest, protection, breaks, false, null, "Claim stranger");

            party = method(partiesType, "createPartyForOwner", partyType, GameProfile.class)
                    .invoke(parties, owner.getGameProfile());
            helper.assertTrue(party != null, "Could not create the OPAC party fixture");
            var rank = Class.forName("xaero.pac.common.parties.party.member.PartyMemberRank");
            var memberType = Class.forName("xaero.pac.common.parties.party.member.api.IPartyMemberAPI");
            Object memberRank = PUBLIC.findStaticGetter(rank, "MEMBER", rank).invoke();
            var member = method(partyType, "addMember", memberType, UUID.class, rank, String.class)
                    .invoke(party, guest.getUUID(), memberRank, guest.getGameProfile().getName());
            helper.assertTrue(member != null, "Could not join the OPAC party fixture");
            var guestParty = method(partiesType, "getPartyByMember", partyType, UUID.class)
                    .invoke(parties, guest.getUUID());
            var partyId = method(partyType, "getId", UUID.class);
            helper.assertTrue(guestParty != null && partyId.invoke(party).equals(partyId.invoke(guestParty)),
                    "OPAC did not resolve the guest to the claim owner's party");
            matches(helper, pos, guest, protection, breaks, true, null, "Claim teammate");
        }
        finally {
            if (claimed) {
                unclaim.invoke(claims, dimension, chunk.x, chunk.z);
            }
            if (party != null) {
                method(partiesType, "removeParty", void.class, partyType).invoke(parties, party);
            }
            restore(wilderness, option, oldWilderness, set, reset);
            restore(wilderness, playerBreaks, oldPlayerBreaks, set, reset);
            restore(wilderness, explosions, oldExplosions, set, reset);
            restore(defaultClaim, option, oldDefault, set, reset);
            restore(defaultClaim, fullAccess, oldFullAccess, set, reset);
            restore(defaultClaim, playerBreaks, oldClaimPlayerBreaks, set, reset);
            level.setBlockAndUpdate(pos, original);
        }
        helper.succeed();
    }

    private static void matches(GameTestHelper helper, BlockPos pos, Caster caster, Object protection, MethodHandle breaks,
            boolean expectedBreak, @Nullable Boolean expectedExplosion, String sample) throws Throwable {
        var level = helper.getLevel();
        var centre = Vec3.atCenterOf(pos.above());
        boolean nativeBreak = !(boolean) breaks.invoke(protection, caster, InteractionHand.MAIN_HAND,
                null, level, pos, Direction.UP, true, false);
        var tnt = new PrimedTnt(level, centre.x, centre.y, centre.z, caster);
        var blast = new Explosion(level, tnt, centre.x, centre.y, centre.z, 1, false,
                Explosion.BlockInteraction.DESTROY, List.of(pos));
        boolean nativeExplosion = NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, blast, new ArrayList<>()))
                .getAffectedBlocks().contains(pos);
        var hole = BlackHoleEntity.create(level, caster, centre, 0, 16, 2.5f);
        var state = level.getBlockState(pos);
        boolean blackHoleAllows = BlackHoleTerrainProtection.allows(level, pos, state, caster, hole);
        LOGGER.info("OPAC terrain fixture {}: native break={}, native explosion={}, black hole={}",
                sample, nativeBreak, nativeExplosion, blackHoleAllows);

        helper.assertTrue(nativeBreak == expectedBreak,
                sample + " native break=" + nativeBreak + ", expected=" + expectedBreak);
        helper.assertTrue(expectedExplosion == null || nativeExplosion == expectedExplosion,
                sample + " native explosion=" + nativeExplosion + ", expected=" + expectedExplosion);
        helper.assertTrue(blackHoleAllows == (nativeBreak && nativeExplosion),
                sample + " differs from the native OPAC policy: break=" + nativeBreak + ", explosion=" + nativeExplosion
                        + ", black hole=" + blackHoleAllows);
        helper.assertTrue(level.getBlockState(pos) == state, sample + " permission probe wrote terrain");
    }

    private static MethodHandle method(Class<?> owner, String name, Class<?> result, Class<?>... params)
            throws ReflectiveOperationException {
        return PUBLIC.findVirtual(owner, name, MethodType.methodType(result, params));
    }

    private static void restore(Object config, Object option, Object previous, MethodHandle set, MethodHandle reset)
            throws Throwable {
        if (previous == null) {
            reset.invoke(config, option);
        } else {
            set.invoke(config, option, previous);
        }
    }

    private static final class Caster extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel transport;

        private Caster(ServerLevel level, BlockPos pos, String name) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            transport = new EmbeddedChannel(connection);
            this.connection = new ServerGamePacketListenerImpl(server, connection, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            setPos(Vec3.atBottomCenterOf(pos.above()));
        }

        @Override public void close() {
            discard();
            transport.finishAndReleaseAll();
        }
    }
}
