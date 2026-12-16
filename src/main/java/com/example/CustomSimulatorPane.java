package com.example;

import com.example.RatingEngine.TeamStat;
import com.google.gson.*;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.*;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.net.URI;
import java.net.http.*;
import java.util.*;

public class CustomSimulatorPane extends VBox {

    private final ObservableList<TeamStat> globalCache;
    private final HttpClient httpClient = HttpClient.newHttpClient();

    private final ComboBox<Integer> templateSeasonBox = new ComboBox<>(FXCollections.observableArrayList(App.getAvailableSeasons()));
    private final TextField templateCodeInput = new TextField("USMNCMP");
    private final TextField addTeamInput = new TextField();
    private final Label statusLbl = new Label("Ready — import an event template or pick a preset.");

    private final ObservableList<TeamStat> rosterData = FXCollections.observableArrayList();
    private final VBox top3Box = new VBox(8);
    private final ObservableList<EventSimulator.TeamOddsRow> oddsRows = FXCollections.observableArrayList();

    public CustomSimulatorPane(ObservableList<TeamStat> globalCache) {
        this.globalCache = globalCache;
        setSpacing(12);
        setPadding(new Insets(12, 8, 8, 8));

        templateSeasonBox.setValue(App.getAvailableSeasons().get(0));
        templateCodeInput.setPromptText("Event Code (e.g. USMNCMP)");
        templateCodeInput.setPrefWidth(150);

        Button importBtn = new Button("Load Event Template");
        importBtn.setOnAction(e -> importEventTemplate());

        Button top16Btn = new Button("Preset: Top 16 Cached");
        top16Btn.setOnAction(e -> loadTopPreset(16));

        Button top24Btn = new Button("Preset: Top 24 Cached");
        top24Btn.setOnAction(e -> loadTopPreset(24));

        Button clearBtn = new Button("Clear");
        clearBtn.setOnAction(e -> { rosterData.clear(); top3Box.getChildren().clear(); oddsRows.clear(); });

        HBox templateBar = new HBox(10,
                new Label("Template:"), templateSeasonBox, templateCodeInput, importBtn,
                new Separator(Orientation.VERTICAL), top16Btn, top24Btn, clearBtn);
        templateBar.setAlignment(Pos.CENTER_LEFT);

        addTeamInput.setPromptText("Add team #(s) e.g. 7289, 12649, 16461");
        addTeamInput.setPrefWidth(250);
        addTeamInput.setOnAction(e -> addTeamsFromInput());

        Button addBtn = new Button("Add Team(s)");
        addBtn.setOnAction(e -> addTeamsFromInput());

        Button simBtn = new Button("Simulate Tournament (1,000 Runs)");
        simBtn.setStyle("-fx-font-weight: bold;");
        simBtn.setOnAction(e -> runCustomSimulation());

        statusLbl.setStyle("-fx-text-fill: #7CC8FF; -fx-font-size: 12px;");
        HBox actionBar = new HBox(10, addTeamInput, addBtn, simBtn, statusLbl);
        actionBar.setAlignment(Pos.CENTER_LEFT);

        SplitPane split = new SplitPane(buildRosterPanel(), buildResultsPanel(), buildCustomAwardPredictionsTable());
        split.setDividerPositions(0.36);
        VBox.setVgrow(split, Priority.ALWAYS);

        getChildren().addAll(templateBar, actionBar, split);
    }
    private VBox buildRosterPanel() {
        Label lbl = new Label("Tournament Roster (Double-click row to remove)");
        lbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #E2E8F0;");

        TableView<TeamStat> table = new TableView<>(rosterData);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<TeamStat, Number> cNum = new TableColumn<>("#");
        cNum.setCellValueFactory(d -> d.getValue().numberProperty());
        cNum.setMaxWidth(75);

        TableColumn<TeamStat, String> cName = new TableColumn<>("Team");
        cName.setCellValueFactory(d -> d.getValue().nameProperty());

        TableColumn<TeamStat, Number> cEaoc = new TableColumn<>("eAOC");
        cEaoc.setCellValueFactory(d -> d.getValue().calculatedRatingProperty());
        cEaoc.setMaxWidth(75);

        TableColumn<TeamStat, Number> cEanc = new TableColumn<>("eANC");
        cEanc.setCellValueFactory(d -> d.getValue().ccwmProperty());
        cEanc.setMaxWidth(75);

        table.getColumns().addAll(cNum, cName, cEaoc, cEanc);
        table.setRowFactory(tv -> {
            TableRow<TeamStat> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    rosterData.remove(row.getItem());
                    statusLbl.setText("Roster: " + rosterData.size() + " teams");
                }
            });
            return row;
        });

        VBox.setVgrow(table, Priority.ALWAYS);
        VBox box = new VBox(8, lbl, table);
        box.setPadding(new Insets(8));
        return box;
    }

    private VBox buildResultsPanel() {
        Label topTitle = new Label("Top 3 Most Likely Event Outcomes");
        topTitle.setStyle("-fx-font-weight: bold; -fx-text-fill: #7CC8FF; -fx-font-size: 14px;");

        TableView<EventSimulator.TeamOddsRow> table = new TableView<>(oddsRows);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<EventSimulator.TeamOddsRow, Number> cNum = new TableColumn<>("Team #");
        cNum.setCellValueFactory(d -> new SimpleIntegerProperty(d.getValue().number));
        cNum.setMaxWidth(90);

        TableColumn<EventSimulator.TeamOddsRow, String> cName = new TableColumn<>("Team Name");
        cName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().name));

        TableColumn<EventSimulator.TeamOddsRow, Number> cSeed = new TableColumn<>("Avg Seed");
        cSeed.setCellValueFactory(d -> new SimpleDoubleProperty(d.getValue().avgSeed));
        cSeed.setMaxWidth(90);

        TableColumn<EventSimulator.TeamOddsRow, String> cFinals = new TableColumn<>("Finals %");
        cFinals.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().finalsPct + "%"));
        cFinals.setMaxWidth(95);

        TableColumn<EventSimulator.TeamOddsRow, String> cWin = new TableColumn<>("Champion %");
        cWin.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().winPct + "%"));
        cWin.setMaxWidth(105);

        table.getColumns().addAll(cNum, cName, cSeed, cFinals, cWin);
        VBox.setVgrow(table, Priority.ALWAYS);

        VBox box = new VBox(10, topTitle, top3Box, table);
        box.setPadding(new Insets(8));
        return box;
    }

    private void loadTopPreset(int count) {
        rosterData.clear();
        globalCache.stream()
                .filter(t -> t.rawMetricProperty().get() >= 1)
                .limit(count)
                .forEach(rosterData::add);
        statusLbl.setText("Loaded top " + rosterData.size() + " cached teams.");
    }

    private void addTeamsFromInput() {
        String raw = addTeamInput.getText();
        if (raw == null || raw.isBlank()) return;
        int added = 0;
        for (String tok : raw.split("[,\\s]+")) {
            try {
                int num = Integer.parseInt(tok.trim());
                if (rosterData.stream().noneMatch(t -> t.numberProperty().get() == num)) {
                    TeamStat found = globalCache.stream().filter(t -> t.numberProperty().get() == num).findFirst().orElse(null);
                    if (found != null) {
                        rosterData.add(found);
                        added++;
                    }
                }
            } catch (NumberFormatException ignored) {}
        }
        addTeamInput.clear();
        statusLbl.setText("Added " + added + " team(s). Total roster: " + rosterData.size());
    }

    private void importEventTemplate() {
        int season = templateSeasonBox.getValue();
        String code = templateCodeInput.getText().trim().toUpperCase();
        if (code.isEmpty()) return;

        statusLbl.setText("Importing roster from " + code + "...");
        String query = String.format("{\"query\":\"query { eventByCode(season: %d, code: \\\"%s\\\") { teams { teamNumber team { name } } } }\"}", season, code);
        String gqlUrl = "https://" + String.join(".", "api", "ftcscout", "org") + "/graphql";

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(gqlUrl))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(query)).build();

        httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenAccept(res -> {
            try {
                JsonObject root = JsonParser.parseString(res.body()).getAsJsonObject();
                JsonElement evEl = root.getAsJsonObject("data").get("eventByCode");
                if (evEl == null || evEl.isJsonNull()) {
                    Platform.runLater(() -> statusLbl.setText("Event " + code + " not found."));
                    return;
                }
                List<TeamStat> imported = new ArrayList<>();
                for (JsonElement tEl : evEl.getAsJsonObject().getAsJsonArray("teams")) {
                    JsonObject tObj = tEl.getAsJsonObject();
                    int num = tObj.get("teamNumber").getAsInt();
                    TeamStat cached = globalCache.stream().filter(t -> t.numberProperty().get() == num).findFirst().orElse(null);
                    if (cached != null) {
                        imported.add(cached);
                    } else {
                        String name = tObj.has("team") && !tObj.get("team").isJsonNull() ? tObj.getAsJsonObject("team").get("name").getAsString() : "Team " + num;
                        imported.add(new TeamStat(0, num, name, "", "", 0, 50.0, 50.0, 0.0, 2.0, 15.0, 5.0));
                    }
                }
                Platform.runLater(() -> {
                    rosterData.setAll(imported);
                    statusLbl.setText("Imported " + imported.size() + " teams from " + code + " (swap teams or click Simulate).");
                });
            } catch (Exception ex) {
                Platform.runLater(() -> statusLbl.setText("Template import failed."));
            }
        });
    }

    private void runCustomSimulation() {
        if (rosterData.size() < 4) {
            statusLbl.setText("Add at least 4 teams to simulate a tournament.");
            return;
        }

        List<CoreRatingSolver.RawTeamResult> rawList = new ArrayList<>();
        List<Integer> teamNums = new ArrayList<>();
        double sumEaoc = 0.0;

        for (TeamStat s : rosterData) {
            int num = s.numberProperty().get();
            teamNums.add(num);
            rawList.add(new CoreRatingSolver.RawTeamResult(
                    s.rankProperty().get(), num, s.nameProperty().get(),
                    s.countryProperty().get(), s.regionProperty().get(),
                    (int) s.rawMetricProperty().get(),
                    s.calculatedRatingProperty().get(), s.dprProperty().get(), s.ccwmProperty().get(),
                    s.efoulProperty().get(), s.sigmaProperty().get(), s.breakdownRateProperty().get()
            ));
            sumEaoc += s.calculatedRatingProperty().get();
        }

        double avgAlliance = (sumEaoc / Math.max(1, rawList.size())) * 2.0;
        List<EventSimulator.ScheduledMatch> sched = EventSimulator.generateRandomQualSchedule(teamNums, 6);
        EventSimulator.SimulationReport report = EventSimulator.simulateEvent(rawList, sched, avgAlliance, 1000);
        fetchCustomPriorAwardsAndPredict(templateSeasonBox.getValue(), rawList, teamNums);
        top3Box.getChildren().clear();
        for (EventSimulator.OutcomeSummary out : report.top3Outcomes) {
            Label badge = new Label("#" + out.rank + "  (" + out.probability + "%)");
            badge.setStyle("-fx-font-weight: bold; -fx-text-fill: #38BDF8; -fx-min-width: 90;");
            Label desc = new Label("Champion: " + out.championAlliance + "   •   Finalist: " + out.finalistAlliance);
            desc.setStyle("-fx-text-fill: #F1F5F9; -fx-font-weight: bold;");

            HBox card = new HBox(12, badge, desc);
            card.setPadding(new Insets(10, 14, 10, 14));
            card.setStyle("-fx-background-color: #122236; -fx-border-color: #1E3A5F; -fx-border-radius: 8; -fx-background-radius: 8;");
            top3Box.getChildren().add(card);
        }

        oddsRows.setAll(report.teamOdds);
        statusLbl.setText("Simulated 1,000 runs across " + rosterData.size() + " teams.");
    }
    private final ObservableList<AwardPredictor.AwardContender> customAwardRows = FXCollections.observableArrayList();

private TableView<AwardPredictor.AwardContender> buildCustomAwardPredictionsTable() {
    TableView<AwardPredictor.AwardContender> table = new TableView<>(customAwardRows);
    table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    table.setPrefHeight(235);

    TableColumn<AwardPredictor.AwardContender, String> cAward = new TableColumn<>("Judged Award");
    cAward.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().awardName));
    cAward.setMaxWidth(175);

    TableColumn<AwardPredictor.AwardContender, String> cFav = new TableColumn<>("Projected Winner");
    cFav.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().top1Team + " — " + d.getValue().top1Name));

    TableColumn<AwardPredictor.AwardContender, String> cProb = new TableColumn<>("Win %");
    cProb.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().top1Prob + "%"));
    cProb.setMaxWidth(85);

    TableColumn<AwardPredictor.AwardContender, String> cRunners = new TableColumn<>("Top Contenders (#2 & #3)");
    cRunners.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().runnerUpSummary));

    table.getColumns().addAll(cAward, cFav, cProb, cRunners);
    return table;
}
private void fetchCustomPriorAwardsAndPredict(
        int season,
        List<CoreRatingSolver.RawTeamResult> customRatings,
        List<Integer> teamNums) {
    int prevSeason = season - 1;
    StringBuilder sb = new StringBuilder("{\"query\":\"query { ");
    for (int i = 0; i < teamNums.size(); i++) {
        int num = teamNums.get(i);
        sb.append(String.format(
            "t%d: teamByNumber(number: %d) { cur: awards(season: %d) { type placement } prev: awards(season: %d) { type placement } } ",
            i, num, season, prevSeason));
    }
    sb.append("}\"}");

    String gqlUrl = "https://" + String.join(".", "api", "ftcscout", "org") + "/graphql";
    java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
            .uri(java.net.URI.create(gqlUrl))
            .header("Content-Type", "application/json")
            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(sb.toString())).build();

    java.net.http.HttpClient.newHttpClient()
            .sendAsync(req, java.net.http.HttpResponse.BodyHandlers.ofString())
            .thenAccept(res -> {
                List<AwardPredictor.PriorAward> priors = new ArrayList<>();
                try {
                    JsonObject data = com.google.gson.JsonParser.parseString(res.body())
                            .getAsJsonObject().getAsJsonObject("data");
                    for (int i = 0; i < teamNums.size(); i++) {
                        int num = teamNums.get(i);
                        JsonElement tEl = data.get("t" + i);
                        if (tEl == null || tEl.isJsonNull()) continue;
                        JsonObject tObj = tEl.getAsJsonObject();
                        collectCustomPriors(tObj, "cur", num, true, priors);
                        collectCustomPriors(tObj, "prev", num, false, priors);
                    }
                } catch (Exception ignored) {}

                List<AwardPredictor.AwardContender> predicted =
                        AwardPredictor.predictEventAwards(customRatings, priors);
                javafx.application.Platform.runLater(() -> customAwardRows.setAll(predicted));
            });
}

private void collectCustomPriors(
        JsonObject tObj, String key, int teamNum, boolean isCur, List<AwardPredictor.PriorAward> out) {
    if (!tObj.has(key) || tObj.get(key).isJsonNull()) return;
    for (JsonElement el : tObj.getAsJsonArray(key)) {
        JsonObject a = el.getAsJsonObject();
        String type = a.has("type") && !a.get("type").isJsonNull() ? a.get("type").getAsString() : "";
        int place = a.has("placement") && !a.get("placement").isJsonNull() ? a.get("placement").getAsInt() : 1;
        out.add(new AwardPredictor.PriorAward(teamNum, type, place, isCur));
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
