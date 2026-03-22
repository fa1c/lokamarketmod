package com.lokamarket.client.model;

import java.text.DecimalFormat;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public record MarketSnapshot(
	Instant fetchedAt,
	List<MarketListing> sales,
	List<MarketListing> buyOrders,
	Map<String, ItemMarketStats> stats
) {
	private static final DecimalFormat SHARD_FORMAT = new DecimalFormat("#,##0.##");

	public List<ItemMarketStats> mostExpensive(int limit) {
		return stats.values().stream()
			.filter(stat -> stat.lowestSale() > 0.0D)
			.sorted(Comparator.comparingDouble(ItemMarketStats::lowestSale).reversed())
			.limit(limit)
			.toList();
	}

	public List<ItemMarketStats> lowestValue(int limit) {
		return stats.values().stream()
			.filter(stat -> stat.lowestSale() > 0.0D)
			.sorted(Comparator.comparingDouble(ItemMarketStats::lowestSale))
			.limit(limit)
			.toList();
	}

	public List<ItemMarketStats> bestFlip(int limit) {
		return stats.values().stream()
			.filter(stat -> stat.lowestSale() > 0.0D && stat.highestBid() > 0.0D)
			.sorted(Comparator.comparingDouble(ItemMarketStats::flipProfit).reversed())
			.limit(limit)
			.toList();
	}

	public List<ItemMarketStats> highestVolume(int limit) {
		return stats.values().stream()
			.sorted(Comparator.comparingInt((ItemMarketStats stat) -> stat.totalSaleQuantity() + stat.totalBidQuantity()).reversed())
			.limit(limit)
			.toList();
	}

	public static String shards(double value) {
		return SHARD_FORMAT.format(Math.max(0.0D, value)) + " shards";
	}

	@Deprecated
	public static String coins(double value) {
		return shards(value);
	}
}
