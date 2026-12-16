package com.example;

import atlantafx.base.theme.PrimerDark;
import com.example.RatingEngine.TeamStat;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class App extends Application {

    private static final String CURRENT_VERSION = "v0.3.0";
    private static final String GITHUB_REPO = "CometTiger/ftc-analytics";

    private EventDetailsPane eventDetailsPane;
    private StackPane contentHost;
    private final Map<String, Node> views = new LinkedHashMap<>();
    private final Map<String, ToggleButton> navButtons = new LinkedHashMap<>();
    private TeamProfilePane teamProfilePane;

    private static final String GRAPHQL_URL = "https://" + "api.ftcscout.org" + "/graphql";
    private static final String REST_EVENTS_URL = "https://" + "api.ftcscout.org" + "/rest/v1/events/";

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private FirstApiClient firstApi;
    private final Label statusLabel = new Label("Ready");

    private final ObservableList<TeamStat> globalData = FXCollections.observableArrayList();
    private ComboBox<Integer> globalSeasonBox;
    private ComboBox<String> countryBox;
    private ComboBox<String> regionBox;
    private Spinner<Integer> minMatchesSpinner;
    private TextField globalSearchField;

    private final ObservableList<TeamStat> eventData = FXCollections.observableArrayList();
    private Timeline livePoller;
    private ComboBox<Integer> eventSeasonBox;
    private ComboBox<String> modeBox;
    private TextField lookupField;
    private TableColumn<TeamStat, String> eventNameCol;
    private TableColumn<TeamStat, Number> eventRawCol;

    private static final Map<String, List<String>> COUNTRY_REGIONS = new LinkedHashMap<>();
    static {
        COUNTRY_REGIONS.put("All Countries", List.of("All Regions"));
        COUNTRY_REGIONS.put("USA", List.of(
            "All Regions", "USAK", "USAL", "USAR", "USAZ", "USCA", "USCO", "USCT",
            "USDE", "USFL", "USGA", "USHI", "USIA", "USID", "USIL", "USIN", "USKS",
            "USKY", "USLA", "USMA", "USMD", "USME", "USMI", "USMN", "USMO", "USMS",
            "USMT", "USNC", "USND", "USNE", "USNH", "USNJ", "USNM", "USNV", "USNY",
            "USOH", "USOK", "USOR", "USPA", "USRI", "USSC", "USSD", "USTN", "USTX",
            "USUT", "USVA", "USVT", "USWA", "USWI", "USWV", "USWY"
        ));
        COUNTRY_REGIONS.put("Canada", List.of("All Regions", "CAAB", "CABC", "CAON", "CAQC"));
        COUNTRY_REGIONS.put("Romania", List.of("All Regions", "RO"));
        COUNTRY_REGIONS.put("Israel", List.of("All Regions", "IL"));
        COUNTRY_REGIONS.put("Australia", List.of("All Regions", "AU"));
        COUNTRY_REGIONS.put("Mexico", List.of("All Regions", "MX"));
        COUNTRY_REGIONS.put("United Kingdom", List.of("All Regions", "GB"));
        COUNTRY_REGIONS.put("Netherlands", List.of("All Regions", "NL"));
        COUNTRY_REGIONS.put("India", List.of("All Regions", "IN"));
    }

    @Override
    public void start(Stage stage) {
        firstApi = new FirstApiClient(httpClient);
        views.put("SETTINGS", new ApiSettingsPane(firstApi, () -> {
            fetchGlobalRankings();
            fetchEventOrTeamData();
        }));

        Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());

        Label titleLabel = new Label("Robo Rankings");
        titleLabel.getStyleClass().add("app-title");
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        HBox topHeader = new HBox(12, titleLabel, headerSpacer, statusLabel);
        topHeader.setAlignment(Pos.CENTER_LEFT);
        topHeader.setPadding(new Insets(12, 16, 12, 16));
        topHeader.setStyle("-fx-background-color: #0D192B; -fx-border-color: #1E3A5F; -fx-border-width: 0 0 1 0;");

        teamProfilePane = new TeamProfilePane(httpClient, GRAPHQL_URL, REST_EVENTS_URL);
        teamProfilePane.setGlobalCache(globalData);

        views.put("HOME", new HomeDashboardPane(
                globalData,
                eventData,
                (season, code) -> {
                    eventSeasonBox.setValue(season);
                    modeBox.setValue("Event Code");
                    lookupField.setText(code);
                    fetchEventOrTeamData();
                    switchView("EVENT");
                },
                (season, teamNum) -> {
                    teamProfilePane.openTeam(teamNum, season);
                    switchView("TEAM");
                },
                this::switchView
        ));
        views.put("GLOBAL", buildGlobalTab());
        views.put("EVENT", buildEventTab());
        views.put("TEAM", teamProfilePane);
        views.put("PREDICTOR", new MatchPredictorPane(globalData));
        views.put("CUSTOM_SIM", new CustomSimulatorPane(globalData));

        VBox navRail = new VBox(6);
        navRail.setPadding(new Insets(12, 8, 12, 8));
        navRail.setPrefWidth(195);
        navRail.setStyle("-fx-background-color: #0D192B; -fx-border-color: #1E3A5F; -fx-border-width: 0 1 0 0;");

        ToggleGroup navGroup = new ToggleGroup();
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("SETTINGS", "API Settings");
        labels.put("HOME", "Home");
        labels.put("GLOBAL", "Global Rankings");
        labels.put("EVENT", "Event Lookup");
        labels.put("TEAM", "Team Profile");
        labels.put("PREDICTOR", "Match Predictor");
        labels.put("CUSTOM_SIM", "Custom Simulator");

        for (var entry : labels.entrySet()) {
            ToggleButton btn = new ToggleButton(entry.getValue());
            btn.setToggleGroup(navGroup);
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setAlignment(Pos.CENTER_LEFT);
            btn.setStyle("-fx-padding: 9 14; -fx-font-size: 13px;");
            btn.setOnAction(e -> switchView(entry.getKey()));
            navButtons.put(entry.getKey(), btn);
            navRail.getChildren().add(btn);
        }

        contentHost = new StackPane();
        contentHost.setPadding(new Insets(12));
        switchView("HOME");

        BorderPane shell = new BorderPane();
        shell.setTop(topHeader);
        shell.setLeft(navRail);
        shell.setCenter(contentHost);

        fetchGlobalRankings();

        Scene scene = new Scene(shell, 1180, 720);
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/style.css")).toExternalForm());
        stage.getIcons().add(new javafx.scene.image.Image(Objects.requireNonNull(getClass().getResourceAsStream("/logo.png"))));
        stage.setTitle("Robo Rankings For FTC");
        stage.setScene(scene);
        stage.show();

        checkForGitHubUpdates();
    }

    private void switchView(String key) {
        Node view = views.get(key);
        if (view != null) {
            contentHost.getChildren().setAll(view);
        }
        ToggleButton btn = navButtons.get(key);
        if (btn != null) {
            btn.setSelected(true);
        }
        if ("GLOBAL".equals(key) && livePoller != null) livePoller.stop();
        else if ("EVENT".equals(key) && livePoller != null) livePoller.play();
    }

    private VBox buildGlobalTab() {
        globalSeasonBox = new ComboBox<>(FXCollections.observableArrayList(App.getAvailableSeasons()));
        globalSeasonBox.setValue(App.getAvailableSeasons().get(0));
        globalSeasonBox.setOnAction(e -> fetchGlobalRankings());

        countryBox = new ComboBox<>(FXCollections.observableArrayList(COUNTRY_REGIONS.keySet()));
        countryBox.setValue("All Countries");

        regionBox = new ComboBox<>(FXCollections.observableArrayList(COUNTRY_REGIONS.get("All Countries")));
        regionBox.setValue("All Regions");

        FilteredList<TeamStat> filteredGlobal = new FilteredList<>(globalData, p -> true);

        globalSearchField = new TextField();
        globalSearchField.setPromptText("Search team # or name...");
        globalSearchField.setPrefWidth(210);

        minMatchesSpinner = new Spinner<>(1, 50, 3);
        minMatchesSpinner.setPrefWidth(75);

        Runnable applyGlobalFilters = () -> {
            String query = globalSearchField.getText() == null ? "" : globalSearchField.getText().toLowerCase().trim();
            String selCountry = countryBox.getValue();
            String selRegion = regionBox.getValue();
            int minMatches = minMatchesSpinner.getValue();

            filteredGlobal.setPredicate(team -> {
                if (team.rawMetricProperty().get() < minMatches) return false;
                if (selCountry != null && !"All Countries".equals(selCountry)
                        && !selCountry.equalsIgnoreCase(team.countryProperty().get())) return false;
                if (selRegion != null && !"All Regions".equals(selRegion)
                        && !selRegion.equalsIgnoreCase(team.regionProperty().get())) return false;
                return query.isEmpty()
                    || String.valueOf(team.numberProperty().get()).contains(query)
                    || team.nameProperty().get().toLowerCase().contains(query);
            });
            List<TeamStat> sortedCopy = new ArrayList<>(filteredGlobal);
            sortedCopy.sort((a, b) -> Double.compare(b.calculatedRatingProperty().get(), a.calculatedRatingProperty().get()));
            for (int i = 0; i < sortedCopy.size(); i++) sortedCopy.get(i).rankProperty().set(i + 1);
        };

        countryBox.setOnAction(e -> {
            regionBox.setItems(FXCollections.observableArrayList(COUNTRY_REGIONS.getOrDefault(countryBox.getValue(), List.of("All Regions"))));
            regionBox.setValue("All Regions");
            applyGlobalFilters.run();
        });
        regionBox.setOnAction(e -> {
            applyGlobalFilters.run();
            fetchGlobalRankings();
        });
        globalSearchField.textProperty().addListener((obs, o, n) -> applyGlobalFilters.run());
        minMatchesSpinner.valueProperty().addListener((obs, o, n) -> applyGlobalFilters.run());

        Button refreshGlobalBtn = new Button("Recalculate Season");
        refreshGlobalBtn.setOnAction(e -> fetchGlobalRankings());

        HBox controlsBar = new HBox(10,
            globalSeasonBox, countryBox, regionBox,
            new Separator(Orientation.VERTICAL),
            new Label("Min Matches:"), minMatchesSpinner,
            new Separator(Orientation.VERTICAL),
            globalSearchField, refreshGlobalBtn
        );
        controlsBar.setAlignment(Pos.CENTER_LEFT);
        controlsBar.setPadding(new Insets(10, 0, 4, 0));

        TableView<TeamStat> table = createStatsTable(filteredGlobal, true);
        VBox box = new VBox(10, controlsBar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        return box;
    }

        private void fetchGlobalRankings() {
        int season = globalSeasonBox.getValue();
        String selRegion = regionBox != null ? regionBox.getValue() : "All Regions";
        if (firstApi.isConfigured()) {
            fetchGlobalFromFirstApi(season, selRegion);
        } else {
            fetchGlobalFromFtcScoutFallback(season, selRegion);
        }
    }

    private void fetchGlobalFromFirstApi(int season, String selRegion) {
        Platform.runLater(() -> statusLabel.setText("FIRST API: Fetching " + season + " events & teams..."));

        firstApi.getResponseAsync("/" + season + "/events").thenAccept(evRes -> {
            if (evRes.statusCode() != 200 || !evRes.body().trim().startsWith("{")) {
                Platform.runLater(() -> statusLabel.setText("FIRST API error (" + evRes.statusCode() + "); falling back to FTCScout..."));
                fetchGlobalFromFtcScoutFallback(season, selRegion);
                return;
            }

            JsonArray events = JsonParser.parseString(evRes.body()).getAsJsonObject().getAsJsonArray("events");
            List<String> codes = new ArrayList<>();
            Map<String, String> eventRegionMap = new HashMap<>();

            for (JsonElement el : events) {
                JsonObject ev = el.getAsJsonObject();
                String code = ev.get("code").getAsString();
                String rCode = ev.has("regionCode") && !ev.get("regionCode").isJsonNull()
                        ? ev.get("regionCode").getAsString() : "";
                if (selRegion != null && !"All Regions".equals(selRegion) && !selRegion.equalsIgnoreCase(rCode)) {
                    continue;
                }
                codes.add(code);
                eventRegionMap.put(code, rCode);
            }

            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(6);
            Map<Integer, String> activeNames = Collections.synchronizedMap(new LinkedHashMap<>());
            Map<Integer, String> activeCountries = Collections.synchronizedMap(new HashMap<>());
            Map<Integer, String> activeRegions = Collections.synchronizedMap(new HashMap<>());
            List<CoreRatingSolver.MatchInput> matchList = Collections.synchronizedList(new ArrayList<>());

            // Fetch paginated team directory from FIRST API
            try {
                String p1Body = firstApi.getSync("/" + season + "/teams?page=1");
                if (p1Body.trim().startsWith("{")) {
                    JsonObject p1 = JsonParser.parseString(p1Body).getAsJsonObject();
                    int pageTotal = p1.has("pageTotal") ? p1.get("pageTotal").getAsInt() : 1;
                    parseFirstApiTeamsPage(p1, activeNames, activeCountries, activeRegions);
                    for (int p = 2; p <= pageTotal; p++) {
                        String pBody = firstApi.getSync("/" + season + "/teams?page=" + p);
                        if (pBody.trim().startsWith("{")) {
                            parseFirstApiTeamsPage(JsonParser.parseString(pBody).getAsJsonObject(), activeNames, activeCountries, activeRegions);
                        }
                    }
                }
            } catch (Exception ignored) {}

            int total = codes.size();
            java.util.concurrent.atomic.AtomicInteger doneCount = new java.util.concurrent.atomic.AtomicInteger(0);
            Set<Integer> teamsWithMatches = Collections.synchronizedSet(new HashSet<>());
            List<java.util.concurrent.CompletableFuture<Void>> tasks = new ArrayList<>();

            for (String code : codes) {
                tasks.add(java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try {
                        String mBody = firstApi.getSync("/" + season + "/matches/" + code);
                        if (mBody.trim().startsWith("{")) {
                            JsonObject mObj = JsonParser.parseString(mBody).getAsJsonObject();
                            if (mObj.has("matches") && !mObj.get("matches").isJsonNull()) {
                                String evReg = eventRegionMap.getOrDefault(code, "");
                                for (JsonElement el : mObj.getAsJsonArray("matches")) {
                                    JsonObject m = el.getAsJsonObject();
                                    CoreRatingSolver.MatchInput mi = RatingEngine.parseMatchInput(m);
                                    if (mi != null) {
                                        matchList.add(mi);
                                        for (int num : mi.redTeams) {
                                            teamsWithMatches.add(num);
                                            activeNames.putIfAbsent(num, "Team " + num);
                                            if (!evReg.isEmpty()) activeRegions.putIfAbsent(num, evReg);
                                        }
                                        for (int num : mi.blueTeams) {
                                            teamsWithMatches.add(num);
                                            activeNames.putIfAbsent(num, "Team " + num);
                                            if (!evReg.isEmpty()) activeRegions.putIfAbsent(num, evReg);
                                        }
                                    }
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    } finally {
                        int d = doneCount.incrementAndGet();
                        if (d % 40 == 0 || d == total) {
                            Platform.runLater(() -> statusLabel.setText("FIRST API: Loaded " + d + " / " + total + " events..."));
                        }
                    }
                }, pool));
            }

            java.util.concurrent.CompletableFuture.allOf(tasks.toArray(new java.util.concurrent.CompletableFuture[0]))
                    .thenRun(() -> {
                        pool.shutdown();
                        activeNames.keySet().retainAll(teamsWithMatches);
                        List<TeamStat> results = RatingEngine.solveFromMatchInputs(
                                activeNames, activeCountries, activeRegions, matchList, 0.25
                        );
                        Platform.runLater(() -> {
                            globalData.setAll(results);
                            int curMin = minMatchesSpinner.getValue();
                            minMatchesSpinner.getValueFactory().setValue(curMin == 1 ? 2 : 1);
                            minMatchesSpinner.getValueFactory().setValue(curMin);
                            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                            statusLabel.setText("FIRST API solved at " + time + " (" + results.size() + " teams)");
                        });
                    });
        });
    }

    private void parseFirstApiTeamsPage(
            JsonObject pageObj,
            Map<Integer, String> names,
            Map<Integer, String> countries,
            Map<Integer, String> regions) {
        if (!pageObj.has("teams") || pageObj.get("teams").isJsonNull()) return;
        for (JsonElement el : pageObj.getAsJsonArray("teams")) {
            JsonObject t = el.getAsJsonObject();
            int num = t.get("teamNumber").getAsInt();
            if (t.has("nameShort") && !t.get("nameShort").isJsonNull()) {
                names.put(num, t.get("nameShort").getAsString());
            }
            if (t.has("country") && !t.get("country").isJsonNull()) {
                countries.put(num, t.get("country").getAsString());
            }
            if (t.has("homeRegion") && !t.get("homeRegion").isJsonNull()) {
                regions.put(num, t.get("homeRegion").getAsString());
            }
            if (t.has("website") && !t.get("website").isJsonNull()) {
                TeamAvatarCache.registerTeamWebsite(num, t.get("website").getAsString());
            }
        }
    }

    private void fetchGlobalFromFtcScoutFallback(int season, String selRegion) {
        Platform.runLater(() -> statusLabel.setText("FTCScout Fallback: Fetching " + season + " events..."));

        StringBuilder qb = new StringBuilder("{\"query\":\"query { ");
        int buckets = 0;
        java.time.LocalDate cursor = java.time.LocalDate.of(season, 9, 1);
        java.time.LocalDate endSeason = java.time.LocalDate.of(season + 1, 9, 1);
        while (cursor.isBefore(endSeason)) {
            java.time.LocalDate next = cursor.plusDays(10);
            qb.append(String.format(
                "e%d: eventsSearch(season: %d, hasMatches: true, start: \\\"%s\\\", end: \\\"%s\\\", limit: 2000) { code regionCode } ",
                buckets++, season, cursor, next.minusDays(1)
            ));
            cursor = next;
        }
        qb.append("}\"}");
        final int totalBuckets = buckets;

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(GRAPHQL_URL))
                .header("Content-Type", "application/json")
                .timeout(java.time.Duration.ofSeconds(25))
                .POST(HttpRequest.BodyPublishers.ofString(qb.toString()))
                .build();

        httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::body)
                .thenAccept(body -> {
                    if (body == null || !body.trim().startsWith("{")) return;
                    JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                    if (!root.has("data") || root.get("data").isJsonNull()) return;
                    JsonObject data = root.getAsJsonObject("data");

                    Set<String> seenCodes = new LinkedHashSet<>();
                    Map<String, String> eventRegionMap = new HashMap<>();
                    for (int b = 0; b < totalBuckets; b++) {
String key = "e" + b;
if (!data.has(key) || data.get(key).isJsonNull()) continue;
for (JsonElement el : data.getAsJsonArray(key)) {
JsonObject ev = el.getAsJsonObject();
String c = ev.get("code").getAsString();
String rCode = ev.has("regionCode") && !ev.get("regionCode").isJsonNull()
? ev.get("regionCode").getAsString() : "";
if (selRegion != null && !"All Regions".equals(selRegion) && !selRegion.equalsIgnoreCase(rCode)) continue;
seenCodes.add(c);
eventRegionMap.put(c, rCode);
}
}
                    List<String> codes = new ArrayList<>(seenCodes);
                    int total = codes.size();
                    java.util.concurrent.atomic.AtomicInteger doneCount = new java.util.concurrent.atomic.AtomicInteger(0);
                    java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);

                    Map<Integer, String> activeNames = Collections.synchronizedMap(new LinkedHashMap<>());
                    Map<Integer, String> activeCountries = Collections.synchronizedMap(new HashMap<>());
                    Map<Integer, String> activeRegions = Collections.synchronizedMap(new HashMap<>());
                    List<CoreRatingSolver.MatchInput> matchList = Collections.synchronizedList(new ArrayList<>());

                    List<java.util.concurrent.CompletableFuture<Void>> tasks = new ArrayList<>();
                    for (String code : codes) {
                        tasks.add(java.util.concurrent.CompletableFuture.runAsync(() -> {
                            try {
                                HttpRequest mReq = HttpRequest.newBuilder()
                                        .uri(URI.create(REST_EVENTS_URL + season + "/" + code + "/matches"))
                                        .timeout(java.time.Duration.ofSeconds(15))
                                        .GET().build();
                                String mBody = httpClient.send(mReq, HttpResponse.BodyHandlers.ofString()).body();
                                if (mBody == null || !mBody.trim().startsWith("[")) return;
                                String evReg = eventRegionMap.getOrDefault(code, "");

                                for (JsonElement el : JsonParser.parseString(mBody).getAsJsonArray()) {
                                    JsonObject m = el.getAsJsonObject();
                                    CoreRatingSolver.MatchInput mi = RatingEngine.parseMatchInput(m);
                                    if (mi != null) {
                                        matchList.add(mi);
                                        for (int num : mi.redTeams) {
                                            activeNames.putIfAbsent(num, "Team " + num);
                                            if (!evReg.isEmpty()) activeRegions.putIfAbsent(num, evReg);
                                        }
                                        for (int num : mi.blueTeams) {
                                            activeNames.putIfAbsent(num, "Team " + num);
                                            if (!evReg.isEmpty()) activeRegions.putIfAbsent(num, evReg);
                                        }
                                    }
                                }
                            } catch (Exception ignored) {
                            } finally {
                                int d = doneCount.incrementAndGet();
                                if (d % 40 == 0 || d == total) {
                                    Platform.runLater(() -> statusLabel.setText("FTCScout Fallback: Loaded " + d + " / " + total + " events..."));
                                }
                            }
                        }, pool));
                    }

                    java.util.concurrent.CompletableFuture.allOf(tasks.toArray(new java.util.concurrent.CompletableFuture[0]))
                            .thenRun(() -> {
                                fillMissingTeamNames(activeNames, activeCountries, activeRegions, pool);
                                pool.shutdown();
                                List<TeamStat> results = RatingEngine.solveFromMatchInputs(
                                        activeNames, activeCountries, activeRegions, matchList, 0.25
                                );
                                Platform.runLater(() -> {
                                    globalData.setAll(results);
                                    String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                                    statusLabel.setText("FTCScout Fallback solved at " + time + " (" + results.size() + " teams)");
                                });
                            });
                });
    }


    private VBox buildEventTab() {
        ToggleButton liveToggle = new ToggleButton("● Live Auto-Refresh (15s)");
        liveToggle.setSelected(true);
        liveToggle.setOnAction(e -> {
            if (liveToggle.isSelected()) { livePoller.play(); fetchEventOrTeamData(); }
            else { livePoller.stop(); statusLabel.setText("Live refresh paused"); }
        });

        Button refreshNowBtn = new Button("Refresh Now");
        refreshNowBtn.setOnAction(e -> fetchEventOrTeamData());

        eventSeasonBox = new ComboBox<>(FXCollections.observableArrayList(getAvailableSeasons()));
        eventSeasonBox.setValue(getAvailableSeasons().get(0));
        eventSeasonBox.setOnAction(e -> fetchEventOrTeamData());

        modeBox = new ComboBox<>(FXCollections.observableArrayList("Event Code", "Team #"));
        modeBox.setValue("Event Code");
        modeBox.setOnAction(e -> {
            if ("Event Code".equals(modeBox.getValue())) {
                lookupField.setText("USMNMGQ1");
                eventNameCol.setText("Team Name");
                eventRawCol.setText("Matches");
            } else {
                lookupField.setText("7289");
                eventNameCol.setText("Event Name");
                eventRawCol.setText("Event Rank");
            }
            fetchEventOrTeamData();
        });

        lookupField = new TextField("USMNMGQ1");
        lookupField.setPrefWidth(140);
        lookupField.setOnAction(e -> fetchEventOrTeamData());

        Button loadBtn = new Button("Load");
        loadBtn.setOnAction(e -> fetchEventOrTeamData());

        TextField filterField = new TextField();
        filterField.setPromptText("Filter displayed rows...");
        filterField.setPrefWidth(200);

        FilteredList<TeamStat> filteredEvent = new FilteredList<>(eventData, p -> true);
        filterField.textProperty().addListener((obs, oldVal, newVal) -> {
            String q = newVal == null ? "" : newVal.toLowerCase().trim();
            filteredEvent.setPredicate(t -> q.isEmpty() || String.valueOf(t.numberProperty().get()).contains(q) || t.nameProperty().get().toLowerCase().contains(q));
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox filterBar = new HBox(10, eventSeasonBox, modeBox, lookupField, loadBtn, new Separator(Orientation.VERTICAL), filterField, spacer, liveToggle, refreshNowBtn);
        filterBar.setAlignment(Pos.CENTER_LEFT);
        filterBar.setPadding(new Insets(10, 0, 4, 0));

        TableView<TeamStat> table = createStatsTable(filteredEvent, false);
        eventDetailsPane = new EventDetailsPane(table);

        livePoller = new Timeline(new KeyFrame(Duration.seconds(15), e -> fetchEventOrTeamData()));
        livePoller.setCycleCount(Timeline.INDEFINITE);
        fetchEventOrTeamData();

        VBox box = new VBox(10, filterBar, eventDetailsPane);
        VBox.setVgrow(eventDetailsPane, Priority.ALWAYS);
        return box;
    }

    private void fetchEventOrTeamData() {
        int season = eventSeasonBox.getValue();
        String mode = modeBox.getValue();
        String input = lookupField.getText() == null ? "" : lookupField.getText().trim().toUpperCase();
        if (input.isEmpty()) return;
        eventDetailsPane.setEventContext(season, input);
        Platform.runLater(() -> statusLabel.setText("Fetching " + season + " " + input + "..."));

        if ("Event Code".equals(mode)) {
            String teamsQuery = String.format(
                "{\"query\":\"query { eventByCode(season: %d, code: \\\"%s\\\") { regionCode teams { teamNumber team { name } } awards { type placement teamNumber personName } } }\"}",
                season, input
            );
            HttpRequest tReq = HttpRequest.newBuilder()
                    .uri(URI.create(GRAPHQL_URL))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(teamsQuery))
                    .build();

            HttpRequest mReq = HttpRequest.newBuilder()
                    .uri(URI.create(REST_EVENTS_URL + season + "/" + input + "/matches"))
                    .GET().build();

            var teamsFuture = httpClient.sendAsync(tReq, HttpResponse.BodyHandlers.ofString()).thenApply(HttpResponse::body);
            var matchesFuture = httpClient.sendAsync(mReq, HttpResponse.BodyHandlers.ofString()).thenApply(HttpResponse::body);

            teamsFuture.thenCombine(matchesFuture, (tBody, mBody) -> {
                JsonObject root = JsonParser.parseString(tBody).getAsJsonObject();
                JsonObject data = root.getAsJsonObject("data");
                if (data == null || !data.has("eventByCode") || data.get("eventByCode").isJsonNull()) {
                    return new ArrayList<TeamStat>();
                }
                JsonObject ev = data.getAsJsonObject("eventByCode");
                String evRegion = ev.has("regionCode") && !ev.get("regionCode").isJsonNull() ? ev.get("regionCode").getAsString() : "";

                Map<Integer, String> names = new LinkedHashMap<>();
                Map<Integer, String> countries = new HashMap<>();
                Map<Integer, String> regions = new HashMap<>();

                for (JsonElement el : ev.getAsJsonArray("teams")) {
                    JsonObject t = el.getAsJsonObject();
                    int num = t.get("teamNumber").getAsInt();
                    String name = "Team " + num;
                    if (t.has("team") && !t.get("team").isJsonNull() && t.getAsJsonObject("team").has("name")) {
                        name = t.getAsJsonObject("team").get("name").getAsString();
                    }
                    names.put(num, name);
                    regions.put(num, evRegion);
                }

                JsonArray awardsArr = ev.has("awards") && !ev.get("awards").isJsonNull()
                        ? ev.getAsJsonArray("awards") : new JsonArray();
                JsonArray matchesArr = mBody.trim().startsWith("[")
                        ? JsonParser.parseString(mBody).getAsJsonArray() : new JsonArray();

                Platform.runLater(() -> {
                    eventDetailsPane.updateMatches(matchesArr);
                    eventDetailsPane.updateAwards(awardsArr, names);
                });
                return RatingEngine.solveOpponentAdjustedRatings(names, countries, regions, matchesArr, 0.05);
            }).thenAccept(results -> Platform.runLater(() -> {
                eventData.setAll(results);
                eventDetailsPane.setEventRatings(results);
                statusLabel.setText("Updated " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " (" + results.size() + " rows)");
            })).exceptionally(ex -> {
                Platform.runLater(() -> statusLabel.setText("Error: " + ex.getMessage()));
                return null;
            });
        } else {
            String graphqlQuery = String.format(
                "{\"query\":\"query { teamByNumber(number: %s) { events(season: %d) { eventCode event { name } stats { ... on TeamEventStats%d { rank opr { totalPointsNp } dpr { totalPointsNp } } } } } }\"}",
                input, season, season
            );
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(GRAPHQL_URL))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(graphqlQuery))
                    .build();

            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(HttpResponse::body)
                    .thenApply(body -> {
                        List<TeamStat> history = new ArrayList<>();
                        JsonObject data = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("data");
                        if (data == null || !data.has("teamByNumber") || data.get("teamByNumber").isJsonNull()) return history;
                        int teamNum = Integer.parseInt(input);
                        for (JsonElement el : data.getAsJsonObject("teamByNumber").getAsJsonArray("events")) {
                            JsonObject entry = el.getAsJsonObject();
                            String label = entry.get("eventCode").getAsString();
                            if (entry.has("event") && !entry.get("event").isJsonNull() && entry.getAsJsonObject("event").has("name")) {
                                label = entry.getAsJsonObject("event").get("name").getAsString() + " (" + label + ")";
                            }
                            int rank = 0; double opr = 0.0, dpr = 0.0;
                            if (entry.has("stats") && !entry.get("stats").isJsonNull()) {
                                JsonObject stats = entry.getAsJsonObject("stats");
                                rank = stats.has("rank") && !stats.get("rank").isJsonNull() ? stats.get("rank").getAsInt() : 0;
                                if (stats.has("opr") && !stats.get("opr").isJsonNull()) opr = Math.round(stats.getAsJsonObject("opr").get("totalPointsNp").getAsDouble() * 10.0) / 10.0;
                                if (stats.has("dpr") && !stats.get("dpr").isJsonNull()) dpr = Math.round(stats.getAsJsonObject("dpr").get("totalPointsNp").getAsDouble() * 10.0) / 10.0;
                            }
                            history.add(new TeamStat(rank, teamNum, label, "", "", rank, opr, dpr, Math.round((opr - dpr) * 10.0) / 10.0, 0.0, 0.0, 0.0));
                        }
                        return history;
                    })
                    .thenAccept(results -> Platform.runLater(() -> {
                        eventData.setAll(results);
                        statusLabel.setText("Updated " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " (" + results.size() + " rows)");
                    }))
                    .exceptionally(ex -> {
                        Platform.runLater(() -> statusLabel.setText("Error: " + ex.getMessage()));
                        return null;
                    });
        }
    }

    private TableView<TeamStat> createStatsTable(FilteredList<TeamStat> filteredList, boolean includeRegionCol) {
        TableView<TeamStat> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<TeamStat, Number> rankCol = new TableColumn<>("Rank");
        rankCol.setCellValueFactory(d -> d.getValue().rankProperty());
        rankCol.setMaxWidth(65);

        TableColumn<TeamStat, Number> numberCol = new TableColumn<>("Team #");
        numberCol.setCellValueFactory(d -> d.getValue().numberProperty());
        numberCol.setMaxWidth(90);

        TableColumn<TeamStat, String> nameCol = new TableColumn<>("Team Name");
        nameCol.setCellValueFactory(d -> d.getValue().nameProperty());
        nameCol.setCellFactory(tc -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    TeamStat row = getTableView().getItems().get(getIndex());
                    int activeSeason = includeRegionCol ? globalSeasonBox.getValue() : eventSeasonBox.getValue();
                    setText("  " + item);
                    setGraphic(TeamAvatarCache.createAvatarView(row.numberProperty().get(), activeSeason, 22));
                }
            }
        });

        TableColumn<TeamStat, Number> rawCol = new TableColumn<>("Matches");
        rawCol.setCellValueFactory(d -> d.getValue().rawMetricProperty());
        rawCol.setMaxWidth(90);

        TableColumn<TeamStat, Number> calcCol = new TableColumn<>("eAOC");
        calcCol.setCellValueFactory(d -> d.getValue().calculatedRatingProperty());
        calcCol.setSortType(TableColumn.SortType.DESCENDING);
        calcCol.setMaxWidth(95);

        TableColumn<TeamStat, Number> dprCol = new TableColumn<>("eADC");
        dprCol.setCellValueFactory(d -> d.getValue().dprProperty());
        dprCol.setMaxWidth(95);

        TableColumn<TeamStat, Number> ccwmCol = new TableColumn<>("eANC");
        ccwmCol.setCellValueFactory(d -> d.getValue().ccwmProperty());
        ccwmCol.setMaxWidth(95);

        if (includeRegionCol) {
            TableColumn<TeamStat, String> regionCol = new TableColumn<>("Region");
            regionCol.setCellValueFactory(d -> d.getValue().regionProperty());
            regionCol.setMaxWidth(85);
            table.getColumns().addAll(rankCol, numberCol, nameCol, regionCol, rawCol, calcCol, dprCol, ccwmCol);
        } else {
            eventNameCol = nameCol;
            eventRawCol = rawCol;
            table.getColumns().addAll(rankCol, numberCol, nameCol, rawCol, calcCol, dprCol, ccwmCol);
        }

        SortedList<TeamStat> sortedData = new SortedList<>(filteredList);
        sortedData.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sortedData);
        table.getSortOrder().add(calcCol);
        table.setRowFactory(tv -> {
            TableRow<TeamStat> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    TeamStat clicked = row.getItem();
                    int activeSeason = includeRegionCol ? globalSeasonBox.getValue() : eventSeasonBox.getValue();
                    teamProfilePane.openTeam(clicked.numberProperty().get(), activeSeason);
                    switchView("TEAM");
                }
            });
            return row;
        });

        return table;
    }

    private void checkForGitHubUpdates() {
        if (GITHUB_REPO.contains("YOUR_USERNAME")) return;
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create("https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest")).GET().build();
        httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(HttpResponse::body).thenAccept(body -> {
            JsonObject release = JsonParser.parseString(body).getAsJsonObject();
            if (!release.has("tag_name")) return;
            String latestTag = release.get("tag_name").getAsString();
            if (!latestTag.equalsIgnoreCase(CURRENT_VERSION)) {
                for (JsonElement el : release.getAsJsonArray("assets")) {
                    JsonObject asset = el.getAsJsonObject();
                    if (asset.get("name").getAsString().endsWith(".jar")) {
                        String url = asset.get("browser_download_url").getAsString();
                        Platform.runLater(() -> promptAndInstallUpdate(latestTag, url));
                        break;
                    }
                }
            }
        }).exceptionally(ex -> null);
    }

    private void promptAndInstallUpdate(String newVersion, String downloadUrl) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Download, install, and restart automatically?");
        alert.setTitle("Update Available");
        alert.setHeaderText("Version " + newVersion + " is available on GitHub!");
        alert.showAndWait().ifPresent(res -> {
            if (res == ButtonType.OK) {
                statusLabel.setText("Downloading " + newVersion + "...");
                try {
                    Path currentJar = Paths.get(App.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                    HttpClient redirectClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
                    redirectClient.sendAsync(HttpRequest.newBuilder().uri(URI.create(downloadUrl)).build(), HttpResponse.BodyHandlers.ofFile(currentJar))
                            .thenRun(() -> Platform.runLater(() -> restartMacApp(currentJar)));
                } catch (Exception e) { statusLabel.setText("Update failed: " + e.getMessage()); }
            }
        });
    }

    private void restartMacApp(Path jarPath) {
        try {
            Path appBundle = jarPath;
            while (appBundle != null && !appBundle.toString().endsWith(".app")) appBundle = appBundle.getParent();
            if (appBundle != null) {
                new ProcessBuilder("open", "-n", appBundle.toAbsolutePath().toString()).start();
                Platform.exit();
                System.exit(0);
            } else statusLabel.setText("Updated! Restart manually in VS Code.");
        } catch (Exception e) { statusLabel.setText("Restart failed: " + e.getMessage()); }
    }

    public static void main(String[] args) {
        System.setProperty("java.net.preferIPv4Stack", "true");
        launch(args);
    }

    private void fillMissingTeamNames(
            Map<Integer, String> activeNames,
            Map<Integer, String> activeCountries,
            Map<Integer, String> activeRegions,
            java.util.concurrent.ExecutorService pool) {
        List<Integer> missing = new ArrayList<>();
        for (var entry : activeNames.entrySet()) {
            if (entry.getValue().equals("Team " + entry.getKey())) {
                missing.add(entry.getKey());
            }
        }
        if (missing.isEmpty()) return;

        Platform.runLater(() -> statusLabel.setText("Fetching names for " + missing.size() + " teams..."));

        int batchSize = 25;
        List<java.util.concurrent.CompletableFuture<Void>> nameTasks = new ArrayList<>();
        for (int i = 0; i < missing.size(); i += batchSize) {
            List<Integer> slice = new ArrayList<>(missing.subList(i, Math.min(i + batchSize, missing.size())));
            nameTasks.add(java.util.concurrent.CompletableFuture.runAsync(() -> {
                StringBuilder sb = new StringBuilder("{\"query\":\"query { ");
                for (int j = 0; j < slice.size(); j++) {
                    sb.append(String.format("t%d: teamByNumber(number: %d) { name website location { state country } } ", j, slice.get(j)));
                }
                sb.append("}\"}");

                try {
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(GRAPHQL_URL))
                            .header("Content-Type", "application/json")
                            .timeout(java.time.Duration.ofSeconds(15))
                            .POST(HttpRequest.BodyPublishers.ofString(sb.toString()))
                            .build();
                    String body = httpClient.send(req, HttpResponse.BodyHandlers.ofString()).body();
                    if (body == null || !body.trim().startsWith("{")) return;
                    JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                    if (!root.has("data") || root.get("data").isJsonNull()) return;

                    JsonObject data = root.getAsJsonObject("data");
                    for (int j = 0; j < slice.size(); j++) {
                        String key = "t" + j;
                        if (data.has(key) && !data.get(key).isJsonNull()) {
                            JsonObject info = data.getAsJsonObject(key);
                            int num = slice.get(j);
                            if (info.has("name") && !info.get("name").isJsonNull()) {
                                activeNames.put(num, info.get("name").getAsString());
                            }
                            if (info.has("website") && !info.get("website").isJsonNull()) {
                                TeamAvatarCache.registerTeamWebsite(num, info.get("website").getAsString());
                            }
                            if (info.has("location") && !info.get("location").isJsonNull()) {
                                JsonObject loc = info.getAsJsonObject("location");
                                String country = loc.has("country") && !loc.get("country").isJsonNull() ? loc.get("country").getAsString() : "";
                                String state = loc.has("state") && !loc.get("state").isJsonNull() ? loc.get("state").getAsString().trim() : "";
                                if (!country.isEmpty()) activeCountries.put(num, country);
                                if ("USA".equalsIgnoreCase(country) && state.length() == 2) {
                                    activeRegions.put(num, "US" + state.toUpperCase());
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }, pool));
        }
        java.util.concurrent.CompletableFuture.allOf(nameTasks.toArray(new java.util.concurrent.CompletableFuture[0])).join();
    }
    public static List<Integer> getAvailableSeasons() {
    java.time.LocalDate today = java.time.LocalDate.now();
    int currentFtcSeason = (today.getMonthValue() >= 9) ? today.getYear() : today.getYear() - 1;
    List<Integer> seasons = new ArrayList<>();
    for (int s = currentFtcSeason; s >= 2019; s--) {
        seasons.add(s);
    }
    return seasons;
}

}
