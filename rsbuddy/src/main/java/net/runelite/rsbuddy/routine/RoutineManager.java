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
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.rsbuddy.routine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Owns the currently running routine and dispatches game ticks to it.
 * <p>
 * Lifecycle methods are synchronized so the panel (EDT) and game thread can
 * start and stop routines safely.
 */
public final class RoutineManager
{
	private static final Logger log = LoggerFactory.getLogger(RoutineManager.class);

	private final RoutineContext context;
	private final List<Routine> scripts = new ArrayList<>();

	private Routine activeScript;

	private Routine lastScript;

	public RoutineManager(RoutineContext context)
	{
		this.context = context;
	}

	public synchronized void register(Routine script)
	{
		if (script != null && !scripts.contains(script))
		{
			scripts.add(script);
		}
	}

	/**
	 * Removes a routine (its jar was removed or changed), stopping it first
	 * if it is running.
	 */
	public synchronized void unregister(Routine script)
	{
		if (script == null)
		{
			return;
		}
		if (activeScript == script)
		{
			stop();
		}
		scripts.remove(script);
	}

	/**
	 * Replaces a registered routine, stopping it first if it is currently
	 * running. Used when a routine has been reloaded from newly compiled
	 * classes.
	 */
	public synchronized void replace(Routine oldScript, Routine newScript)
	{
		if (oldScript == null || newScript == null)
		{
			return;
		}

		int index = scripts.indexOf(oldScript);
		if (index >= 0)
		{
			scripts.set(index, newScript);
		}
		else if (!scripts.contains(newScript))
		{
			scripts.add(newScript);
		}

		if (activeScript == oldScript)
		{
			stop();
		}
	}

	public synchronized List<Routine> getRoutines()
	{
		return Collections.unmodifiableList(new ArrayList<>(scripts));
	}

	public synchronized Routine getActiveRoutine()
	{
		return activeScript;
	}

	public synchronized boolean isRunning()
	{
		return activeScript != null;
	}

	public synchronized String getStatus()
	{
		return activeScript == null ? "Idle" : activeScript.getStatus();
	}

	public synchronized void start(Routine script)
	{
		if (script == null)
		{
			return;
		}

		if (activeScript != null)
		{
			stop();
		}

		// OS hardware input only: refuse to start rather than fall back to
		// Java input when no backend works (re-detects if the cached one failed).
		if (!context.getInput().ensureHardwareInput())
		{
			String reason = context.getInput().getBackendStatus();
			log.warn("[Input] not starting {}: {}", script.getName(), reason);
			script.setStatus("Error: [Input] no hardware input - " + reason);
			return;
		}

		activeScript = script;
		lastScript = script;
		context.getInput().setGroundItemPickupFilter(script.getGroundItemPickupFilter());
		context.getInput().setFastMouse(script.useFastMouse());
		// Real visible clicks only for every script. The GE flipper is being
		// rebuilt as an input-free window and is left as it was.
		boolean exempt = "net.runelite.rsbuddy.routines.GrandExchangeFlipperScript".equals(script.getClass().getName());
		context.getInput().setPhysicalOnly(!exempt);

		try
		{
			script.start(context);
		}
		catch (Throwable ex)
		{
			log.error("Unable to start routine {}", script.getName(), ex);
			activeScript = null;
			context.getInput().setGroundItemPickupFilter(null);
			context.getInput().stopPileTracking();
			context.getInput().setFastMouse(false);
			context.getInput().setPhysicalOnly(false);
			script.setStatus("Error: " + ex.getMessage());

			try
			{
				script.stop();
			}
			catch (Throwable stopEx)
			{
				log.warn("Unable to stop failed routine {}", script.getName(), stopEx);
			}
		}
	}

	/** Start/stop hotkey: stops the running routine, or restarts the last one started. */
	public synchronized void toggle()
	{
		if (activeScript != null)
		{
			stop();
		}
		else if (lastScript != null)
		{
			start(lastScript);
		}
	}

	public synchronized void stop()
	{
		Routine script = activeScript;
		activeScript = null;
		if (context.getInput().isRecording())
		{
			context.getInput().stopRecording();
		}
		context.getInput().stopPlayback();

		context.getInput().stopCamera();
		context.getInput().setGroundItemPickupFilter(null);
		context.getInput().stopPileTracking();
		context.getInput().setFastMouse(false);
		context.getInput().setPhysicalOnly(false);

		if (script == null)
		{
			return;
		}

		try
		{
			script.stop();
		}
		catch (Throwable ex)
		{
			log.warn("Unable to stop routine {}", script.getName(), ex);
			script.setStatus("Error: " + ex.getMessage());
		}
	}

	/** Client thread, every frame: forwards to the active routine's onClientTick. */
	public synchronized void onClientTick()
	{
		Routine script = activeScript;
		if (script == null)
		{
			return;
		}
		try
		{
			script.clientTick();
		}
		catch (Throwable ex)
		{
			log.warn("Routine {} client tick failed: {}", script.getName(), describeFailure(ex), ex);
		}
	}

	public synchronized void onGameTick()
	{
		Routine script = activeScript;
		if (script == null)
		{
			return;
		}

		try
		{
			script.tick();
		}
		catch (Throwable ex)
		{
			log.error("Routine {} failed: {}", script.getName(), describeFailure(ex), ex);
			activeScript = null;
			if (context.getInput().isRecording())
			{
				context.getInput().stopRecording();
			}
			context.getInput().stopPlayback();
			context.getInput().setGroundItemPickupFilter(null);
			context.getInput().stopPileTracking();
			context.getInput().setFastMouse(false);
			context.getInput().setPhysicalOnly(false);

			try
			{
				script.stop();
			}
			catch (Throwable stopEx)
			{
				log.warn("Unable to stop failed routine {}", script.getName(), stopEx);
			}

			script.setStatus("Error: " + ex.getMessage());
		}
	}

	/** One line: the exception, its root cause and where it was thrown. */
	static String describeFailure(Throwable ex)
	{
		Throwable root = ex;
		while (root.getCause() != null && root.getCause() != root)
		{
			root = root.getCause();
		}
		StringBuilder line = new StringBuilder(ex.toString());
		if (root != ex)
		{
			line.append(" caused by ").append(root);
		}
		StackTraceElement[] trace = ex.getStackTrace();
		if (trace.length > 0)
		{
			line.append(" at ").append(trace[0]);
		}
		return line.toString().replace('\n', ' ');
	}
}
