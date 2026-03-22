package com.lokamarket.client.model;

public record PlayerMarketEntry(
	String ownerId,
	String displayName,
	int activeListings,
	double currentValue,
	String topItemName,
	double topItemValue
) {
}
