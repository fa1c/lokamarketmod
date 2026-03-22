package com.lokamarket.client.model;

public record MarketListing(
	String id,
	String ownerId,
	String type,
	String displayName,
	String itemStack,
	double price,
	int quantity,
	int stackSize,
	boolean sale
) {
	public double totalValue() {
		return price * Math.max(1, quantity);
	}
}
