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

import com.google.inject.Provides;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;

@PluginDescriptor(
	name = "Crab Flap",
	description = "A tiny one-tap flappy crab minigame for AFK gemstone crabs",
	tags = {"game", "minigame", "crab", "afk", "fun", "flappy"}
)
public class CrabGamePlugin extends Plugin
{
	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	private CrabGameConfig config;

	private CrabGamePanel panel;
	private NavigationButton navButton;

	@Provides
	CrabGameConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(CrabGameConfig.class);
	}

	@Override
	protected void startUp()
	{
		panel = new CrabGamePanel(configManager, config);
		navButton = NavigationButton.builder()
			.tooltip("Crab Flap")
			.icon(createIcon())
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
	}

	@Override
	protected void shutDown()
	{
		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
			navButton = null;
		}
		if (panel != null)
		{
			panel.dispose();
			panel = null;
		}
	}

	private static BufferedImage createIcon()
	{
		BufferedImage image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

		// Legs.
		g.setColor(new Color(0xFF8E3B2E));
		g.setStroke(new java.awt.BasicStroke(2f));
		g.drawLine(7, 16, 3, 21);
		g.drawLine(12, 17, 9, 22);
		g.drawLine(17, 16, 21, 21);

		// Claws.
		g.setColor(new Color(0xFFFF5A4A));
		g.fillOval(0, 9, 8, 7);
		g.fillOval(16, 9, 8, 7);
		g.setColor(new Color(0xFFFF8A70));
		g.fillOval(2, 11, 4, 3);
		g.fillOval(18, 11, 4, 3);

		// Body.
		g.setColor(new Color(0xFFFF4D3D));
		g.fillOval(4, 6, 16, 13);
		g.setColor(new Color(0xFFFF7A5A));
		g.fillOval(6, 7, 12, 6);

		// Eyes.
		g.setColor(Color.WHITE);
		g.fillOval(8, 5, 5, 6);
		g.fillOval(13, 5, 5, 6);
		g.setColor(Color.BLACK);
		g.fillOval(9, 7, 2, 2);
		g.fillOval(14, 7, 2, 2);

		g.dispose();
		return image;
	}
}
