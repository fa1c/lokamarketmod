package com.lokamarket.client.model;

public record LokaPlayerProfile(
	String id,
	String uuid,
	String name,
	String rank,
	String townName
) {
	public String displayName() {
		if (name != null && !name.isBlank()) {
			return name;
		}
		return "Unknown Player";
	}
}
