package com.lokamarket.client;

import com.lokamarket.LokaMarketMod;
import com.lokamarket.client.data.LokaMarketSettings;
import com.lokamarket.client.model.LokaPlayerProfile;
import com.lokamarket.client.model.MarketListing;
import com.lokamarket.client.model.MarketSnapshot;
import com.lokamarket.client.model.PlayerMarketEntry;
import com.lokamarket.client.model.PricePoint;
import com.lokamarket.client.model.RecentSaleEntry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.class_2561;
import net.minecraft.class_310;

public final class MarketTrackerService {
	private static final Duration AUTO_REFRESH_INTERVAL = Duration.ofMinutes(5);
	private static final Duration RATE_LIMIT_BACKOFF    = Duration.ofMinutes(3);
	private static final Duration RECENT_SALES_CACHE    = Duration.ofMinutes(15);
	private static final Duration ITEM_HISTORY_CACHE    = Duration.ofMinutes(20);

	private final LokaApiClient apiClient = new LokaApiClient();
	private final PriceHistoryStore historyStore = new PriceHistoryStore();
	private final Map<String, LokaPlayerProfile>           profileCache         = new HashMap<>();
	private final Map<String, RecentSaleEntry>             recentSalesCache     = new HashMap<>();
	private final Map<String, List<PricePoint>>            itemHistoryCache     = new HashMap<>();
	private final Map<String, Instant>                     itemHistoryFetchedAt = new HashMap<>();
	private final Map<String, CompletableFuture<List<PricePoint>>> inFlightItemHistory = new HashMap<>();
	private volatile MarketSnapshot                              snapshot;
	private volatile CompletableFuture<MarketSnapshot>           inFlightRefresh;
	private volatile CompletableFuture<Map<String, RecentSaleEntry>> inFlightRecentSales;
	private volatile String  lastError;
	private volatile Instant lastRefreshAttempt   = Instant.EPOCH;
	private volatile Instant rateLimitedUntil     = Instant.EPOCH;
	private volatile Instant recentSalesFetchedAt = Instant.EPOCH;

	public MarketTrackerService() {
		snapshot = historyStore.loadCachedSnapshot();
	}

	public void tick(class_310 client) {
		if (!LokaMarketSettings.get().autoRefreshEnabled) return;
		if (snapshot == null && inFlightRefresh == null) { refresh(client, false); return; }
		if (snapshot != null && inFlightRefresh == null &&
		    Duration.between(snapshot.fetchedAt(), Instant.now()).compareTo(AUTO_REFRESH_INTERVAL) >= 0) {
			refresh(client, false);
		}
	}

	public CompletableFuture<MarketSnapshot> refresh(class_310 client, boolean announce) {
		if (Instant.now().isBefore(rateLimitedUntil)) {
			if (announce && LokaMarketSettings.get().showRateLimitWarnings)
				client.field_1705.method_1743().method_1812(class_2561.method_43470("Loka market is cooling down after rate limits. Showing cached data for now."));
			return snapshot == null
				? CompletableFuture.failedFuture(new RuntimeException("Rate limited until " + rateLimitedUntil))
				: CompletableFuture.completedFuture(snapshot);
		}
		if (inFlightRefresh != null && !inFlightRefresh.isDone()) return inFlightRefresh;
		lastRefreshAttempt = Instant.now();
		lastError          = null;
		inFlightRefresh    = apiClient.fetchSnapshot().whenComplete((result, t) -> client.execute(() -> {
			if (t != null) {
				Throwable c = t.getCause() != null ? t.getCause() : t;
				lastError = c.getMessage() == null ? c.getClass().getSimpleName() : c.getMessage();
				if (lastError.contains("429")) rateLimitedUntil = Instant.now().plus(RATE_LIMIT_BACKOFF);
				LokaMarketMod.LOGGER.error("Failed to refresh Loka market snapshot", t);
				if (announce) client.field_1705.method_1743().method_1812(class_2561.method_43470("Loka market refresh failed: " + lastError));
			} else {
				snapshot = result;
				historyStore.recordSnapshot(result);
				if (announce) client.field_1705.method_1743().method_1812(class_2561.method_43470("Loka market refreshed: " + result.stats().size() + " tracked items."));
			}
			inFlightRefresh = null;
		}));
		return inFlightRefresh;
	}

	public void requestItemHistory(String type, class_310 client) {
		if (type == null || type.isBlank() || Instant.now().isBefore(rateLimitedUntil)) return;
		Instant fa = itemHistoryFetchedAt.get(type);
		if (fa != null && Duration.between(fa, Instant.now()).compareTo(ITEM_HISTORY_CACHE) < 0 && itemHistoryCache.containsKey(type)) return;
		CompletableFuture<List<PricePoint>> ex = inFlightItemHistory.get(type);
		if (ex != null && !ex.isDone()) return;
		inFlightItemHistory.put(type, apiClient.fetchCompletedSaleHistory(type).whenComplete((hist, t) -> client.execute(() -> {
			if (t == null && hist != null && !hist.isEmpty()) {
				itemHistoryCache.put(type, hist);
				itemHistoryFetchedAt.put(type, Instant.now());
			} else if (t != null) {
				Throwable c = t.getCause() != null ? t.getCause() : t;
				if (c.getMessage() != null && c.getMessage().contains("429")) rateLimitedUntil = Instant.now().plus(RATE_LIMIT_BACKOFF);
			}
			inFlightItemHistory.remove(type);
		})));
	}

	public void requestPlayerProfile(String ownerId, class_310 client) {
		if (ownerId == null || ownerId.isBlank() || profileCache.containsKey(ownerId)) return;
		apiClient.fetchPlayerProfile(ownerId).whenComplete((p, t) -> client.execute(() -> {
			if (t == null && p != null) profileCache.put(ownerId, p);
		}));
	}

	public void requestRecentSales(class_310 client) {
		if (Instant.now().isBefore(rateLimitedUntil)) return;
		if (inFlightRecentSales != null && !inFlightRecentSales.isDone()) return;
		if (Duration.between(recentSalesFetchedAt, Instant.now()).compareTo(RECENT_SALES_CACHE) < 0 && !recentSalesCache.isEmpty()) return;
		inFlightRecentSales = apiClient.fetchRecentSalesSample().whenComplete((res, t) -> client.execute(() -> {
			if (t == null && res != null) {
				recentSalesCache.clear(); recentSalesCache.putAll(res); recentSalesFetchedAt = Instant.now();
			} else if (t != null) {
				Throwable c = t.getCause() != null ? t.getCause() : t;
				if (c.getMessage() != null && c.getMessage().contains("429")) rateLimitedUntil = Instant.now().plus(RATE_LIMIT_BACKOFF);
			}
			inFlightRecentSales = null;
		}));
	}

	/**
	 * Looks up a player's market networth by their IGN.
	 * Queries the Loka API for active listings and recent completed sales,
	 * then fires the callback on the main thread.
	 *
	 * Callback: (playerName, rank, town, gross, tax, net, recentSalesText, errorMsg)
	 * errorMsg is non-null on failure.
	 */
	public void lookupPlayerNetworth(String playerName, class_310 client, NetworthCallback callback) {
		if (playerName == null || playerName.isBlank()) {
			if (client != null) client.execute(() -> callback.onResult("", "", "", 0, 0, 0, null, "Name cannot be empty"));
			return;
		}
		CompletableFuture.supplyAsync(() -> apiClient.fetchNetworthByName(playerName))
			.whenComplete((result, t) -> {
				if (client != null) client.execute(() -> {
					if (t != null) {
						Throwable c = t.getCause() != null ? t.getCause() : t;
						callback.onResult("", "", "", 0, 0, 0, null, c.getMessage() != null ? c.getMessage() : "Unknown error");
					} else if (result == null) {
						callback.onResult("", "", "", 0, 0, 0, null, "Player not found or no listings");
					} else {
						double gross = result.grossValue();
						double tax   = gross * 0.05;
						double net   = Math.max(0, gross - tax);
						callback.onResult(result.name(), result.rank(), result.town(), gross, tax, net, result.recentSalesText(), null);
					}
				});
			});
	}

	public MarketSnapshot snapshot()             { return snapshot; }
	public LokaPlayerProfile cachedProfile(String id) { return profileCache.get(id); }
	public RecentSaleEntry   recentSale(String id)    { return recentSalesCache.get(id); }
	public boolean           isRefreshing()           { return inFlightRefresh != null; }

	public List<PricePoint> historyFor(String type) {
		List<PricePoint> r = itemHistoryCache.get(type);
		return (r != null && !r.isEmpty()) ? r : (type == null ? List.of() : historyStore.historyFor(type));
	}

	public boolean hasRemoteHistory(String type) {
		List<PricePoint> r = itemHistoryCache.get(type);
		return r != null && !r.isEmpty();
	}

	public List<PlayerMarketEntry> sellerLeaderboard(int limit) {
		if (snapshot == null) return List.of();
		Map<String, MutableSeller> sellers = new HashMap<>();
		for (MarketListing sale : snapshot.sales()) {
			if (sale.ownerId() == null || sale.ownerId().isBlank()) continue;
			sellers.computeIfAbsent(sale.ownerId(), MutableSeller::new).accept(sale);
		}
		List<PlayerMarketEntry> entries = new ArrayList<>();
		for (MutableSeller s : sellers.values()) {
			LokaPlayerProfile p = profileCache.get(s.ownerId);
			entries.add(new PlayerMarketEntry(s.ownerId, p != null ? p.displayName() : "Loading player...", s.activeListings, s.currentValue, s.topItemName, s.topItemValue));
		}
		return entries.stream().sorted(Comparator.comparingDouble(PlayerMarketEntry::currentValue).reversed()).limit(limit).toList();
	}

	public String statusLine() {
		String fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss").withZone(java.time.ZoneId.systemDefault()).format(rateLimitedUntil);
		if (Instant.now().isBefore(rateLimitedUntil)) {
			if (snapshot != null) return "Rate limited until " + fmt + " | Cached snapshot age: " + Duration.between(snapshot.fetchedAt(), Instant.now()).toSeconds() + "s";
			return "Rate limited until " + fmt;
		}
		if (isRefreshing()) return "Refreshing Loka market data...";
		if (snapshot != null) return "Snapshot age: " + Duration.between(snapshot.fetchedAt(), Instant.now()).toSeconds() + "s | Items: " + snapshot.stats().size();
		if (lastError != null) return "Last refresh failed: " + lastError;
		if (!Instant.EPOCH.equals(lastRefreshAttempt)) return "Waiting for Loka API response...";
		return "No market snapshot yet.";
	}

	public String lastError() { return lastError; }

	@FunctionalInterface
	public interface NetworthCallback {
		void onResult(String playerName, String rank, String town, double gross, double tax, double net, String recentSalesText, String errorMsg);
	}

	private static final class MutableSeller {
		private final String ownerId;
		private int    activeListings;
		private double currentValue;
		private String topItemName  = "Unknown";
		private double topItemValue;
		MutableSeller(String id) { ownerId = id; }
		void accept(MarketListing s) {
			activeListings++;
			double v = s.totalValue();
			currentValue += v;
			if (v > topItemValue) { topItemValue = v; topItemName = s.displayName(); }
		}
	}
}
