// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.channel.ChannelExtractor;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabExtractor;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
                results.add(toVideoResult((StreamInfoItem) item));
            }
        }
        return Collections.unmodifiableList(results);
    }

    public static ChannelResult getChannelVideos(String channelUrl)
            throws IOException, ExtractionException {
        initialize();
        String normalizedUrl = YouTubeSubscriptionStore.normalizeChannelUrl(channelUrl);
        StreamingService youtube = ServiceList.YouTube;
        ChannelExtractor extractor = youtube.getChannelExtractor(normalizedUrl);
        // في NewPipeExtractor الحديث لا تُجلب الصفحة تلقائيًا من getInfo(extractor)
        extractor.fetchPage();
        ChannelInfo channel = ChannelInfo.getInfo(extractor);
        List<ListLinkHandler> tabs = channel.getTabs();
        if (tabs == null || tabs.isEmpty()) {
            throw new IOException("YouTube did not provide channel video tabs");
        }
        ChannelTabExtractor videosExtractor = youtube.getChannelTabExtractor(tabs.get(0));
        videosExtractor.fetchPage();
        ListExtractor.InfoItemsPage<InfoItem> page = videosExtractor.getInitialPage();
        List<VideoResult> videos = new ArrayList<>();
        for (InfoItem item : page.getItems()) {
            if (item instanceof StreamInfoItem) {
                videos.add(toVideoResult((StreamInfoItem) item));
            }
        }
        return new ChannelResult(channel.getName(), normalizedUrl,
                Collections.unmodifiableList(videos));
    }

    private static VideoResult toVideoResult(StreamInfoItem stream) {
        return new VideoResult(
                stream.getUrl(),
                stream.getName(),
                stream.getUploaderName(),
                stream.getUploaderUrl(),
                stream.getDuration(),
                bestThumbnailUrl(stream.getThumbnails()),
                stream.getViewCount());
    }

    /** يختار أكبر صورة مصغّرة لا يزيد ارتفاعها عن 480 بكسل (وإلا أول صورة متاحة). */
    private static String bestThumbnailUrl(List<Image> images) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        String best = null;
        int bestHeight = -1;
        String fallback = null;
        for (Image image : images) {
            String url = image.getUrl();
            if (url == null || url.isEmpty()) {
                continue;
            }
            if (fallback == null) {
                fallback = url;
            }
            int height = image.getHeight();
            if (height > bestHeight && height <= 480) {
                best = url;
                bestHeight = height;
            }
        }
        return best != null ? best : fallback;
    }

    public static DownloadInfo getProgressiveDownloadInfo(String videoUrl)
            throws IOException, ExtractionException {
        if (!isYoutubeUrl(videoUrl)) {
            throw new IllegalArgumentException("Only secure YouTube video URLs can be downloaded");
        }
        initialize();
        StreamInfo streamInfo = StreamInfo.getInfo(videoUrl);
        VideoStream bestStream = null;
        int bestHeight = -1;
        for (VideoStream stream : streamInfo.getVideoStreams()) {
            if (!stream.isUrl() || stream.isVideoOnly() || !isHttpsUrl(stream.getContent())
                    || stream.getFormat() == null) {
                continue;
            }
            int height = parseHeight(stream.getResolution());
            if (bestStream == null
                    || (height <= 720 && height > bestHeight)
                    || (bestHeight > 720 && height < bestHeight)) {
                bestStream = stream;
                bestHeight = height;
            }
        }
        if (bestStream == null) {
            // يوتيوب لم يعد يوفّر فيديو كاملًا (صوت+صورة) في ملف واحد لأغلب الفيديوهات؛
            // نحمّل أفضل ملف صوتي مباشر بدلًا منه (م4أ مفضّل لأنه يعمل في كل المشغلات).
            AudioStream bestAudio = null;
            for (AudioStream audio : streamInfo.getAudioStreams()) {
                if (!audio.isUrl() || !isHttpsUrl(audio.getContent()) || audio.getFormat() == null
                        || audio.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP) {
                    continue;
                }
                if (bestAudio == null || isBetterAudio(audio, bestAudio)) {
                    bestAudio = audio;
                }
            }
            if (bestAudio == null) {
                throw new IOException("YouTube did not provide a downloadable stream "
                        + "(no progressive video and no progressive audio)");
            }
            return new DownloadInfo(streamInfo.getName(), bestAudio.getContent(),
                    bestAudio.getFormat().getSuffix(), bestAudio.getFormat().getMimeType(), true);
        }
        return new DownloadInfo(streamInfo.getName(), bestStream.getContent(),
                bestStream.getFormat().getSuffix(), bestStream.getFormat().getMimeType(), false);
    }

    private static boolean isBetterAudio(AudioStream candidate, AudioStream current) {
        boolean candidateM4a = candidate.getFormat() == MediaFormat.M4A;
        boolean currentM4a = current.getFormat() == MediaFormat.M4A;
        if (candidateM4a != currentM4a) {
            return candidateM4a;
        }
        return candidate.getAverageBitrate() > current.getAverageBitrate();
    }

    public static PlaybackInfo getPlaybackInfo(String url)
            throws IOException, ExtractionException {
        initialize();
        return getDirectPlaybackInfo(url);
    }

    public static PlaybackInfo getPlaybackInfo(String url, String invidiousInstance)
            throws IOException, ExtractionException {
        initialize();
        try {
            return getDirectPlaybackInfo(url);
        } catch (IOException | ExtractionException directError) {
            if (invidiousInstance == null || invidiousInstance.trim().isEmpty()) {
                throw directError;
            }
            try {
                return getInvidiousPlaybackInfo(url, normalizeInvidiousInstance(invidiousInstance));
            } catch (IOException | ExtractionException fallbackError) {
                throw new ExtractionException(
                        "Direct YouTube playback failed (" + safeMessage(directError)
                                + "); the configured Invidious fallback also failed ("
                                + safeMessage(fallbackError) + ")",
                        fallbackError);
            }
        }
    }

    private static PlaybackInfo getDirectPlaybackInfo(String url)
            throws IOException, ExtractionException {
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

    public static String normalizeInvidiousInstance(String value) {
        try {
            URI uri = new URI(value.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null
                    || uri.getRawFragment() != null
                    || (uri.getRawPath() != null
                    && !uri.getRawPath().isEmpty()
                    && !"/".equals(uri.getRawPath()))
                    || uri.getPort() == 0
                    || uri.getPort() > 65535
                    || isYoutubeHost(uri.getHost())) {
                throw new IllegalArgumentException("Enter the HTTPS root URL of an Invidious instance");
            }
            return "https://" + uri.getRawAuthority().toLowerCase(Locale.ROOT);
        } catch (URISyntaxException | NullPointerException error) {
            throw new IllegalArgumentException("Invalid Invidious instance URL", error);
        }
    }

    private static boolean isHttpsUrl(String value) {
        return value != null && value.startsWith("https://");
    }

    private static boolean isYoutubeHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        return normalized.equals("youtube.com")
                || normalized.endsWith(".youtube.com")
                || normalized.equals("youtu.be")
                || normalized.endsWith(".youtu.be");
    }

    private static PlaybackInfo getInvidiousPlaybackInfo(String videoUrl, String instance)
            throws IOException, ExtractionException {
        String videoId = extractVideoId(videoUrl);
        String apiUrl = instance + "/api/v1/videos/"
                + URLEncoder.encode(videoId, StandardCharsets.UTF_8.name()) + "?local=true";
        okhttp3.OkHttpClient noRedirectClient = HTTP_CLIENT.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(apiUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build();
        try (okhttp3.Response response = noRedirectClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Invidious returned HTTP " + response.code());
            }
            if (!isSameOrigin(instance, response.request().url().toString())) {
                throw new IOException("Invidious redirected outside the selected instance");
            }
            if (response.body() == null) {
                throw new IOException("Invidious returned an empty response");
            }
            JsonObject video;
            try {
                video = JsonParser.parseString(response.body().string()).getAsJsonObject();
            } catch (RuntimeException error) {
                throw new IOException("Invidious returned invalid video metadata", error);
            }

            String title = jsonString(video, "title", "YouTube video");
            String uploader = jsonString(video, "author", "");
            String dashUrl = localMediaUrl(instance, jsonString(video, "dashUrl", ""));
            if (dashUrl != null) {
                return new PlaybackInfo(title, uploader, dashUrl,
                        androidx.media3.common.MimeTypes.APPLICATION_MPD);
            }
            String hlsUrl = localMediaUrl(instance, jsonString(video, "hlsUrl", ""));
            if (hlsUrl != null) {
                return new PlaybackInfo(title, uploader, hlsUrl,
                        androidx.media3.common.MimeTypes.APPLICATION_M3U8);
            }

            JsonArray formats = video.has("formatStreams") && video.get("formatStreams").isJsonArray()
                    ? video.getAsJsonArray("formatStreams") : new JsonArray();
            String bestUrl = null;
            int bestHeight = -1;
            for (JsonElement element : formats) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject format = element.getAsJsonObject();
                if (!jsonString(format, "type", "").startsWith("video/")) {
                    continue;
                }
                String mediaUrl = localMediaUrl(instance, jsonString(format, "url", ""));
                if (mediaUrl == null) {
                    continue;
                }
                int height = parseHeight(jsonString(format, "qualityLabel",
                        jsonString(format, "resolution", "")));
                if (bestUrl == null
                        || (height <= 720 && height > bestHeight)
                        || (bestHeight > 720 && height < bestHeight)) {
                    bestUrl = mediaUrl;
                    bestHeight = height;
                }
            }
            if (bestUrl != null) {
                return new PlaybackInfo(title, uploader, bestUrl, null);
            }
            throw new IOException("Invidious returned no same-origin playable stream");
        }
    }

    private static String extractVideoId(String videoUrl) throws ExtractionException {
        try {
            URI uri = new URI(videoUrl);
            if ("youtu.be".equalsIgnoreCase(uri.getHost())) {
                String path = uri.getPath();
                return path.substring(1).split("/")[0];
            }
            String path = uri.getPath();
            if ("/watch".equals(path)) {
                String query = uri.getRawQuery();
                if (query != null) {
                    for (String part : query.split("&")) {
                        if (part.startsWith("v=") && part.length() > 2) {
                            return java.net.URLDecoder.decode(
                                    part.substring(2), StandardCharsets.UTF_8.name());
                        }
                    }
                }
            } else if (path != null) {
                for (String prefix : new String[]{"/shorts/", "/live/", "/embed/", "/v/", "/clip/"}) {
                    if (path.startsWith(prefix) && path.length() > prefix.length()) {
                        return path.substring(prefix.length()).split("/")[0];
                    }
                }
            }
        } catch (Exception error) {
            throw new ExtractionException("Could not read the YouTube video ID", error);
        }
        throw new ExtractionException("Could not read the YouTube video ID");
    }

    private static String localMediaUrl(String instance, String value) throws IOException {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            URI base = new URI(instance + "/");
            URI media = base.resolve(value);
            if (!isSameOrigin(instance, media.toString())) {
                throw new IOException("Invidious returned a media URL outside the selected instance");
            }
            return media.toString();
        } catch (URISyntaxException | IllegalArgumentException error) {
            throw new IOException("Invidious returned an invalid media URL", error);
        }
    }

    private static boolean isSameOrigin(String baseValue, String candidateValue) {
        try {
            URI base = new URI(baseValue);
            URI candidate = new URI(candidateValue);
            int basePort = base.getPort() == -1 ? 443 : base.getPort();
            int candidatePort = candidate.getPort() == -1 ? 443 : candidate.getPort();
            return "https".equalsIgnoreCase(candidate.getScheme())
                    && base.getHost() != null
                    && candidate.getHost() != null
                    && base.getHost().equalsIgnoreCase(candidate.getHost())
                    && basePort == candidatePort
                    && candidate.getRawUserInfo() == null;
        } catch (URISyntaxException error) {
            return false;
        }
    }

    private static String jsonString(JsonObject json, String key, String fallback) {
        JsonElement element = json.get(key);
        return element == null || element.isJsonNull() ? fallback : element.getAsString();
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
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
        private final String uploaderUrl;
        private final long durationSeconds;
        private final String thumbnailUrl;
        private final long viewCount;

        private VideoResult(String url, String title, String uploader, String uploaderUrl,
                long durationSeconds, String thumbnailUrl, long viewCount) {
            this.url = url;
            this.title = title;
            this.uploader = uploader;
            this.uploaderUrl = uploaderUrl;
            this.durationSeconds = durationSeconds;
            this.thumbnailUrl = thumbnailUrl;
            this.viewCount = viewCount;
        }

        public String getThumbnailUrl() {
            return thumbnailUrl;
        }

        public long getViewCount() {
            return viewCount;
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

        public String getUploaderUrl() {
            return uploaderUrl;
        }

        public long getDurationSeconds() {
            return durationSeconds;
        }
    }

    public static final class ChannelResult {
        private final String name;
        private final String url;
        private final List<VideoResult> videos;

        private ChannelResult(String name, String url, List<VideoResult> videos) {
            this.name = name;
            this.url = url;
            this.videos = videos;
        }

        public String getName() {
            return name;
        }

        public String getUrl() {
            return url;
        }

        public List<VideoResult> getVideos() {
            return videos;
        }
    }

    public static final class DownloadInfo {
        private final String title;
        private final String url;
        private final String extension;
        private final String mimeType;
        private final boolean audioOnly;

        private DownloadInfo(String title, String url, String extension, String mimeType,
                boolean audioOnly) {
            this.title = title;
            this.url = url;
            this.extension = extension;
            this.mimeType = mimeType;
            this.audioOnly = audioOnly;
        }

        /** true إذا كان التنزيل صوتًا فقط لأن يوتيوب لم يوفّر فيديو كاملًا في ملف واحد. */
        public boolean isAudioOnly() {
            return audioOnly;
        }

        public String getTitle() {
            return title;
        }

        public String getUrl() {
            return url;
        }

        public String getExtension() {
            return extension;
        }

        public String getMimeType() {
            return mimeType;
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
