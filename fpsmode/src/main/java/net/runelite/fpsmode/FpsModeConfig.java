package net.runelite.fpsmode;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup("fpsmode")
public interface FpsModeConfig extends Config
{
	@Range(min = 1, max = 100)
	@ConfigItem(keyName = "sensitivity", name = "Mouse sensitivity", description = "How fast the mouse turns the view", position = 0)
	default int sensitivity()
	{
		return 35;
	}

	@ConfigItem(keyName = "invertY", name = "Invert look up/down", description = "Mouse up looks down", position = 1)
	default boolean invertY()
	{
		return false;
	}

	@ConfigItem(keyName = "lockMouse", name = "Lock mouse", description = "Hide and lock the mouse while FPS mode is on, so turning never stops at the screen edge", position = 2)
	default boolean lockMouse()
	{
		return true;
	}
}
