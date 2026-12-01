package net.runelite.musicplayer;

import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.aac.SampleBuffer;

/** Plays a queue of downloaded songs on its own thread (AAC decoded with JAAD, out through Java Sound). */
final class Player
{
	private static final Logger log = LoggerFactory.getLogger(Player.class);
	static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

	private final Runnable changed;
	private final Random rnd = new Random();
	private List<Song> queue = new ArrayList<>();
	private int index = -1;
	private int gen;
	volatile boolean paused;
	volatile float volume = 0.7f;
	volatile boolean shuffle;
	volatile int repeat = REPEAT_ALL;
	private volatile int seekFrame = -1;
	private volatile int frame, frames, samplesPerFrame = 1024, rate = 44100;
	volatile String error;

	Player(Runnable changed)
	{
		this.changed = changed;
	}

	synchronized Song current()
	{
		return index >= 0 && index < queue.size() ? queue.get(index) : null;
	}

	synchronized void play(List<Song> songs, int start)
	{
		if (songs.isEmpty())
		{
			return;
		}
		queue = new ArrayList<>(songs);
		index = Math.max(0, Math.min(start, queue.size() - 1));
		startCurrent();
	}

	synchronized void togglePause()
	{
		if (current() == null)
		{
			return;
		}
		paused = !paused;
		changed.run();
	}

	synchronized void next()
	{
		advance(1, false);
	}

	synchronized void previous()
	{
		if (current() != null && position() > 3)
		{
			seek(0);
			return;
		}
		advance(-1, false);
	}

	synchronized void stop()
	{
		gen++;
		index = -1;
		paused = false;
		frame = frames = 0;
		changed.run();
	}

	/** Drops a deleted song from the queue. */
	synchronized void removed(Song s)
	{
		int i = queue.indexOf(s);
		if (i < 0)
		{
			return;
		}
		queue.remove(i);
		if (i == index)
		{
			if (queue.isEmpty())
			{
				stop();
				return;
			}
			index = Math.min(i, queue.size() - 1);
			startCurrent();
		}
		else if (i < index)
		{
			index--;
		}
	}

	void seek(double seconds)
	{
		seekFrame = (int) (seconds * rate / samplesPerFrame);
	}

	double position()
	{
		return (double) frame * samplesPerFrame / rate;
	}

	double duration()
	{
		return (double) frames * samplesPerFrame / rate;
	}

	private void advance(int dir, boolean auto)
	{
		if (queue.isEmpty())
		{
			return;
		}
		if (auto && repeat == REPEAT_ONE)
		{
			startCurrent();
			return;
		}
		int n = queue.size();
		int next;
		if (shuffle && n > 1)
		{
			do
			{
				next = rnd.nextInt(n);
			}
			while (next == index);
		}
		else
		{
			next = index + dir;
		}
		if (next >= n || next < 0)
		{
			if (auto && repeat == REPEAT_OFF)
			{
				stop();
				return;
			}
			next = (next + n) % n;
		}
		index = next;
		startCurrent();
	}

	private void startCurrent()
	{
		int g = ++gen;
		Song s = queue.get(index);
		paused = false;
		error = null;
		frame = frames = 0;
		seekFrame = -1;
		Thread t = new Thread(() -> run(s, g), "Music Player");
		t.setDaemon(true);
		t.start();
		changed.run();
	}

	private void run(Song song, int g)
	{
		SourceDataLine line = null;
		try (RandomAccessFile f = new RandomAccessFile(song.file, "r"))
		{
			Fmp4 m = new Fmp4(f);
			Decoder d = new Decoder(m.asc);
			SampleBuffer sb = new SampleBuffer();
			sb.setBigEndian(false);
			frames = m.count;
			int i = 0, bad = 0;
			while (i < m.count && g == gen)
			{
				int sk = seekFrame;
				if (sk >= 0)
				{
					seekFrame = -1;
					i = Math.max(0, Math.min(m.count - 1, sk));
					frame = i;
					if (line != null)
					{
						line.flush();
					}
				}
				if (paused)
				{
					if (line != null && line.isRunning())
					{
						line.stop();
					}
					Thread.sleep(40);
					continue;
				}
				byte[] b = new byte[m.sizes[i]];
				f.seek(m.offsets[i]);
				f.readFully(b);
				i++;
				try
				{
					d.decodeFrame(b, sb);
				}
				catch (Exception e)
				{
					if (++bad > 50)
					{
						throw e;
					}
					continue;
				}
				byte[] pcm = sb.getData();
				int ch = Math.max(1, sb.getChannels());
				if (line == null)
				{
					rate = sb.getSampleRate();
					samplesPerFrame = Math.max(1, pcm.length / (2 * ch));
					AudioFormat fmt = new AudioFormat(rate, 16, ch, true, false);
					line = AudioSystem.getSourceDataLine(fmt);
					line.open(fmt, rate * ch * 2 / 4);
				}
				if (!line.isRunning())
				{
					line.start();
				}
				gain(pcm);
				line.write(pcm, 0, pcm.length);
				frame = i;
				if ((i & 31) == 0)
				{
					changed.run();
				}
			}
			if (line != null && g == gen)
			{
				line.drain();
			}
		}
		catch (Exception e)
		{
			log.warn("Music Player: can't play {}", song.file, e);
			error = "Can't play " + song.title + ": " + e.getMessage();
		}
		finally
		{
			if (line != null)
			{
				line.close();
			}
		}
		synchronized (this)
		{
			if (g == gen)
			{
				if (error != null && queue.size() <= 1)
				{
					stop();
				}
				else
				{
					advance(1, true);
				}
			}
		}
	}

	private void gain(byte[] pcm)
	{
		float v = volume * volume;
		if (v >= 0.999f)
		{
			return;
		}
		for (int k = 0; k + 1 < pcm.length; k += 2)
		{
			int s = (short) ((pcm[k] & 0xff) | pcm[k + 1] << 8);
			s = (int) (s * v);
			pcm[k] = (byte) s;
			pcm[k + 1] = (byte) (s >> 8);
		}
	}
}
