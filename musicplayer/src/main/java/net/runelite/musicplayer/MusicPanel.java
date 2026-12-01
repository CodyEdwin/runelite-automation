package net.runelite.musicplayer;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/** Side panel: Search (YouTube), Library, Playlists, and the player controls along the bottom. */
final class MusicPanel extends PluginPanel
{
	private static final Color GOLD = new Color(255, 200, 70);
	private static final Color TEXT = ColorScheme.LIGHT_GRAY_COLOR;
	private static final Color DIM = ColorScheme.MEDIUM_GRAY_COLOR;
	private static final Color ROW = ColorScheme.DARKER_GRAY_COLOR;
	private static final Color PLAYING = new Color(90, 200, 110);

	private final MusicPlayerPlugin plugin;
	private final Library lib;
	private final Player player;

	private final CardLayout cards = new CardLayout();
	private final JPanel center = new JPanel(cards);

	// search
	private final JTextField query = new JTextField();
	private final JComboBox<String> filter = new JComboBox<>();
	private final JLabel searchStatus = label("Search YouTube for songs to download.", DIM);
	private final JPanel results = column();
	private final Map<String, String> downloading = new HashMap<>();
	private List<YouTube.Result> lastResults = new ArrayList<>();

	// library
	private final JTextField libFilter = new JTextField();
	private final JLabel libStatus = label("", DIM);
	private final JPanel libList = column();

	// playlists
	private final JComboBox<String> playlistBox = new JComboBox<>();
	private final JPanel plList = column();
	private boolean fillingBox;

	// now playing
	private final JLabel npTitle = label("Nothing playing", TEXT);
	private final JLabel npArtist = label(" ", DIM);
	private final JLabel npTime = label("0:00 / 0:00", DIM);
	private final JSlider seek = new JSlider(0, 1000, 0);
	private final JSlider volume = new JSlider(0, 100, 70);
	private final JButton playBtn = iconButton("play", "Play / pause");
	private final JButton shuffleBtn = iconButton("shuffle", "Shuffle");
	private final JButton repeatBtn = iconButton("repeat", "Repeat");
	private boolean settingSeek;
	private Song shownSong;

	MusicPanel(MusicPlayerPlugin plugin)
	{
		super(false);
		this.plugin = plugin;
		this.lib = plugin.library;
		this.player = plugin.player;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel tabs = new JPanel(new GridLayout(1, 3, 3, 0));
		tabs.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
		tabs.setOpaque(false);
		ButtonGroup group = new ButtonGroup();
		for (String t : new String[]{"Search", "Library", "Playlists"})
		{
			JToggleButton b = new JToggleButton(t);
			b.setFont(FontManager.getRunescapeSmallFont());
			b.setFocusable(false);
			b.addActionListener(e -> cards.show(center, t));
			group.add(b);
			tabs.add(b);
			if (t.equals("Library"))
			{
				b.setSelected(true);
			}
		}
		add(tabs, BorderLayout.NORTH);

		center.setOpaque(false);
		center.add(searchCard(), "Search");
		center.add(libraryCard(), "Library");
		center.add(playlistCard(), "Playlists");
		cards.show(center, "Library");
		add(center, BorderLayout.CENTER);
		add(playerBar(), BorderLayout.SOUTH);
		playerChanged();
	}

	// ---------------------------------------------------------------- search

	private JComponent searchCard()
	{
		JPanel top = column();
		top.setBorder(BorderFactory.createEmptyBorder(0, 6, 4, 6));
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		query.addActionListener(e -> search());
		row.add(query, BorderLayout.CENTER);
		JButton go = iconButton("search", "Search");
		go.addActionListener(e -> search());
		row.add(go, BorderLayout.EAST);
		top.add(row);
		top.add(Box.createVerticalStrut(4));
		for (String[] f : YouTube.FILTERS)
		{
			filter.addItem(f[0]);
		}
		filter.setFocusable(false);
		top.add(filter);
		top.add(Box.createVerticalStrut(4));
		searchStatus.setAlignmentX(LEFT_ALIGNMENT);
		top.add(searchStatus);
		return card(top, results);
	}

	private void search()
	{
		String q = query.getText().trim();
		if (q.isEmpty())
		{
			return;
		}
		String f = YouTube.FILTERS[Math.max(0, filter.getSelectedIndex())][1];
		searchStatus.setText("Searching...");
		plugin.executor.submit(() ->
		{
			try
			{
				List<YouTube.Result> r = plugin.youtube.search(q, f);
				SwingUtilities.invokeLater(() ->
				{
					lastResults = r;
					searchStatus.setText(r.size() + " results");
					showResults();
				});
			}
			catch (Exception e)
			{
				SwingUtilities.invokeLater(() -> searchStatus.setText("Search failed: " + e.getMessage()));
			}
		});
	}

	private void showResults()
	{
		results.removeAll();
		for (YouTube.Result r : lastResults)
		{
			File target = lib.target(r.artist, r.title);
			String state = downloading.get(r.url);
			JComponent action;
			if (state != null)
			{
				action = label(state, GOLD);
			}
			else if (target.isFile())
			{
				JButton play = iconButton("play", "Play");
				play.addActionListener(e -> playFile(target));
				action = play;
			}
			else
			{
				JButton get = iconButton("down", "Download");
				get.addActionListener(e -> download(r));
				action = get;
			}
			results.add(row(r.title, r.artist + (r.seconds > 0 ? "  ·  " + time(r.seconds) : ""), TEXT, null, action));
		}
		results.revalidate();
		results.repaint();
	}

	private void download(YouTube.Result r)
	{
		downloading.put(r.url, "0%");
		showResults();
		plugin.executor.submit(() ->
		{
			try
			{
				plugin.youtube.download(r, lib, pct -> SwingUtilities.invokeLater(() ->
				{
					downloading.put(r.url, pct + "%");
					showResults();
				}));
				lib.refresh();
				SwingUtilities.invokeLater(() ->
				{
					downloading.remove(r.url);
					searchStatus.setText("Downloaded " + r.title);
					showResults();
					libraryChanged();
				});
			}
			catch (Exception e)
			{
				SwingUtilities.invokeLater(() ->
				{
					downloading.remove(r.url);
					searchStatus.setText("Download failed: " + e.getMessage());
					showResults();
				});
			}
		});
	}

	private void playFile(File f)
	{
		List<Song> all = lib.songs();
		for (int i = 0; i < all.size(); i++)
		{
			if (all.get(i).file.equals(f))
			{
				player.play(all, i);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- library

	private JComponent libraryCard()
	{
		JPanel top = column();
		top.setBorder(BorderFactory.createEmptyBorder(0, 6, 4, 6));
		libFilter.setToolTipText("Filter songs");
		libFilter.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				libraryChanged();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				libraryChanged();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				libraryChanged();
			}
		});
		top.add(libFilter);
		top.add(Box.createVerticalStrut(4));
		JPanel row = new JPanel(new BorderLayout());
		row.setOpaque(false);
		row.add(libStatus, BorderLayout.CENTER);
		JButton playAll = iconButton("play", "Play all");
		playAll.addActionListener(e -> player.play(filtered(), 0));
		JButton shuffleAll = iconButton("shuffle", "Shuffle all");
		shuffleAll.addActionListener(e ->
		{
			List<Song> s = filtered();
			player.shuffle = true;
			plugin.saveSettings();
			player.play(s, (int) (Math.random() * s.size()));
		});
		JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
		btns.setOpaque(false);
		btns.add(playAll);
		btns.add(shuffleAll);
		row.add(btns, BorderLayout.EAST);
		top.add(row);
		return card(top, libList);
	}

	private List<Song> filtered()
	{
		String f = libFilter.getText().trim().toLowerCase();
		List<Song> out = new ArrayList<>();
		for (Song s : lib.songs())
		{
			if (f.isEmpty() || s.title.toLowerCase().contains(f) || s.artist.toLowerCase().contains(f))
			{
				out.add(s);
			}
		}
		return out;
	}

	void libraryChanged()
	{
		List<Song> songs = filtered();
		libStatus.setText(songs.size() + " songs");
		libList.removeAll();
		if (songs.isEmpty())
		{
			libList.add(label(lib.songs().isEmpty() ? "No songs yet. Download some from Search. Folder: " + lib.root : "No matches.", DIM));
		}
		Song cur = player.current();
		for (int i = 0; i < songs.size(); i++)
		{
			Song s = songs.get(i);
			int idx = i;
			JButton add = iconButton("plus", "Add to playlist");
			add.addActionListener(e -> addToPlaylistMenu(add, s));
			JButton del = iconButton("x", "Delete");
			del.addActionListener(e ->
			{
				if (JOptionPane.showConfirmDialog(this, "Delete " + s.title + "?", "Music Player",
					JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION)
				{
					player.removed(s);
					lib.delete(s);
					libraryChanged();
					playlistsChanged();
					showResults();
				}
			});
			libList.add(row(s.title, s.artist, s.equals(cur) ? PLAYING : TEXT, () -> player.play(songs, idx), add, del));
		}
		libList.revalidate();
		libList.repaint();
		playlistsChanged();
	}

	private void addToPlaylistMenu(JComponent at, Song s)
	{
		JPopupMenu menu = new JPopupMenu();
		for (String name : lib.playlistNames())
		{
			JMenuItem it = new JMenuItem(name);
			it.addActionListener(e ->
			{
				lib.addToPlaylist(name, s);
				playlistsChanged();
			});
			menu.add(it);
		}
		JMenuItem create = new JMenuItem("New playlist...");
		create.addActionListener(e ->
		{
			String name = newPlaylist();
			if (name != null)
			{
				lib.addToPlaylist(name, s);
				playlistsChanged();
			}
		});
		menu.add(create);
		menu.show(at, 0, at.getHeight());
	}

	private String newPlaylist()
	{
		String name = JOptionPane.showInputDialog(this, "Playlist name:", "New playlist", JOptionPane.PLAIN_MESSAGE);
		if (name == null || name.trim().isEmpty())
		{
			return null;
		}
		name = name.trim();
		lib.createPlaylist(name);
		playlistsChanged();
		playlistBox.setSelectedItem(name);
		return name;
	}

	// ---------------------------------------------------------------- playlists

	private JComponent playlistCard()
	{
		JPanel top = column();
		top.setBorder(BorderFactory.createEmptyBorder(0, 6, 4, 6));
		JPanel row = new JPanel(new BorderLayout(3, 0));
		row.setOpaque(false);
		playlistBox.setFocusable(false);
		playlistBox.addActionListener(e ->
		{
			if (!fillingBox)
			{
				showPlaylist();
			}
		});
		row.add(playlistBox, BorderLayout.CENTER);
		JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
		btns.setOpaque(false);
		JButton create = iconButton("plus", "New playlist");
		create.addActionListener(e -> newPlaylist());
		JButton remove = iconButton("x", "Delete playlist");
		remove.addActionListener(e ->
		{
			String name = (String) playlistBox.getSelectedItem();
			if (name != null && JOptionPane.showConfirmDialog(this, "Delete playlist " + name + "? (The songs stay.)",
				"Music Player", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION)
			{
				lib.deletePlaylist(name);
				playlistsChanged();
			}
		});
		btns.add(create);
		btns.add(remove);
		row.add(btns, BorderLayout.EAST);
		top.add(row);
		top.add(Box.createVerticalStrut(4));
		JPanel play = new JPanel(new GridLayout(1, 2, 4, 0));
		play.setOpaque(false);
		JButton playAll = new JButton("Play", Icons.icon("play", TEXT));
		playAll.addActionListener(e -> player.play(currentPlaylist(), 0));
		JButton shuffleAll = new JButton("Shuffle", Icons.icon("shuffle", TEXT));
		shuffleAll.addActionListener(e ->
		{
			List<Song> s = currentPlaylist();
			player.shuffle = true;
			plugin.saveSettings();
			player.play(s, (int) (Math.random() * s.size()));
		});
		for (JButton b : new JButton[]{playAll, shuffleAll})
		{
			b.setFocusable(false);
			b.setFont(FontManager.getRunescapeSmallFont());
			play.add(b);
		}
		top.add(play);
		return card(top, plList);
	}

	private List<Song> currentPlaylist()
	{
		String name = (String) playlistBox.getSelectedItem();
		return name == null ? new ArrayList<>() : lib.playlist(name);
	}

	private void playlistsChanged()
	{
		Object sel = playlistBox.getSelectedItem();
		fillingBox = true;
		playlistBox.removeAllItems();
		for (String n : lib.playlistNames())
		{
			playlistBox.addItem(n);
		}
		if (sel != null)
		{
			playlistBox.setSelectedItem(sel);
		}
		fillingBox = false;
		showPlaylist();
	}

	private void showPlaylist()
	{
		plList.removeAll();
		String name = (String) playlistBox.getSelectedItem();
		List<Song> songs = currentPlaylist();
		if (name == null)
		{
			plList.add(label("No playlists. Tap + to make one, or + on a song in Library.", DIM));
		}
		else if (songs.isEmpty())
		{
			plList.add(label("Empty. Add songs with + in Library.", DIM));
		}
		Song cur = player.current();
		for (int i = 0; i < songs.size(); i++)
		{
			Song s = songs.get(i);
			int idx = i;
			JButton up = iconButton("up", "Move up");
			up.addActionListener(e ->
			{
				lib.move(name, s, -1);
				showPlaylist();
			});
			JButton dn = iconButton("dn", "Move down");
			dn.addActionListener(e ->
			{
				lib.move(name, s, 1);
				showPlaylist();
			});
			JButton rm = iconButton("x", "Remove from playlist");
			rm.addActionListener(e ->
			{
				lib.removeFromPlaylist(name, s);
				showPlaylist();
			});
			plList.add(row(s.title, s.artist, s.equals(cur) ? PLAYING : TEXT, () -> player.play(songs, idx), up, dn, rm));
		}
		plList.revalidate();
		plList.repaint();
	}

	// ---------------------------------------------------------------- player bar

	private JComponent playerBar()
	{
		JPanel bar = column();
		bar.setOpaque(true);
		bar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		bar.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, GOLD.darker()),
			BorderFactory.createEmptyBorder(6, 8, 6, 8)));
		npTitle.setFont(FontManager.getRunescapeBoldFont());
		bar.add(npTitle);
		bar.add(npArtist);
		seek.setOpaque(false);
		seek.setFocusable(false);
		seek.addChangeListener(e ->
		{
			if (!settingSeek && !seek.getValueIsAdjusting() && player.current() != null)
			{
				player.seek(seek.getValue() / 1000.0 * player.duration());
			}
		});
		bar.add(seek);
		npTime.setHorizontalAlignment(SwingConstants.CENTER);
		bar.add(npTime);

		JPanel controls = new JPanel(new GridLayout(1, 5, 2, 0));
		controls.setOpaque(false);
		JButton prev = iconButton("prev", "Previous");
		prev.addActionListener(e -> player.previous());
		JButton next = iconButton("next", "Next");
		next.addActionListener(e -> player.next());
		playBtn.addActionListener(e ->
		{
			if (player.current() == null)
			{
				player.play(filtered(), 0);
			}
			else
			{
				player.togglePause();
			}
		});
		shuffleBtn.addActionListener(e ->
		{
			player.shuffle = !player.shuffle;
			plugin.saveSettings();
			playerChanged();
		});
		repeatBtn.addActionListener(e ->
		{
			player.repeat = (player.repeat + 1) % 3;
			plugin.saveSettings();
			playerChanged();
		});
		controls.add(shuffleBtn);
		controls.add(prev);
		controls.add(playBtn);
		controls.add(next);
		controls.add(repeatBtn);
		bar.add(Box.createVerticalStrut(4));
		bar.add(controls);

		JPanel vol = new JPanel(new BorderLayout(4, 0));
		vol.setOpaque(false);
		vol.add(label("Vol", DIM), BorderLayout.WEST);
		volume.setOpaque(false);
		volume.setFocusable(false);
		volume.setValue(Math.round(player.volume * 100));
		volume.addChangeListener(e ->
		{
			player.volume = volume.getValue() / 100f;
			if (!volume.getValueIsAdjusting())
			{
				plugin.saveSettings();
			}
		});
		vol.add(volume, BorderLayout.CENTER);
		bar.add(Box.createVerticalStrut(2));
		bar.add(vol);

		javax.swing.Timer t = new javax.swing.Timer(500, e -> updateTime());
		t.start();
		return bar;
	}

	void playerChanged()
	{
		Song s = player.current();
		if (player.error != null)
		{
			npArtist.setText(player.error);
		}
		if (s != shownSong && (s == null || !s.equals(shownSong)))
		{
			shownSong = s;
			npTitle.setText(s == null ? "Nothing playing" : s.title);
			npArtist.setText(s == null ? " " : s.artist);
			libraryChanged();
		}
		playBtn.setIcon(Icons.icon(s != null && !player.paused ? "pause" : "play", GOLD));
		shuffleBtn.setIcon(Icons.icon("shuffle", player.shuffle ? GOLD : DIM));
		repeatBtn.setIcon(Icons.icon(player.repeat == Player.REPEAT_ONE ? "repeat1" : "repeat", player.repeat == Player.REPEAT_OFF ? DIM : GOLD));
		repeatBtn.setToolTipText(player.repeat == Player.REPEAT_OFF ? "Repeat: off" : player.repeat == Player.REPEAT_ALL ? "Repeat: all" : "Repeat: one");
		updateTime();
	}

	private void updateTime()
	{
		double pos = player.position(), dur = player.duration();
		npTime.setText(time((long) pos) + " / " + time((long) dur));
		if (!seek.getValueIsAdjusting())
		{
			settingSeek = true;
			seek.setValue(dur > 0 ? (int) (pos / dur * 1000) : 0);
			settingSeek = false;
		}
	}

	// ---------------------------------------------------------------- helpers

	private static String time(long s)
	{
		return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
	}

	private static JPanel column()
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setOpaque(false);
		return p;
	}

	private static JLabel label(String text, Color c)
	{
		JLabel l = new JLabel(text);
		l.setForeground(c);
		l.setFont(FontManager.getRunescapeSmallFont());
		return l;
	}

	private static JButton iconButton(String kind, String tip)
	{
		JButton b = new JButton(Icons.icon(kind, TEXT));
		b.setToolTipText(tip);
		b.setFocusable(false);
		b.setMargin(new java.awt.Insets(2, 2, 2, 2));
		b.setPreferredSize(new Dimension(26, 24));
		return b;
	}

	private JComponent card(JComponent top, JPanel list)
	{
		JPanel wrap = new JPanel(new BorderLayout());
		wrap.setOpaque(false);
		JPanel holder = new WidthTracking();
		holder.setOpaque(false);
		holder.add(list, BorderLayout.NORTH);
		list.setBorder(BorderFactory.createEmptyBorder(0, 6, 6, 6));
		JScrollPane sp = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		sp.setBorder(null);
		sp.setOpaque(false);
		sp.getViewport().setOpaque(false);
		sp.getVerticalScrollBar().setUnitIncrement(16);
		wrap.add(top, BorderLayout.NORTH);
		wrap.add(sp, BorderLayout.CENTER);
		return wrap;
	}

	/** A song/result row: two lines of text (tap to play when onTap is set) and buttons on the right. */
	private JComponent row(String title, String sub, Color color, Runnable onTap, JComponent... buttons)
	{
		JPanel r = new JPanel(new BorderLayout(4, 0));
		r.setBackground(ROW);
		r.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 4));
		JPanel text = column();
		JLabel t = label(title, color);
		t.setFont(FontManager.getRunescapeFont());
		text.add(t);
		text.add(label(sub, DIM));
		r.add(text, BorderLayout.CENTER);
		JPanel b = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
		b.setOpaque(false);
		for (JComponent c : buttons)
		{
			b.add(c);
		}
		r.add(b, BorderLayout.EAST);
		r.setToolTipText(title + " - " + sub);
		if (onTap != null)
		{
			MouseAdapter tap = new MouseAdapter()
			{
				@Override
				public void mouseClicked(MouseEvent e)
				{
					if (SwingUtilities.isLeftMouseButton(e))
					{
						onTap.run();
					}
				}
			};
			r.addMouseListener(tap);
			text.addMouseListener(tap);
		}
		r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
		JPanel gap = new JPanel(new BorderLayout());
		gap.setOpaque(false);
		gap.setBorder(BorderFactory.createEmptyBorder(0, 0, 3, 0));
		gap.add(r);
		gap.setAlignmentX(LEFT_ALIGNMENT);
		return gap;
	}

	/** Scroll view that always fits the panel width, so long titles get cut off instead of pushing the buttons out. */
	private static final class WidthTracking extends JPanel implements javax.swing.Scrollable
	{
		WidthTracking()
		{
			super(new BorderLayout());
		}

		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(java.awt.Rectangle r, int orientation, int direction)
		{
			return 16;
		}

		@Override
		public int getScrollableBlockIncrement(java.awt.Rectangle r, int orientation, int direction)
		{
			return r.height - 16;
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return false;
		}
	}
}
