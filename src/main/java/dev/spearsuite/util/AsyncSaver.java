package dev.spearsuite.util;

import dev.spearsuite.SpearSuite;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AsyncSaver {
	private static final Map<Path, String> pending = new ConcurrentHashMap<>();
	private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Spear Suite saver");
		t.setDaemon(true);
		return t;
	});

	private AsyncSaver() {
	}

	public static void save(Path file, String json) {
		if (pending.put(file, json) == null) {
			WRITER.execute(() -> writePending(file));
		}
	}

	public static void flush() {
		for (Path file : pending.keySet()) {
			writePending(file);
		}
	}

	private static synchronized void writePending(Path file) {
		String json = pending.remove(file);
		if (json != null) {
			write(file, json);
		}
	}

	private static void write(Path file, String json) {
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, json, StandardCharsets.UTF_8);
			try {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			SpearSuite.LOGGER.warn("Could not save {}", file, e);
		}
	}
}
