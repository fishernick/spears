package dev.spearsuite;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;

public final class Compat {
	private Compat() {
	}

	public static Screen screen(Minecraft mc) {
		return mc.screen;
	}

	public static void setScreen(Minecraft mc, Screen screen) {
		mc.setScreen(screen);
	}

	public static boolean hudHidden(Minecraft mc) {
		return mc.options.hideGui;
	}

	public static ChatComponent chat(Minecraft mc) {
		return mc.gui.getChat();
	}
}
