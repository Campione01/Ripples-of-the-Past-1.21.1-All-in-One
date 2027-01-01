package rotp.core.impl.stands.boyiiman;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import rotp.core.api.entity.PlayerDataCarryOver;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.client.ClientProxy;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.config.ConfigAbilityFactory;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * The player Boy II Man's theft, as the donor add-on's StolenEnergy: each round its user wins takes a third of the loser's
 * Stand strength until the match ends; a won match takes one more right-click ability of the loser's Stand (up to three,
 * from one Stand at a time), which the loser cannot use and the thief can; a lost match gives one back. It lasts until
 * the Stand's owner (or the thief) dies.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class BoyIIManTheft {
	public static final int MAX_STOLEN = 3;
	public static final int MAX_THIRDS = 3;
	public static final double STOLEN_POWER_MULTIPLIER = 1.0;
	private static final int VALIDATE_PERIOD_TICKS = 100;
	private static final String TAG = "jojo_ripples:boy_ii_man";
	private static final String V_ABILITIES = "VictimAbilities";
	private static final String V_THIEF = "VictimThief";
	private static final String V_TEMP = "VictimTemp";
	/** Set while the whole Saint's Corpse keeps the theft from telling, so that its beginning and end reach the client. */
	private static final String V_SPARED = "VictimSpared";
	private static final String H_ABILITIES = "HeldAbilities";
	private static final String H_VICTIM = "HeldVictim";
	private static final ResourceLocation THEFT_SOURCE = JojoMod.resLoc("boy_ii_man_theft");
	private static final ResourceLocation VICTIM_MOD = JojoMod.resLoc("boy_ii_man_victim");
	private static final ResourceLocation HELD_MOD = JojoMod.resLoc("boy_ii_man_held");
	private static final ResourceLocation STOLEN_STRENGTH = JojoMod.resLoc("boy_ii_man_stolen_strength");
	private static final List<Holder<Attribute>> STAND_STATS = List.of(
			Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.MOVEMENT_SPEED);
	private static final ConditionCheck STOLEN = ConditionCheck.createNegative("boy_ii_man_stolen");
	private static final RandomSource RANDOM = RandomSource.create();

	// the client's copies: whose abilities each thief holds, and which of its own abilities the client player lost
	private static final Map<UUID, List<String>> CLIENT_HELD = new ConcurrentHashMap<>();
	private static volatile List<String> clientLocked = List.of();

	private BoyIIManTheft() {}

	/** A stolen ability: the Stand it belongs to and its name in that Stand's moveset. */
	public record StolenRef(ResourceLocation standId, String name) {
		@Nullable
		public static StolenRef parse(String ref) {
			int split = ref.indexOf('|');
			ResourceLocation standId = split > 0 ? ResourceLocation.tryParse(ref.substring(0, split)) : null;
			return standId != null && split < ref.length() - 1 ? new StolenRef(standId, ref.substring(split + 1)) : null;
		}

		@Override
		public String toString() {
			return standId + "|" + name;
		}

		/**
		 * The name the skill bar of {@code reader} gives the ability: as their own Stand's, in the look it wears, or as one
		 * they hold from another Stand. Client only: a dedicated server cannot load the looks, and throws.
		 */
		public Component displayName(LivingEntity reader) {
			StandPower power = StandPower.get(reader);
			if (power == null) {
				return Component.literal(name);
			}
			StandType own = power.getPowerType();
			Ability ability = own != null && own.getId().equals(standId) ? power.getMoveset().getAbility(name)
					: borrow(this, own != null ? own.getId() : standId);
			return ability != null ? ability.getName(power) : Component.literal(name);
		}
	}


	private static CompoundTag data(LivingEntity entity) {
		CompoundTag root = entity.getPersistentData();
		if (!root.contains(TAG, Tag.TAG_COMPOUND)) {
			root.put(TAG, new CompoundTag());
		}
		return root.getCompound(TAG);
	}

	@Nullable
	private static CompoundTag dataOrNull(LivingEntity entity) {
		CompoundTag root = entity.getPersistentData();
		return root.contains(TAG, Tag.TAG_COMPOUND) ? root.getCompound(TAG) : null;
	}

	private static void dropIfEmpty(LivingEntity entity) {
		CompoundTag d = dataOrNull(entity);
		if (d != null && d.isEmpty()) {
			entity.getPersistentData().remove(TAG);
		}
	}

	private static List<String> ids(@Nullable CompoundTag d, String key) {
		List<String> out = new ArrayList<>();
		if (d != null) {
			ListTag list = d.getList(key, Tag.TAG_STRING);
			for (int i = 0; i < list.size(); i++) {
				out.add(list.getString(i));
			}
		}
		return out;
	}

	private static void putIds(CompoundTag d, String key, List<String> ids) {
		if (ids.isEmpty()) {
			d.remove(key);
		}
		else {
			ListTag list = new ListTag();
			ids.forEach(id -> list.add(StringTag.valueOf(id)));
			d.put(key, list);
		}
	}

	private static boolean hasUuid(@Nullable CompoundTag d, String key, UUID uuid) {
		return d != null && d.hasUUID(key) && d.getUUID(key).equals(uuid);
	}


	/** The abilities a thief holds, in the order they were taken; on a client, as its server last told it. */
	public static List<StolenRef> heldRefs(@Nullable LivingEntity thief) {
		if (thief == null) {
			return List.of();
		}
		List<String> ids = thief.level().isClientSide() ? CLIENT_HELD.getOrDefault(thief.getUUID(), List.of())
				: ids(dataOrNull(thief), H_ABILITIES);
		List<StolenRef> refs = new ArrayList<>(ids.size());
		for (String id : ids) {
			StolenRef ref = StolenRef.parse(id);
			if (ref != null) {
				refs.add(ref);
			}
		}
		return refs;
	}

	@Nullable
	public static StolenRef heldRef(@Nullable LivingEntity thief, int slot) {
		List<StolenRef> held = heldRefs(thief);
		return slot >= 0 && slot < held.size() ? held.get(slot) : null;
	}

	/**
	 * The abilities taken from a victim's Stand which it goes without now: none while its user has the whole Saint's Corpse
	 * (the owner, R775). On a client only its own player's.
	 */
	public static List<String> lockedIds(LivingEntity victim) {
		if (victim.level().isClientSide()) {
			return victim == ClientProxy.getClientPlayer() ? clientLocked : List.of();
		}
		List<String> taken = ids(dataOrNull(victim), V_ABILITIES);
		return taken.isEmpty() || SaintCorpseHolders.isStandUserWithAll(victim) ? List.of() : taken;
	}

	public static int heldCount(LivingEntity thief) {
		return ids(dataOrNull(thief), H_ABILITIES).size();
	}

	public static int victimTempThirds(LivingEntity victim) {
		CompoundTag d = dataOrNull(victim);
		return d != null ? d.getInt(V_TEMP) : 0;
	}

	public static boolean isRobbedByOther(LivingEntity victim, UUID thief) {
		CompoundTag d = dataOrNull(victim);
		return d != null && !ids(d, V_ABILITIES).isEmpty() && d.hasUUID(V_THIEF) && !d.getUUID(V_THIEF).equals(thief);
	}

	public static void addVictimTemp(LivingEntity victim, int delta, @Nullable UUID thief) {
		LivingEntity thiefEntity = thief != null && PowerEffectImmunity.isProtected(victim) ? findEntity(thief) : null;
		tryAddVictimTemp(victim, delta, thiefEntity, thief);
	}

	static boolean tryAddVictimTemp(LivingEntity victim, int delta, @Nullable LivingEntity thiefEntity, @Nullable UUID thief) {
		if (refusesTheft(victim, thiefEntity)) {
			return false;
		}
		CompoundTag d = data(victim);
		int thirds = Math.max(0, Math.min(MAX_THIRDS, d.getInt(V_TEMP) + delta));
		if (thirds == 0) {
			d.remove(V_TEMP);
		}
		else {
			d.putInt(V_TEMP, thirds);
		}
		if (delta > 0 && thief != null && ids(d, V_ABILITIES).isEmpty()) {
			d.putUUID(V_THIEF, thief);
		}
		cleanupVictim(victim, d);
		return true;
	}

	public static void clearVictimTemp(LivingEntity victim) {
		CompoundTag d = dataOrNull(victim);
		if (d != null) {
			d.remove(V_TEMP);
			cleanupVictim(victim, d);
		}
	}

	private static void cleanupVictim(LivingEntity victim, CompoundTag d) {
		if (ids(d, V_ABILITIES).isEmpty() && d.getInt(V_TEMP) == 0) {
			d.remove(V_THIEF);
		}
		applyStandModifiers(victim, victimThirds(d), heldThirds(d));
		dropIfEmpty(victim);
	}

	private static int victimThirds(@Nullable CompoundTag d) {
		return d == null ? 0 : Math.min(MAX_THIRDS, ids(d, V_ABILITIES).size() + d.getInt(V_TEMP));
	}

	private static int heldThirds(@Nullable CompoundTag d) {
		return d == null ? 0 : Math.min(MAX_THIRDS, ids(d, H_ABILITIES).size());
	}

	/** Holding abilities of another victim, the thief takes from a new one afresh; from the same one, up to three. */
	public static boolean canStealMore(LivingEntity thief, LivingEntity victim) {
		CompoundTag d = dataOrNull(thief);
		List<String> held = ids(d, H_ABILITIES);
		if (!held.isEmpty() && d.hasUUID(H_VICTIM) && !d.getUUID(H_VICTIM).equals(victim.getUUID())) {
			return true;
		}
		return held.size() < MAX_STOLEN;
	}


	/**
	 * One random ability the victim's Stand has unlocked on its right click and special hotbar (1.16's right-click hotbar),
	 * not its guard, one taken already, a held one or Boy II Man's own: what the slots of a stolen ability can press.
	 */
	@Nullable
	public static StolenRef pickStealable(LivingEntity victim) {
		StandPower power = StandPower.get(victim);
		if (power == null || !power.hasPower() || power.getPowerType() == ModStands.BOY_II_MAN.get()) {
			return null;
		}
		StandType type = power.getPowerType();
		List<String> already = ids(dataOrNull(victim), V_ABILITIES);
		List<StolenRef> pool = new ArrayList<>();
		for (String name : rightClickAbilities(type)) {
			Ability ability = power.getMoveset().getAbility(name);
			StolenRef ref = new StolenRef(type.getId(), name);
			if (ability != null && !ability.isGuard() && !(ability instanceof StandEntityBlockAbility) && !ability.isPassive()
					&& ability.getBorrowedFromStand() == null && !"manual_control".equals(name)
					&& !already.contains(ref.toString()) && ability.isAbilityUnlocked(power)) {
				pool.add(ref);
			}
		}
		return pool.isEmpty() ? null : pool.get(RANDOM.nextInt(pool.size()));
	}

	private static Set<String> rightClickAbilities(StandType type) {
		MovesetBuilder moveset = type.getDefaultMoveset();
		ControlSchemeTemplate scheme = moveset.controlSchemes.getOrDefault("hotbar", moveset.curControlScheme);
		Set<String> names = new LinkedHashSet<>();
		for (ControlSchemeTemplate.GroupTemplate group : scheme.groups.values()) {
			group.separateBinds.forEach((name, bind) -> {
				if (bind.getFirst() == InputMethod.CLICK && bind.getSecond() instanceof InputKey key
						&& key.device == InputKey.RMB.device && key.keyCode == InputKey.RMB.keyCode) {
					names.add(name);
				}
			});
			for (ControlSchemeTemplate.AbilitiesHotbar hotbar : group.hotbars) {
				for (Map<InputKey.Modifier, Map<InputMethod, String>> slot : hotbar.slots) {
					Map<InputMethod, String> base = slot.get(null);
					if (base != null && base.get(InputMethod.CLICK) != null) {
						names.add(base.get(InputMethod.CLICK));
					}
				}
			}
		}
		return names;
	}

	/** The thief's own instance of a stolen ability, made as its Stand's moveset makes it, held under the thief's Stand. */
	@Nullable
	public static Ability borrow(StolenRef ref, ResourceLocation holderStandId) {
		StandType type = StandType.fromId(ref.standId());
		ConfigAbilityFactory<?> factory = type != null ? type.getDefaultMoveset().abilities.get(ref.name()) : null;
		if (factory == null) {
			return null;
		}
		try {
			Ability ability = factory.makeAbility(new AbilityId(PowerClass.STAND, holderStandId, ref.name()));
			ability.noResolveUnlock();
			return ability.borrowFrom(ref.standId());
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error("Boy II Man could not take {}", ref, error);
			return null;
		}
	}

	public static void steal(LivingEntity thief, LivingEntity victim, StolenRef ref) {
		trySteal(thief, victim, ref);
	}

	static boolean trySteal(LivingEntity thief, LivingEntity victim, StolenRef ref) {
		if (refusesTheft(victim, thief)) {
			return false;
		}
		CompoundTag old = dataOrNull(thief);
		if (old != null && old.hasUUID(H_VICTIM) && !old.getUUID(H_VICTIM).equals(victim.getUUID())) {
			LivingEntity oldVictim = findEntity(old.getUUID(H_VICTIM));
			if (oldVictim != null) {
				clearVictim(oldVictim);
			}
			clearHeld(thief);
		}
		String id = ref.toString();
		CompoundTag v = data(victim);
		List<String> locked = ids(v, V_ABILITIES);
		if (!locked.contains(id)) {
			locked.add(id);
		}
		putIds(v, V_ABILITIES, locked);
		v.putUUID(V_THIEF, thief.getUUID());
		CompoundTag h = data(thief);
		List<String> held = ids(h, H_ABILITIES);
		if (!held.contains(id)) {
			held.add(id);
		}
		putIds(h, H_ABILITIES, held);
		h.putUUID(H_VICTIM, victim.getUUID());
		applyStandModifiers(victim, victimThirds(v), heldThirds(v));
		applyStandModifiers(thief, victimThirds(h), heldThirds(h));
		onHeldChanged(thief);
		sync(victim);
		return true;
	}

	private static boolean refusesTheft(LivingEntity victim, @Nullable LivingEntity thief) {
		return SaintCorpseHolders.isStandUserWithAll(victim)
				|| PowerEffectImmunity.resolve(new Query(victim, thief, PowerClass.STAND, THEFT_SOURCE,
						Kind.POWER, Intent.HARMFUL, false, null)) != Verdict.PASS;
	}

	@Nullable
	public static StolenRef returnOne(LivingEntity thief, LivingEntity victim) {
		CompoundTag h = dataOrNull(thief);
		List<String> held = ids(h, H_ABILITIES);
		if (held.isEmpty() || !hasUuid(h, H_VICTIM, victim.getUUID())) {
			return null;
		}
		String id = held.remove(RANDOM.nextInt(held.size()));
		putIds(h, H_ABILITIES, held);
		if (held.isEmpty()) {
			h.remove(H_VICTIM);
		}
		CompoundTag v = data(victim);
		List<String> locked = ids(v, V_ABILITIES);
		locked.remove(id);
		putIds(v, V_ABILITIES, locked);
		cleanupVictim(victim, v);
		applyStandModifiers(thief, victimThirds(h), heldThirds(h));
		dropIfEmpty(thief);
		onHeldChanged(thief);
		sync(victim);
		return StolenRef.parse(id);
	}

	public static void onDeath(LivingEntity dead) {
		CompoundTag d = dataOrNull(dead);
		if (d == null) {
			return;
		}
		if (d.hasUUID(V_THIEF) && !ids(d, V_ABILITIES).isEmpty()) {
			LivingEntity thief = findEntity(d.getUUID(V_THIEF));
			if (thief != null) {
				clearHeld(thief);
				if (thief instanceof ServerPlayer player) {
					player.sendSystemMessage(Component.translatable("jojo_ripples.boy_ii_man.rps.owner_died"));
				}
			}
		}
		if (!ids(d, H_ABILITIES).isEmpty() && d.hasUUID(H_VICTIM)) {
			LivingEntity victim = findEntity(d.getUUID(H_VICTIM));
			if (victim != null) {
				clearVictim(victim);
			}
		}
		dead.getPersistentData().remove(TAG);
		applyStandModifiers(dead, 0, 0);
		onHeldChanged(dead);
		sync(dead);
	}

	private static void clearVictim(LivingEntity victim) {
		CompoundTag d = dataOrNull(victim);
		if (d != null) {
			d.remove(V_ABILITIES);
			d.remove(V_THIEF);
			d.remove(V_TEMP);
			d.remove(V_SPARED);
			applyStandModifiers(victim, 0, heldThirds(d));
			dropIfEmpty(victim);
			sync(victim);
		}
	}

	private static void clearHeld(LivingEntity thief) {
		CompoundTag d = dataOrNull(thief);
		if (d != null) {
			d.remove(H_ABILITIES);
			d.remove(H_VICTIM);
			applyStandModifiers(thief, victimThirds(d), 0);
			dropIfEmpty(thief);
			onHeldChanged(thief);
		}
	}

	private static void onHeldChanged(LivingEntity thief) {
		StandPower power = StandPower.get(thief);
		if (power != null && power.getPowerType() == ModStands.BOY_II_MAN.get()) {
			power.refreshMoveset();
		}
		sync(thief);
	}

	private static void tick(LivingEntity entity) {
		CompoundTag root = entity.getPersistentData();
		if (!root.contains(TAG, Tag.TAG_COMPOUND)) {
			return;
		}
		if (entity.tickCount % VALIDATE_PERIOD_TICKS == 0) {
			validate(entity);
		}
		CompoundTag d = dataOrNull(entity);
		if (d == null) {
			return;
		}
		int held = heldThirds(d);
		boolean spared = !ids(d, V_ABILITIES).isEmpty() && SaintCorpseHolders.isStandUserWithAll(entity);
		if (spared != d.getBoolean(V_SPARED)) {
			if (spared) {
				d.putBoolean(V_SPARED, true);
			}
			else {
				d.remove(V_SPARED);
			}
			sync(entity);
		}
		applyStandModifiers(entity, victimThirds(d), held);
		if (held > 0) {
			int level = Math.max(1, (int) Math.round(held * STOLEN_POWER_MULTIPLIER));
			NativeGifts.lend(entity, STOLEN_STRENGTH, NativeGift.STRENGTH, level, 40);
		}
		dropIfEmpty(entity);
	}

	// each side's record must still point at the other, if the other is there to ask
	private static void validate(LivingEntity entity) {
		CompoundTag d = dataOrNull(entity);
		if (d != null && !ids(d, V_ABILITIES).isEmpty() && d.hasUUID(V_THIEF)) {
			LivingEntity thief = findEntity(d.getUUID(V_THIEF));
			if (thief != null && !(hasUuid(dataOrNull(thief), H_VICTIM, entity.getUUID()) && heldCount(thief) > 0)) {
				clearVictim(entity);
			}
		}
		d = dataOrNull(entity);
		if (d != null && !ids(d, H_ABILITIES).isEmpty() && d.hasUUID(H_VICTIM)) {
			LivingEntity victim = findEntity(d.getUUID(H_VICTIM));
			CompoundTag v = victim != null ? dataOrNull(victim) : null;
			if (victim != null && !(hasUuid(v, V_THIEF, entity.getUUID()) && !ids(v, V_ABILITIES).isEmpty())) {
				clearHeld(entity);
			}
		}
	}

	private static void applyStandModifiers(LivingEntity owner, int victimThirds, int heldThirds) {
		StandPower power = StandPower.get(owner);
		StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
		if (stand == null) {
			return;
		}
		if (victimThirds > 0 && SaintCorpseHolders.isStandUserWithAll(owner)) {
			victimThirds = 0;
		}
		double down = -Math.min(victimThirds / 3.0, 0.95);
		double up = heldThirds / 3.0 * STOLEN_POWER_MULTIPLIER;
		for (Holder<Attribute> attribute : STAND_STATS) {
			AttributeInstance instance = stand.getAttribute(attribute);
			if (instance != null) {
				instance.removeModifier(VICTIM_MOD);
				instance.removeModifier(HELD_MOD);
				if (victimThirds > 0) {
					instance.addTransientModifier(new AttributeModifier(VICTIM_MOD, down, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				}
				if (heldThirds > 0) {
					instance.addTransientModifier(new AttributeModifier(HELD_MOD, up, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				}
			}
		}
	}


	@Nullable
	public static LivingEntity findEntity(UUID id) {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null) {
			return null;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(id);
			if (entity instanceof LivingEntity living && living.isAlive()) {
				return living;
			}
		}
		return null;
	}

	/** Tells a player what he holds and has lost, and those who see him what he holds. */
	public static void sync(LivingEntity entity) {
		if (entity.level().isClientSide()) {
			return;
		}
		List<String> held = ids(dataOrNull(entity), H_ABILITIES);
		if (entity instanceof ServerPlayer player) {
			PacketDistributor.sendToPlayer(player, new BoyIIManTheftSyncPacket(player.getId(), held, lockedIds(player)));
		}
		PacketDistributor.sendToPlayersTrackingEntity(entity, new BoyIIManTheftSyncPacket(entity.getId(), held, List.of()));
	}

	static void onClientSync(LivingEntity entity, List<String> held, List<String> locked, boolean own) {
		if (held.isEmpty()) {
			CLIENT_HELD.remove(entity.getUUID());
		}
		else {
			CLIENT_HELD.put(entity.getUUID(), List.copyOf(held));
		}
		if (own) {
			clientLocked = List.copyOf(locked);
		}
		StandPower power = StandPower.get(entity);
		if (power != null && power.getPowerType() == ModStands.BOY_II_MAN.get()) {
			power.refreshMoveset();
		}
	}

	@Nullable
	static ConditionCheck refuseStolen(Ability ability, Power<?> context, LivingEntity user) {
		ResourceLocation standId = ability.abilityId.powerTypeId();
		if (ability.abilityId.powerClass() != PowerClass.STAND || standId == null || ability.getBorrowedFromStand() != null) {
			return null;
		}
		List<String> locked = lockedIds(user);
		return !locked.isEmpty() && locked.contains(new StolenRef(standId, ability.name()).toString()) ? STOLEN : null;
	}


	@SubscribeEvent
	public static void onCommonSetup(FMLCommonSetupEvent event) {
		AbilityRefusals.register(JojoMod.resLoc("boy_ii_man_theft"), BoyIIManTheft::refuseStolen);
		PlayerDataCarryOver.register(TAG);
	}

	@SubscribeEvent
	public static void onEntityTick(EntityTickEvent.Post event) {
		if (event.getEntity() instanceof LivingEntity living && !living.level().isClientSide() && living.tickCount % 5 == 0) {
			tick(living);
		}
	}

	// once every rescue has had its turn
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeath(LivingDeathEvent event) {
		if (!event.getEntity().level().isClientSide()) {
			onDeath(event.getEntity());
		}
	}

	@SubscribeEvent
	public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			onHeldChanged(player);
		}
	}

	@SubscribeEvent
	public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			// a match that ended while they were in no level could not give its thirds back
			if (!BoyIIManMatches.isPlaying(player.getUUID())) {
				clearVictimTemp(player);
			}
			onHeldChanged(player);
		}
	}

	@SubscribeEvent
	public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			sync(player);
		}
	}

	@SubscribeEvent
	public static void onStartTracking(PlayerEvent.StartTracking event) {
		if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer tracker) {
			PacketDistributor.sendToPlayer(tracker, new BoyIIManTheftSyncPacket(target.getId(),
					ids(dataOrNull(target), H_ABILITIES), tracker == target ? lockedIds(target) : List.of()));
		}
	}
}
