package net.runelite.musicplayer;

import java.io.File;

/** A downloaded song: Music/&lt;artist&gt;/&lt;title&gt;.m4a */
final class Song
{
	final File file;
	final String artist, title;

	Song(File file)
	{
		this.file = file;
		File dir = file.getParentFile();
		this.artist = dir == null ? "" : dir.getName();
		String n = file.getName();
		this.title = n.endsWith(".m4a") ? n.substring(0, n.length() - 4) : n;
	}

	@Override
	public boolean equals(Object o)
	{
		return o instanceof Song && ((Song) o).file.equals(file);
	}

	@Override
	public int hashCode()
	{
		return file.hashCode();
	}
}
