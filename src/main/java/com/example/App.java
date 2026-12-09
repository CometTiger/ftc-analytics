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

    private TabPane mainTabPane;
    private Tab teamTab;
    private TeamProfilePane teamProfilePane;
    


    private static final String GRAPHQL_URL = "https://" + "api.ftcscout.org" + "/graphql";
    private static final String REST_EVENTS_URL = "https://" + "api.ftcscout.org" + "/rest/v1/events/";

    private final HttpClient httpClient = HttpClient.newHttpClient();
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
        Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());

        Label titleLabel = new Label("Robo Rankings");
        titleLabel.getStyleClass().add("app-title");

        Label subTitleLabel = new Label("For FTC");
        subTitleLabel.getStyleClass().add("app-subtitle");
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");
        subTitleLabel.setStyle("-fx-font-size: 13px; -fx-font-weight: normal;");

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        HBox topHeader = new HBox(12, titleLabel, headerSpacer, statusLabel);
        topHeader.setAlignment(Pos.CENTER_LEFT);

             mainTabPane = new TabPane();
     mainTabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

     teamProfilePane = new TeamProfilePane(httpClient, GRAPHQL_URL, REST_EVENTS_URL);
     teamProfilePane.setGlobalCache(globalData);

     Tab globalTab = new Tab("Global & Regional Rankings", buildGlobalTab());
     Tab eventTab = new Tab("Event Lookup", buildEventTab());
     teamTab = new Tab("Team Profile", teamProfilePane);
     Tab predictorTab = new Tab("Match Predictor", new MatchPredictorPane(globalData));
     mainTabPane.getTabs().addAll(globalTab, eventTab, teamTab, predictorTab);


    
        mainTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == globalTab && livePoller != null) livePoller.stop();
            else if (newTab == eventTab && livePoller != null) livePoller.play();
        });

        VBox root = new VBox(12, topHeader, mainTabPane);
        root.setPadding(new Insets(16));
        VBox.setVgrow(mainTabPane, Priority.ALWAYS);

        fetchGlobalRankings();

        Scene scene = new Scene(root, 1060, 680);
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/style.css")).toExternalForm());
        stage.getIcons().add(new javafx.scene.image.Image(Objects.requireNonNull(getClass().getResourceAsStream("/logo.png"))));
        stage.setTitle("Robo Rankings For FTC");
        stage.setScene(scene);
        stage.show();

        checkForGitHubUpdates();
    }

    private VBox buildGlobalTab() {
        globalSeasonBox = new ComboBox<>(FXCollections.observableArrayList(2026, 2025, 2024, 2023));
        globalSeasonBox.setValue(2026);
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
        String regionArg = (selRegion != null && !"All Regions".equals(selRegion))
                ? ", region: " + selRegion
                : "";

        Platform.runLater(() -> statusLabel.setText("Fetching " + season + " teams & event list..."));

        // Step 1: One fast GraphQL call for all team names/countries + played event codes (no nested matches = no complexity cap!)
        String query = String.format(
            "{\"query\":\"query { teamsSearch(limit: 15000) { number name website location { country } } eventsSearch(season: %d, hasMatches: true, limit: 2000%s) { code regionCode } }\"}",
            season, regionArg
        );


        HttpRequest metaReq = HttpRequest.newBuilder()
                .uri(URI.create(GRAPHQL_URL))
                .header("Content-Type", "application/json")
                .timeout(java.time.Duration.ofSeconds(25))
                .POST(HttpRequest.BodyPublishers.ofString(query))
                .build();

        httpClient.sendAsync(metaReq, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::body)
                .thenAccept(body -> {
                    JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                    if (!root.has("data") || root.get("data").isJsonNull()) {
                        Platform.runLater(() -> statusLabel.setText("Could not load metadata"));
                        return;
                    }
                    JsonObject data = root.getAsJsonObject("data");

                    // Map all team numbers -> real names & countries
                    Map<Integer, String> allTeamNames = new HashMap<>();
                    Map<Integer, String> allTeamCountries = new HashMap<>();
                    if (data.has("teamsSearch") && !data.get("teamsSearch").isJsonNull()) {
                        for (JsonElement el : data.getAsJsonArray("teamsSearch")) {
                            JsonObject t = el.getAsJsonObject();
                            int num = t.get("number").getAsInt();
                            if (t.has("name") && !t.get("name").isJsonNull()) {
                                allTeamNames.put(num, t.get("name").getAsString());
                            }
                            if (t.has("location") && !t.get("location").isJsonNull()) {
                                JsonObject loc = t.getAsJsonObject("location");
                                if (loc.has("country") && !loc.get("country").isJsonNull()) {
                                    allTeamCountries.put(num, loc.get("country").getAsString());
                                }
                            }
                            if (t.has("website") && !t.get("website").isJsonNull()) {
                                TeamAvatarCache.registerTeamWebsite(num, t.get("website").getAsString());
                            }

                        }
                    }

                    JsonArray events = data.getAsJsonArray("eventsSearch");
                    List<String> codes = new ArrayList<>();
                    Map<String, String> eventRegionMap = new HashMap<>();
                    for (JsonElement el : events) {
                        JsonObject ev = el.getAsJsonObject();
                        String c = ev.get("code").getAsString();
                        codes.add(c);
                        if (ev.has("regionCode") && !ev.get("regionCode").isJsonNull()) {
                            eventRegionMap.put(c, ev.get("regionCode").getAsString());
                        }
                    }

                    // Step 2: Fetch matches from each event via fast REST endpoints in parallel
                    int total = codes.size();
                    java.util.concurrent.atomic.AtomicInteger doneCount = new java.util.concurrent.atomic.AtomicInteger(0);
                    java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(16);

                    Map<Integer, String> activeNames = java.util.Collections.synchronizedMap(new LinkedHashMap<>());
                    Map<Integer, String> activeCountries = java.util.Collections.synchronizedMap(new HashMap<>());
                    Map<Integer, String> activeRegions = java.util.Collections.synchronizedMap(new HashMap<>());
                    List<JsonElement> matchList = java.util.Collections.synchronizedList(new ArrayList<>());

                    List<java.util.concurrent.CompletableFuture<Void>> tasks = new ArrayList<>();
                    for (String code : codes) {
                        tasks.add(java.util.concurrent.CompletableFuture.runAsync(() -> {
                            try {
                                HttpRequest mReq = HttpRequest.newBuilder()
                                        .uri(URI.create(REST_EVENTS_URL + season + "/" + code + "/matches"))
                                        .timeout(java.time.Duration.ofSeconds(15))
                                        .GET().build();
                                String mBody = httpClient.send(mReq, HttpResponse.BodyHandlers.ofString()).body();
                                String evReg = eventRegionMap.getOrDefault(code, "");

                                for (JsonElement el : JsonParser.parseString(mBody).getAsJsonArray()) {
                                    matchList.add(el);
                                    JsonObject m = el.getAsJsonObject();
                                    if (m.has("teams") && !m.get("teams").isJsonNull()) {
                                        for (JsonElement mtEl : m.getAsJsonArray("teams")) {
                                            int num = mtEl.getAsJsonObject().get("teamNumber").getAsInt();
                                            activeNames.putIfAbsent(num, allTeamNames.getOrDefault(num, "Team " + num));
                                            if (allTeamCountries.containsKey(num)) activeCountries.put(num, allTeamCountries.get(num));
                                            if (!evReg.isEmpty()) activeRegions.put(num, evReg);
                                        }
                                    }
                                }
                            } catch (Exception ignored) {
                            } finally {
                                int d = doneCount.incrementAndGet();
                                if (d % 15 == 0 || d == total) {
                                    Platform.runLater(() -> statusLabel.setText("Loaded " + d + " / " + total + " events..."));
                                }
                            }
                        }, pool));
                    }

                    java.util.concurrent.CompletableFuture.allOf(tasks.toArray(new java.util.concurrent.CompletableFuture[0]))
                            .thenRun(() -> {
                                pool.shutdown();
                                fillMissingTeamNames(activeNames, activeCountries);
                                Platform.runLater(() -> statusLabel.setText("Solving " + activeNames.size() + " teams..."));
                                JsonArray allMatches = new JsonArray();
                                for (JsonElement m : matchList) allMatches.add(m);

                                List<TeamStat> results = RatingEngine.solveOpponentAdjustedRatings(
                                    activeNames, activeCountries, activeRegions, allMatches, 0.25
                                );
                                Platform.runLater(() -> {
                                    globalData.setAll(results);
                                    int curMin = minMatchesSpinner.getValue();
                                    minMatchesSpinner.getValueFactory().setValue(curMin == 1 ? 2 : 1);
                                    minMatchesSpinner.getValueFactory().setValue(curMin);
                                    String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                                    statusLabel.setText("Solved at " + time + " (" + results.size() + " teams)");
                                });
                            });
                })
                .exceptionally(ex -> {
                    Platform.runLater(() -> statusLabel.setText("Global error: " + ex.getMessage()));
                    return null;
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

        eventSeasonBox = new ComboBox<>(FXCollections.observableArrayList(2026, 2025, 2024, 2023));
        eventSeasonBox.setValue(2026);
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

        Platform.runLater(() -> statusLabel.setText("Fetching " + season + " " + input + "..."));

        if ("Event Code".equals(mode)) {
            // 1. Fetch team names via the exact GraphQL fields that already worked for USMNMGQ1
            String teamsQuery = String.format(
                "{\"query\":\"query { eventByCode(season: %d, code: \\\"%s\\\") { regionCode teams { teamNumber team { name } } } }\"}",
                season, input
            );
            HttpRequest tReq = HttpRequest.newBuilder()
                    .uri(URI.create(GRAPHQL_URL))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(teamsQuery))
                    .build();

            // 2. Fetch matches via REST endpoint (handled cleanly by RatingEngine.extractNpScore)
            HttpRequest mReq = HttpRequest.newBuilder()
                    .uri(URI.create(REST_EVENTS_URL + season + "/" + input + "/matches"))
                    .GET()
                    .build();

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

            JsonArray matchesArr = mBody.trim().startsWith("[")
                ? JsonParser.parseString(mBody).getAsJsonArray()
                : new JsonArray();

            Platform.runLater(() -> eventDetailsPane.updateMatches(matchesArr));
             return RatingEngine.solveOpponentAdjustedRatings(names, countries, regions, matchesArr, 0.05);
            }).thenAccept(results -> Platform.runLater(() -> {
                eventData.setAll(results);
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
                            history.add(new TeamStat(rank, teamNum, label, "", "", rank, opr, dpr, Math.round((opr - dpr) * 10.0) / 10.0, dpr, dpr, dpr));
                        }
                        return history;
                    })
                    .thenAccept(results -> Platform.runLater(() -> {
                        eventData.setAll(results);
                        statusLabel.setText("Updated " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " (" + results.size() + " rows)");
                    }))
                    .exceptionally(ex -> { Platform.runLater(() -> statusLabel.setText("Error: " + ex.getMessage())); return null; });
        }
    }

    private List<TeamStat> parseEventOrTeam(String jsonBody, String mode, String input) {
        JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
        if (!root.has("data") || root.get("data").isJsonNull()) {
            String err = root.has("errors") ? root.get("errors").toString() : "Empty API response";
            throw new RuntimeException(err);
        }
        JsonObject data = root.getAsJsonObject("data");

        if ("Event Code".equals(mode)) {
            if (!data.has("eventByCode") || data.get("eventByCode").isJsonNull()) return new ArrayList<>();
            JsonObject ev = data.getAsJsonObject("eventByCode");
            String fallbackRegion = ev.has("regionCode") && !ev.get("regionCode").isJsonNull() ? ev.get("regionCode").getAsString() : "";
            Map<Integer, String> names = new LinkedHashMap<>(), countries = new HashMap<>(), regions = new HashMap<>();

            for (JsonElement el : ev.getAsJsonArray("teams")) {
                JsonObject t = el.getAsJsonObject();
                int num = t.get("teamNumber").getAsInt();
                String name = "Team " + num, country = "";
                if (t.has("team") && !t.get("team").isJsonNull()) {
                    JsonObject info = t.getAsJsonObject("team");
                    if (info.has("name") && !info.get("name").isJsonNull()) name = info.get("name").getAsString();
                    if (info.has("location") && !info.get("location").isJsonNull()) {
                        JsonObject loc = info.getAsJsonObject("location");
                        if (loc.has("country") && !loc.get("country").isJsonNull()) country = loc.get("country").getAsString();
                    }
                }
                names.put(num, name);
                countries.put(num, country);
                regions.put(num, fallbackRegion);
            }
            return RatingEngine.solveOpponentAdjustedRatings(names, countries, regions, ev.getAsJsonArray("matches"), 0.05);
        } else {
            List<TeamStat> history = new ArrayList<>();
            if (!data.has("teamByNumber") || data.get("teamByNumber").isJsonNull()) return history;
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
                history.add(new TeamStat(rank, teamNum, label, "", "", rank, opr, dpr, Math.round((opr - dpr) * 10.0) / 10.0, dpr, dpr, dpr));
            }
            return history;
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
                 mainTabPane.getSelectionModel().select(teamTab);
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

        private void fillMissingTeamNames(Map<Integer, String> activeNames, Map<Integer, String> activeCountries) {
        List<Integer> missing = new ArrayList<>();
        for (var entry : activeNames.entrySet()) {
            if (entry.getValue().equals("Team " + entry.getKey())) {
                missing.add(entry.getKey());
            }
        }
        if (missing.isEmpty()) return;

        Platform.runLater(() -> statusLabel.setText("Fetching names for " + missing.size() + " remaining teams..."));

        int batchSize = 50;
        for (int i = 0; i < missing.size(); i += batchSize) {
            List<Integer> slice = missing.subList(i, Math.min(i + batchSize, missing.size()));
            StringBuilder sb = new StringBuilder("{\"query\":\"query { ");
            for (int j = 0; j < slice.size(); j++) {
                sb.append(String.format("t%d: teamByNumber(number: %d) { name location { country } } ", j, slice.get(j)));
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
                JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                if (!root.has("data") || root.get("data").isJsonNull()) continue;

                JsonObject data = root.getAsJsonObject("data");
                for (int j = 0; j < slice.size(); j++) {
                    String key = "t" + j;
                    if (data.has(key) && !data.get(key).isJsonNull()) {
                        JsonObject info = data.getAsJsonObject(key);
                        int num = slice.get(j);
                        if (info.has("name") && !info.get("name").isJsonNull()) {
                            activeNames.put(num, info.get("name").getAsString());
                        }
                        if (info.has("location") && !info.get("location").isJsonNull()) {
                            JsonObject loc = info.getAsJsonObject("location");
                            if (loc.has("country") && !loc.get("country").isJsonNull()) {
                                activeCountries.put(num, loc.get("country").getAsString());
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }
}
