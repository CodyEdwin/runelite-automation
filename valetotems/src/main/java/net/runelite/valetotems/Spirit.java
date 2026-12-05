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
package net.runelite.valetotems;

import java.awt.Color;

public enum Spirit
{
	BUFFALO("Buffalo", 1, new Color(0xFF4444)),
	JAGUAR("Jaguar", 2, new Color(0xFFA500)),
	EAGLE("Eagle", 3, new Color(0xFFFF55)),
	SNAKE("Snake", 4, new Color(0x55FF55)),
	SCORPION("Scorpion", 5, new Color(0x5599FF));

	private final String label;
	private final int number;
	private final Color color;

	Spirit(String label, int number, Color color)
	{
		this.label = label;
		this.number = number;
		this.color = color;
	}

	public String getLabel()
	{
		return label;
	}

	public int getNumber()
	{
		return number;
	}

	public Color getColor()
	{
		return color;
	}

	/** Reads an animal varbit. 1-5 is the carving order; 0 means empty. */
	public static Spirit fromVarbit(int value)
	{
		if (value >= 1 && value <= 5)
		{
			return values()[value - 1];
		}
		return null;
	}
}
