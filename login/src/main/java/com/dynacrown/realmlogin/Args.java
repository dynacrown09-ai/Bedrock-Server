package com.dynacrown.realmlogin;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

/**
 * The words after a command. Up to Minecraft 26.1 a command takes its text with Brigadier's own
 * StringArgumentType; from 26.4 the game refuses that one ("Invalid argument type") and wants its
 * own StringArgument, which older versions do not have. So the newer one is looked up by name, and
 * the older one is used where it is missing: one jar's source for every version.
 */
final class Args {
	private static final String NEWER = "net.minecraft.commands.arguments.StringArgument";

	private Args() {
	}

	/** Everything to the end of the line: a password may hold any sign but a space. */
	static ArgumentType<Object> rest() {
		Object found = newer("greedyString", "greedy", "greedyPhrase");
		return cast(found != null ? found : StringArgumentType.greedyString());
	}

	/** One word: a player's name. */
	static ArgumentType<Object> word() {
		Object found = newer("word");
		return cast(found != null ? found : StringArgumentType.word());
	}

	static String text(CommandContext<?> context, String name) {
		return String.valueOf(context.getArgument(name, Object.class));
	}

	@SuppressWarnings("unchecked")
	private static ArgumentType<Object> cast(Object type) {
		return (ArgumentType<Object>) type;
	}

	private static Object newer(String... names) {
		Class<?> type;
		try {
			type = Class.forName(NEWER);
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
		for (String name : names) {
			try {
				Method m = type.getMethod(name);
				if (Modifier.isStatic(m.getModifiers()) && ArgumentType.class.isAssignableFrom(m.getReturnType())) return m.invoke(null);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// The next name.
			}
		}
		// A name this mod does not know: anything of this class that makes an argument and sounds right.
		String want = names[0].toLowerCase(java.util.Locale.ROOT).startsWith("greedy") ? "greedy" : names[0].toLowerCase(java.util.Locale.ROOT);
		for (Method m : type.getMethods()) {
			try {
				if (Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0 && ArgumentType.class.isAssignableFrom(m.getReturnType())
					&& m.getName().toLowerCase(java.util.Locale.ROOT).contains(want)) return m.invoke(null);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// The next one.
			}
		}
		RealmLogin.LOGGER.warn("This version of the game has {} but nothing in it for \"{}\": the commands may be refused", NEWER, names[0]);
		return null;
	}
}
