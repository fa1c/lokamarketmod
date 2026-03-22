package com.lokamarket;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LokaMarketMod implements ModInitializer {
	public static final String MOD_ID = "lokamarket";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Loka Market Tracker loaded.");
	}
}
