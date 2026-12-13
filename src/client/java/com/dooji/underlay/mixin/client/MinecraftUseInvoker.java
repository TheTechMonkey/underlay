package com.dooji.underlay.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.Minecraft;

/** Lets the client self-test press right-click through the game's own code path. */
@Mixin(Minecraft.class)
public interface MinecraftUseInvoker {
	@Invoker("startUseItem")
	void underlay$startUseItem();
}
