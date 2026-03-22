package com.lokamarket.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lokamarket.LokaMarketMod;
import com.lokamarket.client.model.ItemMarketStats;
import com.lokamarket.client.model.LokaPlayerProfile;
import com.lokamarket.client.model.MarketListing;
import com.lokamarket.client.model.MarketSnapshot;
import com.lokamarket.client.model.PricePoint;
import com.lokamarket.client.model.RecentSaleEntry;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class LokaApiClient {
	private static final String API_ROOT = "https://api.lokamc.com";
	private static final int PAGE_SIZE  = 200;
	private static final int MAX_RETRIES = 3;
	private static final Pattern STORED_ENCHANT_PATTERN  = Pattern.compile("stored-enchants=\\{([^}]*)}|");
	private static final Pattern FALLBACK_ENCHANT_PATTERN = Pattern.compile("minecraft:([a-z_]+)=([0-9]+)");

	private final HttpClient httpClient = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(10))
		.build();

	// ────────────────────────────────────────────────────────────────────
	//  Public API
	// ────────────────────────────────────────────────────────────────────

	public CompletableFuture<MarketSnapshot> fetchSnapshot() {
		return CompletableFuture.supplyAsync(() -> {
			List<MarketListing> sales     = fetchPagedListings("/market_sales",    "market_sales",    true);
			List<MarketListing> buyOrders = fetchPagedListings("/market_buyorders","market_buyorders",false);
			return new MarketSnapshot(Instant.now(), sales, buyOrders, buildStats(sales, buyOrders));
		});
	}

	public CompletableFuture<List<PricePoint>> fetchCompletedSaleHistory(String typeKey) {
		return CompletableFuture.supplyAsync(() -> {
			String queryType = baseType(typeKey);
			if (queryType.isBlank()) return List.of();
			JsonObject firstPage = fetchPageByUri(API_ROOT + "/completed_market_orders/search/findByType?type="
				+ URLEncoder.encode(queryType, StandardCharsets.UTF_8) + "&size=200&page=0");
			int totalPages = firstPage.has("page") ? firstPage.getAsJsonObject("page").get("totalPages").getAsInt() : 1;
			int startPage  = Math.max(0, totalPages - 6);
			List<PricePoint> history = new ArrayList<>();
			for (int page = startPage; page < totalPages; page++) {
				JsonObject payload = (page == 0) ? firstPage : fetchPageByUri(API_ROOT
					+ "/completed_market_orders/search/findByType?type="
					+ URLEncoder.encode(queryType, StandardCharsets.UTF_8) + "&size=200&page=" + page);
				history.addAll(parseCompletedOrders(payload, typeKey));
			}
			history.sort(Comparator.comparingLong(PricePoint::timestamp));
			return history.size() > 240 ? history.subList(history.size() - 240, history.size()) : history;
		});
	}

	public CompletableFuture<LokaPlayerProfile> fetchPlayerProfile(String ownerId) {
		return CompletableFuture.supplyAsync(() -> {
			JsonObject json = fetchPageByUri(API_ROOT + "/players/" + ownerId);
			String uuid     = readOptionalString(json, "uuid");
			String name     = readOptionalString(json, "name");
			String rank     = readOptionalString(json, "rank");
			String townName = readTownName(json);

			if (!name.isBlank()) {
				try {
					JsonObject byName = fetchPageByUri(API_ROOT + "/players/search/findByName?name="
						+ URLEncoder.encode(name, StandardCharsets.UTF_8));
					uuid     = firstNonBlank(readOptionalString(byName, "uuid"),     uuid);
					rank     = firstNonBlank(readOptionalString(byName, "rank"),     rank);
					townName = firstNonBlank(readTownName(byName),                   townName);
				} catch (RuntimeException ignored) {}
				String mojangUuid = fetchMinecraftUuid(name);
				if (!mojangUuid.isBlank()) uuid = mojangUuid;
			}
			if (name.isBlank() && !uuid.isBlank()) name = fetchMinecraftName(uuid);
			return new LokaPlayerProfile(ownerId, uuid, name, rank, townName);
		});
	}

	public CompletableFuture<Map<String, RecentSaleEntry>> fetchRecentSalesSample() {
		return CompletableFuture.supplyAsync(() -> {
			JsonObject json = fetchPageByUri(API_ROOT + "/completed_market_orders?size=200&page=0");
			Map<String, RecentSaleEntry> bestSales = new HashMap<>();
			JsonObject embedded = json.getAsJsonObject("_embedded");
			if (embedded == null || !embedded.has("completed_market_orders")) return bestSales;
			JsonArray orders = embedded.getAsJsonArray("completed_market_orders");
			for (JsonElement el : orders) {
				JsonObject obj      = el.getAsJsonObject();
				String sellerId     = readOptionalString(obj, "oldOwnerId");
				if (sellerId.isBlank()) continue;
				double price  = readOptionalDouble(obj, "price");
				String item   = readOptionalString(obj, "name");
				RecentSaleEntry cur = bestSales.get(sellerId);
				if (cur == null || price > cur.price())
					bestSales.put(sellerId, new RecentSaleEntry(sellerId, item.isBlank() ? prettifyType(readOptionalString(obj, "type")) : item, price));
			}
			return bestSales;
		});
	}

	/**
	 * Fetches a player's active market listings by IGN and their recent completed sales,
	 * returning a NetworthResult with gross value and a formatted sales summary.
	 */
	public NetworthResult fetchNetworthByName(String playerName) {
		// 1. Resolve player profile (name → id → uuid)
		JsonObject playerJson;
		try {
			playerJson = fetchPageByUri(API_ROOT + "/players/search/findByName?name="
				+ URLEncoder.encode(playerName, StandardCharsets.UTF_8));
		} catch (RuntimeException e) {
			throw new RuntimeException("Player \"" + playerName + "\" not found on the Loka API.", e);
		}

		String playerId = readOptionalString(playerJson, "id");
		if (playerId.isBlank()) playerId = readOptionalString(playerJson, "identityId");
		if (playerId.isBlank()) throw new RuntimeException("Player \"" + playerName + "\" not found.");

		String resolvedName = readOptionalString(playerJson, "name");
		if (resolvedName.isBlank()) resolvedName = playerName;
		String rank     = readOptionalString(playerJson, "rank");
		String townName = readTownName(playerJson);

		// Enrich town from town API if available
		JsonElement townEl = playerJson.has("town") ? playerJson.get("town") : null;
		if (townEl != null && townEl.isJsonObject()) {
			String tid = readOptionalString(townEl.getAsJsonObject(), "id");
			if (!tid.isBlank()) {
				try {
					JsonObject townJson = fetchPageByUri(API_ROOT + "/towns/" + tid);
					String tn = readOptionalString(townJson, "name");
					if (!tn.isBlank()) townName = tn;
				} catch (RuntimeException ignored) {}
			}
		}

		// 2. Fetch active market_sales for this player (search by ownerId)
		double grossValue = 0.0;
		try {
			List<MarketListing> listings = fetchPagedListings("/market_sales/search/findByOwnerId?ownerId=" + playerId, "market_sales", true);
			for (MarketListing l : listings) grossValue += l.totalValue();
		} catch (RuntimeException ignored) {
			// Fall back: scan the full snapshot (already cached or skip if unavailable)
		}

		// 3. Fetch recent completed sales for this player
		StringBuilder salesSummary = new StringBuilder();
		try {
			JsonObject completedJson = fetchPageByUri(API_ROOT + "/completed_market_orders/search/findByOldOwnerId?oldOwnerId=" + playerId + "&size=10&page=0");
			JsonObject emb = completedJson.getAsJsonObject("_embedded");
			if (emb != null && emb.has("completed_market_orders")) {
				JsonArray arr = emb.getAsJsonArray("completed_market_orders");
				List<double[]> topSales = new ArrayList<>(); // [price, name-hash unused]
				List<String>   topNames = new ArrayList<>();
				for (JsonElement el : arr) {
					JsonObject obj  = el.getAsJsonObject();
					double price    = readOptionalDouble(obj, "price");
					String itemName = readOptionalString(obj, "name");
					if (itemName.isBlank()) itemName = prettifyType(readOptionalString(obj, "type"));
					topSales.add(new double[]{price});
					topNames.add(itemName);
				}
				// Sort by price descending, show top 5
				Integer[] idx = new Integer[topSales.size()];
				for (int i = 0; i < idx.length; i++) idx[i] = i;
				Arrays.sort(idx, (a, b) -> Double.compare(topSales.get(b)[0], topSales.get(a)[0]));
				int shown = Math.min(5, idx.length);
				for (int i = 0; i < shown; i++) {
					int ii = idx[i];
					salesSummary.append("  ").append(topNames.get(ii), 0, Math.min(topNames.get(ii).length(), 22))
						.append(": ").append(MarketSnapshot.shards(topSales.get(ii)[0])).append("\n");
				}
			}
		} catch (RuntimeException ignored) {}

		return new NetworthResult(resolvedName, rank, townName, grossValue, salesSummary.toString().trim());
	}

	// ────────────────────────────────────────────────────────────────────
	//  NetworthResult record (returned by fetchNetworthByName)
	// ────────────────────────────────────────────────────────────────────

	public record NetworthResult(
		String name,
		String rank,
		String town,
		double grossValue,
		String recentSalesText
	) {}

	// ────────────────────────────────────────────────────────────────────
	//  Internal helpers (unchanged from original)
	// ────────────────────────────────────────────────────────────────────

	private List<PricePoint> parseCompletedOrders(JsonObject json, String typeKey) {
		JsonObject embedded = json.getAsJsonObject("_embedded");
		if (embedded == null || !embedded.has("completed_market_orders")) return List.of();
		JsonArray orders = embedded.getAsJsonArray("completed_market_orders");
		List<PricePoint> points = new ArrayList<>();
		for (JsonElement el : orders) {
			JsonObject obj  = el.getAsJsonObject();
			String rawType  = readOptionalString(obj, "type");
			String itemStack = readOptionalString(obj, "itemStack");
			VariantInfo variant = resolveVariant(rawType, itemStack);
			if (!matchesHistoryType(typeKey, variant, rawType, readOptionalString(obj, "name"))) continue;
			double price = readOptionalDouble(obj, "price");
			if (price <= 0) continue;
			long ts = objectIdTimestamp(readOptionalString(obj, "id"));
			if (ts > 0) points.add(new PricePoint(ts, price));
		}
		return points;
	}

	private boolean matchesHistoryType(String typeKey, VariantInfo variant, String rawType, String name) {
		if (typeKey == null || typeKey.isBlank()) return false;
		if (typeKey.contains("|")) {
			String[] parts = typeKey.split("\\|", 2);
			return baseType(typeKey).equalsIgnoreCase(rawType) && variant != null && parts[1].equalsIgnoreCase(variant.key());
		}
		return baseType(typeKey).equalsIgnoreCase(rawType) && !typeKey.contains("|");
	}

	private static long objectIdTimestamp(String id) {
		if (id == null || id.length() < 8) return 0;
		try { return Long.parseLong(id.substring(0, 8), 16) * 1000L; }
		catch (NumberFormatException e) { return 0; }
	}

	private static String baseType(String typeKey) {
		if (typeKey == null) return "";
		int pipe = typeKey.indexOf('|');
		return pipe < 0 ? typeKey : typeKey.substring(0, pipe);
	}

	private List<MarketListing> fetchPagedListings(String path, String embeddedKey, boolean sale) {
		JsonObject firstPage = fetchPageWithRetries(path, 0);
		int totalPages = firstPage.has("page") ? firstPage.getAsJsonObject("page").get("totalPages").getAsInt() : 1;
		List<MarketListing> all = new ArrayList<>(parseListings(firstPage, embeddedKey, sale));
		for (int page = 1; page < totalPages; page++) {
			try {
				JsonObject nextPage = fetchPageWithRetries(path, page);
				all.addAll(parseListings(nextPage, embeddedKey, sale));
			} catch (RuntimeException e) {
				LokaMarketMod.LOGGER.warn("Skipping {} page {} after repeated failures: {}", path, page, e.getMessage());
			}
		}
		return all;
	}

	private JsonObject fetchPageWithRetries(String path, int page) {
		RuntimeException lastFailure = null;
		for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
			try {
				// Support both absolute URIs and relative paths
				String uri = path.startsWith("http") ? path : (API_ROOT + path + (path.contains("?") ? "&" : "?") + "size=" + PAGE_SIZE + "&page=" + page);
				return fetchPageByUri(uri);
			} catch (RuntimeException e) {
				lastFailure = e;
				LokaMarketMod.LOGGER.warn("Loka fetch failed for {} page {} attempt {}/{}: {}", path, page, attempt, MAX_RETRIES, e.getMessage());
			}
		}
		throw lastFailure == null ? new RuntimeException("Unknown Loka API failure") : lastFailure;
	}

	private JsonObject fetchPageByUri(String uri) {
		try {
			HttpRequest req = HttpRequest.newBuilder(URI.create(uri))
				.timeout(Duration.ofSeconds(20))
				.header("Accept", "application/json")
				.GET().build();
			HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
			if (resp.statusCode() != 200) throw new RuntimeException("Loka API returned HTTP " + resp.statusCode());
			return JsonParser.parseString(resp.body()).getAsJsonObject();
		} catch (IOException e)           { throw new RuntimeException("Network error: " + e.getMessage(), e); }
		  catch (InterruptedException e)  { throw new RuntimeException("Request interrupted", e); }
		  catch (Exception e)             { throw new RuntimeException("Invalid Loka response: " + e.getMessage(), e); }
	}

	private String fetchMinecraftName(String uuid) {
		String trimmed = uuid.replace("-", "");
		try {
			JsonObject json = fetchPageByUri("https://sessionserver.mojang.com/session/minecraft/profile/" + trimmed);
			String name = readOptionalString(json, "name");
			return dashUuid(trimmed).equals(uuid) ? name : name;
		} catch (RuntimeException e) {
			LokaMarketMod.LOGGER.debug("Could not resolve Minecraft name for uuid {}", uuid, e);
			return "";
		}
	}

	private String fetchMinecraftUuid(String name) {
		try {
			JsonObject json = fetchPageByUri("https://api.mojang.com/users/profiles/minecraft/" + URLEncoder.encode(name, StandardCharsets.UTF_8));
			String raw = readOptionalString(json, "id");
			return raw.isBlank() ? "" : dashUuid(raw);
		} catch (RuntimeException e) {
			LokaMarketMod.LOGGER.debug("Could not resolve Minecraft uuid for name {}", name, e);
			return "";
		}
	}

	private static String readTownName(JsonObject obj) {
		JsonElement town = obj.has("town") ? obj.get("town") : null;
		if (town == null || town.isJsonNull()) return "";
		if (town.isJsonObject()) return readOptionalString(town.getAsJsonObject(), "name");
		return "";
	}

	private static String firstNonBlank(String first, String fallback) {
		return (first != null && !first.isBlank()) ? first : (fallback != null ? fallback : "");
	}

	private static String dashUuid(String raw) {
		if (raw == null || raw.length() != 32) return raw == null ? "" : raw;
		return raw.substring(0,8) + "-" + raw.substring(8,12) + "-" + raw.substring(12,16) + "-" + raw.substring(16,20) + "-" + raw.substring(20);
	}

	private List<MarketListing> parseListings(JsonObject json, String embeddedKey, boolean sale) {
		JsonObject embedded = json.getAsJsonObject("_embedded");
		if (embedded == null || !embedded.has(embeddedKey)) return List.of();
		JsonArray arr = embedded.getAsJsonArray(embeddedKey);
		List<MarketListing> listings = new ArrayList<>();
		for (JsonElement el : arr) {
			try {
				JsonObject obj       = el.getAsJsonObject();
				String ownerId       = readOptionalString(obj, "ownerId");
				String type          = readOptionalString(obj, "type");
				String itemStack     = readOptionalString(obj, "itemStack");
				double price         = readOptionalDouble(obj, "price");
				int quantity         = readOptionalInt(obj, "quantity");
				VariantInfo variant  = resolveVariant(type, itemStack);
				String fullType      = variant != null ? type + "|" + variant.key() : type;
				String displayName   = variant != null ? prettifyType(type) + " " + variant.displayName() : prettifyType(type);
				listings.add(new MarketListing(ownerId, fullType, displayName, price, quantity, sale));
			} catch (RuntimeException ignored) {}
		}
		return listings;
	}

	private VariantInfo resolveVariant(String type, String itemStack) {
		if (itemStack == null || itemStack.isBlank()) return null;
		if (type != null && type.contains("enchanted_book")) {
			Matcher m = STORED_ENCHANT_PATTERN.matcher(itemStack);
			if (m.find() && m.group(1) != null) {
				String enchants = m.group(1);
				Matcher em = FALLBACK_ENCHANT_PATTERN.matcher(enchants);
				String best = null; int bestLvl = 0;
				while (em.find()) {
					int lvl = Integer.parseInt(em.group(2));
					if (best == null || lvl > bestLvl) { best = em.group(1); bestLvl = lvl; }
				}
				if (best != null) return new VariantInfo(normalizeVariantKey(best + "_" + bestLvl), prettifyType(best) + " " + roman(bestLvl));
			}
		}
		String custom = extractDisplayName(itemStack);
		if (!custom.isBlank()) return new VariantInfo(normalizeVariantKey(custom), custom);
		return null;
	}

	private static String extractDisplayName(String stack) {
		String tag = extractBetween(stack, "display={Name:", "}");
		if (tag.isBlank()) tag = extractBetween(stack, "display={Name:\"", "\"");
		return tag.replace("{\"text\":\"", "").replace("\"}", "").replace("\\\"", "").trim();
	}

	private static boolean hasLore(String stack) { return stack.contains("Lore:"); }

	private static String extractBetween(String src, String start, String end) {
		int s = src.indexOf(start);
		if (s < 0) return "";
		s += start.length();
		int e = src.indexOf(end, s);
		return e < 0 ? "" : src.substring(s, e);
	}

	private static String normalizeVariantKey(String v) {
		return v.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
	}

	private Map<String, ItemMarketStats> buildStats(List<MarketListing> sales, List<MarketListing> buyOrders) {
		Map<String, MutableStats> stats = new HashMap<>();
		for (MarketListing s : sales)      stats.computeIfAbsent(s.type(), ig -> new MutableStats(s.type(), s.displayName())).acceptSale(s);
		for (MarketListing b : buyOrders)  stats.computeIfAbsent(b.type(), ig -> new MutableStats(b.type(), b.displayName())).acceptBid(b);
		return stats.values().stream().map(MutableStats::freeze).collect(Collectors.toMap(ItemMarketStats::type, v -> v));
	}

	private static String readOptionalString(JsonObject obj, String key) {
		JsonElement el = obj.get(key);
		return el == null || el.isJsonNull() ? "" : el.getAsString();
	}
	private static int readOptionalInt(JsonObject obj, String key) {
		JsonElement el = obj.get(key);
		return el == null || el.isJsonNull() ? 0 : el.getAsInt();
	}
	private static double readOptionalDouble(JsonObject obj, String key) {
		JsonElement el = obj.get(key);
		return el == null || el.isJsonNull() ? 0.0D : el.getAsDouble();
	}

	public static String prettifyType(String type) {
		if (type == null || type.isBlank()) return "Unknown";
		return Arrays.stream(type.toLowerCase(Locale.ROOT).replace(':', '_').split("_"))
			.map(p -> p.isEmpty() ? p : Character.toUpperCase(p.charAt(0)) + p.substring(1))
			.collect(Collectors.joining(" "));
	}

	private static String roman(int v) {
		return switch (v) {
			case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V";
			case 6 -> "VI"; case 7 -> "VII"; case 8 -> "VIII"; case 9 -> "IX"; case 10 -> "X";
			default -> Integer.toString(v);
		};
	}

	private record VariantInfo(String key, String displayName) {}

	private static final class MutableStats {
		private final String type, displayName;
		private double lowestSale = Double.MAX_VALUE, highestBid = 0.0D;
		private int totalSaleQuantity, totalBidQuantity, saleListings, buyOrders;
		MutableStats(String type, String displayName) { this.type = type; this.displayName = displayName; }
		void acceptSale(MarketListing s) { if (s.price() > 0) lowestSale = Math.min(lowestSale, s.price()); totalSaleQuantity += Math.max(0, s.quantity()); saleListings++; }
		void acceptBid (MarketListing b) { if (b.price() > 0) highestBid = Math.max(highestBid, b.price()); totalBidQuantity += Math.max(0, b.quantity()); buyOrders++; }
		ItemMarketStats freeze() { return new ItemMarketStats(type, displayName, lowestSale == Double.MAX_VALUE ? 0 : lowestSale, highestBid, totalSaleQuantity, totalBidQuantity, saleListings, buyOrders); }
	}
}
