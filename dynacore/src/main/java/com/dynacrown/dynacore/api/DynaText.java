package com.dynacrown.dynacore.api;

import java.nio.charset.StandardCharsets;

/**
 * One text as the game itself puts it into a packet: its length in bytes (as a "VarInt"), then
 * the text as UTF-8. A Fabric mod that sends {@code ByteBufCodecs.stringUtf8} sends exactly this.
 */
public final class DynaText {
	private DynaText() {
	}

	public static byte[] write(String text) {
		byte[] utf = text.getBytes(StandardCharsets.UTF_8);
		int n = utf.length, head = 1;
		while ((n >>>= 7) != 0) head++;
		byte[] out = new byte[head + utf.length];
		n = utf.length;
		int at = 0;
		while ((n & ~0x7F) != 0) {
			out[at++] = (byte) ((n & 0x7F) | 0x80);
			n >>>= 7;
		}
		out[at++] = (byte) n;
		System.arraycopy(utf, 0, out, at, utf.length);
		return out;
	}

	/** The text, or null when {@code data} is not one text and nothing else. */
	public static String read(byte[] data) {
		if (data == null) return null;
		int n = 0, at = 0, shift = 0;
		while (true) {
			if (at >= data.length || shift > 28) return null;
			byte b = data[at++];
			n |= (b & 0x7F) << shift;
			shift += 7;
			if ((b & 0x80) == 0) break;
		}
		if (n < 0 || n != data.length - at) return null;
		return new String(data, at, n, StandardCharsets.UTF_8);
	}
}
