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
package net.runelite.rsbuddy.routines;

import java.util.Arrays;
import java.util.List;
import net.runelite.rsbuddy.input.GameInput;
import net.runelite.rsbuddy.input.record.RecordedRun;
import net.runelite.rsbuddy.input.record.RunStore;
import net.runelite.rsbuddy.routine.Routine;
import net.runelite.rsbuddy.routine.RoutineSetting;

/**
 * Replays a whole recorded input run, with coherent path wobble and timing
 * jitter so repeated runs are similar but never identical.
 *
 * <p>Record a run with {@code ::rsbuddy record <name>}, start a normal routine,
 * then stop it. The run is saved under
 * {@code ~/.runelite/rsbuddy/recordings/<name>.json}. Select this routine and
 * set the recording name (blank means the newest recording).</p>
 */
public final class RecordedRoutine extends Routine
{
	private static final String FILE_KEY = "recordedRunFile";
	private static final String VARIATION_KEY = "recordedRunVariation";
	private static final String LOOPS_KEY = "recordedRunLoops";

	public RecordedRoutine()
	{
		super("Recorded Routine", "Replays a recorded routine run with slight human variation.");
	}

	@Override
	public List<RoutineSetting> getRoutineSettings()
	{
		return Arrays.asList(
			RoutineSetting.text(FILE_KEY, "Recording name",
				"Name from ::rsbuddy record <name>. Leave blank to use the newest recording.", ""),
			RoutineSetting.integer(VARIATION_KEY, "Variation (0-100)",
				"How much the path and timing may differ from the recording.", 35),
			RoutineSetting.integer(LOOPS_KEY, "Loops (0 = infinite)",
				"How many times to replay the recording.", 1));
	}

	@Override
	protected void onStart()
	{
		GameInput input = getContext().getInput();
		if (input.isRecording())
		{
			setStatus("Stop recording before replaying");
			return;
		}

		String name = stringSetting(FILE_KEY, "");
		RecordedRun run = name.isBlank() ? RunStore.latest() : RunStore.load(name);
		if (run == null)
		{
			setStatus("No recording found: " + (name.isBlank() ? "newest" : name));
			return;
		}

		int variation = clamp(intSetting(VARIATION_KEY, 35), 0, 100);
		int loops = Math.max(0, intSetting(LOOPS_KEY, 1));
		boolean started = input.playRecorded(run, variation / 100.0, loops,
			() -> setStatus("Recorded run finished"));
		if (!started)
		{
			setStatus("Could not start recording");
			return;
		}
		setStatus("Playing " + run.name + " (" + variation + "% variation"
			+ (loops == 0 ? ", looping)" : ", " + loops + "x)"));
	}

	@Override
	protected void onGameTick()
	{
		GameInput input = getContext().getInput();
		if (!input.isPlaybackActive() && getStatus().startsWith("Playing "))
		{
			setStatus("Recorded run finished");
		}
	}

	@Override
	protected void onStop()
	{
		if (getContext() != null)
		{
			getContext().getInput().stopPlayback();
		}
	}

	private int intSetting(String key, int fallback)
	{
		String value = getContext().getSetting(key);
		if (value == null || value.isBlank())
		{
			return fallback;
		}
		try
		{
			return Integer.parseInt(value.trim());
		}
		catch (NumberFormatException ex)
		{
			return fallback;
		}
	}

	private String stringSetting(String key, String fallback)
	{
		String value = getContext().getSetting(key);
		return value == null ? fallback : value.trim();
	}

	private static int clamp(int value, int min, int max)
	{
		return Math.max(min, Math.min(max, value));
	}
}
