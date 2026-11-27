package com.luckygambler;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public class LuckyGambler implements ModInitializer {
	public static final String MOD_ID = "luckygambler";

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register(
			(dispatcher, registryAccess, environment) -> GambleCommand.register(dispatcher)
		);

		// Never lose items: hand the wager back if a player leaves with the screen open.
		ServerPlayConnectionEvents.DISCONNECT.register(
			(handler, server) -> GambleSession.onDisconnect(handler.getPlayer())
		);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> GambleSession.clearAll());
	}
}
