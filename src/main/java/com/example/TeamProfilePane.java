package com.example;

import com.example.RatingEngine.TeamStat;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.image.ImageView;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;

public class TeamProfilePane extends VBox {

    private final HttpClient httpClient;
    private final String graphqlUrl;
    private final String restEventsUrl;
    private final ImageView teamAvatarView = new ImageView();



    private final TextField teamInput = new TextField("7289");
    private final ComboBox<Integer> seasonBox = new ComboBox<>(FXCollections.observableArrayList(App.getAvailableSeasons()));
    private final Label statusLbl = new Label("");

    private final Label teamTitleLbl = new Label("Select or search a team");
    private final Label teamMetaLbl = new Label("Double-click any team in Rankings or Event tables to inspect their full profile.");

    // KPI Stat Card Value Labels
    private final Label rankVal = new Label("—");
    private final Label eaocVal = new Label("—");
    private final Label eadcVal = new Label("—");
    private final Label eancVal = new Label("—");
    private final Label recordVal = new Label("—");
    private final Label highScoreVal = new Label("—");
    private final Label efoulVal = new Label("—");
    private final Label sigmaVal = new Label("—");
    private final Label breakdownVal = new Label("—");


    private final ObservableList<EventHistoryRow> eventRows = FXCollections.observableArrayList();
    private final ObservableList<TeamMatchRow> matchRows = FXCollections.observableArrayList();
    private ObservableList<TeamStat> globalCache = FXCollections.observableArrayList();
    private final ObservableList<TeamAwardRow> awardRows = FXCollections.observableArrayList();

    public TeamProfilePane(HttpClient httpClient, String graphqlUrl, String restEventsUrl) {
        this.httpClient = httpClient;
        this.graphqlUrl = graphqlUrl;
        this.restEventsUrl = restEventsUrl;

        setSpacing(14);
        setPadding(new Insets(12, 4, 4, 4));

        // 1. Top Search & Season Bar
        seasonBox.setValue(App.getAvailableSeasons().get(0));
        seasonBox.setOnAction(e -> loadTeamFromInput());

        teamInput.setPromptText("Team # (e.g. 7289)");
        teamInput.setPrefWidth(140);
        teamInput.setOnAction(e -> loadTeamFromInput());

        Button loadBtn = new Button("Load Team");
        loadBtn.setOnAction(e -> loadTeamFromInput());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox searchBar = new HBox(10, seasonBox, teamInput, loadBtn, spacer, statusLbl);
        searchBar.setAlignment(Pos.CENTER_LEFT);

        // 2. Team Identity Banner
        teamTitleLbl.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: white;");
        teamMetaLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #7CC8FF;");
             teamAvatarView.setFitWidth(54);
     teamAvatarView.setFitHeight(54);
     teamAvatarView.setPreserveRatio(true);

     VBox textStack = new VBox(4, teamTitleLbl, teamMetaLbl);
     HBox bannerBox = new HBox(14, teamAvatarView, textStack);
     bannerBox.setAlignment(Pos.CENTER_LEFT);
     bannerBox.setPadding(new Insets(12, 16, 12, 16));
     bannerBox.setStyle("-fx-background-color: #122236; -fx-border-color: #1E3A5F; -fx-border-radius: 8; -fx-background-radius: 8;");

        // 3. Row of 6 Stat Cards
                // 3. Two Rows of KPI Stat Cards (Performance + Reliability & Fouls)
        HBox topStatsRow = new HBox(12,
            buildStatCard("GLOBAL RANK", rankVal, "#38BDF8"),
            buildStatCard("eAOC", eaocVal, "#38BDF8"),
            buildStatCard("eADC", eadcVal, "#F59E0B"),
            buildStatCard("eANC", eancVal, "#34D399"),
            buildStatCard("SEASON W-L-T", recordVal, "#E2E8F0")
        );

        HBox bottomStatsRow = new HBox(12,
            buildStatCard("HIGH SCORE (NP)", highScoreVal, "#A78BFA"),
            buildStatCard("eFOUL / MATCH", efoulVal, "#FB7185"),
            buildStatCard("VOLATILITY (±σ)", sigmaVal, "#FBBF24"),
            buildStatCard("BREAKDOWN RATE", breakdownVal, "#F87171")
        );

        VBox statsSection = new VBox(10, topStatsRow, bottomStatsRow);


        // 4. Sub-Tabs for Event History & Season Match Log
        TabPane subTabs = new TabPane();
        subTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        subTabs.getTabs().addAll(
    new Tab("Event History", buildEventsTable()),
    new Tab("All Season Matches", buildMatchesTable()),
    new Tab("Season Awards", buildTeamAwardsTable())
);

        VBox.setVgrow(subTabs, Priority.ALWAYS);

        getChildren().addAll(searchBar, bannerBox, statsSection, subTabs);
    }

    public void setGlobalCache(ObservableList<TeamStat> globalData) {
        this.globalCache = globalData;
    }

    public void openTeam(int teamNumber, int season) {
        seasonBox.setValue(season);
        teamInput.setText(String.valueOf(teamNumber));
        loadTeam(teamNumber, season);
    }

    private void loadTeamFromInput() {
        String raw = teamInput.getText() == null ? "" : teamInput.getText().trim();
        if (raw.isEmpty()) return;
        try {
            loadTeam(Integer.parseInt(raw), seasonBox.getValue());
        } catch (NumberFormatException ex) {
            statusLbl.setText("Enter digits only for Team #");
        }
    }
        public void loadTeam(int teamNumber, int season) {
        statusLbl.setText("Loading Team " + teamNumber + " (" + season + ")...");
        eventRows.clear();
        matchRows.clear();

        TeamStat cached = globalCache.stream()
                .filter(t -> t.numberProperty().get() == teamNumber)
                .findFirst().orElse(null);

        rankVal.setText(cached != null && cached.rankProperty().get() > 0 ? "#" + cached.rankProperty().get() : "—");
        eaocVal.setText(cached != null ? String.valueOf(cached.calculatedRatingProperty().get()) : "—");
        eadcVal.setText(cached != null ? String.valueOf(cached.dprProperty().get()) : "—");
        eancVal.setText(cached != null ? String.valueOf(cached.ccwmProperty().get()) : "—");
        efoulVal.setText(cached != null ? String.valueOf(cached.efoulProperty().get()) : "—");
        sigmaVal.setText(cached != null ? "±" + cached.sigmaProperty().get() : "—");
        breakdownVal.setText(cached != null ? cached.breakdownRateProperty().get() + "%" : "—");


        // Uses ONLY verified GraphQL fields from App.java
        String query = String.format(
    "{\"query\":\"query { teamByNumber(number: %d) { name website location { city state country } awards(season: %d) { eventCode type placement personName event { name } } events(season: %d) { eventCode event { name } stats { ... on TeamEventStats%d { rank opr { totalPointsNp } } } } } }\"}",
    teamNumber, season, season, season
);




        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(graphqlUrl))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(query))
                .build();

        httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::body)
                .thenAccept(body -> {
                    JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                    if (!root.has("data") || root.get("data").isJsonNull()) {
                        String err = root.has("errors") ? root.get("errors").toString() : "API error";
                        Platform.runLater(() -> statusLbl.setText("Error: " + err));
                        return;
                    }
                    if (root.getAsJsonObject("data").get("teamByNumber").isJsonNull()) {
                        Platform.runLater(() -> statusLbl.setText("Team " + teamNumber + " not found"));
                        return;
                    }

                    JsonObject teamObj = root.getAsJsonObject("data").getAsJsonObject("teamByNumber");
                    String name = teamObj.has("name") && !teamObj.get("name").isJsonNull()
                            ? teamObj.get("name").getAsString() : "Team " + teamNumber;

                    List<String> locParts = new ArrayList<>();
                    if (teamObj.has("location") && !teamObj.get("location").isJsonNull()) {
                        JsonObject loc = teamObj.getAsJsonObject("location");
                        for (String k : List.of("city", "state", "country")) {
                            if (loc.has(k) && !loc.get(k).isJsonNull() && !loc.get(k).getAsString().isEmpty()) {
                                locParts.add(loc.get(k).getAsString());
                            }
                        }
                    }
                                        if (teamObj.has("website") && !teamObj.get("website").isJsonNull()) {
                        TeamAvatarCache.registerTeamWebsite(teamNumber, teamObj.get("website").getAsString());
                    }
                    Platform.runLater(() -> TeamAvatarCache.loadInto(teamNumber, season, teamAvatarView::setImage));

                    String metaText = locParts.isEmpty() ? "Location Unknown" : String.join(", ", locParts);

                    List<EventHistoryRow> parsedEvents = new ArrayList<>();
                    List<TeamAwardRow> parsedAwards = new ArrayList<>();
                    List<String> eventCodes = new ArrayList<>();
                    Map<String, String> eventNames = new HashMap<>();

                                        if (teamObj.has("events") && !teamObj.get("events").isJsonNull()) {
                        for (JsonElement el : teamObj.getAsJsonArray("events")) {
                            JsonObject entry = el.getAsJsonObject();
                            String code = entry.get("eventCode").getAsString();
                            String evName = code;
                            if (entry.has("event") && !entry.get("event").isJsonNull()) {
                                JsonObject ev = entry.getAsJsonObject("event");
                                if (ev.has("name") && !ev.get("name").isJsonNull()) evName = ev.get("name").getAsString();
                            }
                            eventCodes.add(code);
                            eventNames.put(code, evName);

                            int rank = 0;
                            double opr = 0.0, dpr = 0.0;
                            if (entry.has("stats") && !entry.get("stats").isJsonNull()) {
                                JsonObject st = entry.getAsJsonObject("stats");
                                rank = st.has("rank") && !st.get("rank").isJsonNull() ? st.get("rank").getAsInt() : 0;
                                if (st.has("opr") && !st.get("opr").isJsonNull()) opr = Math.round(st.getAsJsonObject("opr").get("totalPointsNp").getAsDouble() * 10.0) / 10.0;
                                if (st.has("dpr") && !st.get("dpr").isJsonNull()) dpr = Math.round(st.getAsJsonObject("dpr").get("totalPointsNp").getAsDouble() * 10.0) / 10.0;
                            }
                            parsedEvents.add(new EventHistoryRow(code, evName, rank > 0 ? "#" + rank : "—", "—", opr, dpr, Math.round((opr - dpr) * 10.0) / 10.0));
                        }
                    }

                    if (teamObj.has("awards") && !teamObj.get("awards").isJsonNull()) {
                        for (JsonElement aEl : teamObj.getAsJsonArray("awards")) {
                            JsonObject a = aEl.getAsJsonObject();
                            String evCode = a.has("eventCode") && !a.get("eventCode").isJsonNull() ? a.get("eventCode").getAsString() : "";
                            String awEvName = (a.has("event") && !a.get("event").isJsonNull() && a.getAsJsonObject("event").has("name"))
                                    ? a.getAsJsonObject("event").get("name").getAsString() : evCode;
                            String rawType = a.has("type") && !a.get("type").isJsonNull() ? a.get("type").getAsString() : "Award";
                            int place = a.has("placement") && !a.get("placement").isJsonNull() ? a.get("placement").getAsInt() : 0;
                            String placeStr = switch (place) {
                                case 1 -> "1st Place / Winner";
                                case 2 -> "2nd Place";
                                case 3 -> "3rd Place";
                                default -> place > 0 ? place + "th Place" : "—";
                            };
                            String person = a.has("personName") && !a.get("personName").isJsonNull() ? a.get("personName").getAsString() : "";
                            parsedAwards.add(new TeamAwardRow(awEvName, rawType + " Award", placeStr, person));
                        }
                    }

                    Platform.runLater(() -> {
                        teamTitleLbl.setText(teamNumber + " — " + name);
                        teamMetaLbl.setText(metaText);
                        eventRows.setAll(parsedEvents);
                        awardRows.setAll(parsedAwards);
                    });


                    fetchTeamMatchesAcrossEvents(teamNumber, season, eventCodes, eventNames);
                })
                .exceptionally(ex -> {
                    Platform.runLater(() -> statusLbl.setText("Error: " + ex.getMessage()));
                    return null;
                });
    }

            private void fetchTeamMatchesAcrossEvents(int teamNumber, int season, List<String> codes, Map<String, String> eventNames) {
        List<TeamMatchRow> collected = Collections.synchronizedList(new ArrayList<>());
        JsonArray allSeasonMatches = new JsonArray();
        Map<Integer, String> allSeasonTeams = Collections.synchronizedMap(new LinkedHashMap<>());

        java.util.concurrent.atomic.AtomicInteger maxNpScore = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger wins = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger losses = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger ties = new java.util.concurrent.atomic.AtomicInteger(0);

        List<java.util.concurrent.CompletableFuture<Void>> futures = new ArrayList<>();
        for (String code : codes) {
            HttpRequest mReq = HttpRequest.newBuilder()
                    .uri(URI.create(restEventsUrl + season + "/" + code + "/matches"))
                    .GET().build();

            futures.add(httpClient.sendAsync(mReq, HttpResponse.BodyHandlers.ofString()).thenAccept(res -> {
                String body = res.body();
                if (body == null || !body.trim().startsWith("[")) return;
                JsonArray matchesArr = JsonParser.parseString(body).getAsJsonArray();

                synchronized (allSeasonMatches) {
                    for (JsonElement el : matchesArr) allSeasonMatches.add(el);
                }

                Map<Integer, String> eventTeams = new LinkedHashMap<>();
                int qNum = 1, pNum = 1;
                int evW = 0, evL = 0, evT = 0;

                for (JsonElement el : matchesArr) {
                    JsonObject m = el.getAsJsonObject();
                    String level = m.has("tournamentLevel") && !m.get("tournamentLevel").isJsonNull() ? m.get("tournamentLevel").getAsString() : "Quals";
                    String label = "Quals".equalsIgnoreCase(level) ? "Q-" + (qNum++) : "P-" + (pNum++);

                    if (!m.has("teams") || m.get("teams").isJsonNull()) continue;
                    String teamAlliance = null;
                    List<String> red = new ArrayList<>(), blue = new ArrayList<>();
                    for (JsonElement tEl : m.getAsJsonArray("teams")) {
                        JsonObject t = tEl.getAsJsonObject();
                        int num = t.get("teamNumber").getAsInt();
                        eventTeams.putIfAbsent(num, "Team " + num);
                        allSeasonTeams.putIfAbsent(num, "Team " + num);
                        String al = t.get("alliance").getAsString();
                        if (num == teamNumber) teamAlliance = al;
                        if ("Red".equalsIgnoreCase(al)) red.add(String.valueOf(num));
                        else blue.add(String.valueOf(num));
                    }
                    if (teamAlliance == null) continue;

                    boolean played = m.has("hasBeenPlayed") && !m.get("hasBeenPlayed").isJsonNull() && m.get("hasBeenPlayed").getAsBoolean();
                    int rNp = extractNp(m, "red", "redTotalPointsNp");
                    int bNp = extractNp(m, "blue", "blueTotalPointsNp");

                    String outcome = "—";
                    if (played) {
                        int own = "Red".equalsIgnoreCase(teamAlliance) ? rNp : bNp;
                        int opp = "Red".equalsIgnoreCase(teamAlliance) ? bNp : rNp;
                        maxNpScore.updateAndGet(prev -> Math.max(prev, own));
                        if (own > opp) { outcome = "WIN"; wins.incrementAndGet(); evW++; }
                        else if (own < opp) { outcome = "LOSS"; losses.incrementAndGet(); evL++; }
                        else { outcome = "TIE"; ties.incrementAndGet(); evT++; }
                    }
                    collected.add(new TeamMatchRow(eventNames.getOrDefault(code, code), label, teamAlliance, String.join(" • ", red), String.join(" • ", blue), played ? rNp + " - " + bNp : "—", outcome));
                }

                List<TeamStat> solved = RatingEngine.solveOpponentAdjustedRatings(eventTeams, Collections.emptyMap(), Collections.emptyMap(), matchesArr, 0.05);
                TeamStat teamEvStat = solved.stream().filter(s -> s.numberProperty().get() == teamNumber).findFirst().orElse(null);

                final String evRecord = evW + "-" + evL + "-" + evT;
                if (teamEvStat != null) {
                    Platform.runLater(() -> {
                        for (EventHistoryRow row : eventRows) {
                            if (row.code.get().equals(code)) {
                                row.record.set(evRecord);
                                row.opr.set(String.valueOf(teamEvStat.calculatedRatingProperty().get()));
                                row.dpr.set(String.valueOf(teamEvStat.dprProperty().get()));
                                row.ccwm.set(String.valueOf(teamEvStat.ccwmProperty().get()));
                                break;
                            }
                        }
                    });
                }
            }));
        }

        java.util.concurrent.CompletableFuture.allOf(futures.toArray(new java.util.concurrent.CompletableFuture[0]))
                .thenRun(() -> {
                    // If KPI cards are still "—" (historical season not in globalCache), compute them from the season's matches
                    TeamStat seasonStat = null;
                    if (!allSeasonMatches.isEmpty()) {
                        List<TeamStat> seasonSolved = RatingEngine.solveOpponentAdjustedRatings(
                                allSeasonTeams, Collections.emptyMap(), Collections.emptyMap(), allSeasonMatches, 0.15);
                        seasonStat = seasonSolved.stream()
                                .filter(s -> s.numberProperty().get() == teamNumber)
                                .findFirst().orElse(null);
                    }

                    final TeamStat finalSeasonStat = seasonStat;
                    Platform.runLater(() -> {
                        matchRows.setAll(collected);
                        recordVal.setText(wins.get() + "-" + losses.get() + "-" + ties.get());
                        highScoreVal.setText(maxNpScore.get() > 0 ? String.valueOf(maxNpScore.get()) : "—");

                        if (finalSeasonStat != null && "—".equals(eaocVal.getText())) {
                            eaocVal.setText(String.valueOf(finalSeasonStat.calculatedRatingProperty().get()));
                            eadcVal.setText(String.valueOf(finalSeasonStat.dprProperty().get()));
                            eancVal.setText(String.valueOf(finalSeasonStat.ccwmProperty().get()));
                            efoulVal.setText(String.valueOf(finalSeasonStat.efoulProperty().get()));
                            sigmaVal.setText("±" + finalSeasonStat.sigmaProperty().get());
                            breakdownVal.setText(finalSeasonStat.breakdownRateProperty().get() + "%");
                        }

                        statusLbl.setText("Loaded " + collected.size() + " matches across " + codes.size() + " events");
                    });
                });
    }




    private VBox buildStatCard(String title, Label valueLabel, String accentHex) {
        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #7CC8FF;");
        valueLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: " + accentHex + ";");

        VBox card = new VBox(4, titleLbl, valueLabel);
        card.setPadding(new Insets(10, 14, 10, 14));
        card.setPrefWidth(160);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setStyle("-fx-background-color: #122236; -fx-border-color: #1E3A5F; -fx-border-radius: 8; -fx-background-radius: 8;");
        return card;
    }

        private TableView<EventHistoryRow> buildEventsTable() {
        TableView<EventHistoryRow> t = new TableView<>(eventRows);
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<EventHistoryRow, String> c1 = new TableColumn<>("Code"); c1.setCellValueFactory(d -> d.getValue().code); c1.setMaxWidth(105);
        TableColumn<EventHistoryRow, String> c2 = new TableColumn<>("Event Name"); c2.setCellValueFactory(d -> d.getValue().name);
        TableColumn<EventHistoryRow, String> c3 = new TableColumn<>("Rank"); c3.setCellValueFactory(d -> d.getValue().rank); c3.setMaxWidth(75);
        TableColumn<EventHistoryRow, String> c4 = new TableColumn<>("W-L-T"); c4.setCellValueFactory(d -> d.getValue().record); c4.setMaxWidth(85);
        TableColumn<EventHistoryRow, String> c5 = new TableColumn<>("eAOC"); c5.setCellValueFactory(d -> d.getValue().opr); c5.setMaxWidth(95);
        TableColumn<EventHistoryRow, String> c6 = new TableColumn<>("eADC"); c6.setCellValueFactory(d -> d.getValue().dpr); c6.setMaxWidth(95);
        TableColumn<EventHistoryRow, String> c7 = new TableColumn<>("eANC"); c7.setCellValueFactory(d -> d.getValue().ccwm); c7.setMaxWidth(95);
        t.getColumns().addAll(c1, c2, c3, c4, c5, c6, c7);
        return t;
    }


    private TableView<TeamMatchRow> buildMatchesTable() {
        TableView<TeamMatchRow> t = new TableView<>(matchRows);
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<TeamMatchRow, String> c1 = new TableColumn<>("Event"); c1.setCellValueFactory(d -> d.getValue().event);
        TableColumn<TeamMatchRow, String> c2 = new TableColumn<>("Match"); c2.setCellValueFactory(d -> d.getValue().match); c2.setMaxWidth(75);
        TableColumn<TeamMatchRow, String> c3 = new TableColumn<>("Red Alliance"); c3.setCellValueFactory(d -> d.getValue().red);
        TableColumn<TeamMatchRow, String> c4 = new TableColumn<>("Score"); c4.setCellValueFactory(d -> d.getValue().score); c4.setMaxWidth(95);
        TableColumn<TeamMatchRow, String> c5 = new TableColumn<>("Blue Alliance"); c5.setCellValueFactory(d -> d.getValue().blue);
        TableColumn<TeamMatchRow, String> c6 = new TableColumn<>("Result"); c6.setCellValueFactory(d -> d.getValue().result); c6.setMaxWidth(80);
        t.getColumns().addAll(c1, c2, c3, c4, c5, c6);
        return t;
    }

    private int extractNp(JsonObject m, String key, String flatKey) {
        if (!m.has("scores") || m.get("scores").isJsonNull()) return 0;
        JsonObject sc = m.getAsJsonObject("scores");
        if (sc.has(key) && sc.get(key).isJsonObject() && sc.getAsJsonObject(key).has("totalPointsNp")) {
            return sc.getAsJsonObject(key).get("totalPointsNp").getAsInt();
        }
        if (sc.has(flatKey) && !sc.get(flatKey).isJsonNull()) return sc.get(flatKey).getAsInt();
        return 0;
    }

    public static class EventHistoryRow {
        final StringProperty code, name, rank, record, opr, dpr, ccwm;
        EventHistoryRow(String code, String name, String rank, String record, double opr, double dpr, double ccwm) {
            this.code = new SimpleStringProperty(code);
            this.name = new SimpleStringProperty(name);
            this.rank = new SimpleStringProperty(rank);
            this.record = new SimpleStringProperty(record);
            this.opr = new SimpleStringProperty(String.valueOf(opr));
            this.dpr = new SimpleStringProperty(String.valueOf(dpr));
            this.ccwm = new SimpleStringProperty(String.valueOf(ccwm));
        }
    }

    public static class TeamMatchRow {
        final StringProperty event, match, alliance, red, blue, score, result;
        TeamMatchRow(String event, String match, String alliance, String red, String blue, String score, String result) {
            this.event = new SimpleStringProperty(event);
            this.match = new SimpleStringProperty(match);
            this.alliance = new SimpleStringProperty(alliance);
            this.red = new SimpleStringProperty(red);
            this.blue = new SimpleStringProperty(blue);
            this.score = new SimpleStringProperty(score);
            this.result = new SimpleStringProperty(result);
        }
    }
     private TableView<TeamAwardRow> buildTeamAwardsTable() {
     TableView<TeamAwardRow> t = new TableView<>(awardRows);
     t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
     TableColumn<TeamAwardRow, String> c1 = new TableColumn<>("Event"); c1.setCellValueFactory(d -> d.getValue().event);
     TableColumn<TeamAwardRow, String> c2 = new TableColumn<>("Award"); c2.setCellValueFactory(d -> d.getValue().award);
     TableColumn<TeamAwardRow, String> c3 = new TableColumn<>("Placement"); c3.setCellValueFactory(d -> d.getValue().placement); c3.setMaxWidth(155);
     TableColumn<TeamAwardRow, String> c4 = new TableColumn<>("Individual"); c4.setCellValueFactory(d -> d.getValue().person); c4.setMaxWidth(160);
     t.getColumns().addAll(c1, c2, c3, c4);
     return t;
 }

 public static class TeamAwardRow {
     final StringProperty event, award, placement, person;
     TeamAwardRow(String event, String award, String placement, String person) {
         this.event = new SimpleStringProperty(event);
         this.award = new SimpleStringProperty(award);
         this.placement = new SimpleStringProperty(placement);
         this.person = new SimpleStringProperty(person);
     }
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
