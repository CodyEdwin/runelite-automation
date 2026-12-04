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

/**
 * One recorded input event. Delays are relative to the previous event and all
 * mouse coordinates are canvas coordinates, so a recording can be replayed
 * after the window moves.
 */
public final class RecordedInputEvent
{
	public static final int MOUSE_MOVED = 0;
	public static final int MOUSE_PRESSED = 1;
	public static final int MOUSE_RELEASED = 2;
	public static final int KEY_PRESSED = 3;
	public static final int KEY_RELEASED = 4;
	public static final int KEY_TYPED = 5;
	public static final int WHEEL = 6;

	public long delayMs;
	public int type;
	public int x;
	public int y;
	public int button;
	public int clickCount;
	public int modifiers;
	public int keyCode;
	public int keyChar;
	public int scroll;

	public RecordedInputEvent()
	{
	}

	public RecordedInputEvent(long delayMs, int type)
	{
		this.delayMs = delayMs;
		this.type = type;
	}

	public boolean isMouse()
	{
		return type == MOUSE_MOVED || type == MOUSE_PRESSED || type == MOUSE_RELEASED || type == WHEEL;
	}
}
