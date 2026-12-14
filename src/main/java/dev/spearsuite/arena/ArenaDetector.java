package dev.spearsuite.arena;

import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.BitSet;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public final class ArenaDetector {
	static final int RADIUS = 256;

	static final int SCAN_BELOW = 32;
	static final int SCAN_ABOVE = 8;

	static final int WALL_THICKNESS = 4;

	public enum WallMode {
		BOTH, BARRIER, CONCRETE;

		boolean isWall(BlockState state) {
			return switch (this) {
				case BOTH -> state.is(Blocks.BARRIER) || state.is(BLACK_CONCRETE);
				case BARRIER -> state.is(Blocks.BARRIER);
				case CONCRETE -> state.is(BLACK_CONCRETE);
			};
		}
	}

	private static final Block BLACK_CONCRETE =
			BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("black_concrete"));

	public enum Failure {
		ON_BORDER("You're standing on the border; step inside the arena first."),
		NO_BORDER("No border found within " + RADIUS + " blocks."),
		UNLOADED("The border runs into chunks that aren't loaded yet."),
		NOT_CLOSED("The border has a gap, so the area isn't closed off."),
		TOO_SMALL("The enclosed area is too small to be an arena.");

		public final String message;

		Failure(String message) {
			this.message = message;
		}
	}

	public record Result(ArenaRegion region, Failure failure) {
		static Result ok(ArenaRegion region) {
			return new Result(region, null);
		}

		static Result fail(Failure failure) {
			return new Result(null, failure);
		}

		public boolean success() {
			return region != null;
		}
	}

	private static final byte UNKNOWN = 0;
	private static final byte OPEN = 1;
	private static final byte WALL = 2;
	private static final byte UNLOADED = 3;

	private static final int SIZE = RADIUS * 2 + 1;
	private static final int[] DX4 = {1, -1, 0, 0};
	private static final int[] DZ4 = {0, 0, 1, -1};

	private final ClientLevel level;
	private final WallMode mode;
	private final int x0;
	private final int z0;
	private final int yLo;
	private final int yHi;
	private final byte[] columns = new byte[SIZE * SIZE];

	private final Long2ObjectMap<byte[]> chunkColumns = new Long2ObjectOpenHashMap<>();
	private static final byte[] UNLOADED_CHUNK = new byte[0];
	private int lastChunkX = Integer.MIN_VALUE;
	private int lastChunkZ = Integer.MIN_VALUE;
	private byte[] lastChunkColumns;
	private final Predicate<BlockState> isWall;

	private ArenaDetector(ClientLevel level, BlockPos origin, WallMode mode) {
		this.level = level;
		this.mode = mode;
		this.isWall = mode::isWall;
		this.x0 = origin.getX() - RADIUS;
		this.z0 = origin.getZ() - RADIUS;
		this.yLo = Math.max(level.getMinY(), origin.getY() - SCAN_BELOW);
		this.yHi = Math.min(level.getMaxY(), origin.getY() + SCAN_ABOVE);
	}

	public static Result detect(ClientLevel level, BlockPos origin, WallMode mode) {
		return new ArenaDetector(level, origin, mode).run();
	}

	private Result run() {
		int start = index(RADIUS, RADIUS);
		if (column(start) == WALL) {
			return Result.fail(Failure.ON_BORDER);
		}

		for (int d = 0; d < 4; d++) {
			Failure failure = ray(DX4[d], DZ4[d]);
			if (failure != null) {
				return Result.fail(failure);
			}
		}

		BitSet keep = new BitSet(SIZE * SIZE);
		IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
		keep.set(start);
		queue.enqueue(start);
		int interior = 1;
		while (!queue.isEmpty()) {
			int i = queue.dequeueInt();
			int wx = i % SIZE;
			int wz = i / SIZE;
			for (int d = 0; d < 4; d++) {
				int nx = wx + DX4[d];
				int nz = wz + DZ4[d];
				if (nx < 0 || nz < 0 || nx >= SIZE || nz >= SIZE) {
					return Result.fail(Failure.NOT_CLOSED);
				}
				int n = index(nx, nz);
				if (keep.get(n)) {
					continue;
				}
				byte state = column(n);
				if (state == UNLOADED) {
					return Result.fail(Failure.UNLOADED);
				}
				if (state == OPEN) {
					keep.set(n);
					queue.enqueue(n);
					interior++;
				}
			}
		}
		if (interior < 9) {
			return Result.fail(Failure.TOO_SMALL);
		}

		addWalls(keep);
		return Result.ok(buildRegion(keep));
	}

	private Failure ray(int dx, int dz) {
		for (int step = 1; step <= RADIUS; step++) {
			byte state = column(index(RADIUS + dx * step, RADIUS + dz * step));
			if (state == WALL) {
				return null;
			}
			if (state == UNLOADED) {
				return Failure.UNLOADED;
			}
		}
		return Failure.NO_BORDER;
	}

	private void addWalls(BitSet keep) {
		BitSet frontier = (BitSet) keep.clone();
		for (int depth = 0; depth < WALL_THICKNESS && !frontier.isEmpty(); depth++) {
			BitSet next = new BitSet();
			for (int i = frontier.nextSetBit(0); i >= 0; i = frontier.nextSetBit(i + 1)) {
				int wx = i % SIZE;
				int wz = i / SIZE;
				for (int ox = -1; ox <= 1; ox++) {
					for (int oz = -1; oz <= 1; oz++) {
						int nx = wx + ox;
						int nz = wz + oz;
						if (nx < 0 || nz < 0 || nx >= SIZE || nz >= SIZE) {
							continue;
						}
						int n = index(nx, nz);
						if (!keep.get(n) && column(n) == WALL) {
							keep.set(n);
							next.set(n);
						}
					}
				}
			}
			frontier = next;
		}
	}

	private ArenaRegion buildRegion(BitSet keep) {
		int minX = SIZE;
		int minZ = SIZE;
		int maxX = -1;
		int maxZ = -1;
		for (int i = keep.nextSetBit(0); i >= 0; i = keep.nextSetBit(i + 1)) {
			int wx = i % SIZE;
			int wz = i / SIZE;
			minX = Math.min(minX, wx);
			maxX = Math.max(maxX, wx);
			minZ = Math.min(minZ, wz);
			maxZ = Math.max(maxZ, wz);
		}
		int sizeX = maxX - minX + 1;
		int sizeZ = maxZ - minZ + 1;
		BitSet bits = new BitSet(sizeX * sizeZ);
		for (int i = keep.nextSetBit(0); i >= 0; i = keep.nextSetBit(i + 1)) {
			bits.set((i / SIZE - minZ) * sizeX + (i % SIZE - minX));
		}
		return new ArenaRegion(x0 + minX, z0 + minZ, sizeX, sizeZ, bits);
	}

	private static int index(int wx, int wz) {
		return wz * SIZE + wx;
	}

	private byte column(int i) {
		byte state = columns[i];
		if (state == UNKNOWN) {
			int x = x0 + i % SIZE;
			int z = z0 + i / SIZE;
			byte[] chunk = chunkColumns(x >> 4, z >> 4);
			state = chunk == UNLOADED_CHUNK ? UNLOADED : chunk[(z & 15) << 4 | (x & 15)];
			columns[i] = state;
		}
		return state;
	}

	private byte[] chunkColumns(int cx, int cz) {
		if (cx == lastChunkX && cz == lastChunkZ) {
			return lastChunkColumns;
		}
		long key = (cx & 0xFFFFFFFFL) | ((long) cz << 32);
		byte[] result = chunkColumns.get(key);
		if (result == null) {
			result = scanChunk(cx, cz);
			chunkColumns.put(key, result);
		}
		lastChunkX = cx;
		lastChunkZ = cz;
		lastChunkColumns = result;
		return result;
	}

	private byte[] scanChunk(int cx, int cz) {
		LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
		if (chunk == null) {
			return UNLOADED_CHUNK;
		}
		byte[] result = new byte[256];
		Arrays.fill(result, OPEN);
		int firstSection = Math.max(0, level.getSectionIndex(yLo));
		int lastSection = Math.min(chunk.getSections().length - 1, level.getSectionIndex(yHi));
		for (int s = firstSection; s <= lastSection; s++) {
			LevelChunkSection section = chunk.getSection(s);
			if (section.hasOnlyAir() || !section.maybeHas(isWall)) {
				continue;
			}
			int base = level.getSectionYFromSectionIndex(s) << 4;
			int from = Math.max(yLo, base) & 15;
			int to = Math.min(yHi, base + 15) & 15;
			for (int c = 0; c < 256; c++) {
				if (result[c] == WALL) {
					continue;
				}
				for (int y = from; y <= to; y++) {
					if (mode.isWall(section.getBlockState(c & 15, y, c >> 4))) {
						result[c] = WALL;
						break;
					}
				}
			}
		}
		return result;
	}
}
