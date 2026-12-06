/*
 * Copyright (c) 2026, reich
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.rsbuddy.routines;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * Pre-run setup screen for {@link FightCavesRoutine}. Shows the recommended
 * ranged gear and inventory, scans the bank/inventory/equipment on demand and
 * only lets the routine start once the player presses Ready.
 */
final class FightCavesSetupWindow extends JFrame
{
	private final JTextArea report;
	private final JLabel hint;
	private volatile boolean scanRequested;
	private volatile boolean ready;

	FightCavesSetupWindow()
	{
		super("Fight Caves Setup");
		setDefaultCloseOperation(HIDE_ON_CLOSE);
		setAlwaysOnTop(true);
		setSize(600, 720);
		setMinimumSize(new Dimension(520, 560));
		setLocationRelativeTo(null);

		JPanel content = new JPanel(new BorderLayout(8, 8));
		content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		content.setBackground(ColorScheme.DARK_GRAY_COLOR);
		setContentPane(content);

		JPanel header = new JPanel();
		header.setLayout(new javax.swing.BoxLayout(header, javax.swing.BoxLayout.Y_AXIS));
		header.setOpaque(false);

		JLabel title = new JLabel("Fight Caves Setup (Ranged)");
		title.setForeground(ColorScheme.BRAND_ORANGE);
		title.setFont(FontManager.getRunescapeBoldFont());
		header.add(title);

		JLabel subtitle = new JLabel("<html>Recommended: 75 Ranged, 70 Defence, 43+ Prayer. "
			+ "Toxic blowpipe + dragon darts, 6 brews, 8 super restores, 2 ranging potions. "
			+ "Open the bank, press Scan, then Ready when the loadout is in your inventory.</html>");
		subtitle.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		subtitle.setFont(FontManager.getRunescapeSmallFont());
		header.add(subtitle);
		content.add(header, BorderLayout.NORTH);

		report = new JTextArea();
		report.setEditable(false);
		report.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		report.setBackground(new Color(0x1E1E1E));
		report.setForeground(ColorScheme.TEXT_COLOR);
		report.setCaretColor(ColorScheme.TEXT_COLOR);
		report.setText(initialReport());

		JScrollPane scroll = new JScrollPane(report);
		scroll.setBorder(BorderFactory.createLineBorder(new Color(0x444444)));
		content.add(scroll, BorderLayout.CENTER);

		JPanel footer = new JPanel(new BorderLayout(6, 4));
		footer.setOpaque(false);

		hint = new JLabel("Open the bank, then press Scan bank.");
		hint.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		hint.setFont(FontManager.getRunescapeSmallFont());
		footer.add(hint, BorderLayout.NORTH);

		JPanel buttons = new JPanel(new java.awt.GridLayout(1, 2, 8, 0));
		buttons.setOpaque(false);

		JButton scan = new JButton("Scan bank");
		scan.addActionListener(e ->
		{
			scanRequested = true;
			hint.setText("Scanning bank, inventory and equipment...");
		});
		buttons.add(scan);

		JButton start = new JButton("Ready - start run");
		start.addActionListener(e ->
		{
			ready = true;
			setVisible(false);
		});
		buttons.add(start);

		footer.add(buttons, BorderLayout.SOUTH);
		content.add(footer, BorderLayout.SOUTH);
	}

	boolean consumeScanRequest()
	{
		boolean requested = scanRequested;
		scanRequested = false;
		return requested;
	}

	boolean isReady()
	{
		return ready;
	}

	void setReport(List<FightCavesSetup.Row> rows)
	{
		StringBuilder text = new StringBuilder();
		text.append("SLOT / ITEM     ITEM / NOTE                         STATUS\n");
		text.append("---------------------------------------------------------------------\n");
		for (FightCavesSetup.Row row : rows)
		{
			text.append(String.format("%-15s %-34s %s%n",
				trim(row.label, 15), trim(row.item + (row.note.isEmpty() ? "" : " - " + row.note), 34),
				row.state));
		}
		text.append('\n').append(tips());
		SwingUtilities.invokeLater(() ->
		{
			report.setText(text.toString());
			report.setCaretPosition(0);
			hint.setText("Scan complete. Missing gear is marked MISSING; press Ready to start.");
		});
	}

	void scanFailed(String message)
	{
		SwingUtilities.invokeLater(() -> hint.setText(message));
	}

	private static String trim(String value, int length)
	{
		if (value == null)
		{
			return "";
		}
		return value.length() <= length ? value : value.substring(0, length - 1) + "~";
	}

	private static String initialReport()
	{
		return "Recommended Ranged setup\n"
			+ "========================\n\n"
			+ "Weapon: Toxic blowpipe (75 Ranged) + Dragon/Amethyst darts.\n"
			+ "Bow alternatives: Bow of Faerdhinen + crystal armour, Twisted bow,\n"
			+ "Armadyl/Rune crossbow + diamond bolts (e).\n\n"
			+ "Armour: Masori > Crystal > Blessed d'hide > Karil's > Black d'hide.\n"
			+ "Neck: Anguish > Torture/Fury > Glory. Cape: Assembler/Accumulator.\n"
			+ "Ring: Venator/Lightbearer > Archers (i) > Suffering (i).\n\n"
			+ "Inventory: 6 Saradomin brews (4), 8 Super restores (4), 2 ranging or\n"
			+ "bastion potions, rune pouch with blood spells (optional), holy wrench\n"
			+ "(optional). Restores also fix the stats brews drain.\n\n"
			+ "Open the bank, press \"Scan bank\", then press \"Ready - start run\".\n\n"
			+ tips();
	}

	private static String tips()
	{
		return "Fight Caves tips\n"
			+ "----------------\n"
			+ "- 63 waves. Kill order: Tz-Kih (bat) > Tok-Xil (ranger) > Ket-Zek\n"
			+ "  (mager) > Yt-MejKot (meleer) > Tz-Kek (blob).\n"
			+ "- Protect from Magic against Ket-Zeks, Protect from Missiles against\n"
			+ "  Tok-Xils. Keep Auto Retaliate off from wave 30 on.\n"
			+ "- Use Italy Rock (east) or Dragon Rock to trap melee monsters.\n"
			+ "- Wave 62: note where the orange Ket-Zek spawns - Jad spawns there.\n"
			+ "- Jad: feet slam = Ranged (Pray Missiles), rear up/fireball = Magic\n"
			+ "  (Pray Magic). Healers spawn at half HP; tag each once, then Jad.\n"
			+ "- You can log out between waves to pause the run.\n";
	}
}
