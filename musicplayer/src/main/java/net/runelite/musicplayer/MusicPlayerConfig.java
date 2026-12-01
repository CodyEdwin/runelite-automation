package net.runelite.musicplayer;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(MusicPlayerConfig.GROUP)
public interface MusicPlayerConfig extends Config
{
	String GROUP = "musicplayer";

	@ConfigItem(keyName = "folder", name = "Music folder", position = 1,
		description = "Where songs are saved (one folder per artist). Empty: /sdcard/Music on Android, ~/Music on desktop. Restart the plugin after changing.")
	default String folder()
	{
		return "";
	}

	@ConfigItem(keyName = "volume", name = "Volume", hidden = true, description = "")
	default int volume()
	{
		return 70;
	}

	@ConfigItem(keyName = "shuffle", name = "Shuffle", hidden = true, description = "")
	default boolean shuffle()
	{
		return false;
	}

	@ConfigItem(keyName = "repeat", name = "Repeat", hidden = true, description = "")
	default int repeat()
	{
		return 1;
	}
}
