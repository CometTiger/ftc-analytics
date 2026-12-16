package com.example;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Base64;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

public class FirstApiClient {

    public static final String BASE_URL = "https://" + String.join(".", "ftc-api", "firstinspires", "org") + "/v2.0";

    private final HttpClient httpClient;
    private volatile String username = "";
    private volatile String apiKey = "";
    private volatile String authHeader = "";

    public FirstApiClient(HttpClient httpClient) {
        this.httpClient = httpClient;
        reloadCredentials();
    }

    public static Path getCredentialsPath() {
        return Paths.get(System.getProperty("user.home"), ".ftc-api.properties");
    }

    public synchronized void reloadCredentials() {
        String u = System.getenv("FTC_API_USER");
        String k = System.getenv("FTC_API_KEY");

        if (u == null || u.isEmpty() || k == null || k.isEmpty()) {
            try {
                Path propsPath = getCredentialsPath();
                if (Files.exists(propsPath)) {
                    Properties p = new Properties();
                    try (var in = Files.newInputStream(propsPath)) {
                        p.load(in);
                    }
                    u = p.getProperty("username", "").trim();
                    k = p.getProperty("apiKey", "").trim();
                }
            } catch (Exception ignored) {}
        }

        this.username = (u != null) ? u.trim() : "";
        this.apiKey = (k != null) ? k.trim() : "";
        if (!this.username.isEmpty() && !this.apiKey.isEmpty()) {
            String raw = this.username + ":" + this.apiKey;
            this.authHeader = "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        } else {
            this.authHeader = "";
        }
    }

    public synchronized void saveCredentials(String user, String key) throws Exception {
        String cleanUser = user == null ? "" : user.trim();
        String cleanKey = key == null ? "" : key.trim();
        Path propsPath = getCredentialsPath();
        if (cleanUser.isEmpty() || cleanKey.isEmpty()) {
            Files.deleteIfExists(propsPath);
        } else {
            String content = "username=" + cleanUser + "\napiKey=" + cleanKey + "\n";
            Files.writeString(propsPath, content, StandardCharsets.UTF_8);
        }
        reloadCredentials();
    }

    public boolean isConfigured() {
        return !authHeader.isEmpty();
    }

    public String getUsername() {
        return username;
    }

    public HttpRequest buildGet(String path) {
        return HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + path))
                .header("Authorization", authHeader)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build();
    }

    public CompletableFuture<HttpResponse<String>> getResponseAsync(String path) {
        return httpClient.sendAsync(buildGet(path), HttpResponse.BodyHandlers.ofString());
    }

    public String getSync(String path) throws Exception {
        HttpResponse<String> res = httpClient.send(buildGet(path), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) return "";
        return res.body();
    }
}
