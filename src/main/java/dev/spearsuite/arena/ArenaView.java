package dev.spearsuite.arena;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

public final class ArenaView {
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private static ClientLevel trackedLevel;
	private static ArenaRegion region;
	private static final LongSet loadedChunks = new LongOpenHashSet();
	private static final Long2ObjectMap<ChunkBackup> backups = new Long2ObjectOpenHashMap<>();

	private static final class ChunkBackup {
		final LevelChunkSection[] sections;
		final List<BlockEntity> blockEntities = new ArrayList<>();

		ChunkBackup(int sectionCount) {
			this.sections = new LevelChunkSection[sectionCount];
		}
	}

	private ArenaView() {
	}

	public static ArenaRegion region() {
		return region;
	}

	public static boolean isActive() {
		return region != null;
	}

	public static boolean hides(int x, int z) {
		ArenaRegion r = region;
		return r != null && !r.contains(x, z);
	}

	public static void syncLevel(ClientLevel level) {
		if (level != trackedLevel) {
			trackedLevel = level;
			region = null;
			loadedChunks.clear();
			backups.clear();
		}
	}

	public static void setRegion(ClientLevel level, ArenaRegion newRegion) {
		syncLevel(level);
		if (region != null) {
			forEachLoadedChunk(level, chunk -> restore(level, chunk));
		}
		backups.clear();
		region = newRegion;
		if (region != null) {
			forEachLoadedChunk(level, chunk -> strip(level, chunk, true));
		}
	}

	public static void onChunkLoad(ClientLevel level, LevelChunk chunk) {
		syncLevel(level);
		long key = key(chunk.getPos());
		loadedChunks.add(key);

		backups.remove(key);
		if (region != null) {
			strip(level, chunk, false);
		}
	}

	public static void onChunkUnload(ClientLevel level, LevelChunk chunk) {
		if (level != trackedLevel) {
			return;
		}
		long key = key(chunk.getPos());
		loadedChunks.remove(key);
		backups.remove(key);
	}

	public static BlockState filterServerBlock(ClientLevel level, BlockPos pos, BlockState state) {
		ArenaRegion r = region;
		if (r == null || level != trackedLevel || r.contains(pos.getX(), pos.getZ())) {
			return state;
		}
		LevelChunk chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
		if (chunk == null) {
			return state;
		}
		int index = level.getSectionIndex(pos.getY());
		LevelChunkSection[] sections = chunk.getSections();
		if (index < 0 || index >= sections.length) {
			return state;
		}
		ChunkBackup backup = backups.computeIfAbsent(key(chunk.getPos()), k -> new ChunkBackup(sections.length));
		if (backup.sections[index] == null) {
			backup.sections[index] = sections[index].copy();
		}
		backup.sections[index].setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state);
		return AIR;
	}

	private static void strip(ClientLevel level, LevelChunk chunk, boolean markDirty) {
		ArenaRegion r = region;
		ChunkPos pos = chunk.getPos();
		int[] outside = outsideColumns(r, pos);
		if (outside == null) {
			return;
		}
		long key = key(pos);
		LevelChunkSection[] sections = chunk.getSections();
		ChunkBackup backup = backups.get(key);

		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			if (section == null || section.hasOnlyAir()) {
				continue;
			}
			LevelChunkSection original = null;

			section.acquire();
			try {
				for (int c : outside) {
					int x = c & 15;
					int z = c >> 4;
					for (int y = 0; y < 16; y++) {
						if (!section.getBlockState(x, y, z).isAir()) {
							if (original == null) {
								original = section.copy();
							}
							section.setBlockState(x, y, z, AIR, false);
						}
					}
				}
			} finally {
				section.release();
			}
			if (original != null) {
				if (backup == null) {
					backup = new ChunkBackup(sections.length);
					backups.put(key, backup);
				}
				if (backup.sections[i] == null) {
					backup.sections[i] = original;
				}
				if (markDirty) {
					level.setSectionDirtyWithNeighbors(pos.x(), level.getSectionYFromSectionIndex(i), pos.z());
				}
			}
		}

		for (BlockEntity blockEntity : List.copyOf(chunk.getBlockEntities().values())) {
			BlockPos bePos = blockEntity.getBlockPos();
			if (!r.contains(bePos.getX(), bePos.getZ())) {
				if (backup == null) {
					backup = new ChunkBackup(sections.length);
					backups.put(key, backup);
				}
				backup.blockEntities.add(blockEntity);
				chunk.removeBlockEntity(bePos);
			}
		}

		if (backup != null) {
			primeHeightmaps(chunk);
		}
	}

	private static void restore(ClientLevel level, LevelChunk chunk) {
		ChunkPos pos = chunk.getPos();
		ChunkBackup backup = backups.remove(key(pos));
		int[] outside = outsideColumns(region, pos);
		if (backup == null || outside == null) {
			return;
		}
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length && i < backup.sections.length; i++) {
			LevelChunkSection original = backup.sections[i];
			if (original == null) {
				continue;
			}

			LevelChunkSection live = sections[i];
			live.acquire();
			try {
				for (int c : outside) {
					for (int y = 0; y < 16; y++) {
						BlockState state = original.getBlockState(c & 15, y, c >> 4);
						if (!state.isAir()) {
							live.setBlockState(c & 15, y, c >> 4, state, false);
						}
					}
				}
			} finally {
				live.release();
			}
			level.setSectionDirtyWithNeighbors(pos.x(), level.getSectionYFromSectionIndex(i), pos.z());
		}
		for (BlockEntity blockEntity : backup.blockEntities) {
			if (chunk.getBlockState(blockEntity.getBlockPos()).hasBlockEntity()) {
				chunk.addAndRegisterBlockEntity(blockEntity);
			}
		}
		primeHeightmaps(chunk);
	}

	private static final int[] ALL_COLUMNS = IntStream.range(0, 256).toArray();

	private static int[] outsideColumns(ArenaRegion r, ChunkPos pos) {
		int baseX = pos.getMinBlockX();
		int baseZ = pos.getMinBlockZ();
		if (!r.overlaps(baseX, baseZ, baseX + 15, baseZ + 15)) {
			return ALL_COLUMNS;
		}
		int[] outside = new int[256];
		int count = 0;
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				if (!r.contains(baseX + x, baseZ + z)) {
					outside[count++] = z << 4 | x;
				}
			}
		}
		return count == 0 ? null : count == 256 ? ALL_COLUMNS : Arrays.copyOf(outside, count);
	}

	private static void primeHeightmaps(LevelChunk chunk) {
		EnumSet<Heightmap.Types> types = EnumSet.noneOf(Heightmap.Types.class);
		for (Map.Entry<Heightmap.Types, Heightmap> entry : chunk.getHeightmaps()) {
			types.add(entry.getKey());
		}
		if (!types.isEmpty()) {
			Heightmap.primeHeightmaps(chunk, types);
		}
	}

	private interface ChunkAction {
		void run(LevelChunk chunk);
	}

	private static void forEachLoadedChunk(ClientLevel level, ChunkAction action) {
		LongIterator it = loadedChunks.iterator();
		while (it.hasNext()) {
			long key = it.nextLong();
			LevelChunk chunk = level.getChunkSource().getChunk((int) key, (int) (key >> 32), ChunkStatus.FULL, false);
			if (chunk != null) {
				action.run(chunk);
			}
		}
	}

	private static long key(ChunkPos pos) {
		return (pos.x() & 0xFFFFFFFFL) | ((long) pos.z() << 32);
	}
}
