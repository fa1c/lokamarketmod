package com.lokamarket.client.config;

import com.lokamarket.client.data.LokaMarketSettings;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_4185;
import net.minecraft.class_437;

public class LokaMarketSettingsScreen extends class_437 {
	private final class_437 parent;
	private final LokaMarketSettings settings;

	public LokaMarketSettingsScreen(class_437 parent) {
		super(class_2561.method_43470("Loka Market Settings"));
		this.parent = parent;
		this.settings = LokaMarketSettings.get();
	}

	@Override
	protected void method_25426() {
		int x = field_22789 / 2 - 110;
		int y = field_22790 / 2 - 84;
		method_37063(toggleButton(x, y, () -> "HUD Overlay", settings.hudEnabled, value -> settings.hudEnabled = value));
		method_37063(toggleButton(x, y + 24, () -> "Auto Refresh", settings.autoRefreshEnabled, value -> settings.autoRefreshEnabled = value));
		method_37063(toggleButton(x, y + 48, () -> "Show HUD While Loading", settings.showHudWhileLoading, value -> settings.showHudWhileLoading = value));
		method_37063(toggleButton(x, y + 72, () -> "Rate Limit Warnings", settings.showRateLimitWarnings, value -> settings.showRateLimitWarnings = value));
		method_37063(class_4185.method_46430(graphRangeText(), button -> {
			settings.cycleGraphRange();
			button.method_25355(graphRangeText());
		}).method_46434(x, y + 96, 220, 20).method_46431());
		method_37063(class_4185.method_46430(class_2561.method_43470("Done"), button -> {
			settings.save();
			field_22787.method_1507(parent);
		}).method_46434(x, y + 126, 220, 20).method_46431());
	}

	private class_4185 toggleButton(int x, int y, LabelSupplier label, boolean current, ToggleConsumer consumer) {
		return class_4185.method_46430(buttonText(label.get(), current), button -> {
			boolean next = !readState(button.method_25369().getString());
			consumer.accept(next);
			button.method_25355(buttonText(label.get(), next));
		}).method_46434(x, y, 220, 20).method_46431();
	}

	private class_2561 graphRangeText() {
		return class_2561.method_43470("Default Graph Range: " + settings.normalizedGraphRange().toUpperCase());
	}

	private static boolean readState(String text) {
		return text.endsWith("ON");
	}

	private static class_2561 buttonText(String label, boolean state) {
		return class_2561.method_43470(label + ": " + (state ? "ON" : "OFF"));
	}

	@Override
	public void method_25394(class_332 guiGraphics, int mouseX, int mouseY, float partialTick) {
		method_52752(guiGraphics);
		guiGraphics.method_25294(0, 0, field_22789, field_22790, 0xE90C1118);
		guiGraphics.method_25294(field_22789 / 2 - 142, field_22790 / 2 - 116, field_22789 / 2 + 142, field_22790 / 2 + 96, 0xF01A2431);
		super.method_25394(guiGraphics, mouseX, mouseY, partialTick);
		guiGraphics.method_27534(field_22793, field_22785, field_22789 / 2, field_22790 / 2 - 104, 0xF6D66B);
		guiGraphics.method_27534(field_22793, class_2561.method_43470("Dashboard keybind: L  |  Command: /lokamarket"), field_22789 / 2, field_22790 / 2 - 88, 0xC7D8E6);
		guiGraphics.method_27534(field_22793, class_2561.method_43470("Cycle the graph range to set the default chart window."), field_22789 / 2, field_22790 / 2 - 72, 0x9FB6CA);
	}

	@FunctionalInterface
	private interface ToggleConsumer {
		void accept(boolean value);
	}

	@FunctionalInterface
	private interface LabelSupplier {
		String get();
	}
}
