package com.lokamarket.client;

import com.lokamarket.LokaMarketMod;
import com.lokamarket.client.config.LokaMarketSettingsScreen;
import com.lokamarket.client.ui.MarketDashboardScreen;
import com.mojang.brigadier.Command;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.class_2561;
import net.minecraft.class_304;
import net.minecraft.class_3675;
import org.lwjgl.glfw.GLFW;

public class LokaMarketClient implements ClientModInitializer {
	private static final MarketTrackerService MARKET_SERVICE = new MarketTrackerService();

	@Override
	public void onInitializeClient() {
		class_304 openDashboard = KeyBindingHelper.registerKeyBinding(new class_304(
			"key.lokamarket.open_dashboard",
			class_3675.class_307.field_1668,
			GLFW.GLFW_KEY_L,
			class_304.class_11900.field_62556
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			MARKET_SERVICE.tick(client);
			while (openDashboard.method_1436()) {
				client.method_1507(new MarketDashboardScreen(MARKET_SERVICE));
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
			ClientCommandManager.literal("lokamarket")
				.executes(context -> {
					context.getSource().getClient().method_1507(new MarketDashboardScreen(MARKET_SERVICE));
					return Command.SINGLE_SUCCESS;
				})
				.then(ClientCommandManager.literal("refresh")
					.executes(context -> {
						MARKET_SERVICE.refresh(context.getSource().getClient(), true);
						return Command.SINGLE_SUCCESS;
					}))
				.then(ClientCommandManager.literal("status")
					.executes(context -> {
						context.getSource().sendFeedback(class_2561.method_43470(MARKET_SERVICE.statusLine()));
						return Command.SINGLE_SUCCESS;
					}))
				.then(ClientCommandManager.literal("settings")
					.executes(context -> {
						context.getSource().getClient().method_1507(new LokaMarketSettingsScreen(context.getSource().getClient().field_1755));
						return Command.SINGLE_SUCCESS;
					}))
		));

		LokaMarketMod.LOGGER.info("Loka Market client initialized. Dashboard keybind is L.");
	}
}
