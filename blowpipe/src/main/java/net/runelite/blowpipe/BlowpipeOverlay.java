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
package net.runelite.blowpipe;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.Perspective;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

public class BlowpipeOverlay extends Overlay
{
	private static final Color BG = new Color(0xE6111118);
	private static final Color BORDER = new Color(0x889B4DFF);
	private static final Color GOLD = new Color(0xFFE8C15A);
	private static final Color TEXT = new Color(0xFFF3E9FF);
	private static final Color DIM = new Color(0xB9B9A7D6);
	private static final Color HIT = new Color(0xFFFF7A45);
	private static final Color ZERO = new Color(0xFF7FD4FF);
	private static final Color MAX = new Color(0xFFFFD23F);
	private static final Color GREEN = new Color(0xFF6FE36F);

	private final BlowpipePlugin plugin;
	private final BlowpipeConfig config;
	private final ItemManager itemManager;
	private final Client client;
	private final List<HitPopup> popups = new CopyOnWriteArrayList<>();

	@Inject
	BlowpipeOverlay(BlowpipePlugin plugin, BlowpipeConfig config, ItemManager itemManager, Client client)
	{
		this.plugin = plugin;
		this.config = config;
		this.itemManager = itemManager;
		this.client = client;
		setPosition(OverlayPosition.TOP_LEFT);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(PRIORITY_HIGH);
		setMovable(true);
		setSnappable(true);
	}

	public void addHit(Actor actor, int damage, boolean max, int combo)
	{
		popups.add(new HitPopup(actor, damage, max, combo, System.currentTimeMillis()));
	}

	public void clearHits()
	{
		popups.clear();
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (plugin.getEquippedBlowpipeId() == -1 && plugin.getHits() == 0)
		{
			return null;
		}

		graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		float scale = Math.max(0.75f, Math.min(1.5f, config.scale() / 100f));

		if (config.showHits())
		{
			renderHitPopups(graphics, scale);
		}
		return renderPanel(graphics, scale);
	}

	private Dimension renderPanel(Graphics2D graphics, float scale)
	{
		long now = System.currentTimeMillis();
		boolean graph = config.showGraph();
		boolean xp = config.showXp();
		boolean xpBar = config.showXpBar();
		boolean toxic = config.showToxicProgress();

		int width = Math.round(206 * scale);
		int height = Math.round(154 * scale) + (xpBar ? Math.round(38 * scale) : 0)
			+ (graph ? Math.round(30 * scale) : 0)
			+ (toxic ? Math.round(20 * scale) : 0);

		graphics.setColor(BG);
		graphics.fillRoundRect(0, 0, width, height, Math.round(10 * scale), Math.round(10 * scale));
		long sinceHit = now - plugin.getLastHitAt();
		graphics.setColor(sinceHit >= 0 && sinceHit < 220 ? new Color(0xFFFFE8A0) : BORDER);
		graphics.setStroke(new BasicStroke(Math.max(1, scale)));
		graphics.drawRoundRect(0, 0, width - 1, height - 1,
			Math.round(10 * scale), Math.round(10 * scale));

		Font small = new Font(Font.SANS_SERIF, Font.PLAIN, Math.round(9 * scale));
		Font row = new Font(Font.SANS_SERIF, Font.PLAIN, Math.round(10 * scale));
		Font bold = new Font(Font.SANS_SERIF, Font.BOLD, Math.round(10 * scale));
		Font title = new Font(Font.SANS_SERIF, Font.BOLD, Math.round(13 * scale));
		Font big = new Font(Font.SANS_SERIF, Font.BOLD, Math.round(27 * scale));

		int pad = Math.round(8 * scale);
		int icon = Math.round(20 * scale);
		int x = pad;
		int y = pad;

		BufferedImage image = plugin.getEquippedBlowpipeId() == -1 ? null
			: itemManager.getImage(plugin.getEquippedBlowpipeId());
		if (image != null)
		{
			graphics.drawImage(image, x, y, icon, icon, null);
		}
		int textX = image == null ? pad : pad + icon + Math.round(6 * scale);
		graphics.setFont(title);
		graphics.setColor(GOLD);
		graphics.drawString("BLOWPIPE", textX, y + Math.round(13 * scale));
		graphics.setFont(small);
		graphics.setColor(DIM);
		graphics.drawString(plugin.getEquippedName() + "  •  Ranged " + plugin.getRangedLevel(),
			textX, y + Math.round(25 * scale));

		// Big damage and combo.
		String damage = fmt(plugin.getDamage());
		graphics.setFont(big);
		int damageWidth = graphics.getFontMetrics().stringWidth(damage);
		graphics.setColor(GOLD);
		graphics.drawString(damage, width - pad - damageWidth, y + Math.round(32 * scale));
		graphics.setFont(small);
		graphics.setColor(DIM);
		String dmgLabel = "DAMAGE";
		int labelWidth = graphics.getFontMetrics().stringWidth(dmgLabel);
		graphics.drawString(dmgLabel, width - pad - labelWidth, y + Math.round(40 * scale));

		int combo = plugin.getCombo();
		if (config.showCombo() && combo > 1)
		{
			float pop = sinceHit < 220 ? 1.0f + 0.6f * (1f - sinceHit / 220f) : 1f;
			Font comboFont = new Font(Font.SANS_SERIF, Font.BOLD, Math.round(17 * scale * pop));
			graphics.setFont(comboFont);
			graphics.setColor(combo >= plugin.getBestCombo() ? MAX : HIT);
			graphics.drawString("x" + combo, pad, y + Math.round(56 * scale));
			graphics.setFont(small);
			graphics.setColor(DIM);
			graphics.drawString("COMBO", pad, y + Math.round(65 * scale));
		}
		else
		{
			graphics.setFont(small);
			graphics.setColor(DIM);
			graphics.drawString("SESSION " + fmtTime(plugin.getSessionMillis()), pad, y + Math.round(56 * scale));
			graphics.drawString(plugin.getHits() + " darts", pad, y + Math.round(67 * scale));
		}

		int statsTop = y + Math.round(76 * scale);
		int line = Math.round(12 * scale);
		int col1 = pad;
		int col2 = Math.round(width * 0.53f);

		graphics.setFont(row);
		drawStat(graphics, "DPS", fmt2(plugin.getDps()), col1, statsTop, DIM, TEXT);
		drawStat(graphics, "Max", Integer.toString(plugin.getMaxHit()), col1, statsTop + line, DIM, TEXT);
		drawStat(graphics, "Avg", fmt2(plugin.getAverageHit()), col1, statsTop + line * 2, DIM, TEXT);
		drawStat(graphics, "Hits", fmt(plugin.getHits()), col1, statsTop + line * 3, DIM, TEXT);
		drawStat(graphics, "Acc", fmt2(plugin.getAccuracy()) + "%", col1, statsTop + line * 4, DIM, TEXT);

		if (xp)
		{
			drawStat(graphics, "XP", fmt(plugin.getRangedXp()), col2, statsTop, DIM, TEXT);
			drawStat(graphics, "XP/h", fmtK(plugin.getRangedXpPerHour()), col2, statsTop + line, DIM, GOLD);
			drawStat(graphics, "HP", fmt(plugin.getHpXp()), col2, statsTop + line * 2, DIM, TEXT);
			drawStat(graphics, "Dmg/h", fmtK(plugin.getDamagePerHour()), col2, statsTop + line * 3, DIM, TEXT);
			drawStat(graphics, "Hits/h", fmtK(plugin.getHitsPerHour()), col2, statsTop + line * 4, DIM, TEXT);
		}

		int bottom = statsTop + line * 5 + Math.round(4 * scale);

		if (xpBar)
		{
			renderXpBar(graphics, pad, bottom, width - pad * 2, scale, small);
			bottom += Math.round(38 * scale);
		}

		if (graph)
		{
			int graphHeight = Math.round(25 * scale);
			int graphX = pad;
			int graphY = bottom;
			int graphWidth = width - pad * 2;
			graphics.setColor(new Color(0x661A1122));
			graphics.fillRoundRect(graphX, graphY, graphWidth, graphHeight,
				Math.round(4 * scale), Math.round(4 * scale));
			renderGraph(graphics, graphX, graphY, graphWidth, graphHeight, scale, now);
			bottom += graphHeight + Math.round(4 * scale);
		}

		if (toxic)
		{
			int toxicY = bottom;
			graphics.setFont(small);
			if (plugin.getEquippedBlowpipeId() == -1 || !plugin.getEquippedName().equals("Toxic"))
			{
				int level = plugin.getRangedLevel();
				if (level >= 75)
				{
					graphics.setColor(GREEN);
					graphics.drawString("Toxic unlocked", pad, toxicY + Math.round(11 * scale));
				}
				else
				{
					int barWidth = width - pad * 2;
					int barHeight = Math.round(5 * scale);
					graphics.setColor(new Color(0x553B2A5C));
					graphics.fillRoundRect(pad, toxicY + Math.round(5 * scale), barWidth, barHeight,
						barHeight, barHeight);
					graphics.setColor(GOLD);
					graphics.fillRoundRect(pad, toxicY + Math.round(5 * scale),
						Math.round(barWidth * (level / 75f)), barHeight, barHeight, barHeight);
					graphics.setColor(DIM);
					graphics.drawString("Toxic 75: " + level + "/75  (" + (75 - level) + " to go)",
						pad, toxicY + Math.round(3 * scale));
				}
			}
			else
			{
				graphics.setColor(GOLD);
				graphics.drawString("Toxic blowpipe equipped", pad, toxicY + Math.round(11 * scale));
			}
		}

		return new Dimension(width, height);
	}

	private void renderXpBar(Graphics2D graphics, int x, int y, int width, float scale, Font small)
	{
		int level = plugin.getRangedLevel();
		double progress = plugin.getRangedLevelProgress();
		graphics.setFont(small);
		FontMetrics fm = graphics.getFontMetrics();

		int baseline = y + Math.round(10 * scale);
		graphics.setColor(DIM);
		graphics.drawString("Ranged " + level, x, baseline);
		String pct = level >= 99 ? "MAX" : String.format(Locale.US, "%.1f%%", progress * 100.0);
		graphics.setColor(GOLD);
		int pctX = x + fm.stringWidth("Ranged " + level) + Math.round(6 * scale);
		graphics.drawString(pct, pctX, baseline);
		if (level < 99)
		{
			String togo = fmt(plugin.getXpToNextLevel()) + " to " + (level + 1);
			graphics.setColor(DIM);
			graphics.drawString(togo, x + width - fm.stringWidth(togo), baseline);
		}

		int barY = y + Math.round(14 * scale);
		int barHeight = Math.round(7 * scale);
		graphics.setColor(new Color(0x553B2A5C));
		graphics.fillRoundRect(x, barY, width, barHeight, barHeight, barHeight);
		int fill = Math.round(width * (float) progress);
		if (fill > 0)
		{
			fill = Math.min(width, Math.max(fill, barHeight));
			graphics.setColor(GOLD);
			graphics.fillRoundRect(x, barY, fill, barHeight, barHeight, barHeight);
		}

		int line2 = barY + barHeight + Math.round(11 * scale);
		String last = "+" + fmt(plugin.getLastRangedXpGain()) + " XP";
		graphics.setColor(plugin.getLastRangedXpGainAt() > 0
			&& System.currentTimeMillis() - plugin.getLastRangedXpGainAt() < 1500 ? GOLD : TEXT);
		graphics.drawString("Last " + last, x, line2);
		String perHit = "  •  " + fmt2(plugin.getRangedXpPerHit()) + " XP/hit";
		graphics.setColor(DIM);
		int perHitX = x + fm.stringWidth("Last " + last);
		graphics.drawString(perHit, perHitX, line2);
	}

	private void renderGraph(Graphics2D graphics, int x, int y, int width, int height, float scale, long now)
	{
		List<BlowpipePlugin.HitRecord> hits = plugin.getRecentHits();
		if (hits.isEmpty())
		{
			return;
		}
		int max = 1;
		for (BlowpipePlugin.HitRecord hit : hits)
		{
			max = Math.max(max, hit.getDamage());
		}
		int slots = 24;
		float slotWidth = width / (float) slots;
		float barWidth = Math.max(1, slotWidth * 0.62f);
		int start = Math.max(0, slots - hits.size());
		for (int i = 0; i < hits.size(); i++)
		{
			BlowpipePlugin.HitRecord hit = hits.get(i);
			long age = now - hit.getTime();
			float grow = Math.min(1f, age / 160f);
			int barHeight = Math.max(1, Math.round(height * 0.9f * (hit.getDamage() / (float) max) * grow));
			int bx = Math.round(x + (start + i) * slotWidth + (slotWidth - barWidth) / 2f);
			int by = y + height - barHeight - 1;
			Color color = hit.isMax() ? MAX : hit.getDamage() == 0 ? ZERO : HIT;
			int alpha = age > 20_000 ? 90 : 230;
			graphics.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha));
			graphics.fillRoundRect(bx, by, Math.max(1, Math.round(barWidth)), barHeight,
				Math.round(2 * scale), Math.round(2 * scale));
		}
	}

	private void drawStat(Graphics2D graphics, String label, String value, int x, int y, Color labelColor, Color valueColor)
	{
		graphics.setColor(labelColor);
		graphics.drawString(label, x, y);
		int labelWidth = graphics.getFontMetrics().stringWidth(label + " ");
		graphics.setColor(valueColor);
		graphics.drawString(value, x + labelWidth, y);
	}

	private void renderHitPopups(Graphics2D graphics, float scale)
	{
		long now = System.currentTimeMillis();
		popups.removeIf(popup -> now - popup.start > 1200);

		for (HitPopup popup : popups)
		{
			if (popup.actor == null || popup.actor.getLocalLocation() == null)
			{
				continue;
			}

			long age = now - popup.start;
			float progress = age / 1200f;
			int alpha = progress < 0.55f ? 255
				: Math.max(0, Math.round(255f * (1f - (progress - 0.55f) / 0.45f)));
			if (alpha <= 0)
			{
				continue;
			}

			String text = Integer.toString(popup.damage);
			int baseSize = popup.max ? 30 : popup.damage == 0 ? 16
				: 20 + Math.min(10, Math.round(popup.damage * 0.22f));
			float pop = age < 150 ? 1f + 0.9f * (1f - age / 150f) : 1f;
			int size = Math.max(6, Math.round(baseSize * scale * pop));
			graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
			FontMetrics fm = graphics.getFontMetrics();

			int rise = Math.round(progress * 54 * scale);
			int heightOffset = popup.actor.getLogicalHeight() + 20 + rise;
			Point location = null;
			try
			{
				// The client's actor method returns null / throws on the mobile HD scene;
				// project the local location instead.
				location = Perspective.getCanvasTextLocation(client, graphics,
					popup.actor.getLocalLocation(), text, heightOffset);
			}
			catch (Exception ignored)
			{
			}
			if (location == null)
			{
				try
				{
					location = popup.actor.getCanvasTextLocation(graphics, text, heightOffset);
				}
				catch (Exception ignored)
				{
				}
			}
			if (location == null)
			{
				continue;
			}

			int tx = location.getX() - getBounds().x + Math.round(popup.drift * progress * 24 * scale);
			int ty = location.getY() - getBounds().y;
			int centerX = tx + fm.stringWidth(text) / 2;
			int centerY = ty - fm.getAscent() / 2;

			Color base = popup.max ? MAX : popup.damage == 0 ? ZERO
				: blend(HIT, MAX, Math.min(1f, popup.damage / 42f));
			Color hot = blend(base, Color.WHITE, 0.55f);

			// Fading motion trail.
			graphics.setColor(withAlpha(base, alpha / 6));
			graphics.drawString(text, tx, ty + Math.round(11 * scale));
			graphics.setColor(withAlpha(base, alpha / 10));
			graphics.drawString(text, tx, ty + Math.round(20 * scale));

			if (popup.max)
			{
				drawBurst(graphics, centerX, centerY, size, alpha, age);
			}

			// Soft glow.
			int glowOffset = Math.max(1, Math.round(2 * scale));
			graphics.setColor(withAlpha(base, Math.min(110, alpha / 2)));
			graphics.drawString(text, tx - glowOffset, ty);
			graphics.drawString(text, tx + glowOffset, ty);
			graphics.drawString(text, tx, ty - glowOffset);
			graphics.drawString(text, tx, ty + glowOffset);

			// Chunky outline.
			graphics.setColor(new Color(0, 0, 0, alpha));
			graphics.drawString(text, tx - 1, ty);
			graphics.drawString(text, tx + 1, ty);
			graphics.drawString(text, tx, ty - 1);
			graphics.drawString(text, tx, ty + 1);
			graphics.drawString(text, tx - 1, ty - 1);
			graphics.drawString(text, tx + 1, ty - 1);
			graphics.drawString(text, tx - 1, ty + 1);
			graphics.drawString(text, tx + 1, ty + 1);

			// Gradient fill.
			graphics.setPaint(new java.awt.GradientPaint(tx, ty - fm.getAscent(), hot, tx, ty, base));
			graphics.drawString(text, tx, ty);

			if (popup.combo > 1)
			{
				graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(7, Math.round(11 * scale))));
				int comboX = tx + fm.stringWidth(text) / 2 + Math.round(4 * scale);
				int comboY = ty - Math.round(size * 0.55f);
				drawOutlinedText(graphics, "x" + popup.combo, comboX, comboY, alpha,
					popup.combo >= plugin.getBestCombo() ? GOLD : TEXT);
			}

			if (popup.max)
			{
				graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(7, Math.round(11 * scale))));
				FontMetrics maxFm = graphics.getFontMetrics();
				String maxText = "MAX!";
				int maxX = centerX - maxFm.stringWidth(maxText) / 2;
				int maxY = ty - size - Math.round(2 * scale);
				drawOutlinedText(graphics, maxText, maxX, maxY, alpha, MAX);
			}

			graphics.setPaint(Color.WHITE);
		}
	}

	private void drawBurst(Graphics2D graphics, int centerX, int centerY, int size, int alpha, long age)
	{
		int rays = 12;
		float spin = age / 260f;
		graphics.setColor(withAlpha(MAX, Math.max(0, alpha / 2)));
		graphics.setStroke(new BasicStroke(Math.max(1f, size / 11f)));
		for (int i = 0; i < rays; i++)
		{
			double angle = i * Math.PI * 2 / rays + spin;
			int inner = Math.round(size * 0.8f);
			int outer = inner + Math.round(size * 0.55f);
			graphics.drawLine(
				centerX + (int) (Math.cos(angle) * inner),
				centerY + (int) (Math.sin(angle) * inner),
				centerX + (int) (Math.cos(angle) * outer),
				centerY + (int) (Math.sin(angle) * outer));
		}
	}

	private static void drawOutlinedText(Graphics2D graphics, String text, int x, int y, int alpha, Color color)
	{
		graphics.setColor(new Color(0, 0, 0, alpha));
		graphics.drawString(text, x - 1, y);
		graphics.drawString(text, x + 1, y);
		graphics.drawString(text, x, y - 1);
		graphics.drawString(text, x, y + 1);
		graphics.setColor(withAlpha(color, alpha));
		graphics.drawString(text, x, y);
	}

	private static Color blend(Color from, Color to, float amount)
	{
		return new Color(
			Math.round(from.getRed() + (to.getRed() - from.getRed()) * amount),
			Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * amount),
			Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * amount));
	}

	private static Color withAlpha(Color color, int alpha)
	{
		return new Color(color.getRed(), color.getGreen(), color.getBlue(),
			Math.max(0, Math.min(255, alpha)));
	}

	private static String fmt(int value)
	{
		return String.format(Locale.US, "%,d", value);
	}

	private static String fmt2(double value)
	{
		return String.format(Locale.US, "%.1f", value);
	}

	private static String fmtK(double value)
	{
		if (value >= 1_000_000)
		{
			return String.format(Locale.US, "%.2fm", value / 1_000_000);
		}
		if (value >= 10_000)
		{
			return String.format(Locale.US, "%.1fk", value / 1_000);
		}
		return String.format(Locale.US, "%,.0f", value);
	}

	private static String fmtTime(long millis)
	{
		long seconds = millis / 1000;
		long hours = seconds / 3600;
		long minutes = (seconds % 3600) / 60;
		long secs = seconds % 60;
		return hours > 0 ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
			: String.format(Locale.US, "%d:%02d", minutes, secs);
	}

	private static final class HitPopup
	{
		private final Actor actor;
		private final int damage;
		private final boolean max;
		private final int combo;
		private final long start;
		private final float drift;

		private HitPopup(Actor actor, int damage, boolean max, int combo, long start)
		{
			this.actor = actor;
			this.damage = damage;
			this.max = max;
			this.combo = combo;
			this.start = start;
			this.drift = (float) (Math.random() * 2 - 1);
		}
	}
}
