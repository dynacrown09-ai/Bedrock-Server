package com.dynacrown.dynalaptop.core;

/** Where a laptop or a router stands: the world it is in (any name the server gives it) and the block. */
public record Place(String world, int x, int y, int z) {
	public String key() {
		return world + "|" + x + "|" + y + "|" + z;
	}

	/** How far that place is, in blocks; very far when it is in another world. */
	public double distance(Place other) {
		if (other == null || !world.equals(other.world)) return Double.MAX_VALUE;
		double dx = x - other.x, dy = y - other.y, dz = z - other.z;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}
}
