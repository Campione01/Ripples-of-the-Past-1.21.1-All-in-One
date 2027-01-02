package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.StandHands;
import rotp.core.api.power.NativeGifts;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LooseStacks;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentSync;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;

/**
 * Puts a player back to saved data the way the game itself replaces a player: a respawn that keeps everything, sent
 * to the saved place, with the saved data loaded into the new player before any other mod hears of the respawn. Every
 * mod then brings its own state in line as it does after any respawn. Loading into the live player instead would leave
 * what the data does not name: effects, attribute modifiers, attachments added since.
 */
public final class PlayerWork {
	private static final Logger LOGGER = LogUtils.getLogger();

	private PlayerWork() {}

	/** The reload in flight, read by the two respawn listeners. */
	public static final class Reload {
		private final ServerPlayer old;
		private final ServerLevel level;
		private final Vec3 pos;
		private final float yRot;
		private final float xRot;
		private final CompoundTag saved;
		@Nullable private final HistorySession session;
		@Nullable private final RewindRequest request;
		private final Recovery participantCalls = new Recovery();
		private boolean loaded;

		private Reload(ServerPlayer old, ServerLevel level, Vec3 pos, float yRot, float xRot, CompoundTag saved,
				@Nullable HistorySession session, @Nullable RewindRequest request) {
			this.old = old;
			this.level = level;
			this.pos = pos;
			this.yRot = yRot;
			this.xRot = xRot;
			this.saved = saved;
			this.session = session;
			this.request = request;
		}
	}

	/**
	 * A player who was put back.
	 *
	 * @param player their object now
	 * @param hands  what their Stand held then; the caller hands it over with {@link StandLinks#returnHands} once the Stand
	 *               is out again, or will not be
	 */
	public record Reloaded(ServerPlayer player, StandHands hands) {}

	/**
	 * Puts back a player who was offline at the rewind. One who cannot be put back goes on as they logged in.
	 *
	 * @return the player's object now
	 */
	public static ServerPlayer reloadAtLogin(HistoryRuntime runtime, ServerPlayer player, EntityImage image) {
		EntityImage before = null;
		try {
			before = EntityImages.image(player);
			List<ItemStack> over = new ArrayList<>();
			Reloaded back = reload(runtime, player, image, null, null, over);
			ServerPlayer fresh = back.player();
			TimeStopState.repinOrReleaseOnServer(fresh);
			StandLinks.returnHands(fresh, back.hands(), StandHands.EMPTY);
			Leftovers.lay(fresh.serverLevel(), fresh.position(), over);
			// the login has recorded what the file held
			recordStand(fresh);
			return fresh;
		}
		catch (RuntimeException failure) {
			ServerPlayer now = online(runtime, player);
			if (before != null) {
				try {
					now = undo(runtime, now, before);
				}
				catch (RuntimeException inverse) {
					failure.addSuppressed(inverse);
					now = online(runtime, player);
				}
			}
			LOGGER.error("World history: {} could not be put back to the rewound world at the login and goes on with what the "
					+ "player's file held", player.getGameProfile().getName(), failure);
			return now;
		}
	}

	/** The taken count and the uniqueness rules' registry say from here on what the player's data says now. */
	static void recordStand(ServerPlayer player) {
		StandPower power = StandPower.get(player);
		StandUtil.trackTakenStand(player, power != null ? power.getPowerType() : null);
		StandUniqueness.sync(player);
	}

	private static ServerPlayer online(HistoryRuntime runtime, ServerPlayer player) {
		ServerPlayer online = runtime.server.getPlayerList().getPlayer(player.getUUID());
		return online != null ? online : player;
	}

	/**
	 * @param session with its request: the rewind this belongs to, for the participants; both null when the reload serves a
	 *                player who was offline at his rewind
	 * @param over    gets the stacks that find no free slot: of the image, and items proof against Stands
	 */
	public static Reloaded reload(HistoryRuntime runtime, ServerPlayer player, EntityImage image,
			@Nullable HistorySession session, @Nullable RewindRequest request, List<ItemStack> over) {
		CompoundTag saved = image.data().decode();
		StandHands hands = LooseStacks.takeHands(saved, player.registryAccess());
		EntityImages.turnPlayerBack(saved, EntityImages.savePlayer(player), player.registryAccess(), over);
		List<ItemStack> crafting = player.inventoryMenu.getCraftSlots().getItems().stream()
				.map(stack -> staysThere(stack, over)).toList();
		StandPower power = StandPower.get(player);
		if (power != null) {
			// all else that waits for them is where it was then
			power.takeKeptItems().forEach(stack -> over.addAll(StandProofHistory.looseStacks(stack)));
		}
		return new Reloaded(replace(runtime, player, image, saved, session, request,
				staysThere(player.containerMenu.getCarried(), over), crafting), hands);
	}

	/** What is proof against Stands stays on the cursor and in the crafting grid, but nothing else, not even a box around it. */
	private static ItemStack staysThere(ItemStack stack, List<ItemStack> over) {
		List<ItemStack> proof = StandProofHistory.looseStacks(stack);
		ItemStack first = proof.isEmpty() ? ItemStack.EMPTY : proof.removeFirst();
		over.addAll(proof);
		return first;
	}

	/**
	 * Takes a {@link #reload} back: the player is what the image says, with every item proof against Stands in it. Only what
	 * their Stand held is left out: whoever called it back has that, see {@link StandLinks#giveHands}.
	 */
	public static ServerPlayer undo(HistoryRuntime runtime, ServerPlayer player, EntityImage image) {
		CompoundTag saved = image.data().decode();
		LooseStacks.takeHands(saved, player.registryAccess());
		AttachmentHistory.keepPlayerData(saved, EntityImages.savePlayer(player));
		List<ItemStack> over = LooseStacks.intoInventory(saved, player.registryAccess(), false);
		ServerPlayer fresh = replace(runtime, player, image, saved, null, null, ItemStack.EMPTY, List.of());
		Leftovers.lay(fresh.serverLevel(), fresh.position(), over);
		return fresh;
	}

	/**
	 * @param image    where the player goes
	 * @param saved    what the player is then
	 * @param carried  what the player holds on the cursor then
	 * @param crafting what lies in the crafting grid then
	 */
	private static ServerPlayer replace(HistoryRuntime runtime, ServerPlayer player, EntityImage image, CompoundTag saved,
			@Nullable HistorySession session, @Nullable RewindRequest request, ItemStack carried, List<ItemStack> crafting) {
		MinecraftServer server = runtime.server;
		ServerLevel level = server.getLevel(image.dimension());
		if (level == null) {
			throw new IllegalStateException("Missing history player level " + image.dimension().location());
		}
		Vec3 place = EntityCopies.positionOf(saved);
		ListTag rotation = saved.getList("Rotation", Tag.TAG_FLOAT);
		Vec3 pos = place != null ? place : player.position();
		float yRot = rotation.size() == 2 ? rotation.getFloat(0) : player.getYRot();
		float xRot = rotation.size() == 2 ? rotation.getFloat(1) : player.getXRot();

		player.stopRiding();
		player.ejectPassengers();
		if (player.isSleeping()) {
			player.stopSleepInBed(true, false);
		}
		// what he carries on the cursor and in the crafting grid would be dropped or kept by the removal; it is
		// replaced with the rest of what he holds
		player.containerMenu.setCarried(ItemStack.EMPTY);
		player.inventoryMenu.setCarried(ItemStack.EMPTY);
		player.inventoryMenu.getCraftSlots().clearContent();
		Reload reload = new Reload(player, level, pos, yRot, xRot, saved, session, request);
		Reload outer = runtime.reloading;
		runtime.reloading = reload;
		ServerPlayer fresh = player;
		try {
			try {
				fresh = server.getPlayerList().respawn(player, true, Entity.RemovalReason.CHANGED_DIMENSION);
			}
			finally {
				runtime.reloading = outer;
			}
			fresh.connection.player = fresh;
			if (!reload.loaded) {
				load(fresh, reload);
			}
		}
		finally {
			ServerPlayer holder = online(runtime, fresh);
			// a respawn that failed half-way has put another object there, and what the client sends is for that one
			holder.connection.player = holder;
			if (!carried.isEmpty()) {
				holder.inventoryMenu.setCarried(carried);
			}
			for (int slot = 0; slot < crafting.size(); slot++) {
				ItemStack stack = crafting.get(slot);
				if (!stack.isEmpty()) {
					holder.inventoryMenu.getCraftSlots().setItem(slot, stack);
				}
			}
		}
		// Let vanilla finish registering the replacement first so the inverse has a live player to reload.
		reload.participantCalls.throwIfFailed();
		fresh.inventoryMenu.broadcastFullState();
		// Whoever watches him was sent his data when he was added, before it was the saved data. Mods send theirs when
		// a player starts tracking an entity; that is due again, now that every respawn listener has run.
		for (ServerPlayer watcher : fresh.serverLevel().getChunkSource().chunkMap.getPlayersWatching(fresh)) {
			EventHooks.onStartEntityTracking(fresh, watcher);
		}
		return fresh;
	}

	/** Listener of PlayerRespawnPositionEvent: sends the reloaded player to his saved place. */
	public static void onRespawnPosition(HistoryRuntime runtime, PlayerRespawnPositionEvent event) {
		Reload reload = runtime.reloading;
		if (reload != null && event.getEntity() == reload.old) {
			event.setDimensionTransition(new DimensionTransition(reload.level, reload.pos, Vec3.ZERO, reload.yRot,
					reload.xRot, DimensionTransition.DO_NOTHING));
		}
	}

	/** Listener of PlayerRespawnEvent, before every other: loads the saved data into the new player. */
	public static void onRespawn(HistoryRuntime runtime, PlayerEvent.PlayerRespawnEvent event) {
		Reload reload = runtime.reloading;
		if (reload != null && !reload.loaded && event.getEntity() instanceof ServerPlayer fresh
				&& fresh.getUUID().equals(reload.old.getUUID())) {
			load(fresh, reload);
		}
	}

	private static void load(ServerPlayer fresh, Reload reload) {
		reload.loaded = true;
		CompoundTag saved = reload.saved;
		GameType mode = fresh.gameMode.getGameModeForPlayer();

		// the respawn copied these from the old player; a load only adds to them
		for (MobEffectInstance effect : List.copyOf(fresh.getActiveEffects())) {
			fresh.removeEffectNoUpdate(effect.getEffect());
			effect.getEffect().value().removeAttributeModifiers(fresh.getAttributes());
			fresh.connection.send(new ClientboundRemoveMobEffectPacket(fresh.getId(), effect.getEffect()));
		}
		for (Holder<Attribute> attribute : BuiltInRegistries.ATTRIBUTE.holders().toList()) {
			if (fresh.getAttributes().hasAttribute(attribute)) {
				AttributeInstance instance = fresh.getAttributes().getInstance(attribute);
				if (instance != null) {
					instance.removeModifiers();
				}
			}
		}
		CompoundTag attachments = saved.contains(AttachmentHolder.ATTACHMENTS_NBT_KEY, Tag.TAG_COMPOUND)
				? saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY) : null;
		// only the removal: the load below reads every attachment the saved data names
		AttachmentRestore.removeAbsent(fresh, fresh.serializeAttachments(fresh.registryAccess()), attachments);

		fresh.load(saved);
		AttachmentHistory.keepTransientPlayerData(reload.old, fresh);
		NativeGifts.onModifiersGone(fresh);

		// the game mode is not rewound; abilities saved under another mode would contradict it
		if (!saved.contains("playerGameType", Tag.TAG_ANY_NUMERIC) || saved.getInt("playerGameType") != mode.getId()) {
			mode.updatePlayerAbilities(fresh.getAbilities());
		}
		fresh.onUpdateAbilities();

		fresh.connection.teleport(fresh.getX(), fresh.getY(), fresh.getZ(), fresh.getYRot(), fresh.getXRot());
		fresh.resetSentInfo();
		fresh.connection.send(new ClientboundSetExperiencePacket(fresh.experienceProgress, fresh.totalExperience,
				fresh.experienceLevel));
		for (MobEffectInstance effect : fresh.getActiveEffects()) {
			fresh.connection.send(new ClientboundUpdateMobEffectPacket(fresh.getId(), effect, false));
		}
		fresh.connection.send(new ClientboundUpdateAttributesPacket(fresh.getId(),
				fresh.getAttributes().getSyncableAttributes()));
		fresh.inventoryMenu.broadcastFullState();
		fresh.connection.send(new ClientboundSetCarriedItemPacket(fresh.getInventory().selected));
		// the respawn sent the copied attachments just before; the watchers got them when he was added
		for (AttachmentType<?> type : AttachmentSync.SYNCED_ATTACHMENT_TYPES) {
			if (fresh.hasData(type)) {
				fresh.syncData(type);
			}
		}

		if (reload.session != null && reload.request != null) {
			for (HistoryParticipant participant : HistoryParticipants.all()) {
				reload.participantCalls.attempt(() ->
						participant.afterPlayerRestored(fresh, reload.session, reload.request));
			}
		}
	}
}
