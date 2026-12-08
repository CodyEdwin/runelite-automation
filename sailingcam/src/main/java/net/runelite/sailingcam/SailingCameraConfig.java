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

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup(SailingCameraConfig.GROUP)
public interface SailingCameraConfig extends Config
{
	String GROUP = "sailingcamera";

	@ConfigItem(
		keyName = "lockCamera",
		name = "Lock camera to boat",
		description = "Keep the camera pointing the same way as the boat",
		position = 0
	)
	default boolean lockCamera()
	{
		return true;
	}

	@ConfigItem(
		keyName = "onlyAtHelm",
		name = "Only at the helm",
		description = "Only lock the camera while you are steering",
		position = 1
	)
	default boolean onlyAtHelm()
	{
		return true;
	}

	@ConfigItem(
		keyName = "useTargetHeading",
		name = "Follow target heading",
		description = "Follow the boat's destination heading instead of its current facing",
		position = 2
	)
	default boolean useTargetHeading()
	{
		return true;
	}

	@Range(min = -1024, max = 1024)
	@ConfigItem(
		keyName = "yawOffset",
		name = "Yaw offset",
		description = "Rotate the locked camera around the boat (in game angle units)",
		position = 3
	)
	default int yawOffset()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "overridePitch",
		name = "Override pitch",
		description = "Also lock the camera pitch",
		position = 4
	)
	default boolean overridePitch()
	{
		return false;
	}

	@Range(min = 128, max = 768)
	@ConfigItem(
		keyName = "pitch",
		name = "Pitch",
		description = "Camera pitch when override is on",
		position = 5
	)
	default int pitch()
	{
		return 256;
	}

	@ConfigItem(
		keyName = "steerWithArrows",
		name = "Arrow keys steer",
		description = "Left/right arrow keys turn the boat instead of the camera",
		position = 6
	)
	default boolean steerWithArrows()
	{
		return true;
	}

	@Range(min = 16, max = 256)
	@ConfigItem(
		keyName = "headingStep",
		name = "Arrow step",
		description = "How far one arrow press turns the boat (2048 = full circle)",
		position = 7
	)
	default int headingStep()
	{
		return 128;
	}

	@Range(min = 1, max = 20)
	@ConfigItem(
		keyName = "headingDistance",
		name = "Heading click distance",
		description = "Tiles in front of the boat used for the set-heading click",
		position = 8
	)
	default int headingDistance()
	{
		return 8;
	}
}
