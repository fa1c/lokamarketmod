package com.lokamarket.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.lokamarket.LokaMarketMod;
import com.lokamarket.client.model.ItemMarketStats;
import com.lokamarket.client.model.MarketListing;
import com.lokamarket.client.model.MarketSnapshot;
import com.lokamarket.client.model.PricePoint;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

public final class PriceHistoryStore {
	private static final int MAX_POINTS_PER_ITEM = 96;
	private static final Type HISTORY_TYPE = new TypeToken<Map<String, List<PricePoint>>>() { }.getType();
	private static final Type SNAPSHOT_TYPE = new TypeToken<CachedSnapshot>() { }.getType();

	private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
	private final Path historyPath = FabricLoader.getInstance().getConfigDir().resolve("lokamarket-history.json");
	private final Path snapshotPath = FabricLoader.getInstance().getConfigDir().resolve("lokamarket-snapshot.json");
	private final Map<String, Deque<PricePoint>> history = new HashMap<>();

	public PriceHistoryStore() {
		load();
	}

	public synchronized void recordSnapshot(MarketSnapshot snapshot) {
		long timestamp = snapshot.fetchedAt().toEpochMilli();
		for (ItemMarketStats stat : snapshot.stats().values()) {
			Deque<PricePoint> points = history.computeIfAbsent(stat.type(), ignored -> new ArrayDeque<>());
			points.addLast(new PricePoint(timestamp, stat.lowestSale(), stat.highestBid(), stat.midPrice()));
			while (points.size() > MAX_POINTS_PER_ITEM) {
				points.removeFirst();
			}
		}
		saveHistory();
		saveSnapshot(snapshot);
	}

	public synchronized MarketSnapshot loadCachedSnapshot() {
		if (!Files.exists(snapshotPath)) {
			return null;
		}

		try (Reader reader = Files.newBufferedReader(snapshotPath)) {
			CachedSnapshot cached = gson.fromJson(reader, SNAPSHOT_TYPE);
			if (cached == null) {
				return null;
			}
			return new MarketSnapshot(
				Instant.ofEpochMilli(cached.fetchedAt()),
				cached.sales() == null ? List.of() : List.copyOf(cached.sales()),
				cached.buyOrders() == null ? List.of() : List.copyOf(cached.buyOrders()),
				cached.stats() == null ? Map.of() : Map.copyOf(cached.stats())
			);
		} catch (IOException exception) {
			LokaMarketMod.LOGGER.warn("Failed to load cached Loka market snapshot", exception);
			return null;
		}
	}

	public synchronized List<PricePoint> historyFor(String type) {
		Deque<PricePoint> points = history.get(type);
		return points == null ? List.of() : List.copyOf(points);
	}

	private void load() {
		if (!Files.exists(historyPath)) {
			return;
		}

		try (Reader reader = Files.newBufferedReader(historyPath)) {
			Map<String, List<PricePoint>> raw = gson.fromJson(reader, HISTORY_TYPE);
			if (raw == null) {
				return;
			}
			for (Map.Entry<String, List<PricePoint>> entry : raw.entrySet()) {
				history.put(entry.getKey(), new ArrayDeque<>(entry.getValue()));
			}
		} catch (IOException exception) {
			LokaMarketMod.LOGGER.warn("Failed to load Loka market history", exception);
		}
	}

	private void saveHistory() {
		try {
			Files.createDirectories(historyPath.getParent());
			Map<String, List<PricePoint>> raw = new HashMap<>();
			for (Map.Entry<String, Deque<PricePoint>> entry : history.entrySet()) {
				raw.put(entry.getKey(), new ArrayList<>(entry.getValue()));
			}
			try (Writer writer = Files.newBufferedWriter(historyPath)) {
				gson.toJson(raw, HISTORY_TYPE, writer);
			}
		} catch (IOException exception) {
			LokaMarketMod.LOGGER.warn("Failed to save Loka market history", exception);
		}
	}

	private void saveSnapshot(MarketSnapshot snapshot) {
		try {
			Files.createDirectories(snapshotPath.getParent());
			CachedSnapshot cached = new CachedSnapshot(
				snapshot.fetchedAt().toEpochMilli(),
				snapshot.sales(),
				snapshot.buyOrders(),
				snapshot.stats()
			);
			try (Writer writer = Files.newBufferedWriter(snapshotPath)) {
				gson.toJson(cached, SNAPSHOT_TYPE, writer);
			}
		} catch (IOException exception) {
			LokaMarketMod.LOGGER.warn("Failed to save cached Loka market snapshot", exception);
		}
	}

	private record CachedSnapshot(
		long fetchedAt,
		List<MarketListing> sales,
		List<MarketListing> buyOrders,
		Map<String, ItemMarketStats> stats
	) {
	}
}
