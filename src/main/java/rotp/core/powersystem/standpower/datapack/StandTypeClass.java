package rotp.core.powersystem.standpower.datapack;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.type.StandType;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

public class StandTypeClass<T extends StandType> {
	protected final Class<T> standTypeJavaClass;
	protected final String alias;
	protected final StandTypeFactory<T> constructor;

	@ApiStatus.Internal
	protected StandTypeClass(Class<T> standTypeJavaClass, String alias, StandTypeFactory<T> constructor) {
		this.standTypeJavaClass = standTypeJavaClass;
		this.alias = alias;
		this.constructor = constructor;
	}
	
	public static <T extends StandType> StandTypeClass<T> registerStandClass(Class<T> standTypeJavaClass, String alias, StandTypeFactory<T> constructor) {
		StandTypeClass<T> standClass = new StandTypeClass<>(standTypeJavaClass, alias, constructor);
		BY_NAME.put(alias, standClass);
		BY_CLASS.put(standTypeJavaClass, standClass);
		return standClass;
	}
	
	protected static final Map<String, StandTypeClass<?>> BY_NAME = new HashMap<>();
	protected static final Map<Class<?>, StandTypeClass<?>> BY_CLASS = new HashMap<>();
	
	protected static final StandTypeClass<StandType> DEFAULT_CLASS = registerStandClass(StandType.class, "", StandType::new);
	
	public static void addClassToJson(JsonObject json, Class<? extends StandType> standTypeJavaClass) {
		if (standTypeJavaClass != StandType.class) {
			try {
				json.addProperty("standClassUnconfigurable", byClass(standTypeJavaClass).alias);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException(standTypeJavaClass.getName() + " cannot be made from a data pack", e);
			}
		}
	}
	
	@ApiStatus.Internal
	static String getStandClassAlias(JsonObject json) {
		JsonElement jsonElement = json.get("standClassUnconfigurable");
		return jsonElement != null ? jsonElement.getAsString() : null;
	}

	/** Throws when there is no such class, it is no Stand's, or it has no public constructor a data pack can fill. */
	@ApiStatus.Internal
	static StandTypeClass<?> byName(String name) throws ReflectiveOperationException {
		if (name == null) {
			return DEFAULT_CLASS;
		}
		StandTypeClass<?> standClass = BY_NAME.get(name);
		if (standClass == null) {
			standClass = registerFromConstructor(Class.forName(name).asSubclass(StandType.class), name);
		}
		return standClass;
	}

	/** Throws when the class has no public constructor a data pack can fill. */
	@ApiStatus.Internal
	static StandTypeClass<?> byClass(Class<? extends StandType> standTypeClass) throws ReflectiveOperationException {
		if (standTypeClass == null || standTypeClass == StandType.class) {
			return DEFAULT_CLASS;
		}
		StandTypeClass<?> standClass = BY_CLASS.get(standTypeClass);
		if (standClass == null) {
			standClass = registerFromConstructor(standTypeClass, standTypeClass.getName());
		}
		return standClass;
	}

	private static <T extends StandType> StandTypeClass<T> registerFromConstructor(Class<T> standTypeClass, String alias)
			throws ReflectiveOperationException {
		return registerStandClass(standTypeClass, alias, findConstructor(standTypeClass));
	}

	private static <T extends StandType> StandTypeFactory<T> findConstructor(Class<T> standTypeClass) throws NoSuchMethodException {
		try {
			return new StandTypeFactory.FromConstructor<>(
					standTypeClass.getConstructor(StandStats.class, MovesetBuilder.class, ResourceLocation.class));
		}
		catch (NoSuchMethodException withoutEntity) {
			// Most add-ons' types ask for the entity's type here as well; the config names the right one.
			var withEntity = new StandTypeFactory.FromConstructor<>(standTypeClass.getConstructor(
					StandStats.class, MovesetBuilder.class, EntityType.class, ResourceLocation.class));
			return (stats, moveset, id) -> withEntity.make(stats, moveset, ModEntityTypes.HUMANOID_STAND.get(), id);
		}
	}
	
	public T createStand(StandStats stats, MovesetBuilder moveset, ResourceLocation id) {
		return constructor.create(stats, moveset, id);
	}
	
	@FunctionalInterface
	public static interface StandTypeFactory<T extends StandType> {
		T create(StandStats stats, MovesetBuilder moveset, ResourceLocation id);
		
		@ApiStatus.Internal
		public static class FromConstructor<T extends StandType> implements StandTypeFactory<T> {
			public final Constructor<T> c;

			public FromConstructor(Constructor<T> c) {
				this.c = c;
			}
			
			@Override
			public T create(StandStats stats, MovesetBuilder moveset, ResourceLocation id) {
				return make(stats, moveset, id);
			}

			private T make(Object... arguments) {
				try {
					return c.newInstance(arguments);
				} catch (InstantiationException | IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
					JojoMod.getLogger().error("Invalid " + c.getDeclaringClass().getName() + " constructor", e);
					throw new RuntimeException(e);
				}
			}
		}
	}

}
