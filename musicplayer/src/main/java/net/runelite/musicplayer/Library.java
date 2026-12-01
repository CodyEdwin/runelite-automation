package net.runelite.musicplayer;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Songs in the music folder (one folder per artist) and the playlists saved next to them. */
final class Library
{
	private static final Logger log = LoggerFactory.getLogger(Library.class);
	private static final String PLAYLISTS = ".runelite-playlists.json";
	final File root;
	private final Gson gson;
	private List<Song> songs = new ArrayList<>();
	/** name -> paths relative to root */
	private Map<String, List<String>> playlists = new LinkedHashMap<>();

	Library(File root, Gson gson)
	{
		this.root = root;
		this.gson = gson;
		loadPlaylists();
	}

	/** /sdcard/Music on Android, ~/Music elsewhere, unless a folder is set. */
	static File defaultRoot()
	{
		String ext = System.getenv("EXTERNAL_STORAGE");
		File sd = new File(ext != null && !ext.isEmpty() ? ext : "/sdcard");
		if (new File(sd, "Android").isDirectory())
		{
			return new File(sd, "Music");
		}
		return new File(System.getProperty("user.home"), "Music");
	}

	synchronized List<Song> songs()
	{
		return new ArrayList<>(songs);
	}

	synchronized void refresh()
	{
		List<Song> out = new ArrayList<>();
		File[] artists = root.listFiles(File::isDirectory);
		if (artists != null)
		{
			for (File a : artists)
			{
				File[] files = a.listFiles((d, n) -> n.endsWith(".m4a"));
				if (files != null)
				{
					for (File f : files)
					{
						out.add(new Song(f));
					}
				}
			}
		}
		out.sort(Comparator.comparing((Song s) -> s.artist.toLowerCase()).thenComparing(s -> s.title.toLowerCase()));
		songs = out;
	}

	synchronized boolean delete(Song s)
	{
		if (!s.file.delete() && s.file.exists())
		{
			return false;
		}
		File dir = s.file.getParentFile();
		String[] left = dir == null ? null : dir.list();
		if (left != null && left.length == 0)
		{
			dir.delete();
		}
		String rel = rel(s);
		for (List<String> p : playlists.values())
		{
			p.remove(rel);
		}
		savePlaylists();
		refresh();
		return true;
	}

	/** Where a download of this artist/title goes. */
	File target(String artist, String title)
	{
		return new File(new File(root, safe(artist.isEmpty() ? "Unknown artist" : artist)), safe(title) + ".m4a");
	}

	static String safe(String s)
	{
		String t = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
		while (t.startsWith("."))
		{
			t = t.substring(1);
		}
		if (t.length() > 100)
		{
			t = t.substring(0, 100).trim();
		}
		return t.isEmpty() ? "Untitled" : t;
	}

	private String rel(Song s)
	{
		return root.toPath().relativize(s.file.toPath()).toString().replace('\\', '/');
	}

	// ---- playlists ----

	synchronized List<String> playlistNames()
	{
		return new ArrayList<>(playlists.keySet());
	}

	synchronized List<Song> playlist(String name)
	{
		List<Song> out = new ArrayList<>();
		List<String> p = playlists.get(name);
		if (p != null)
		{
			for (String rel : p)
			{
				File f = new File(root, rel);
				if (f.isFile())
				{
					out.add(new Song(f));
				}
			}
		}
		return out;
	}

	synchronized boolean createPlaylist(String name)
	{
		if (name == null || name.trim().isEmpty() || playlists.containsKey(name.trim()))
		{
			return false;
		}
		playlists.put(name.trim(), new ArrayList<>());
		savePlaylists();
		return true;
	}

	synchronized void deletePlaylist(String name)
	{
		playlists.remove(name);
		savePlaylists();
	}

	synchronized void addToPlaylist(String name, Song s)
	{
		List<String> p = playlists.computeIfAbsent(name, k -> new ArrayList<>());
		String rel = rel(s);
		if (!p.contains(rel))
		{
			p.add(rel);
			savePlaylists();
		}
	}

	synchronized void removeFromPlaylist(String name, Song s)
	{
		List<String> p = playlists.get(name);
		if (p != null && p.remove(rel(s)))
		{
			savePlaylists();
		}
	}

	synchronized void move(String name, Song s, int delta)
	{
		List<String> p = playlists.get(name);
		int i = p == null ? -1 : p.indexOf(rel(s));
		int j = i + delta;
		if (i >= 0 && j >= 0 && j < p.size())
		{
			p.set(i, p.get(j));
			p.set(j, rel(s));
			savePlaylists();
		}
	}

	private void loadPlaylists()
	{
		File f = new File(root, PLAYLISTS);
		if (!f.isFile())
		{
			return;
		}
		try (Reader r = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8))
		{
			Map<String, List<String>> m = gson.fromJson(r, new TypeToken<LinkedHashMap<String, List<String>>>()
			{
			}.getType());
			if (m != null)
			{
				playlists = m;
			}
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("Music Player: can't read playlists", e);
		}
	}

	private void savePlaylists()
	{
		root.mkdirs();
		File f = new File(root, PLAYLISTS);
		File tmp = new File(root, PLAYLISTS + ".tmp");
		try (Writer w = Files.newBufferedWriter(tmp.toPath(), StandardCharsets.UTF_8))
		{
			gson.toJson(playlists, w);
		}
		catch (IOException e)
		{
			log.warn("Music Player: can't save playlists", e);
			return;
		}
		if (!tmp.renameTo(f))
		{
			f.delete();
			tmp.renameTo(f);
		}
	}
}
