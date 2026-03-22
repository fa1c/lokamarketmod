package com.lokamarket.client.model;

public record RecentSaleEntry(
	String sellerId,
	String itemName,
	double price
) {
}
