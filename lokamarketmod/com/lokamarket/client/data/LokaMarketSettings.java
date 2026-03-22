package com.lokamarket.client.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.lokamarket.LokaMarketMod;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

public final class LokaMarketSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("lokamarket-settings.json");
	private static LokaMarketSettings instance;
	private static final List<String> GRAPH_RANGE_OPTIONS = List.of("24h", "7d", "14d", "6mo", "1y", "3y", "5y", "all");

	public boolean hudEnabled = true;
	public boolean autoRefreshEnabled = true;
	public boolean showHudWhileLoading = true;
	public boolean showRateLimitWarnings = true;
	public String defaultGraphRange = "7d";

	public static LokaMarketSettings get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	public void save() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException exception) {
			LokaMarketMod.LOGGER.warn("Failed to save Loka Market settings", exception);
		}
	}

	public void cycleGraphRange() {
		int index = GRAPH_RANGE_OPTIONS.indexOf(normalizedGraphRange());
		defaultGraphRange = GRAPH_RANGE_OPTIONS.get(Math.floorMod(index + 1, GRAPH_RANGE_OPTIONS.size()));
	}

	public String normalizedGraphRange() {
		return GRAPH_RANGE_OPTIONS.contains(defaultGraphRange) ? defaultGraphRange : "7d";
	}

	private static LokaMarketSettings load() {
		if (!Files.exists(CONFIG_PATH)) {
			return new LokaMarketSettings();
		}

		try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
			LokaMarketSettings settings = GSON.fromJson(reader, LokaMarketSettings.class);
			if (settings == null) {
				return new LokaMarketSettings();
			}
			settings.defaultGraphRange = settings.normalizedGraphRange();
			return settings;
		} catch (IOException exception) {
			LokaMarketMod.LOGGER.warn("Failed to load Loka Market settings", exception);
			return new LokaMarketSettings();
		}
	}
}
