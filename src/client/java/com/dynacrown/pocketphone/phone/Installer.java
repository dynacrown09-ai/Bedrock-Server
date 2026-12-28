package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Downloads in progress in the DynaAPP Store. The apps themselves ship with the mod; a download
 * takes a moment, depending on the size the store shows, and then the app is put on the home screen.
 */
public final class Installer {
	private static final class Job {
		long start;
		long length;
	}

	private final Map<String, Job> jobs = new LinkedHashMap<>();

	/** How long an app of this size takes, in milliseconds. */
	public static long duration(int sizeKb) {
		return 1200 + Math.max(0, sizeKb) * 2L;
	}

	/** Starts a download. Returns false when this app is already on its way. */
	public boolean start(String id, int sizeKb, long now) {
		if (jobs.containsKey(id)) return false;
		Job j = new Job();
		j.start = now;
		j.length = duration(sizeKb);
		jobs.put(id, j);
		return true;
	}

	public boolean active(String id) {
		return jobs.containsKey(id);
	}

	public boolean busy() {
		return !jobs.isEmpty();
	}

	/** 0 to 1 while downloading, -1 when this app is not being downloaded. */
	public double progress(String id, long now) {
		Job j = jobs.get(id);
		if (j == null) return -1;
		// A clock that jumps back must not leave the download stuck.
		if (now < j.start) j.start = now;
		return Math.min(1, (now - j.start) / (double) j.length);
	}

	public void cancel(String id) {
		jobs.remove(id);
	}

	/** The downloads that are complete; they are taken off the list. */
	public List<String> finished(long now) {
		List<String> done = null;
		for (String id : jobs.keySet()) {
			if (progress(id, now) >= 1) {
				if (done == null) done = new ArrayList<>();
				done.add(id);
			}
		}
		if (done == null) return List.of();
		for (String id : done) jobs.remove(id);
		return done;
	}
}
