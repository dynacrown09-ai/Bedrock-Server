package com.dynacrown.pocketphone.phone;

/**
 * Plays the sound of a video along with its pictures. Whoever shows the video says, each time it
 * draws, where the video is; the sound for the next moment is handed to the speaker, never more
 * than a tenth of a second ahead, so a pause, a jump or the end of the video is heard at once.
 */
public final class ClipSound {
	/** How far ahead of the picture sound is handed on, in milliseconds. */
	private static final int AHEAD_MS = 120;
	private static final int PACKET_MS = Voice.FRAME * 1000 / Voice.RATE;

	private Clip clip;
	private int next = -1;
	private long played;
	private float level;

	/** Samples handed to the speaker since this was made. For tests and the curious. */
	public long played() {
		return played;
	}

	/** How loud the video is right now, 0 to 1. */
	public float level() {
		return level;
	}

	/**
	 * The video {@code clip} shows its moment {@code millis}; {@code playing} is false while it is
	 * paused, covered or silenced. A call has the speaker to itself.
	 */
	public void at(Phone phone, Clip clip, long millis, boolean playing) {
		if (clip == null || !clip.hasSound() || !playing || phone.calls.showing()) {
			next = -1;
			level = 0;
			return;
		}
		int now = (int) (millis / PACKET_MS);
		// Another video, the start again, or the picture stood still for a while: sound starts where the picture is.
		if (clip != this.clip || next < 0 || next < now - 1 || next > now + 2 + AHEAD_MS / PACKET_MS) next = now;
		this.clip = clip;
		int until = (int) ((millis + AHEAD_MS) / PACKET_MS);
		for (; next <= until && next < clip.sound.size(); next++) {
			short[] pcm = Voice.decode(clip.sound.get(next));
			if (pcm == null) pcm = new short[Voice.FRAME];
			phone.host.speaker(pcm, pcm.length);
			played += pcm.length;
			long sum = 0;
			for (short s : pcm) sum += (long) s * s;
			level = Math.max(level * 0.7f, (float) Math.min(1, Math.sqrt(sum / (double) pcm.length) / 6000));
		}
	}
}
