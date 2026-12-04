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
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.rsbuddy.input.record;

import java.awt.Point;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Captures the input events GameInput actually sends, with wall-clock delays.
 * It is deliberately fed from GameInput rather than from the canvas listener so
 * only real routine actions are recorded and playback cannot record itself.
 */
public final class RunRecorder
{
	private final String name;
	private final long startedNanos;
	private final List<RecordedInputEvent> events = new ArrayList<>();
	private long lastNanos;

	public RunRecorder(String name)
	{
		this.name = RunStore.sanitize(name);
		this.startedNanos = System.nanoTime();
		this.lastNanos = startedNanos;
	}

	public synchronized void mouse(int id, Point point, int button, int clickCount, int modifiers)
	{
		int type;
		switch (id)
		{
			case MouseEvent.MOUSE_MOVED:
				type = RecordedInputEvent.MOUSE_MOVED;
				break;
			case MouseEvent.MOUSE_PRESSED:
				type = RecordedInputEvent.MOUSE_PRESSED;
				break;
			case MouseEvent.MOUSE_RELEASED:
				type = RecordedInputEvent.MOUSE_RELEASED;
				break;
			default:
				return;
		}
		if (point == null)
		{
			return;
		}
		RecordedInputEvent event = new RecordedInputEvent(delay(), type);
		event.x = point.x;
		event.y = point.y;
		event.button = button;
		event.clickCount = clickCount;
		event.modifiers = modifiers;
		events.add(event);
	}

	public synchronized void key(int id, int keyCode)
	{
		int type;
		if (id == KeyEvent.KEY_PRESSED)
		{
			type = RecordedInputEvent.KEY_PRESSED;
		}
		else if (id == KeyEvent.KEY_RELEASED)
		{
			type = RecordedInputEvent.KEY_RELEASED;
		}
		else
		{
			return;
		}
		RecordedInputEvent event = new RecordedInputEvent(delay(), type);
		event.keyCode = keyCode;
		events.add(event);
	}

	public synchronized void typed(char character)
	{
		RecordedInputEvent event = new RecordedInputEvent(delay(), RecordedInputEvent.KEY_TYPED);
		event.keyChar = character;
		events.add(event);
	}

	public synchronized RecordedRun finish(int canvasWidth, int canvasHeight)
	{
		long now = System.nanoTime();
		RecordedRun run = new RecordedRun();
		run.name = name;
		run.createdAt = System.currentTimeMillis();
		run.durationMs = (now - startedNanos) / 1_000_000L;
		run.canvasWidth = Math.max(0, canvasWidth);
		run.canvasHeight = Math.max(0, canvasHeight);
		run.events = new ArrayList<>(events);
		return run;
	}

	private long delay()
	{
		long now = System.nanoTime();
		long delay = Math.max(0, (now - lastNanos) / 1_000_000L);
		lastNanos = now;
		return delay;
	}
}
