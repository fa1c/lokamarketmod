package com.lokamarket.client.model;

public record ItemMarketStats(
	String type,
	String displayName,
	double lowestSale,
	double highestBid,
	int totalSaleQuantity,
	int totalBidQuantity,
	int saleListings,
	int buyOrders
) {
	public double spread() {
		if (lowestSale <= 0.0D || highestBid <= 0.0D) {
			return 0.0D;
		}
		return Math.max(0.0D, highestBid - lowestSale);
	}

	public double flipProfit() {
		return spread();
	}

	public double flipPercent() {
		if (lowestSale <= 0.0D) {
			return 0.0D;
		}
		return Math.max(0.0D, (flipProfit() / lowestSale) * 100.0D);
	}

	public double midPrice() {
		if (lowestSale <= 0.0D) {
			return Math.max(0.0D, highestBid);
		}
		if (highestBid <= 0.0D) {
			return Math.max(0.0D, lowestSale);
		}
		return Math.max(0.0D, (lowestSale + highestBid) / 2.0D);
	}
}
