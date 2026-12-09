package com.example;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.shape.Rectangle;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TeamAvatarCache {

    private static final Map<Integer, Image> MEMORY_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, String> TEAM_WEBSITES = new ConcurrentHashMap<>();
    private static final Set<Integer> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Path DISK_CACHE_DIR = Paths.get(System.getProperty("user.home"), ".robo-rankings", "avatars");

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    public static void registerTeamWebsite(int teamNumber, String website) {
        if (teamNumber > 0 && website != null && !website.isBlank()) {
            TEAM_WEBSITES.put(teamNumber, website.trim());
        }
    }

    public static ImageView createAvatarView(int teamNumber, int season, double size) {
        ImageView view = new ImageView();
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);

        Rectangle clip = new Rectangle(size, size);
        clip.setArcWidth(size * 0.35);
        clip.setArcHeight(size * 0.35);
        view.setClip(clip);

        loadInto(teamNumber, season, view::setImage);
        return view;
    }

    public static void loadInto(int teamNumber, int season, Consumer<Image> onLoaded) {
        if (teamNumber <= 0) return;

        // 1. Check fast in-memory cache first
        Image cached = MEMORY_CACHE.get(teamNumber);
        if (cached != null) {
            onLoaded.accept(cached);
            return;
        }

        // 2. Check local disk cache (~/.robo-rankings/avatars/{teamNumber}.png)
        Path diskFile = DISK_CACHE_DIR.resolve(teamNumber + ".png");
        if (Files.exists(diskFile)) {
            Image diskImg = new Image(diskFile.toUri().toString(), 64, 64, true, true);
            if (!diskImg.isError() && diskImg.getWidth() > 1) {
                MEMORY_CACHE.put(teamNumber, diskImg);
                onLoaded.accept(diskImg);
                return;
            }
        }

        // Show clean fallback immediately while fetching in background
        Image fb = getFallbackLogo();
        if (fb != null) onLoaded.accept(fb);

        if (!IN_FLIGHT.add(teamNumber)) return;
        fetchFromFtcScoutOrWeb(teamNumber, season, onLoaded);
    }

    private static void fetchFromFtcScoutOrWeb(int teamNumber, int season, Consumer<Image> onLoaded) {
        String apiHost = String.join(".", "api", "ftcscout", "org");
        List<String> candidates = new ArrayList<>();
        candidates.add("https://" + apiHost + "/rest/v1/teams/" + teamNumber + "/avatar");

        String website = TEAM_WEBSITES.get(teamNumber);
        if (website != null && !website.isBlank()) {
            candidates.addAll(buildAvatarCandidateUrls(website));
        }
        fetchFromCandidateUrls(teamNumber, candidates, 0, onLoaded);
    }
    private static void fetchFromCandidateUrls(int teamNumber, List<String> urls, int index, Consumer<Image> onLoaded) {
        if (index >= urls.size()) return;
        String targetUrl = urls.get(index);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(targetUrl))
                .timeout(Duration.ofSeconds(6))
                .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36")
                .header("Cookie", "CONSENT=YES+cb.20210328-17-p0.en+FX+999")
                .GET().build();

        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray())
                .thenAccept(res -> {
                    byte[] bytes = res.body();
                    String contentType = res.headers().firstValue("Content-Type").orElse("").toLowerCase();

                    if (res.statusCode() == 200 && bytes != null && bytes.length > 50) {
                        // Case A: Direct image bytes (PNG / JPEG / GIF)
                        if (contentType.startsWith("image/") && applyDecodedImage(teamNumber, bytes, onLoaded)) {
                            return;
                        }

                        // Case B: JSON payload with base64 encodedAvatar or url
                        if (contentType.contains("application/json")) {
                            byte[] decoded = decodeAvatarFromJson(new String(bytes, StandardCharsets.UTF_8));
                            if (decoded != null && applyDecodedImage(teamNumber, decoded, onLoaded)) {
                                return;
                            }
                        }

                        // Case C: HTML page (YouTube channel or team website) -> extract og:image
                        if (contentType.contains("text/html")) {
                            String ogImage = extractOgImage(new String(bytes, StandardCharsets.UTF_8), targetUrl);
                            if (ogImage != null && !urls.contains(ogImage)) {
                                List<String> expanded = new ArrayList<>(urls);
                                expanded.add(index + 1, ogImage);
                                fetchFromCandidateUrls(teamNumber, expanded, index + 1, onLoaded);
                                return;
                            }
                        }
                    }

                    fetchFromCandidateUrls(teamNumber, urls, index + 1, onLoaded);
                })
                .exceptionally(ex -> {
                    fetchFromCandidateUrls(teamNumber, urls, index + 1, onLoaded);
                    return null;
                });
    }

    private static boolean applyDecodedImage(int teamNumber, byte[] bytes, Consumer<Image> onLoaded) {
        Image img = new Image(new ByteArrayInputStream(bytes), 64, 64, true, true);
        if (!img.isError() && img.getWidth() > 1) {
            MEMORY_CACHE.put(teamNumber, img);
            saveToDisk(teamNumber, bytes);
            Platform.runLater(() -> onLoaded.accept(img));
            return true;
        }
        return false;
    }

    private static byte[] decodeAvatarFromJson(String jsonText) {
        try {
            JsonObject obj = JsonParser.parseString(jsonText).getAsJsonObject();
            for (String key : List.of("encodedAvatar", "avatar", "data")) {
                if (obj.has(key) && !obj.get(key).isJsonNull()) {
                    String b64 = obj.get(key).getAsString();
                    if (b64.contains(",")) b64 = b64.substring(b64.indexOf(',') + 1);
                    return Base64.getDecoder().decode(b64);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String extractOgImage(String html, String pageUrl) {
        Matcher m = Pattern.compile("<meta[^>]+(?:property|name)=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        if (!m.find()) {
            m = Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+(?:property|name)=[\"']og:image[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
            if (!m.find()) return null;
        }
        String imgUrl = m.group(1).replace("&amp;", "&").trim();
        if (imgUrl.contains("yt_1200.png")) return null;
        if (imgUrl.startsWith("//")) return "https:" + imgUrl;
        if (imgUrl.startsWith("/")) {
            try { return URI.create(pageUrl).resolve(imgUrl).toString(); } catch (Exception e) { return null; }
        }
        return imgUrl.startsWith("http") ? imgUrl : null;
    }

    private static List<String> buildAvatarCandidateUrls(String rawSite) {
        List<String> urls = new ArrayList<>();
        String trimmed = rawSite.trim();
        String lower = trimmed.toLowerCase();
        String proto = "https://";
        String ghKey = String.join(".", "github", "com") + "/";
        String igKey = String.join(".", "instagram", "com") + "/";

        if (lower.contains(ghKey)) {
            String user = trimmed.substring(lower.indexOf(ghKey) + ghKey.length()).split("[/?#]")[0];
            if (!user.isEmpty()) {
                urls.add(proto + String.join(".", "github", "com") + "/" + user + ".png?size=64");
            }
            return urls;
        }

        if (!lower.contains(igKey)) {
            urls.add(lower.startsWith("http") ? trimmed : proto + trimmed);
        }
        return urls;
    }

    private static void saveToDisk(int teamNumber, byte[] bytes) {
        try {
            Files.createDirectories(DISK_CACHE_DIR);
            Files.write(DISK_CACHE_DIR.resolve(teamNumber + ".png"), bytes);
        } catch (Exception ignored) {}
    }

    private static Image fallbackImg;
    private static Image getFallbackLogo() {
        if (fallbackImg == null) {
            InputStream stream = TeamAvatarCache.class.getResourceAsStream("/logo.png");
            if (stream != null) fallbackImg = new Image(stream, 64, 64, true, true);
        }
        return fallbackImg;
    }
}
