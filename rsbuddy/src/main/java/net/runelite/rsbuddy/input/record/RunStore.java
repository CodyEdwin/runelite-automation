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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reads and writes recorded runs under {@code ~/.runelite/rsbuddy/recordings}. */
public final class RunStore
{
	private static final Logger log = LoggerFactory.getLogger(RunStore.class);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path DIRECTORY = Path.of(System.getProperty("user.home"),
		".runelite", "rsbuddy", "recordings");

	private RunStore()
	{
	}

	public static synchronized String save(RecordedRun run)
	{
		if (run == null)
		{
			return null;
		}
		String name = sanitize(run.name);
		run.name = name;
		try
		{
			Files.createDirectories(DIRECTORY);
			Path file = DIRECTORY.resolve(name + ".json");
			Files.writeString(file, GSON.toJson(run), StandardCharsets.UTF_8);
			return file.toString();
		}
		catch (IOException ex)
		{
			log.warn("Unable to save recorded run {}", name, ex);
			return null;
		}
	}

	public static synchronized RecordedRun load(String name)
	{
		Path file = DIRECTORY.resolve(sanitize(name) + ".json");
		if (!Files.isRegularFile(file))
		{
			return null;
		}
		try
		{
			RecordedRun run = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), RecordedRun.class);
			if (run == null || run.events == null || run.events.isEmpty())
			{
				return null;
			}
			return run;
		}
		catch (IOException | RuntimeException ex)
		{
			log.warn("Unable to load recorded run {}", file, ex);
			return null;
		}
	}

	public static synchronized RecordedRun latest()
	{
		List<String> names = list();
		return names.isEmpty() ? null : load(names.get(0));
	}

	public static synchronized List<String> list()
	{
		List<Path> files = new ArrayList<>();
		if (Files.isDirectory(DIRECTORY))
		{
			try (DirectoryStream<Path> stream = Files.newDirectoryStream(DIRECTORY, "*.json"))
			{
				for (Path file : stream)
				{
					files.add(file);
				}
			}
			catch (IOException ex)
			{
				log.warn("Unable to list recorded runs", ex);
			}
		}
		files.sort(Comparator.comparingLong((Path file) -> file.toFile().lastModified()).reversed());
		List<String> names = new ArrayList<>();
		for (Path file : files)
		{
			String fileName = file.getFileName().toString();
			names.add(fileName.substring(0, fileName.length() - ".json".length()));
		}
		return names;
	}

	public static Path directory()
	{
		return DIRECTORY;
	}

	public static String sanitize(String name)
	{
		String value = name == null ? "" : name.trim();
		value = value.replaceAll("[^A-Za-z0-9._-]+", "_");
		if (value.isEmpty())
		{
			value = "last";
		}
		if (value.length() > 80)
		{
			value = value.substring(0, 80);
		}
		return value;
	}
}
