package rotp.core.modcompat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.fml.ModList;

/** Failure state and exact public member lookup for optional client render integrations. */
public final class RenderHook {

	public enum Kind {
		STATIC_METHOD, INSTANCE_METHOD, CONSTRUCTOR, STATIC_FIELD
	}

	public record Member(Kind kind, String owner, String name, String desc) {
		public MethodHandle resolve() throws ReflectiveOperationException {
			ClassLoader loader = RenderHook.class.getClassLoader();
			Class<?> type;
			try {
				type = Class.forName(owner.replace('/', '.'), false, loader);
			}
			catch (ClassNotFoundException | LinkageError | SecurityException failure) {
				throw new ReflectiveOperationException("class " + owner, failure);
			}
			try {
				var lookup = MethodHandles.publicLookup();
				MethodType signature = MethodType.fromMethodDescriptorString(
						kind == Kind.STATIC_FIELD ? "()" + desc : desc, loader);
				return switch (kind) {
					case STATIC_METHOD -> lookup.findStatic(type, name, signature);
					case INSTANCE_METHOD -> lookup.findVirtual(type, name, signature);
					case CONSTRUCTOR -> lookup.findConstructor(type, signature);
					case STATIC_FIELD -> lookup.findStaticGetter(type, name, signature.returnType());
				};
			}
			catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
				throw new ReflectiveOperationException("unavailable public member " + label(), failure);
			}
		}

		public String label() {
			return owner + "#" + name + desc;
		}
	}

	private static final Logger LOGGER = LogUtils.getLogger();
	private final String branch;
	private final Member target;
	private final AtomicBoolean unavailable = new AtomicBoolean();

	public RenderHook(String branch, Member target) {
		this.branch = branch;
		this.target = target;
	}

	public static boolean isLoaded(String modId) {
		ModList mods = ModList.get();
		return mods != null && mods.isLoaded(modId);
	}

	public boolean isUnavailable() {
		return unavailable.get();
	}

	public void fail(String detail) {
		if (unavailable.compareAndSet(false, true)) {
			warnUnavailable(branch, target.owner(), target.name(), target.desc(), detail);
		}
	}

	public void failCall(Member member, Throwable failure) {
		if (failure instanceof Error fatal && !(fatal instanceof LinkageError)) {
			throw fatal;
		}
		fail(member.label() + " call failed: " + failure.getClass().getSimpleName());
	}

	public static void warnUnavailable(String branch, String owner, String method, String desc, String detail) {
		LOGGER.warn("[jojo_ripples] hook unavailable: {} -> {}#{}{} ({})", branch, owner, method, desc, detail);
	}
}
