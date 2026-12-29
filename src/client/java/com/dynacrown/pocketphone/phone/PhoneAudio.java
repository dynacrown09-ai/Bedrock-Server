package com.dynacrown.pocketphone.phone;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

/**
 * The computer's own microphone and speaker, for calls: what a {@link Host} in the game hands
 * {@link Host#mic}, {@link Host#micRead} and {@link Host#speaker} to. It uses the sound that
 * comes with Java and nothing of the game, so it works the same on every Minecraft version.
 *
 * <p>Nothing here ever waits: the game calls from its own thread, 20 times a second. Sound the
 * speaker has no room for is dropped, and a computer without a microphone simply has none.
 */
public final class PhoneAudio {
	/** Tried in this order: the phone's own speed, then three times it, which every sound card has. */
	private static final int[] SPEEDS = {Voice.RATE, Voice.RATE * 3};
	/** Sound the speaker holds back before it starts, so that packets arriving a little unevenly still play without gaps. */
	private static final int CUSHION_MS = 80;

	private TargetDataLine in;
	private int inStep;
	private SourceDataLine out;
	private int outStep;
	private boolean outFailed;
	private byte[] bytes = new byte[0];
	private float volume = 1;

	private static AudioFormat format(int speed) {
		return new AudioFormat(speed, 16, 1, true, false);
	}

	/** Switches the microphone on or off. True when it is on. */
	public synchronized boolean mic(boolean on) {
		if (!on) {
			if (in != null) {
				in.stop();
				in.close();
				in = null;
			}
			// The speaker goes with the call.
			if (out != null) {
				out.stop();
				out.close();
				out = null;
			}
			outFailed = false;
			return false;
		}
		if (in != null) return true;
		for (int k = 0; k < SPEEDS.length; k++) {
			try {
				AudioFormat f = format(SPEEDS[k]);
				TargetDataLine line = (TargetDataLine) AudioSystem.getLine(new DataLine.Info(TargetDataLine.class, f));
				// Room for a fifth of a second.
				line.open(f, SPEEDS[k] / 5 * 2);
				line.start();
				in = line;
				inStep = k == 0 ? 1 : 3;
				return true;
			} catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
				// No microphone at this speed, or none at all, or not allowed.
			}
		}
		return false;
	}

	/** What the microphone heard since the last call: up to {@code max} samples into {@code buf} from {@code at}. */
	public synchronized int micRead(short[] buf, int at, int max) {
		if (in == null || max <= 0) return 0;
		int unit = 2 * inStep;
		int n = Math.min(in.available() / unit, max);
		if (n <= 0) return 0;
		if (bytes.length < n * unit) bytes = new byte[n * unit];
		int got = in.read(bytes, 0, n * unit) / unit;
		for (int i = 0; i < got; i++) {
			// At three times the speed, three samples make one.
			int sum = 0;
			for (int k = 0; k < inStep; k++) {
				int p = (i * inStep + k) * 2;
				sum += (short) (bytes[p] & 255 | bytes[p + 1] << 8);
			}
			buf[at + i] = (short) (sum / inStep);
		}
		return got;
	}

	/** How loud the other side plays, 0 to 1. */
	public synchronized void volume(float v) {
		volume = Math.max(0, Math.min(1, v));
	}

	/** Plays {@code n} samples after those given before. */
	public synchronized void speaker(short[] pcm, int n) {
		if (out == null) {
			if (outFailed) return;
			for (int k = 0; k < SPEEDS.length && out == null; k++) {
				try {
					AudioFormat f = format(SPEEDS[k]);
					SourceDataLine line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, f));
					// Room for half a second: more would only be talk heard late.
					line.open(f, SPEEDS[k]);
					line.start();
					out = line;
					outStep = k == 0 ? 1 : 3;
				} catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
					// No speaker at this speed.
				}
			}
			if (out == null) {
				outFailed = true;
				return;
			}
		}
		int unit = 2 * outStep;
		// Run dry (or not begun): a little silence first, as a cushion.
		if (out.available() >= out.getBufferSize()) {
			byte[] hush = new byte[Voice.RATE * CUSHION_MS / 1000 * unit];
			out.write(hush, 0, Math.min(hush.length, out.available() / unit * unit));
		}
		int fits = Math.min(n, out.available() / unit);
		if (fits <= 0) return;
		if (bytes.length < fits * unit) bytes = new byte[fits * unit];
		for (int i = 0; i < fits; i++) {
			int v = Math.round(pcm[i] * volume);
			for (int k = 0; k < outStep; k++) {
				int p = (i * outStep + k) * 2;
				bytes[p] = (byte) v;
				bytes[p + 1] = (byte) (v >> 8);
			}
		}
		out.write(bytes, 0, fits * unit);
	}
}
