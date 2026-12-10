// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.Headers;
import okhttp3.OkHttpClient;
import okhttp3.RequestBody;

/**
 * YouTube extraction boundary for the first Sawn migration stage.
 *
 * This uses the GPL NewPipe Extractor engine that Sawn is based on. Keeping
 * extraction behind this class allows the UI/player to move to Sawn's native
 * components later without coupling the legacy social activity to the library.
 */
public final class SawnYoutubeExtractor {
    public static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) "
                    + "Gecko/20100101 Firefox/128.0";
    private static final Object INITIALIZATION_LOCK = new Object();
    private static volatile boolean initialized;
    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build();

    private SawnYoutubeExtractor() {
    }

    public static List<VideoResult> search(String query)
            throws IOException, ExtractionException {
        initialize();
        StreamingService youtube = ServiceList.YouTube;
        SearchInfo searchInfo = SearchInfo.getInfo(
                youtube, youtube.getSearchQHFactory().fromQuery(query));
        List<VideoResult> results = new ArrayList<>();
        for (InfoItem item : searchInfo.getRelatedItems()) {
            if (item instanceof StreamInfoItem) {
                StreamInfoItem stream = (StreamInfoItem) item;
                results.add(new VideoResult(
                        stream.getUrl(),
                        stream.getName(),
                        stream.getUploaderName(),
                        stream.getDuration()));
            }
        }
        return Collections.unmodifiableList(results);
    }

    public static PlaybackInfo getPlaybackInfo(String url)
            throws IOException, ExtractionException {
        initialize();
        StreamInfo streamInfo = StreamInfo.getInfo(url);

        String dashUrl = streamInfo.getDashMpdUrl();
        if (isHttpsUrl(dashUrl)) {
            return new PlaybackInfo(
                    streamInfo.getName(), streamInfo.getUploaderName(), dashUrl,
                    androidx.media3.common.MimeTypes.APPLICATION_MPD);
        }

        String hlsUrl = streamInfo.getHlsUrl();
        if (isHttpsUrl(hlsUrl)) {
            return new PlaybackInfo(
                    streamInfo.getName(), streamInfo.getUploaderName(), hlsUrl,
                    androidx.media3.common.MimeTypes.APPLICATION_M3U8);
        }

        VideoStream bestProgressiveStream = null;
        int bestHeight = -1;
        for (VideoStream stream : streamInfo.getVideoStreams()) {
            if (!stream.isUrl() || stream.isVideoOnly() || !isHttpsUrl(stream.getContent())) {
                continue;
            }
            int height = parseHeight(stream.getResolution());
            if (bestProgressiveStream == null
                    || (height <= 720 && height > bestHeight)
                    || (bestHeight > 720 && height < bestHeight)) {
                bestProgressiveStream = stream;
                bestHeight = height;
            }
        }
        if (bestProgressiveStream != null) {
            return new PlaybackInfo(
                    streamInfo.getName(), streamInfo.getUploaderName(),
                    bestProgressiveStream.getContent(), null);
        }
        throw new IOException("YouTube did not provide a playable video stream");
    }

    public static boolean isYoutubeUrl(String value) {
        if (value == null) {
            return false;
        }
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                return false;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (uri.getRawUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return false;
            }
            String path = uri.getRawPath();
            if (host.equals("youtu.be")) {
                return path != null && path.length() > 1;
            }
            boolean youtubeHost = host.equals("youtube.com") || host.endsWith(".youtube.com");
            if (!youtubeHost || path == null) {
                return false;
            }
            if ("/watch".equals(path)) {
                String query = uri.getRawQuery();
                return query != null && query.matches("(^|.*&)v=[^&]+(&.*|$)");
            }
            return path.startsWith("/shorts/")
                    || path.startsWith("/live/")
                    || path.startsWith("/embed/")
                    || path.startsWith("/v/")
                    || path.startsWith("/clip/");
        } catch (URISyntaxException error) {
            return false;
        }
    }

    private static boolean isHttpsUrl(String value) {
        return value != null && value.startsWith("https://");
    }

    private static int parseHeight(String resolution) {
        if (resolution == null) {
            return -1;
        }
        int end = 0;
        while (end < resolution.length() && Character.isDigit(resolution.charAt(end))) {
            end++;
        }
        try {
            return end == 0 ? -1 : Integer.parseInt(resolution.substring(0, end));
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static void initialize() {
        if (initialized) {
            return;
        }
        synchronized (INITIALIZATION_LOCK) {
            if (!initialized) {
                NewPipe.init(new ExtractorDownloader());
                initialized = true;
            }
        }
    }

    private static final class ExtractorDownloader extends Downloader {
        @Override
        public Response execute(Request request) throws IOException, ReCaptchaException {
            Headers.Builder headers = new Headers.Builder();
            boolean hasUserAgent = false;
            for (Map.Entry<String, List<String>> entry : request.headers().entrySet()) {
                if ("user-agent".equalsIgnoreCase(entry.getKey())) {
                    hasUserAgent = true;
                }
                for (String value : entry.getValue()) {
                    headers.add(entry.getKey(), value);
                }
            }
            if (!hasUserAgent) {
                headers.add("User-Agent", USER_AGENT);
            }

            byte[] data = request.dataToSend();
            RequestBody body = null;
            String method = request.httpMethod().toUpperCase(Locale.ROOT);
            if ("POST".equals(method)) {
                body = RequestBody.create(null, data == null ? new byte[0] : data);
            } else if (!"GET".equals(method) && !"HEAD".equals(method) && data != null) {
                body = RequestBody.create(null, data);
            }

            okhttp3.Request httpRequest = new okhttp3.Request.Builder()
                    .url(request.url())
                    .headers(headers.build())
                    .method(method, body)
                    .build();

            try (okhttp3.Response httpResponse = HTTP_CLIENT.newCall(httpRequest).execute()) {
                Map<String, List<String>> responseHeaders = new LinkedHashMap<>();
                for (String name : httpResponse.headers().names()) {
                    responseHeaders.put(name, httpResponse.headers(name));
                }
                String responseBody = httpResponse.body() == null
                        ? "" : httpResponse.body().string();
                return new Response(
                        httpResponse.code(),
                        httpResponse.message(),
                        responseHeaders,
                        responseBody,
                        httpResponse.request().url().toString());
            }
        }
    }

    public static final class VideoResult {
        private final String url;
        private final String title;
        private final String uploader;
        private final long durationSeconds;

        private VideoResult(String url, String title, String uploader, long durationSeconds) {
            this.url = url;
            this.title = title;
            this.uploader = uploader;
            this.durationSeconds = durationSeconds;
        }

        public String getUrl() {
            return url;
        }

        public String getTitle() {
            return title;
        }

        public String getUploader() {
            return uploader;
        }

        public long getDurationSeconds() {
            return durationSeconds;
        }
    }

    public static final class PlaybackInfo {
        private final String title;
        private final String uploader;
        private final String streamUrl;
        private final String mimeType;

        private PlaybackInfo(String title, String uploader, String streamUrl, String mimeType) {
            this.title = title;
            this.uploader = uploader;
            this.streamUrl = streamUrl;
            this.mimeType = mimeType;
        }

        public String getTitle() {
            return title;
        }

        public String getUploader() {
            return uploader;
        }

        public String getStreamUrl() {
            return streamUrl;
        }

        public String getMimeType() {
            return mimeType;
        }
    }
}
