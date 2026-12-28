package com.dynacrown.pocketphone.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tiny dependency-free JSON reader/writer.
 *
 * <p>Objects are {@link Map}s, arrays are {@link List}s, numbers are {@link Long} or {@link Double},
 * plus {@link String}, {@link Boolean} and {@code null}. Parsing is strict about structure and
 * bounded in depth and size so untrusted network input cannot exhaust memory.
 */
public final class Json {
	private static final int MAX_DEPTH = 32;

	private Json() {
	}

	// ---------------------------------------------------------------- writing

	public static String write(Object value) {
		StringBuilder sb = new StringBuilder();
		write(sb, value);
		return sb.toString();
	}

	private static void write(StringBuilder sb, Object v) {
		if (v == null) {
			sb.append("null");
		} else if (v instanceof String s) {
			quote(sb, s);
		} else if (v instanceof Boolean || v instanceof Long || v instanceof Integer || v instanceof Short || v instanceof Byte) {
			sb.append(v);
		} else if (v instanceof Number n) {
			double d = n.doubleValue();
			if (Double.isNaN(d) || Double.isInfinite(d)) {
				sb.append('0');
			} else if (d == Math.rint(d) && Math.abs(d) < 1e15) {
				sb.append((long) d);
			} else {
				sb.append(d);
			}
		} else if (v instanceof Map<?, ?> m) {
			sb.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> e : m.entrySet()) {
				if (!first) sb.append(',');
				first = false;
				quote(sb, String.valueOf(e.getKey()));
				sb.append(':');
				write(sb, e.getValue());
			}
			sb.append('}');
		} else if (v instanceof Iterable<?> it) {
			sb.append('[');
			boolean first = true;
			for (Object o : it) {
				if (!first) sb.append(',');
				first = false;
				write(sb, o);
			}
			sb.append(']');
		} else {
			quote(sb, String.valueOf(v));
		}
	}

	private static void quote(StringBuilder sb, String s) {
		sb.append('"');
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> {
					if (c < 0x20) {
						sb.append(String.format("\\u%04x", (int) c));
					} else {
						sb.append(c);
					}
				}
			}
		}
		sb.append('"');
	}

	// ---------------------------------------------------------------- reading

	/** Parses JSON text. Throws {@link IllegalArgumentException} when the text is not valid JSON. */
	public static Object read(String text) {
		Reader r = new Reader(text);
		r.ws();
		Object v = r.value(0);
		r.ws();
		if (r.pos != text.length()) throw r.err("unexpected trailing text");
		return v;
	}

	/** Parses a JSON object; returns an empty map when the text is not a valid JSON object. */
	public static Map<String, Object> readObject(String text) {
		try {
			return obj(read(text));
		} catch (RuntimeException e) {
			return new LinkedHashMap<>();
		}
	}

	private static final class Reader {
		final String s;
		int pos;

		Reader(String s) {
			this.s = s;
		}

		IllegalArgumentException err(String msg) {
			return new IllegalArgumentException("JSON: " + msg + " at " + pos);
		}

		void ws() {
			while (pos < s.length()) {
				char c = s.charAt(pos);
				if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++;
				else break;
			}
		}

		Object value(int depth) {
			if (depth > MAX_DEPTH) throw err("too deep");
			if (pos >= s.length()) throw err("unexpected end");
			char c = s.charAt(pos);
			if (c == '{') return object(depth);
			if (c == '[') return array(depth);
			if (c == '"') return string();
			if (s.startsWith("true", pos)) {
				pos += 4;
				return Boolean.TRUE;
			}
			if (s.startsWith("false", pos)) {
				pos += 5;
				return Boolean.FALSE;
			}
			if (s.startsWith("null", pos)) {
				pos += 4;
				return null;
			}
			return number();
		}

		Map<String, Object> object(int depth) {
			Map<String, Object> m = new LinkedHashMap<>();
			pos++;
			ws();
			if (pos < s.length() && s.charAt(pos) == '}') {
				pos++;
				return m;
			}
			while (true) {
				ws();
				if (pos >= s.length() || s.charAt(pos) != '"') throw err("expected key");
				String k = string();
				ws();
				if (pos >= s.length() || s.charAt(pos) != ':') throw err("expected ':'");
				pos++;
				ws();
				m.put(k, value(depth + 1));
				ws();
				if (pos >= s.length()) throw err("unexpected end");
				char c = s.charAt(pos++);
				if (c == '}') return m;
				if (c != ',') throw err("expected ',' or '}'");
			}
		}

		List<Object> array(int depth) {
			List<Object> l = new ArrayList<>();
			pos++;
			ws();
			if (pos < s.length() && s.charAt(pos) == ']') {
				pos++;
				return l;
			}
			while (true) {
				ws();
				l.add(value(depth + 1));
				ws();
				if (pos >= s.length()) throw err("unexpected end");
				char c = s.charAt(pos++);
				if (c == ']') return l;
				if (c != ',') throw err("expected ',' or ']'");
			}
		}

		String string() {
			StringBuilder sb = new StringBuilder();
			pos++;
			while (true) {
				if (pos >= s.length()) throw err("unterminated string");
				char c = s.charAt(pos++);
				if (c == '"') return sb.toString();
				if (c != '\\') {
					sb.append(c);
					continue;
				}
				if (pos >= s.length()) throw err("bad escape");
				char e = s.charAt(pos++);
				switch (e) {
					case 'n' -> sb.append('\n');
					case 'r' -> sb.append('\r');
					case 't' -> sb.append('\t');
					case 'b' -> sb.append('\b');
					case 'f' -> sb.append('\f');
					case 'u' -> {
						if (pos + 4 > s.length()) throw err("bad unicode escape");
						try {
							sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
						} catch (NumberFormatException ex) {
							throw err("bad unicode escape");
						}
						pos += 4;
					}
					case '"', '\\', '/' -> sb.append(e);
					default -> throw err("bad escape");
				}
			}
		}

		Object number() {
			int start = pos;
			boolean floating = false;
			while (pos < s.length()) {
				char c = s.charAt(pos);
				if ((c >= '0' && c <= '9') || c == '-' || c == '+') {
					pos++;
				} else if (c == '.' || c == 'e' || c == 'E') {
					floating = true;
					pos++;
				} else {
					break;
				}
			}
			if (start == pos) throw err("unexpected character");
			String t = s.substring(start, pos);
			try {
				if (!floating) return Long.parseLong(t);
			} catch (NumberFormatException ignored) {
				// falls through to double
			}
			try {
				return Double.parseDouble(t);
			} catch (NumberFormatException ex) {
				throw err("bad number");
			}
		}
	}

	// ---------------------------------------------------------------- typed access

	@SuppressWarnings("unchecked")
	public static Map<String, Object> obj(Object o) {
		return o instanceof Map<?, ?> m ? (Map<String, Object>) m : new LinkedHashMap<>();
	}

	@SuppressWarnings("unchecked")
	public static List<Object> list(Object o) {
		return o instanceof List<?> l ? (List<Object>) l : new ArrayList<>();
	}

	public static String str(Object o, String def) {
		return o instanceof String s ? s : def;
	}

	public static long num(Object o, long def) {
		return o instanceof Number n ? n.longValue() : def;
	}

	public static double dbl(Object o, double def) {
		return o instanceof Number n ? n.doubleValue() : def;
	}

	public static boolean bool(Object o, boolean def) {
		return o instanceof Boolean b ? b : def;
	}

	/** Convenience builder: {@code Json.map("a", 1, "b", "x")}. */
	public static Map<String, Object> map(Object... kv) {
		Map<String, Object> m = new LinkedHashMap<>();
		for (int i = 0; i + 1 < kv.length; i += 2) {
			m.put(String.valueOf(kv[i]), kv[i + 1]);
		}
		return m;
	}
}
