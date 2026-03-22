package com.lokamarket.client.model;

public record PricePoint(
	long timestamp,
	double lowestSale,
	double highestBid,
	double midPrice
) {
}
