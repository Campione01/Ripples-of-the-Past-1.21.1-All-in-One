package rotp.core.powersystem.ability;

import javax.annotation.Nullable;

import rotp.core.core.JojoRegistries;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerType;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public record AbilityId(PowerClass<?> powerClass, ResourceLocation powerTypeId, String nameInMoveset) {
	private static final int MAX_ABILITY_NAME_LENGTH = 256;

	/** The exact moveset identity of an owned ability. */
	public static final StreamCodec<FriendlyByteBuf, AbilityId> STREAM_CODEC = StreamCodec.ofMember(
			AbilityId::write, AbilityId::read);

	private void write(FriendlyByteBuf buf) {
		PowerClass.NETWORK_CODEC.encode(buf, powerClass);
		buf.writeResourceLocation(powerTypeId);
		buf.writeUtf(nameInMoveset, MAX_ABILITY_NAME_LENGTH);
	}

	private static AbilityId read(FriendlyByteBuf buf) {
		PowerClass<?> powerClass = PowerClass.NETWORK_CODEC.decode(buf);
		if (powerClass == null) {
			throw new DecoderException("Unknown ability power class");
		}
		return new AbilityId(powerClass, buf.readResourceLocation(), buf.readUtf(MAX_ABILITY_NAME_LENGTH));
	}
	
	/**
	 * The user's power that an ability of this id belongs to ({@link PowerClass#of}). Null when the user has none of its class
	 * or the id names no class. Both sides.
	 */
	@Nullable
	public Power<?> userPower(@Nullable LivingEntity user) {
		return powerClass != null ? powerClass.of(user, powerTypeId) : null;
	}

	static <A extends Ability> A makeDefaultAbilityInstance(AbilityType<A> abilityType) {
		return abilityType.createInstance(new AbilityId(null, null, abilityType.registryKey.toString()));
	}


	public static class AbilityInputNetwork {
		private final int userId;
		private final SyncStrategy syncStrategy;
		private final PowerClass<?> powerClass;
		private final ResourceLocation powerTypeId;
		private final String abilityName;

		AbilityInputNetwork(SyncStrategy syncStrategy, int userId, PowerClass<?> powerClass, ResourceLocation powerTypeId, String abilityName) {
			this.userId = userId;
			this.syncStrategy = syncStrategy;
			this.powerClass = powerClass;
			this.powerTypeId = powerTypeId;
			this.abilityName = abilityName;
		}


		public static void encodeInput(FriendlyByteBuf buffer, LivingEntity user, @Nullable Ability ability) {
			ResourceLocation borrowedFrom = ability != null ? ability.getBorrowedFromStand() : null;
			if (borrowedFrom != null && ability.abilityId.powerClass() != null) {
				buffer.writeEnum(SyncStrategy.BORROWED);
				buffer.writeInt(user != null ? user.getId() : -1);
				PowerClass.NETWORK_CODEC.encode(buffer, ability.abilityId.powerClass());
				buffer.writeResourceLocation(borrowedFrom);
				buffer.writeUtf(ability.abilityId.nameInMoveset(), MAX_ABILITY_NAME_LENGTH);
				return;
			}
			encodeInput(buffer, user, ability != null ? ability.abilityId : null);
		}

		public static void encodeInput(FriendlyByteBuf buffer, LivingEntity user, @Nullable AbilityId abilityId) {
			if (abilityId == null) {
				buffer.writeEnum(SyncStrategy.NULL_ABILITY);
				return;
			}
			
			SyncStrategy strategy;
			if (abilityId.powerTypeId == null) {
				strategy = SyncStrategy.DEFAULT_ABILITY_TYPE_INSTANCE;
			}
			else if (user == null) {
				strategy = SyncStrategy.FROM_POWER_TYPE_MOVESET;
			}
			else {
				strategy = SyncStrategy.FROM_PLAYER_MOVESET;
			}
			buffer.writeEnum(strategy);
			
			switch (strategy) {
				case FROM_PLAYER_MOVESET -> {
					buffer.writeInt(user.getId());
					PowerClass.NETWORK_CODEC.encode(buffer, abilityId.powerClass());
					buffer.writeResourceLocation(abilityId.powerTypeId());
					buffer.writeUtf(abilityId.nameInMoveset(), MAX_ABILITY_NAME_LENGTH);
				}
				case FROM_POWER_TYPE_MOVESET -> {
					PowerClass.NETWORK_CODEC.encode(buffer, abilityId.powerClass());
					buffer.writeResourceLocation(abilityId.powerTypeId());
					buffer.writeUtf(abilityId.nameInMoveset(), MAX_ABILITY_NAME_LENGTH);
				}
				case DEFAULT_ABILITY_TYPE_INSTANCE -> {
					buffer.writeUtf(abilityId.nameInMoveset(), MAX_ABILITY_NAME_LENGTH);
				}
				default -> {}
			}
		}


		/**
		 * What the ability adds to a press, null for none. Asked as the packet is made, on that thread and once: the
		 * connection encodes a packet twice, the first time to measure it, and does so on the network's thread.
		 */
		@Nullable
		public static byte[] extraInput(@Nullable Ability ability, LivingEntity user, boolean isClientPlayer) {
			if (ability == null) {
				return null;
			}
			FriendlyByteBuf extra = new FriendlyByteBuf(
					Unpooled.buffer(256, NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES));
			try {
				ability.writeExtraInput(extra, user, isClientPlayer);
				byte[] bytes = new byte[NetworkPayloadValidation.requireOutboundByteLength(
						extra.readableBytes(), NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES, "ability extra input")];
				extra.readBytes(bytes);
				return bytes;
			}
			finally {
				extra.release();
			}
		}


		public static AbilityInputNetwork decodeInput(FriendlyByteBuf buffer) {
			SyncStrategy strategy = buffer.readEnum(SyncStrategy.class);
			return switch (strategy) {
				case NULL_ABILITY -> new AbilityInputNetwork(SyncStrategy.NULL_ABILITY, 0, null, null, null);
				case FROM_PLAYER_MOVESET -> {
					int userId = buffer.readInt();
					PowerClass<?> powerClass = PowerClass.NETWORK_CODEC.decode(buffer);
					ResourceLocation powerTypeId = buffer.readResourceLocation();
					String abilityName = buffer.readUtf(MAX_ABILITY_NAME_LENGTH);

					yield new AbilityInputNetwork(SyncStrategy.FROM_PLAYER_MOVESET, userId, powerClass, powerTypeId, abilityName);
				}
				case FROM_POWER_TYPE_MOVESET -> {
					PowerClass<?> powerClass = PowerClass.NETWORK_CODEC.decode(buffer);
					ResourceLocation powerTypeId = buffer.readResourceLocation();
					String abilityName = buffer.readUtf(MAX_ABILITY_NAME_LENGTH);

					yield new AbilityInputNetwork(SyncStrategy.FROM_POWER_TYPE_MOVESET, 0, powerClass, powerTypeId, abilityName);
				}
				case DEFAULT_ABILITY_TYPE_INSTANCE -> {
					String abilityName = buffer.readUtf(MAX_ABILITY_NAME_LENGTH);

					yield new AbilityInputNetwork(SyncStrategy.DEFAULT_ABILITY_TYPE_INSTANCE, 0, null, null, abilityName);
				}
				case BORROWED -> {
					int userId = buffer.readInt();
					PowerClass<?> powerClass = PowerClass.NETWORK_CODEC.decode(buffer);
					ResourceLocation ownStandId = buffer.readResourceLocation();
					String abilityName = buffer.readUtf(MAX_ABILITY_NAME_LENGTH);

					yield new AbilityInputNetwork(SyncStrategy.BORROWED, userId, powerClass, ownStandId, abilityName);
				}
			};
		}
		
		public Ability getAbility(LivingEntity powerUser, @Nullable Level inCaseUserIsNotResolved) {
			Ability ability;
			return switch (syncStrategy) {
				case NULL_ABILITY -> null;
				case FROM_PLAYER_MOVESET -> {
					if (powerUser == null) {
						Entity entity = inCaseUserIsNotResolved.getEntity(userId);
						if (entity instanceof LivingEntity living) powerUser = living;
					}

					if (powerUser == null) throw new IllegalStateException("Failed to sync ability " + abilityName + " (needs user entity)");
					Power<?> userPower = powerClass.of(powerUser, powerTypeId);
					if (userPower == null) throw new IllegalStateException("Failed to sync ability " + abilityName + " (user data not attached)");
					
					ability = userPower.getAbility(abilityName);
					// the power may have gone meanwhile, and another held one have a move of the same name
					if (ability != null && powerClass == PowerClass.PLAYER_POWER
							&& !powerTypeId.equals(ability.getAbilityId().powerTypeId())) {
						ability = null;
					}
					if (ability == null) {
						if (userPower.hasPower()) throw new IllegalStateException("Failed to sync ability " + abilityName + " (ability not found in the moveset " + userPower.getPowerType().getId() + " of " + powerUser.getName().getString() + ")");
						else throw new IllegalStateException("Failed to sync ability " + abilityName + " (" + powerUser.getName().getString() + " has no moveset of " + userPower.getClass() + " class)");
					}
					
					yield ability;
				}
				case FROM_POWER_TYPE_MOVESET -> {
					PowerType powerType = powerClass.getPowerType(powerTypeId);
					if (powerType == null) throw new IllegalStateException("Failed to sync ability " + abilityName + " (moveset " + powerTypeId + " not found)");
					
					Moveset moveset = powerType.getBaseMoveset();
					ability = moveset.getAbility(abilityName);
					if (ability == null) throw new IllegalStateException("Failed to sync ability " + abilityName + " (ability not found in the moveset " + powerTypeId + ")");
					
					yield ability;
				}
				case DEFAULT_ABILITY_TYPE_INSTANCE -> {
					ResourceLocation abilityTypeId = ResourceLocation.parse(abilityName);
					AbilityType<?> abilityType = JojoRegistries.ABILITY_TYPES_REG.get(abilityTypeId);
					
					yield abilityType != null ? abilityType._defaultAbilityInstance : null;
				}
				case BORROWED -> {
					if (powerUser == null && userId >= 0 && inCaseUserIsNotResolved != null
							&& inCaseUserIsNotResolved.getEntity(userId) instanceof LivingEntity living) {
						powerUser = living;
					}
					Power<?> userPower = powerUser != null ? powerClass.get(powerUser) : null;
					ability = userPower != null && userPower.hasPower() ? userPower.getMoveset().getAbility(abilityName) : null;
					if (ability != null) {
						yield ability;
					}
					// a client that does not know the holder's moveset takes the ability's own Stand's
					PowerType ownStand = powerClass.getPowerType(powerTypeId);
					ability = ownStand != null ? ownStand.getBaseMoveset().getAbility(abilityName) : null;
					if (ability == null) throw new IllegalStateException("Failed to sync borrowed ability " + abilityName + " of " + powerTypeId);
					yield ability;
				}
			};
		}

		enum SyncStrategy {
			NULL_ABILITY,
			DEFAULT_ABILITY_TYPE_INSTANCE,
			FROM_POWER_TYPE_MOVESET,
			FROM_PLAYER_MOVESET,
			BORROWED;
		}
	}
	
}
