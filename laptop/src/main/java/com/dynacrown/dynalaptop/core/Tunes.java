package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The music of Dynafy: old tunes that belong to everybody, written note by note so that a note
 * block can play them. A note is a number from 0 (the F sharp below middle C) to 24, two octaves
 * up, as a note block has them; -1 is a rest.
 */
public final class Tunes {
	public record Tune(String name, String by, int tempo, int[] notes, int[] lengths) {
		/** How long it plays, in ticks of the server. */
		public int ticks() {
			int n = 0;
			for (int l : lengths) n += l * tempo;
			return n;
		}
	}

	public static final List<Tune> ALL = List.of(
			tune("Ode to Joy", "Beethoven", 4, "e4:2 e4:2 f4:2 g4:2 g4:2 f4:2 e4:2 d4:2 c4:2 c4:2 d4:2 e4:2 e4:3 d4:1 d4:4 e4:2 e4:2 f4:2 g4:2 g4:2 f4:2 e4:2 d4:2 c4:2 c4:2 d4:2 e4:2 d4:3 c4:1 c4:4"),
			tune("Twinkle, Twinkle", "a nursery tune", 5, "c4:2 c4:2 g4:2 g4:2 a4:2 a4:2 g4:4 f4:2 f4:2 e4:2 e4:2 d4:2 d4:2 c4:4 g4:2 g4:2 f4:2 f4:2 e4:2 e4:2 d4:4 g4:2 g4:2 f4:2 f4:2 e4:2 e4:2 d4:4 "
					+ "c4:2 c4:2 g4:2 g4:2 a4:2 a4:2 g4:4 f4:2 f4:2 e4:2 e4:2 d4:2 d4:2 c4:4"),
			tune("Brother John", "a round from France", 4, "c4:2 d4:2 e4:2 c4:2 c4:2 d4:2 e4:2 c4:2 e4:2 f4:2 g4:4 e4:2 f4:2 g4:4 g4:1 a4:1 g4:1 f4:1 e4:2 c4:2 g4:1 a4:1 g4:1 f4:1 e4:2 c4:2 c4:2 g3:2 c4:4 c4:2 g3:2 c4:4"),
			tune("The Peddlers", "a folk song from Russia", 3, "b4:2 f#4:1 g4:1 a4:2 g4:1 f#4:1 e4:2 e4:1 g4:1 b4:2 a4:1 g4:1 f#4:3 g4:1 a4:2 b4:2 g4:2 e4:2 e4:4 -:1 a4:2 c5:1 e5:2 d5:1 c5:1 b4:3 g4:1 b4:2 a4:1 g4:1 "
					+ "f#4:2 f#4:1 g4:1 a4:2 b4:2 g4:2 e4:2 e4:4"),
			tune("Greensleeves", "an old English song", 4, "a4:2 c5:4 d5:2 e5:3 f#5:1 e5:2 d5:4 b4:2 g4:3 a4:1 b4:2 c5:4 a4:2 a4:3 g#4:1 a4:2 b4:4 g#4:2 e4:4 a4:2 c5:4 d5:2 e5:3 f#5:1 e5:2 d5:4 b4:2 g4:3 a4:1 b4:2 "
					+ "c5:3 b4:1 a4:2 g#4:3 f#4:1 g#4:2 a4:6 a4:6"),
			tune("For Elise", "Beethoven", 3, "e5 d#5 e5 d#5 e5 b4 d5 c5 a4:2 -:1 c4 e4 a4 b4:2 -:1 e4 g#4 b4 c5:2 -:1 e4 e5 d#5 e5 d#5 e5 b4 d5 c5 a4:2 -:1 c4 e4 a4 b4:2 -:1 e4 c5 b4 a4:4"),
			tune("Jingle Bells", "J. Pierpont, 1857", 4, "e4:2 e4:2 e4:4 e4:2 e4:2 e4:4 e4:2 g4:2 c4:3 d4:1 e4:8 f4:2 f4:2 f4:3 f4:1 f4:2 e4:2 e4:2 e4:1 e4:1 e4:2 d4:2 d4:2 e4:2 d4:4 g4:4"));

	private Tunes() {
	}

	/** The number of a note written as a letter, perhaps a sharp, and its octave ("f#4"); -1 for a rest ("-"). */
	static int note(String name) {
		if (name.equals("-")) return -1;
		int letter = "c d ef g a b".indexOf(name.charAt(0));
		boolean sharp = name.charAt(1) == '#';
		int octave = name.charAt(name.length() - 1) - '0';
		int n = letter + (sharp ? 1 : 0) + (octave - 3) * 12 - 6;
		if (letter < 0 || n < 0 || n > 24) throw new IllegalArgumentException("A note block cannot play " + name);
		return n;
	}

	private static Tune tune(String name, String by, int tempo, String written) {
		List<int[]> all = new ArrayList<>();
		for (String token : written.trim().split("\\s+")) {
			int colon = token.indexOf(':');
			all.add(new int[] {note(colon < 0 ? token : token.substring(0, colon)), colon < 0 ? 1 : Integer.parseInt(token.substring(colon + 1))});
		}
		int[] notes = new int[all.size()], lengths = new int[all.size()];
		for (int i = 0; i < all.size(); i++) {
			notes[i] = all.get(i)[0];
			lengths[i] = all.get(i)[1];
		}
		return new Tune(name, by, tempo, notes, lengths);
	}
}
