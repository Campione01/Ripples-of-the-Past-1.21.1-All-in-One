package rotp.core.subsystems.history.copy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.util.mod.LogOnce;
import rotp.core.util.reflection.ReflectionUtil;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/**
 * The boss bars in the own fields of another mod's being, as they were before it read its data. Some bosses make a new bar
 * then, and the old one would stay on the screen of whoever was on it. Server thread.
 */
record BossBars(Entity being, Map<Field, BossEvent> before) {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final ClassValue<List<Field>> FIELDS = new ClassValue<>() {
		@Override
		protected List<Field> computeValue(Class<?> type) {
			List<Field> fields = ReflectionUtil.getFieldsIncludingSuperclasses(type, Entity.class);
			fields.removeIf(field -> !BossEvent.class.isAssignableFrom(field.getType()) || Modifier.isStatic(field.getModifiers()));
			fields.forEach(field -> field.setAccessible(true));
			return fields;
		}
	};

	static BossBars of(Entity being) {
		BossBars bars = new BossBars(being, new LinkedHashMap<>());
		if (EntityCopies.isOfOtherMod(EntityType.getKey(being.getType()))) {
			ForeignCode.get(() -> {
				for (Field field : FIELDS.get(being.getClass())) {
					if (field.get(being) instanceof BossEvent bar) {
						bars.before.put(field, bar);
					}
				}
				return null;
			}, bars.failed());
		}
		return bars;
	}

	/** Takes whoever is on a bar that has been replaced off it, and onto the one in its place if there is one. */
	void handOver() {
		before.forEach((field, old) -> ForeignCode.get(() -> {
			Object now = field.get(being);
			if (now != old) {
				// by name: a mod's own kind of bar need not be a ServerBossEvent. All three before the first call
				Method watching = old.getClass().getMethod("getPlayers");
				Method clear = old.getClass().getMethod("removeAllPlayers");
				Method add = (now != null ? now : old).getClass().getMethod("addPlayer", ServerPlayer.class);
				List<?> players = List.copyOf((Collection<?>) watching.invoke(old));
				// first, because both may have the same id
				ForeignCode.get(() -> clear.invoke(old), failed());
				if (now != null) {
					players.forEach(player -> ForeignCode.get(() -> add.invoke(now, player), failed()));
				}
			}
			return null;
		}, failed()));
	}

	private Consumer<Throwable> failed() {
		return failure -> LogOnce.warn(LOGGER, being.getType(), "World history: the boss bar of {} could not be handed on",
				EntityType.getKey(being.getType()), failure);
	}
}
