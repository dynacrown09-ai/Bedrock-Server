package com.dynacrown.pocketphone.phone;

import java.util.Base64;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * The sound of a call. The phone listens to the microphone itself and plays the other side
 * through the speaker itself: no voice mod is needed, on either computer or on the server.
 *
 * <p>Sound is {@link #RATE} samples a second, one channel. It travels in packets of
 * {@link #FRAME} samples (40 ms), each sample squeezed into four bits (IMA ADPCM), so a second
 * of talk is about 8 kB. A packet stands alone: it starts with the state the squeezing begins
 * from, and a lost one costs 40 ms of sound and nothing more. While nobody speaks, nothing is
 * sent at all.
 *
 * <p>Muting is kept here, at the microphone: a muted phone reads the microphone only to throw
 * the sound away. The server drops sound from a muted phone as well.
 */
public final class Voice {
	public static final int RATE = Protocol.VOICE_RATE, FRAME = Protocol.VOICE_FRAME;
	/** Bytes of one packet before base64: where the squeezing starts (3), then half a byte a sample. */
	public static final int PACKET_BYTES = 3 + FRAME / 2;
	/** How loud a frame must be (root mean square, of 32768) to count as somebody speaking. */
	private static final int OPEN_AT = 260;
	/** Frames sent on after the last loud one, so that the ends of words are not cut. */
	private static final int HANG = 12;
	/** Sound from the microphone that may wait: more than this and the oldest is thrown away, so talk never falls behind. */
	private static final int BACKLOG = FRAME * 4;

	private static final int[] STEPS = {
		7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143,
		157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411,
		1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493,
		10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767};
	private static final int[] MOVES = {-1, -1, -1, -1, 2, 4, 6, 8};

	private final Host host;
	private boolean on, mic;
	private final short[] heard = new short[BACKLOG + FRAME];
	private int have;
	private final short[] before = new short[FRAME];
	private boolean beforeSet;
	private final int[] state = new int[2];
	private int open;
	private long sent, n;
	private float myLevel, peerLevel;
	private long played;

	Voice(Host host) {
		this.host = host;
	}

	/** A call has begun: the microphone is switched on. */
	void start() {
		stop();
		on = true;
		mic = host.mic(true);
	}

	/** The call is over: the microphone is switched off at once. */
	void stop() {
		if (on) host.mic(false);
		on = false;
		mic = false;
		have = 0;
		open = 0;
		beforeSet = false;
		state[0] = 0;
		state[1] = 0;
		myLevel = 0;
		peerLevel = 0;
	}

	/** True while a call is on and this computer has a microphone the phone may use. */
	public boolean hasMic() {
		return mic;
	}

	/** How loud we are, 0 to 1; 0 while muted. */
	public float myLevel() {
		return myLevel;
	}

	/** How loud the other side is, 0 to 1. */
	public float peerLevel() {
		return peerLevel;
	}

	/** Packets of sound sent, and samples played, since the phone started. For tests and the curious. */
	public long sent() {
		return sent;
	}

	public long played() {
		return played;
	}

	/** Once a tick while a call is on. */
	void tick(boolean muted) {
		if (!on) return;
		myLevel *= 0.7f;
		peerLevel *= 0.8f;
		// The microphone may have appeared since (a headset plugged in, a permission given).
		if (!mic) mic = host.mic(true);
		while (true) {
			int got = host.micRead(heard, have, heard.length - have);
			if (got <= 0) break;
			have += got;
			if (have > BACKLOG) {
				int drop = have - BACKLOG;
				System.arraycopy(heard, drop, heard, 0, BACKLOG);
				have = BACKLOG;
			}
			if (got < FRAME) break;
		}
		if (muted) {
			// Read, and thrown away.
			have = 0;
			open = 0;
			beforeSet = false;
			myLevel = 0;
			return;
		}
		int at = 0;
		for (; have - at >= FRAME; at += FRAME) frame(at);
		if (at > 0) {
			System.arraycopy(heard, at, heard, 0, have - at);
			have -= at;
		}
	}

	private void frame(int at) {
		long sum = 0;
		for (int i = 0; i < FRAME; i++) sum += (long) heard[at + i] * heard[at + i];
		double loud = Math.sqrt(sum / (double) FRAME);
		myLevel = Math.max(myLevel, level(loud));
		boolean wasOpen = open > 0;
		if (loud >= OPEN_AT) open = HANG;
		else if (open > 0) open--;
		if (open > 0) {
			// The frame before the first loud one carries the start of the word.
			if (!wasOpen && beforeSet) send(before, 0);
			send(heard, at);
		}
		System.arraycopy(heard, at, before, 0, FRAME);
		beforeSet = true;
	}

	private void send(short[] pcm, int at) {
		byte[] packet = encode(pcm, at, state);
		host.send(Json.write(Json.map("t", Protocol.CALL_VOICE, "d", Base64.getEncoder().encodeToString(packet), "n", ++n)));
		sent++;
	}

	/** A packet of sound from the other side. */
	void got(Map<String, Object> p) {
		if (!on) return;
		String d = Json.str(p.get("d"), "");
		if (d.isEmpty() || d.length() > Protocol.VOICE_CHARS) return;
		short[] pcm;
		try {
			pcm = decode(Base64.getDecoder().decode(d));
		} catch (IllegalArgumentException e) {
			return;
		}
		if (pcm == null) return;
		long sum = 0;
		for (short s : pcm) sum += (long) s * s;
		peerLevel = Math.max(peerLevel, level(Math.sqrt(sum / (double) pcm.length)));
		played += pcm.length;
		host.speaker(pcm, pcm.length);
	}

	/** Loudness as the eye expects it: quiet talk already shows, shouting fills the bar. */
	private static float level(double rms) {
		if (rms < 60) return 0;
		return (float) Math.max(0, Math.min(1, Math.log10(rms / 60) / 2.2));
	}

	/**
	 * One packet from {@link #FRAME} samples starting at {@code at}. {@code state} is where the
	 * squeezing stands (last value, step), carried from packet to packet so the sound runs on smoothly.
	 */
	public static byte[] encode(short[] pcm, int at, int[] state) {
		byte[] out = new byte[PACKET_BYTES];
		int value = state[0], index = state[1];
		out[0] = (byte) (value >> 8);
		out[1] = (byte) value;
		out[2] = (byte) index;
		for (int i = 0; i < FRAME; i++) {
			int step = STEPS[index];
			int diff = pcm[at + i] - value;
			int code = 0;
			if (diff < 0) {
				code = 8;
				diff = -diff;
			}
			int moved = step >> 3;
			if (diff >= step) {
				code |= 4;
				diff -= step;
				moved += step;
			}
			if (diff >= step >> 1) {
				code |= 2;
				diff -= step >> 1;
				moved += step >> 1;
			}
			if (diff >= step >> 2) {
				code |= 1;
				moved += step >> 2;
			}
			value = Math.max(-32768, Math.min(32767, (code & 8) != 0 ? value - moved : value + moved));
			index = Math.max(0, Math.min(STEPS.length - 1, index + MOVES[code & 7]));
			out[3 + i / 2] |= (byte) ((i & 1) == 0 ? code << 4 : code);
		}
		state[0] = value;
		state[1] = index;
		return out;
	}

	/** The samples of one packet, or null when it is not one. */
	public static short[] decode(byte[] in) {
		if (in == null || in.length != PACKET_BYTES) return null;
		int value = (short) ((in[0] & 255) << 8 | in[1] & 255), index = in[2] & 255;
		if (index >= STEPS.length) return null;
		short[] out = new short[FRAME];
		for (int i = 0; i < FRAME; i++) {
			int code = (i & 1) == 0 ? in[3 + i / 2] >> 4 & 15 : in[3 + i / 2] & 15;
			int step = STEPS[index];
			int moved = step >> 3;
			if ((code & 4) != 0) moved += step;
			if ((code & 2) != 0) moved += step >> 1;
			if ((code & 1) != 0) moved += step >> 2;
			value = Math.max(-32768, Math.min(32767, (code & 8) != 0 ? value - moved : value + moved));
			index = Math.max(0, Math.min(STEPS.length - 1, index + MOVES[code & 7]));
			out[i] = (short) value;
		}
		return out;
	}
}
