package dev.spearsuite.arena;

import java.util.BitSet;

public final class ArenaRegion {
	private final int minX;
	private final int minZ;
	private final int sizeX;
	private final int sizeZ;
	private final BitSet columns;
	private final int columnCount;

	ArenaRegion(int minX, int minZ, int sizeX, int sizeZ, BitSet columns) {
		this.minX = minX;
		this.minZ = minZ;
		this.sizeX = sizeX;
		this.sizeZ = sizeZ;
		this.columns = columns;
		this.columnCount = columns.cardinality();
	}

	public boolean contains(int x, int z) {
		int dx = x - minX;
		int dz = z - minZ;
		if (dx < 0 || dz < 0 || dx >= sizeX || dz >= sizeZ) {
			return false;
		}
		return columns.get(dz * sizeX + dx);
	}

	public boolean overlaps(int x1, int z1, int x2, int z2) {
		return x2 >= minX && x1 < minX + sizeX && z2 >= minZ && z1 < minZ + sizeZ;
	}

	public int sizeX() {
		return sizeX;
	}

	public int sizeZ() {
		return sizeZ;
	}

	public int columnCount() {
		return columnCount;
	}
}
