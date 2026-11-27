package com.luckygambler;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

public class LuckyGambler implements ModInitializer {
	public static final String MOD_ID = "luckygambler";

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register(
			(dispatcher, registryAccess, environment) -> GambleCommand.register(dispatcher)
		);
	}
}
