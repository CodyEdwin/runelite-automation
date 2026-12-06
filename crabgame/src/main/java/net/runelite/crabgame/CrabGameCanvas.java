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
package net.runelite.crabgame;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import javax.swing.JPanel;
import javax.swing.Timer;
import net.runelite.client.config.ConfigManager;

class CrabGameCanvas extends JPanel
{
	private static final int READY = 0;
	private static final int PLAYING = 1;
	private static final int OVER = 2;

	private static final Color SKY_TOP = new Color(0xFF0B1F2A);
	private static final Color SKY_BOTTOM = new Color(0xFF13414A);
	private static final Color CORAL = new Color(0xFF2E8B78);
	private static final Color CORAL_DARK = new Color(0xFF1F6B5B);
	private static final Color CORAL_LIGHT = new Color(0xFF48B39B);
	private static final Color SAND = new Color(0xFF3A2B1A);
	private static final Color SAND_TOP = new Color(0xFF6A5130);
	private static final Color CRAB = new Color(0xFFFF4D3D);
	private static final Color CRAB_LIGHT = new Color(0xFFFF7A5A);
	private static final Color CRAB_DARK = new Color(0xFFC93426);
	private static final Color GOLD = new Color(0xFFFFD23F);
	private static final Color TEXT = new Color(0xFFF3E9FF);
	private static final Color DIM = new Color(0xB9B9A7D6);

	private final ConfigManager configManager;
	private final CrabGameConfig config;
	private final Random random = new Random();
	private final List<Pipe> pipes = new ArrayList<>();
	private final Timer timer;

	private int state = READY;
	private int score;
	private int best;
	private boolean newBest;
	private boolean bestLoaded;
	private double crabX;
	private double crabY;
	private double crabR = 12;
	private double velocity;
	private double spawnIn;
	private double scroll;
	private double bob;
	private long lastTickNs;
	private long overAt;
	private int lastWidth;
	private int lastHeight;

	CrabGameCanvas(ConfigManager configManager, CrabGameConfig config)
	{
		this.configManager = configManager;
		this.config = config;
		setOpaque(true);
		setBackground(SKY_TOP);
		setPreferredSize(new Dimension(225, 400));
		setMinimumSize(new Dimension(150, 260));
		addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				handleTap();
			}
		});
		timer = new Timer(25, new ActionListener()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				tick();
			}
		});
		timer.start();
	}

	void pause()
	{
		timer.stop();
	}

	void resume()
	{
		lastTickNs = 0;
		if (!timer.isRunning())
		{
			timer.start();
		}
	}

	void dispose()
	{
		timer.stop();
	}

	private void handleTap()
	{
		if (!isShowing() || getWidth() <= 0 || getHeight() <= 0)
		{
			return;
		}
		initIfNeeded(getWidth(), getHeight());
		if (state == READY)
		{
			state = PLAYING;
			pipes.clear();
			spawnIn = getWidth() * 0.55;
			score = 0;
			newBest = false;
			flap();
		}
		else if (state == PLAYING)
		{
			flap();
		}
		else if (state == OVER && System.currentTimeMillis() - overAt > 450)
		{
			resetToReady();
			state = PLAYING;
			spawnIn = getWidth() * 0.55;
			flap();
		}
	}

	private void flap()
	{
		velocity = -getHeight() * 0.62;
	}

	private void tick()
	{
		if (!isShowing())
		{
			return;
		}
		long now = System.nanoTime();
		if (lastTickNs == 0)
		{
			lastTickNs = now;
			return;
		}
		double dt = Math.min(0.05, (now - lastTickNs) / 1_000_000_000.0);
		lastTickNs = now;

		int width = getWidth();
		int height = getHeight();
		if (width <= 0 || height <= 0)
		{
			return;
		}
		initIfNeeded(width, height);

		bob += dt * 2.6;
		scroll += dt * (state == PLAYING ? speed(width) : width * 0.10);
		if (state == PLAYING)
		{
			update(dt, width, height);
		}
		repaint();
	}

	private void initIfNeeded(int width, int height)
	{
		if (width == lastWidth && height == lastHeight)
		{
			return;
		}
		lastWidth = width;
		lastHeight = height;
		if (!bestLoaded)
		{
			best = Math.max(0, config.bestScore());
			bestLoaded = true;
		}
		crabX = width * 0.30;
		crabR = clamp(Math.min(width, height) * 0.055, 9, 17);
		if (state == READY)
		{
			crabY = height * 0.42;
			velocity = 0;
		}
		else
		{
			crabY = clamp(crabY, crabR, height - floorHeight(height) - crabR);
		}
	}

	private void resetToReady()
	{
		state = READY;
		score = 0;
		newBest = false;
		velocity = 0;
		overAt = 0;
		pipes.clear();
		crabY = getHeight() * 0.42;
	}

	private void update(double dt, int width, int height)
	{
		velocity += height * 1.5 * dt;
		velocity = Math.min(velocity, height * 1.45);
		crabY += velocity * dt;
		if (crabY - crabR < 0)
		{
			crabY = crabR;
			velocity = Math.max(velocity, 0);
		}

		double move = speed(width);
		spawnIn -= move * dt;
		if (spawnIn <= 0)
		{
			spawnPipe(width, height);
			spawnIn += Math.max(width * 0.58, 118);
		}

		double pipeWidth = pipeWidth(width);
		double gemSize = gemSize(width, height);
		Iterator<Pipe> iterator = pipes.iterator();
		while (iterator.hasNext())
		{
			Pipe pipe = iterator.next();
			pipe.x -= move * dt;
			double gapCenterX = pipe.x + pipeWidth * 0.5;
			if (!pipe.scored && pipe.x + pipeWidth < crabX - crabR)
			{
				pipe.scored = true;
				addScore(1);
			}
			if (pipe.gem && !pipe.gemTaken
				&& distance(crabX, crabY, gapCenterX, pipe.gemY) < crabR + gemSize * 0.9)
			{
				pipe.gemTaken = true;
				addScore(2);
			}
			if (pipe.x + pipeWidth < -20)
			{
				iterator.remove();
			}
		}

		double floor = height - floorHeight(height);
		if (crabY + crabR >= floor)
		{
			crabY = floor - crabR;
			gameOver();
			return;
		}

		double gap = gapHeight(height);
		for (Pipe pipe : pipes)
		{
			double top = pipe.gapCenter - gap * 0.5;
			double bottom = pipe.gapCenter + gap * 0.5;
			if (circleRect(crabX, crabY, crabR * 0.82, pipe.x, 0, pipeWidth, top)
				|| circleRect(crabX, crabY, crabR * 0.82, pipe.x, bottom, pipeWidth, floor - bottom))
			{
				gameOver();
				return;
			}
		}
	}

	private void addScore(int amount)
	{
		score += amount;
		if (score > best)
		{
			best = score;
			newBest = true;
			saveBest();
		}
	}

	private void saveBest()
	{
		try
		{
			configManager.setConfiguration(CrabGameConfig.GROUP, "bestScore", Integer.toString(best));
		}
		catch (Exception ignored)
		{
		}
	}

	private void gameOver()
	{
		state = OVER;
		overAt = System.currentTimeMillis();
		velocity = 0;
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		super.paintComponent(graphics);
		Graphics2D g = (Graphics2D) graphics.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

		int width = getWidth();
		int height = getHeight();
		initIfNeeded(width, height);

		g.setPaint(new GradientPaint(0, 0, SKY_TOP, 0, height, SKY_BOTTOM));
		g.fillRect(0, 0, width, height);
		drawBubbles(g, width, height);

		int floor = height - (int) floorHeight(height);
		g.setColor(SAND);
		g.fillRect(0, floor, width, height - floor);
		g.setColor(SAND_TOP);
		g.fillRect(0, floor, width, Math.max(2, Math.round(height * 0.008f)));
		drawSandGems(g, width, height, floor);

		for (Pipe pipe : pipes)
		{
			drawPipe(g, pipe, width, height);
		}

		drawCrab(g, height);
		drawHud(g, width, height);

		if (state == READY)
		{
			drawReady(g, width, height);
		}
		else if (state == OVER)
		{
			drawGameOver(g, width, height);
		}
		g.dispose();
	}

	private void drawBubbles(Graphics2D g, int width, int height)
	{
		g.setColor(new Color(0x22FFFFFF));
		for (int i = 0; i < 9; i++)
		{
			double size = 2 + (i % 4) * 1.7;
			double x = ((i * 53 + scroll * (0.10 + i * 0.012)) % (width + 30)) - 15;
			double y = height * (0.12 + (i * 0.1) % 0.7) - Math.sin(bob + i) * 5;
			g.fillOval((int) x, (int) y, (int) size, (int) size);
		}
	}

	private void drawSandGems(Graphics2D g, int width, int height, int floor)
	{
		Color[] colors = {new Color(0xFF6FA8FF), new Color(0xFF6FE3A0), new Color(0xFFFF7A9A)};
		for (int i = 0; i < 5; i++)
		{
			int x = (int) ((i * 47 + 13) % Math.max(1, width));
			int y = floor + (int) (2 + (i % 3) * 3);
			g.setColor(colors[i % colors.length]);
			int size = Math.max(2, Math.round(height * 0.008f));
			g.fillOval(x, y, size, size);
		}
	}

	private void drawPipe(Graphics2D g, Pipe pipe, int width, int height)
	{
		int x = (int) Math.round(pipe.x);
		int pw = (int) Math.round(pipeWidth(width));
		double gap = gapHeight(height);
		int top = (int) Math.round(pipe.gapCenter - gap * 0.5);
		int bottom = (int) Math.round(pipe.gapCenter + gap * 0.5);
		int floor = height - (int) floorHeight(height);
		int arc = Math.max(6, pw / 3);

		g.setColor(CORAL_DARK);
		g.fillRoundRect(x, -arc * 2, pw, top + arc * 2, arc, arc);
		g.fillRoundRect(x, bottom, pw, floor - bottom + arc * 2, arc, arc);
		g.setColor(CORAL);
		g.fillRoundRect(x + 2, -arc * 2, pw - 4, top + arc * 2, arc, arc);
		g.fillRoundRect(x + 2, bottom, pw - 4, floor - bottom + arc * 2, arc, arc);

		g.setColor(CORAL_LIGHT);
		int stripe = Math.max(2, pw / 7);
		g.fillRoundRect(x + stripe, -arc * 2, stripe, top + arc * 2, stripe, stripe);
		g.fillRoundRect(x + stripe, bottom, stripe, floor - bottom + arc * 2, stripe, stripe);

		g.setColor(CORAL_LIGHT);
		g.fillRoundRect(x - 2, top - Math.max(5, pw / 4), pw + 4, Math.max(5, pw / 4), arc, arc);
		g.fillRoundRect(x - 2, bottom, pw + 4, Math.max(5, pw / 4), arc, arc);
	}

	private void drawCrab(Graphics2D g, int height)
	{
		double angle;
		if (state == PLAYING)
		{
			angle = clamp(velocity / (height * 1.9), -0.38, 0.62);
		}
		else if (state == READY)
		{
			angle = Math.sin(bob) * 0.07;
		}
		else
		{
			angle = 0.5;
		}

		AffineTransform old = g.getTransform();
		g.translate(crabX, crabY + (state == READY ? Math.sin(bob) * 4 : 0));
		g.rotate(angle);
		double r = crabR;

		g.setColor(CRAB_DARK);
		g.setStroke(new BasicStroke(Math.max(1.2f, (float) (r * 0.13))));
		for (int i = -1; i <= 1; i++)
		{
			g.drawLine((int) (-r * 0.4), (int) (r * 0.45), (int) (-r * 0.9), (int) (r * 1.0 + i * r * 0.18));
			g.drawLine((int) (r * 0.35), (int) (r * 0.45), (int) (r * 0.85), (int) (r * 1.0 + i * r * 0.18));
		}

		// Claws.
		g.setColor(CRAB);
		g.fillOval((int) (-r * 1.45), (int) (-r * 0.35), (int) (r * 0.95), (int) (r * 0.8));
		g.fillOval((int) (r * 0.50), (int) (-r * 0.35), (int) (r * 0.95), (int) (r * 0.8));
		g.setColor(CRAB_LIGHT);
		g.fillOval((int) (-r * 1.30), (int) (-r * 0.20), (int) (r * 0.42), (int) (r * 0.34));
		g.fillOval((int) (r * 0.72), (int) (-r * 0.20), (int) (r * 0.42), (int) (r * 0.34));

		// Body.
		g.setColor(CRAB);
		g.fillOval((int) -r, (int) (-r * 0.8), (int) (r * 2), (int) (r * 1.6));
		g.setColor(CRAB_LIGHT);
		g.fillOval((int) (-r * 0.55), (int) (-r * 0.58), (int) (r * 1.1), (int) (r * 0.55));

		// Eye stalks and eyes.
		g.setColor(CRAB_DARK);
		g.setStroke(new BasicStroke(Math.max(1.2f, (float) (r * 0.13))));
		g.drawLine((int) (-r * 0.42), (int) (-r * 0.62), (int) (-r * 0.5), (int) (-r * 1.15));
		g.drawLine((int) (r * 0.42), (int) (-r * 0.62), (int) (r * 0.5), (int) (-r * 1.15));
		int eye = Math.max(4, (int) (r * 0.42));
		g.setColor(Color.WHITE);
		g.fillOval((int) (-r * 0.5 - eye / 2.0), (int) (-r * 1.15 - eye / 2.0), eye, eye);
		g.fillOval((int) (r * 0.5 - eye / 2.0), (int) (-r * 1.15 - eye / 2.0), eye, eye);
		g.setColor(Color.BLACK);
		int pupil = Math.max(2, eye / 2);
		g.fillOval((int) (-r * 0.5), (int) (-r * 1.15 - pupil / 2.0), pupil, pupil);
		g.fillOval((int) (r * 0.5), (int) (-r * 1.15 - pupil / 2.0), pupil, pupil);

		// Cheeky smile.
		g.setColor(CRAB_DARK);
		g.setStroke(new BasicStroke(Math.max(1f, (float) (r * 0.10))));
		g.drawArc((int) (-r * 0.35), (int) (-r * 0.12), (int) (r * 0.7), (int) (r * 0.42), 200, 140);

		g.setTransform(old);
	}

	private void drawHud(Graphics2D g, int width, int height)
	{
		if (state == READY)
		{
			return;
		}
		int scoreSize = (int) Math.round(clamp(height * 0.085f, 18, 38));
		Font scoreFont = new Font(Font.SANS_SERIF, Font.BOLD, scoreSize);
		g.setFont(scoreFont);
		FontMetrics metrics = g.getFontMetrics();
		String text = Integer.toString(score);
		int x = (width - metrics.stringWidth(text)) / 2;
		int y = Math.round(height * 0.11f);
		g.setColor(new Color(0xAA000000));
		g.drawString(text, x + 2, y + 2);
		g.setColor(GOLD);
		g.drawString(text, x, y);

		Font bestFont = new Font(Font.SANS_SERIF, Font.BOLD, Math.round(scoreSize * 0.42f));
		g.setFont(bestFont);
		String bestText = newBest ? "NEW BEST " + best : "BEST " + best;
		FontMetrics bestMetrics = g.getFontMetrics();
		g.setColor(newBest ? GOLD : DIM);
		g.drawString(bestText, (width - bestMetrics.stringWidth(bestText)) / 2, y + Math.round(scoreSize * 0.72f));
	}

	private void drawReady(Graphics2D g, int width, int height)
	{
		int titleSize = (int) Math.round(clamp(width * 0.13f, 18, 32));
		drawCentered(g, "CRAB FLAP", new Font(Font.SANS_SERIF, Font.BOLD, titleSize),
			height * 0.22, GOLD, true);

		int subSize = (int) Math.round(clamp(width * 0.062f, 10, 15));
		drawCentered(g, "TAP TO SWIM", new Font(Font.SANS_SERIF, Font.BOLD, subSize),
			height * 0.22 + titleSize * 1.25, TEXT, true);

		int hintSize = (int) Math.round(clamp(width * 0.045f, 8, 12));
		drawCentered(g, "Dodge the coral", new Font(Font.SANS_SERIF, Font.PLAIN, hintSize),
			height * 0.62, DIM, false);
		drawCentered(g, "Grab gems for +2", new Font(Font.SANS_SERIF, Font.PLAIN, hintSize),
			height * 0.62 + hintSize * 1.5, DIM, false);
	}

	private void drawGameOver(Graphics2D g, int width, int height)
	{
		g.setColor(new Color(0x99000000));
		g.fillRect(0, 0, width, height);

		int titleSize = (int) Math.round(clamp(width * 0.11f, 16, 28));
		drawCentered(g, "OUCH!", new Font(Font.SANS_SERIF, Font.BOLD, titleSize),
			height * 0.38, CRAB_LIGHT, true);

		int scoreSize = (int) Math.round(clamp(width * 0.062f, 10, 15));
		drawCentered(g, "Score " + score, new Font(Font.SANS_SERIF, Font.BOLD, scoreSize),
			height * 0.38 + titleSize * 1.3, TEXT, false);
		drawCentered(g, "Best " + best, new Font(Font.SANS_SERIF, Font.PLAIN, scoreSize),
			height * 0.38 + titleSize * 1.3 + scoreSize * 1.5, newBest ? GOLD : DIM, false);

		int retrySize = (int) Math.round(clamp(width * 0.055f, 9, 13));
		drawCentered(g, "TAP TO RETRY", new Font(Font.SANS_SERIF, Font.BOLD, retrySize),
			height * 0.68, TEXT, true);
	}

	private void drawCentered(Graphics2D g, String text, Font font, double y, Color color, boolean shadow)
	{
		g.setFont(font);
		FontMetrics metrics = g.getFontMetrics();
		int x = (getWidth() - metrics.stringWidth(text)) / 2;
		if (shadow)
		{
			g.setColor(new Color(0xAA000000));
			g.drawString(text, x + 2, Math.round(y) + 2);
		}
		g.setColor(color);
		g.drawString(text, x, Math.round(y));
	}

	private void spawnPipe(int width, int height)
	{
		double gap = gapHeight(height);
		double floor = floorHeight(height);
		double margin = height * 0.11;
		double min = margin + gap * 0.5;
		double max = height - floor - margin - gap * 0.5;
		double center = min + random.nextDouble() * Math.max(1, max - min);
		Pipe pipe = new Pipe(width + pipeWidth(width), center);
		pipe.gem = random.nextDouble() < 0.75;
		pipe.gemY = center + (random.nextDouble() - 0.5) * gap * 0.35;
		pipes.add(pipe);
	}

	private double speed(int width)
	{
		return width * 0.36 + Math.min(score * 0.8, width * 0.25);
	}

	private static double pipeWidth(int width)
	{
		return clamp(width * 0.17, 30, 46);
	}

	private static double gapHeight(int height)
	{
		return clamp(height * 0.30, 92, 160);
	}

	private static double floorHeight(int height)
	{
		return clamp(height * 0.055, 16, 28);
	}

	private static double gemSize(int width, int height)
	{
		return clamp(Math.min(width, height) * 0.035, 5, 10);
	}

	private static boolean circleRect(double cx, double cy, double radius,
		double rx, double ry, double rw, double rh)
	{
		double nearestX = Math.max(rx, Math.min(cx, rx + rw));
		double nearestY = Math.max(ry, Math.min(cy, ry + rh));
		double dx = cx - nearestX;
		double dy = cy - nearestY;
		return dx * dx + dy * dy <= radius * radius;
	}

	private static double distance(double x1, double y1, double x2, double y2)
	{
		double dx = x1 - x2;
		double dy = y1 - y2;
		return Math.sqrt(dx * dx + dy * dy);
	}

	private static double clamp(double value, double min, double max)
	{
		return Math.max(min, Math.min(max, value));
	}

	private static final class Pipe
	{
		private double x;
		private final double gapCenter;
		private boolean scored;
		private boolean gem;
		private boolean gemTaken;
		private double gemY;

		private Pipe(double x, double gapCenter)
		{
			this.x = x;
			this.gapCenter = gapCenter;
		}
	}
}
