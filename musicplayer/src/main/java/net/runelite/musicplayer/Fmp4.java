package net.runelite.musicplayer;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;

/** Indexes the AAC frames of a (fragmented or plain) MP4 audio file, as YouTube serves them. */
final class Fmp4
{
	byte[] asc;
	int timescale = 44100;
	long[] offsets = new long[1024];
	int[] sizes = new int[1024];
	int count;
	private int trexSize, trexDur = 1024;
	// plain MP4 tables
	private int[] stsz;
	private long[] stco;
	private int[] stscFirst, stscPer;

	Fmp4(RandomAccessFile f) throws IOException
	{
		long len = f.length();
		for (long p = 0; p + 8 <= len; )
		{
			f.seek(p);
			long size = f.readInt() & 0xffffffffL;
			int type = f.readInt();
			int hdr = 8;
			if (size == 1)
			{
				size = f.readLong();
				hdr = 16;
			}
			else if (size == 0)
			{
				size = len - p;
			}
			if (size < hdr)
			{
				break;
			}
			if (type == box("moov"))
			{
				container(f, p + hdr, p + size);
			}
			else if (type == box("moof"))
			{
				moof(f, p, p + hdr, p + size);
			}
			p += size;
		}
		if (count == 0 && stsz != null && stco != null)
		{
			plainTables();
		}
		if (asc == null || count == 0)
		{
			throw new IOException("no AAC audio found");
		}
		offsets = Arrays.copyOf(offsets, count);
		sizes = Arrays.copyOf(sizes, count);
	}

	private static int box(String s)
	{
		return s.charAt(0) << 24 | s.charAt(1) << 16 | s.charAt(2) << 8 | s.charAt(3);
	}

	private void container(RandomAccessFile f, long start, long end) throws IOException
	{
		for (long p = start; p + 8 <= end; )
		{
			f.seek(p);
			long size = f.readInt() & 0xffffffffL;
			int type = f.readInt();
			if (size < 8)
			{
				return;
			}
			long body = p + 8;
			if (type == box("trak") || type == box("mdia") || type == box("minf") || type == box("stbl") || type == box("mvex"))
			{
				container(f, body, p + size);
			}
			else if (type == box("mdhd"))
			{
				f.seek(body);
				int ver = f.readUnsignedByte();
				f.seek(body + 4 + (ver == 1 ? 16 : 8));
				timescale = f.readInt();
			}
			else if (type == box("stsd"))
			{
				stsd(f, body + 8, p + size);
			}
			else if (type == box("trex"))
			{
				f.seek(body + 12);
				trexDur = f.readInt();
				trexSize = f.readInt();
			}
			else if (type == box("stsz"))
			{
				f.seek(body + 4);
				int fixed = f.readInt(), n = f.readInt();
				stsz = new int[n];
				for (int i = 0; i < n; i++)
				{
					stsz[i] = fixed != 0 ? fixed : f.readInt();
				}
			}
			else if (type == box("stco") || type == box("co64"))
			{
				f.seek(body + 4);
				int n = f.readInt();
				stco = new long[n];
				for (int i = 0; i < n; i++)
				{
					stco[i] = type == box("co64") ? f.readLong() : f.readInt() & 0xffffffffL;
				}
			}
			else if (type == box("stsc"))
			{
				f.seek(body + 4);
				int n = f.readInt();
				stscFirst = new int[n];
				stscPer = new int[n];
				for (int i = 0; i < n; i++)
				{
					stscFirst[i] = f.readInt();
					stscPer[i] = f.readInt();
					f.readInt();
				}
			}
			p += size;
		}
	}

	private void stsd(RandomAccessFile f, long start, long end) throws IOException
	{
		f.seek(start);
		long size = f.readInt() & 0xffffffffL;
		if (f.readInt() != box("mp4a"))
		{
			return;
		}
		for (long p = start + 8 + 28; p + 8 <= start + size; )
		{
			f.seek(p);
			long s = f.readInt() & 0xffffffffL;
			int type = f.readInt();
			if (s < 8)
			{
				return;
			}
			if (type == box("esds"))
			{
				f.seek(p + 12);
				esds(f, p + s);
				return;
			}
			p += s;
		}
	}

	private static int descLen(RandomAccessFile f) throws IOException
	{
		int n = 0;
		for (int i = 0; i < 4; i++)
		{
			int b = f.readUnsignedByte();
			n = n << 7 | (b & 0x7f);
			if ((b & 0x80) == 0)
			{
				break;
			}
		}
		return n;
	}

	private void esds(RandomAccessFile f, long end) throws IOException
	{
		while (f.getFilePointer() < end)
		{
			int tag = f.readUnsignedByte();
			int len = descLen(f);
			if (tag == 3)
			{
				f.readUnsignedShort();
				int flags = f.readUnsignedByte();
				if ((flags & 0x80) != 0)
				{
					f.readUnsignedShort();
				}
				if ((flags & 0x40) != 0)
				{
					f.skipBytes(f.readUnsignedByte());
				}
				if ((flags & 0x20) != 0)
				{
					f.readUnsignedShort();
				}
			}
			else if (tag == 4)
			{
				f.skipBytes(13);
			}
			else if (tag == 5)
			{
				asc = new byte[len];
				f.readFully(asc);
				return;
			}
			else
			{
				f.skipBytes(len);
			}
		}
	}

	private void moof(RandomAccessFile f, long moofStart, long start, long end) throws IOException
	{
		for (long p = start; p + 8 <= end; )
		{
			f.seek(p);
			long size = f.readInt() & 0xffffffffL;
			int type = f.readInt();
			if (size < 8)
			{
				return;
			}
			if (type == box("traf"))
			{
				traf(f, moofStart, p + 8, p + size);
			}
			p += size;
		}
	}

	private void traf(RandomAccessFile f, long moofStart, long start, long end) throws IOException
	{
		long base = moofStart;
		int defSize = trexSize;
		long next = -1;
		for (long p = start; p + 8 <= end; )
		{
			f.seek(p);
			long size = f.readInt() & 0xffffffffL;
			int type = f.readInt();
			if (size < 8)
			{
				return;
			}
			if (type == box("tfhd"))
			{
				int flags = f.readInt() & 0xffffff;
				f.readInt();
				if ((flags & 0x1) != 0)
				{
					base = f.readLong();
				}
				if ((flags & 0x2) != 0)
				{
					f.readInt();
				}
				if ((flags & 0x8) != 0)
				{
					f.readInt();
				}
				if ((flags & 0x10) != 0)
				{
					defSize = f.readInt();
				}
			}
			else if (type == box("trun"))
			{
				int flags = f.readInt() & 0xffffff;
				int n = f.readInt();
				long off = next >= 0 && (flags & 0x1) == 0 ? next : base + ((flags & 0x1) != 0 ? f.readInt() : 0);
				if ((flags & 0x4) != 0)
				{
					f.readInt();
				}
				for (int i = 0; i < n; i++)
				{
					if ((flags & 0x100) != 0)
					{
						f.readInt();
					}
					int s = (flags & 0x200) != 0 ? f.readInt() : defSize;
					if ((flags & 0x400) != 0)
					{
						f.readInt();
					}
					if ((flags & 0x800) != 0)
					{
						f.readInt();
					}
					add(off, s);
					off += s;
				}
				next = off;
			}
			p += size;
		}
	}

	private void plainTables()
	{
		int sample = 0;
		for (int c = 0; c < stco.length; c++)
		{
			int per = 0;
			for (int i = 0; i < stscFirst.length; i++)
			{
				if (stscFirst[i] <= c + 1)
				{
					per = stscPer[i];
				}
			}
			long off = stco[c];
			for (int k = 0; k < per && sample < stsz.length; k++)
			{
				add(off, stsz[sample]);
				off += stsz[sample++];
			}
		}
	}

	private void add(long off, int size)
	{
		if (count == offsets.length)
		{
			offsets = Arrays.copyOf(offsets, count * 2);
			sizes = Arrays.copyOf(sizes, count * 2);
		}
		offsets[count] = off;
		sizes[count++] = size;
	}
}
