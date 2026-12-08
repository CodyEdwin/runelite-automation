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
package net.runelite.sailingcam;

import com.google.inject.Provides;
import java.awt.Canvas;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Player;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/**
 * Locks the camera to the sailing boat's heading and lets the left/right arrow keys
 * nudge that heading instead of rotating the camera.
 */
@PluginDescriptor(
	name = "Sailing Camera",
	description = "Fixes the camera to your boat's heading and steers with the left/right arrow keys",
	tags = {"sailing", "boat", "camera", "steer", "heading", "keys"}
)
public class SailingCameraPlugin extends Plugin implements KeyListener
{
	private static final int FACILITY_HELM = 3;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private KeyManager keyManager;

	@Inject
	private SailingCameraConfig config;

	@Provides
	SailingCameraConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(SailingCameraConfig.class);
	}

	@Override
	protected void startUp()
	{
		keyManager.registerKeyListener(this);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(this);
	}

	@Override
	public void keyTyped(KeyEvent e)
	{
	}

	@Override
	public void keyPressed(KeyEvent e)
	{
		if (!config.steerWithArrows() || !isSailing())
		{
			return;
		}
		// Only steer while the game is actually in set-heading mode.
		if (client.getTopLevelWorldView().getYellowClickAction() != Constants.CLICK_ACTION_SET_HEADING)
		{
			return;
		}

		int step = Math.max(1, config.headingStep());
		int delta;
		if (e.getKeyCode() == KeyEvent.VK_LEFT)
		{
			delta = -step;
		}
		else if (e.getKeyCode() == KeyEvent.VK_RIGHT)
		{
			delta = step;
		}
		else
		{
			return;
		}

		steer(delta);
		e.consume();
	}

	@Override
	public void keyReleased(KeyEvent e)
	{
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		if (!config.lockCamera() || !isSailing())
		{
			return;
		}

		WorldEntity boat = boatEntity();
		if (boat == null)
		{
			return;
		}
		if (config.onlyAtHelm() && !atHelm())
		{
			return;
		}

		int heading = config.useTargetHeading() ? boat.getTargetOrientation() : boat.getOrientation();
		client.setCameraYawTarget((heading + config.yawOffset()) & 2047);

		if (config.overridePitch())
		{
			client.setCameraPitchTarget(config.pitch());
		}
	}

	/** Point the boat at its current target heading plus delta, via a real heading click. */
	private void steer(int delta)
	{
		WorldEntity boat = boatEntity();
		Player player = client.getLocalPlayer();
		if (boat == null || player == null)
		{
			System.out.println("[SailingCamera] no boat entity for steering");
			return;
		}

		int desired = (boat.getTargetOrientation() + delta) & 2047;
		client.setCameraYawTarget((desired + config.yawOffset()) & 2047);

		LocalPoint from = player.getLocalLocation();
		double radians = desired * Math.PI * 2.0 / 2048.0;
		int distance = Math.max(1, config.headingDistance()) * 128;
		LocalPoint target = from
			.dx((int) Math.round(-Math.sin(radians) * distance))
			.dy((int) Math.round(-Math.cos(radians) * distance));

		int sceneX = target.getSceneX();
		int sceneY = target.getSceneY();
		Canvas canvas = client.getCanvas();
		Point canvasPoint = null;
		if (canvas != null)
		{
			canvasPoint = Perspective.localToCanvas(client, target, player.getWorldView().getPlane());
		}
		if (canvasPoint == null || canvasPoint.getX() <= 8 || canvasPoint.getY() <= 8
			|| canvasPoint.getX() >= canvas.getWidth() - 8 || canvasPoint.getY() >= canvas.getHeight() - 8)
		{
			// Never send a guessed heading: an off-screen heading can leave the boat pointing
			// somewhere invalid and the locked camera stuck there.
			System.out.println("[SailingCamera] heading " + desired + " off screen (scene " + sceneX + "," + sceneY + "), ignored");
			return;
		}
		int x = canvasPoint.getX();
		int y = canvasPoint.getY();
		System.out.println("[SailingCamera] heading " + desired + " -> click " + x + "," + y);
		clientThread.invokeLater(() ->
		{
			long when = System.currentTimeMillis();
			canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_MOVED, when, 0, x, y, 0, false));
			canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, when + 1,
				InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
			canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, when + 2,
				0, x, y, 1, false, MouseEvent.BUTTON1));
		});
	}

	private boolean isSailing()
	{
		Player player = client.getLocalPlayer();
		return player != null && !player.getWorldView().isTopLevel();
	}

	private boolean atHelm()
	{
		return client.getVarbitValue(VarbitID.SAILING_BOAT_FACILITY_LOCKEDIN) == FACILITY_HELM;
	}

	private WorldEntity boatEntity()
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return null;
		}
		WorldView wv = player.getWorldView();
		if (wv == null || wv.isTopLevel())
		{
			return null;
		}
		return client.getTopLevelWorldView().worldEntities().byIndex(wv.getId());
	}
}
