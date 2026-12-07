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
package net.runelite.uiscale;

import com.google.inject.Provides;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginInstantiationException;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.stretchedmode.StretchedModePlugin;

/**
 * Live interface scaling. RuneLite's Stretched Mode renders the game smaller and
 * upscales it to the screen, which scales the whole OSRS interface (inventory,
 * prayer, chat, HUD). This exposes that as a simple 0-200% slider in-game.
 */
@PluginDescriptor(
	name = "Interface Scale",
	description = "Live whole-interface scaling (inventory, prayer, chat, HUD) without restarting",
	tags = {"interface", "scale", "ui", "stretch", "inventory", "mobile"}
)
public class InterfaceScalePlugin extends Plugin
{
	private static final String GROUP = "interfacescale";

	@Inject
	private Client client;

	@Inject
	private InterfaceScaleConfig config;

	@Inject
	private PluginManager pluginManager;

	private int reapplyTicks;

	@Provides
	InterfaceScaleConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(InterfaceScaleConfig.class);
	}

	@Override
	protected void startUp()
	{
		reapplyTicks = 12;
		apply();
	}

	@Override
	protected void shutDown()
	{
		applyFactor(launchFactor());
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (GROUP.equals(event.getGroup()))
		{
			reapplyTicks = 12;
			apply();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		// Performance mode applies its render scale about a second after startup; keep
		// re-applying for a few ticks so the in-game value wins.
		if (reapplyTicks > 0)
		{
			--reapplyTicks;
			apply();
		}
	}

	private void apply()
	{
		int percent = config.scale();
		publishScale(percent);
		if (percent <= 0)
		{
			int launch = launchFactor();
			if (launch > 0 && !ensureStretchedMode())
			{
				return;
			}
			applyFactor(launch);
			return;
		}
		if (percent <= 100)
		{
			applyFactor(0);
			return;
		}
		if (!ensureStretchedMode())
		{
			return;
		}
		applyFactor(factorFor(percent));
	}

	private void applyFactor(int factor)
	{
		client.setStretchedEnabled(factor > 0 || isStretchedActive());
		client.setScalingFactor(Math.max(0, factor));
		client.invalidateStretching(true);
		System.out.println("[InterfaceScale] factor=" + factor + " stretched=" + client.isStretchedEnabled());
	}

	private void publishScale(int percent)
	{
		System.setProperty("runelite.android.uiScale", Integer.toString(Math.max(0, percent)));
	}

	private boolean isStretchedActive()
	{
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (plugin instanceof StretchedModePlugin && pluginManager.isPluginActive(plugin))
			{
				return true;
			}
		}
		return false;
	}

	private boolean ensureStretchedMode()
	{
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (!(plugin instanceof StretchedModePlugin))
			{
				continue;
			}
			if (pluginManager.isPluginActive(plugin))
			{
				return true;
			}
			// PluginManager.startPlugin asserts EDT. From a game tick, schedule it and retry.
			if (SwingUtilities.isEventDispatchThread())
			{
				startStretchedMode(plugin);
			}
			else
			{
				SwingUtilities.invokeLater(() -> startStretchedMode(plugin));
			}
			return false;
		}
		return false;
	}

	private void startStretchedMode(Plugin plugin)
	{
		if (!pluginManager.isPluginEnabled(plugin))
		{
			pluginManager.setPluginEnabled(plugin, true);
		}
		if (pluginManager.isPluginActive(plugin))
		{
			return;
		}
		try
		{
			boolean started = pluginManager.startPlugin(plugin);
			System.out.println("[InterfaceScale] Stretched Mode start=" + started);
		}
		catch (PluginInstantiationException ex)
		{
			System.err.println("[InterfaceScale] could not start Stretched Mode: " + ex);
		}
	}

	private static int factorFor(int percent)
	{
		// Stretched Mode renders at real size / (1 + factor/100), so 150% interface
		// scale needs factor 50 (render at 2/3 then upscale by 1.5).
		int clamped = Math.max(101, Math.min(200, percent));
		return (int) Math.round(((clamped / 100.0) - 1.0) * 100.0);
	}

	/** The render percent the launcher/Performance mode started with (100 when unset). */
	private static int launchRenderPercent()
	{
		return Math.max(25, Math.min(100, Integer.getInteger("runelite.android.renderScale", 100)));
	}

	private static int launchFactor()
	{
		int percent = launchRenderPercent();
		return percent >= 100 ? 0 : (int) Math.round((100.0 / percent - 1.0) * 100.0);
	}
}
