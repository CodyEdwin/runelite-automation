package net.runelite.musicplayer;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Color;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import okhttp3.OkHttpClient;

@PluginDescriptor(
	name = "Music Player",
	description = "Search YouTube, download songs and play them with playlists",
	tags = {"music", "youtube", "player", "playlist", "song"}
)
public class MusicPlayerPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(MusicPlayerPlugin.class);
	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private Gson gson;

	@Inject
	private MusicPlayerConfig config;

	@Inject
	private ConfigManager configManager;

	private NavigationButton navButton;
	private MusicPanel panel;
	Library library;
	Player player;
	YouTube youtube;
	ExecutorService executor;

	@Provides
	MusicPlayerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(MusicPlayerConfig.class);
	}

	@Override
	protected void startUp()
	{
		String folder = config.folder().trim();
		library = new Library(folder.isEmpty() ? Library.defaultRoot() : new File(folder), gson);
		player = new Player(() ->
		{
			MusicPanel p = panel;
			if (p != null)
			{
				SwingUtilities.invokeLater(p::playerChanged);
			}
		});
		player.volume = Math.max(0, Math.min(100, config.volume())) / 100f;
		player.shuffle = config.shuffle();
		player.repeat = Math.max(0, Math.min(2, config.repeat()));
		// RuneLite's client stamps its own User-Agent on every request; YouTube gets a browser one.
		OkHttpClient.Builder b = okHttpClient.newBuilder();
		b.interceptors().clear();
		b.networkInterceptors().clear();
		youtube = new YouTube(b.build());
		executor = Executors.newFixedThreadPool(3, r ->
		{
			Thread t = new Thread(r, "Music Player worker");
			t.setDaemon(true);
			return t;
		});
		panel = new MusicPanel(this);
		navButton = NavigationButton.builder()
			.tooltip("Music Player")
			.icon(Icons.image("note", 16, new Color(255, 200, 70)))
			.priority(9)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		executor.submit(() ->
		{
			library.refresh();
			SwingUtilities.invokeLater(panel::libraryChanged);
		});
	}

	@Override
	protected void shutDown()
	{
		player.stop();
		executor.shutdownNow();
		clientToolbar.removeNavigation(navButton);
		panel = null;
	}

	void saveSettings()
	{
		configManager.setConfiguration(MusicPlayerConfig.GROUP, "volume", Math.round(player.volume * 100));
		configManager.setConfiguration(MusicPlayerConfig.GROUP, "shuffle", player.shuffle);
		configManager.setConfiguration(MusicPlayerConfig.GROUP, "repeat", player.repeat);
	}
}
