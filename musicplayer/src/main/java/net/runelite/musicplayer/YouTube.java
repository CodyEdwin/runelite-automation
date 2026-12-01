package net.runelite.musicplayer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import okhttp3.OkHttpClient;
import okhttp3.RequestBody;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

/** YouTube search and audio download through NewPipe Extractor. */
final class YouTube
{
	private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0";
	private static final int CHUNK = 1 << 20;

	static final class Result
	{
		final String title, artist, url;
		final long seconds;

		Result(String title, String artist, String url, long seconds)
		{
			this.title = title;
			this.artist = artist;
			this.url = url;
			this.seconds = seconds;
		}
	}

	/** Search filters: label and NewPipe content filter. */
	static final String[][] FILTERS = {{"Songs", "music_songs"}, {"Music videos", "music_videos"}, {"All videos", "videos"}};

	private final OkHttpClient http;

	YouTube(OkHttpClient http)
	{
		this.http = http;
		NewPipe.init(new Downloader()
		{
			@Override
			public Response execute(Request r) throws IOException
			{
				okhttp3.Request.Builder b = new okhttp3.Request.Builder().url(r.url());
				byte[] data = r.dataToSend();
				RequestBody body = data != null ? RequestBody.create(null, data)
					: "POST".equals(r.httpMethod()) ? RequestBody.create(null, new byte[0]) : null;
				b.method(r.httpMethod(), body);
				b.header("User-Agent", UA);
				for (Map.Entry<String, List<String>> h : r.headers().entrySet())
				{
					b.removeHeader(h.getKey());
					for (String v : h.getValue())
					{
						b.addHeader(h.getKey(), v);
					}
				}
				try (okhttp3.Response res = http.newCall(b.build()).execute())
				{
					return new Response(res.code(), res.message(), res.headers().toMultimap(),
						res.body() == null ? null : res.body().string(), res.request().url().toString());
				}
			}
		});
	}

	List<Result> search(String query, String filter) throws Exception
	{
		SearchExtractor s = ServiceList.YouTube.getSearchExtractor(query, Collections.singletonList(filter), "");
		s.fetchPage();
		List<Result> out = new ArrayList<>();
		for (InfoItem it : s.getInitialPage().getItems())
		{
			if (it instanceof StreamInfoItem)
			{
				StreamInfoItem si = (StreamInfoItem) it;
				out.add(new Result(si.getName(), artist(si.getUploaderName()), si.getUrl(), si.getDuration()));
			}
		}
		return out;
	}

	static String artist(String uploader)
	{
		if (uploader == null)
		{
			return "";
		}
		return uploader.endsWith(" - Topic") ? uploader.substring(0, uploader.length() - 8) : uploader;
	}

	/** Downloads the best M4A (AAC) audio into Music/artist/title.m4a; returns the file. */
	File download(Result r, Library lib, IntConsumer percent) throws Exception
	{
		StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, r.url);
		AudioStream best = null;
		for (AudioStream a : info.getAudioStreams())
		{
			if (a.getFormat() != null && "m4a".equals(a.getFormat().getSuffix()) && a.isUrl()
				&& (best == null || a.getAverageBitrate() > best.getAverageBitrate()))
			{
				best = a;
			}
		}
		if (best == null)
		{
			throw new IOException("no AAC audio for this video");
		}
		String artist = r.artist.isEmpty() ? artist(info.getUploaderName()) : r.artist;
		File target = lib.target(artist, r.title.isEmpty() ? info.getName() : r.title);
		target.getParentFile().mkdirs();
		File part = new File(target.getParentFile(), "." + target.getName() + ".part");
		try (FileOutputStream out = new FileOutputStream(part))
		{
			long pos = 0, total = -1;
			byte[] buf = new byte[64 * 1024];
			while (total < 0 || pos < total)
			{
				okhttp3.Request req = new okhttp3.Request.Builder().url(best.getContent())
					.header("Range", "bytes=" + pos + "-" + (pos + CHUNK - 1)).header("User-Agent", UA).build();
				try (okhttp3.Response res = http.newCall(req).execute())
				{
					if (res.code() != 206 && res.code() != 200)
					{
						throw new IOException("download failed: HTTP " + res.code());
					}
					String cr = res.header("Content-Range");
					if (cr != null && cr.indexOf('/') > 0)
					{
						total = Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim());
					}
					long got = 0;
					try (InputStream in = res.body().byteStream())
					{
						int n;
						while ((n = in.read(buf)) > 0)
						{
							out.write(buf, 0, n);
							got += n;
						}
					}
					pos += got;
					if (res.code() == 200 || got == 0)
					{
						total = pos;
					}
				}
				if (total > 0)
				{
					percent.accept((int) (pos * 100 / total));
				}
			}
		}
		catch (Exception e)
		{
			part.delete();
			throw e;
		}
		target.delete();
		if (!part.renameTo(target))
		{
			part.delete();
			throw new IOException("can't save " + target);
		}
		return target;
	}
}
