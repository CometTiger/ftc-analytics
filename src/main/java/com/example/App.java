package com.example;

import atlantafx.base.theme.PrimerDark;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.apache.commons.math3.linear.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

import java.nio.file.Path;
import java.nio.file.Paths;


public class App extends Application {

    private final ObservableList<TeamStat> masterData = FXCollections.observableArrayList();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final Label statusLabel = new Label("Ready");
    private Timeline livePoller;

    private static final String CURRENT_VERSION = "v1.0.0";
    private static final String GITHUB_REPO = "YOUR_USERNAME/YOUR_PUBLIC_REPO";


    private ComboBox<Integer> seasonBox;
    private ComboBox<String> modeBox;
    private TextField lookupField;
    private TableColumn<TeamStat, String> nameCol;
    private TableColumn<TeamStat, Number> rawCol;

    @Override
    public void start(Stage stage) {
        Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());

        // 1. Top Header & Live Toggle
        Label titleLabel = new Label("FTC Analytics");
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");

        ToggleButton liveToggle = new ToggleButton("● Live Auto-Refresh (15s)");
        liveToggle.setSelected(true);
        liveToggle.setOnAction(e -> {
            if (liveToggle.isSelected()) {
                livePoller.play();
                fetchAndCalculateData();
            } else {
                livePoller.stop();
                statusLabel.setText("Live refresh paused");
            }
        });

        Button refreshNowBtn = new Button("Refresh Now");
        refreshNowBtn.setOnAction(e -> fetchAndCalculateData());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox headerBar = new HBox(12, titleLabel, spacer, statusLabel, liveToggle, refreshNowBtn);
        headerBar.setAlignment(Pos.CENTER_LEFT);

        // 2. Season Dropdown, Event/Team Lookup & Table Filter Bar
        seasonBox = new ComboBox<>(FXCollections.observableArrayList(2026, 2025, 2024, 2023));
        seasonBox.setValue(2026);
        seasonBox.setOnAction(e -> fetchAndCalculateData());

        modeBox = new ComboBox<>(FXCollections.observableArrayList("Event Code", "Team #"));
        modeBox.setValue("Event Code");
        modeBox.setOnAction(e -> {
            if ("Event Code".equals(modeBox.getValue())) {
                lookupField.setPromptText("e.g. USMNMGQ1");
                lookupField.setText("USMNMGQ1");
                nameCol.setText("Team Name");
                rawCol.setText("Matches");
            } else {
                lookupField.setPromptText("e.g. 7289");
                lookupField.setText("7289");
                nameCol.setText("Event Name");
                rawCol.setText("Event Rank");
            }
            fetchAndCalculateData();
        });

        lookupField = new TextField("USMNMGQ1");
        lookupField.setPrefWidth(150);
        lookupField.setOnAction(e -> fetchAndCalculateData());

        Button loadBtn = new Button("Load");
        loadBtn.setOnAction(e -> fetchAndCalculateData());

        Separator sep = new Separator(javafx.geometry.Orientation.VERTICAL);

        TextField filterField = new TextField();
        filterField.setPromptText("Filter displayed rows...");
        filterField.setPrefWidth(220);

        FilteredList<TeamStat> filteredData = new FilteredList<>(masterData, p -> true);
        filterField.textProperty().addListener((obs, oldVal, newVal) -> {
            String query = newVal == null ? "" : newVal.toLowerCase().trim();
            filteredData.setPredicate(team ->
                query.isEmpty() ||
                String.valueOf(team.numberProperty().get()).contains(query) ||
                team.nameProperty().get().toLowerCase().contains(query)
            );
        });

        HBox filterBar = new HBox(10, seasonBox, modeBox, lookupField, loadBtn, sep, filterField);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        // 3. Leaderboard TableView
        TableView<TeamStat> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<TeamStat, Number> rankCol = new TableColumn<>("Rank");
        rankCol.setCellValueFactory(data -> data.getValue().rankProperty());
        rankCol.setMaxWidth(70);

        TableColumn<TeamStat, Number> numberCol = new TableColumn<>("Team #");
        numberCol.setCellValueFactory(data -> data.getValue().numberProperty());
        numberCol.setMaxWidth(95);

        nameCol = new TableColumn<>("Team Name");
        nameCol.setCellValueFactory(data -> data.getValue().nameProperty());

        rawCol = new TableColumn<>("Matches");
        rawCol.setCellValueFactory(data -> data.getValue().rawMetricProperty());
        rawCol.setMaxWidth(95);

        TableColumn<TeamStat, Number> calcCol = new TableColumn<>("npOPR");
        calcCol.setCellValueFactory(data -> data.getValue().calculatedRatingProperty());
        calcCol.setSortType(TableColumn.SortType.DESCENDING);
        calcCol.setMaxWidth(100);

        TableColumn<TeamStat, Number> dprCol = new TableColumn<>("DPR");
        dprCol.setCellValueFactory(data -> data.getValue().dprProperty());
        dprCol.setMaxWidth(100);

        TableColumn<TeamStat, Number> ccwmCol = new TableColumn<>("CCWM");
        ccwmCol.setCellValueFactory(data -> data.getValue().ccwmProperty());
        ccwmCol.setMaxWidth(100);

        table.getColumns().addAll(rankCol, numberCol, nameCol, rawCol, calcCol, dprCol, ccwmCol);

        SortedList<TeamStat> sortedData = new SortedList<>(filteredData);
        sortedData.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sortedData);
        table.getSortOrder().add(calcCol);

        // 4. Main Layout Container
        VBox root = new VBox(14, headerBar, filterBar, table);
        root.setPadding(new Insets(18));
        VBox.setVgrow(table, Priority.ALWAYS);

        // 5. Setup Live Background Polling
        livePoller = new Timeline(new KeyFrame(Duration.seconds(15), e -> fetchAndCalculateData()));
        livePoller.setCycleCount(Timeline.INDEFINITE);
        livePoller.play();

        fetchAndCalculateData();

        Scene scene = new Scene(root, 1020, 640);
        stage.setTitle("FTC Custom Analytics Dashboard");
        stage.setScene(scene);
        stage.show();
        
        // Check GitHub Releases in the background right after the window opens
        checkForGitHubUpdates();
    }


    private void fetchAndCalculateData() {
        int season = seasonBox.getValue();
        String mode = modeBox.getValue();
        String input = lookupField.getText() == null ? "" : lookupField.getText().trim().toUpperCase();

        if (input.isEmpty()) {
            statusLabel.setText("Enter an event code or team #");
            return;
        }

        Platform.runLater(() -> statusLabel.setText("Fetching " + season + " " + input + "..."));

        String graphqlQuery;
        if ("Event Code".equals(mode)) {
            graphqlQuery = String.format(
                "{\"query\":\"query { eventByCode(season: %d, code: \\\"%s\\\") { teams { teamNumber team { name } } matches { hasBeenPlayed tournamentLevel scores { ... on MatchScores%d { red { totalPointsNp } blue { totalPointsNp } } } teams { alliance station teamNumber } } } }\"}",
                season, input, season
            );
        } else {
            int teamNum;
            try {
                teamNum = Integer.parseInt(input);
            } catch (NumberFormatException ex) {
                Platform.runLater(() -> statusLabel.setText("Team # must be digits only"));
                return;
            }
            graphqlQuery = String.format(
                "{\"query\":\"query { teamByNumber(number: %d) { events(season: %d) { eventCode event { name } stats { ... on TeamEventStats%d { rank opr { totalPointsNp } dpr { totalPointsNp } } } } } }\"}",
                teamNum, season, season
            );
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.ftcscout.org/graphql"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(graphqlQuery))
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        throw new RuntimeException("HTTP " + response.statusCode());
                    }
                    return response.body();
                })
                .thenApply(body -> parseAndCompute(body, mode, input))
                .thenAccept(results -> Platform.runLater(() -> {
                    masterData.setAll(results);
                    String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                    statusLabel.setText("Updated " + time + " (" + results.size() + " rows)");
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> statusLabel.setText("Error: " + ex.getMessage()));
                    return null;
                });
    }

    private List<TeamStat> parseAndCompute(String jsonBody, String mode, String input) {
        JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
        JsonObject data = root.getAsJsonObject("data");

        if ("Event Code".equals(mode)) {
            if (data.get("eventByCode").isJsonNull()) return new ArrayList<>();
            JsonObject eventObj = data.getAsJsonObject("eventByCode");
            return calculateCustomRatings(eventObj);
        } else {
            List<TeamStat> history = new ArrayList<>();
            if (data.get("teamByNumber").isJsonNull()) return history;
            int teamNum = Integer.parseInt(input);
            JsonArray events = data.getAsJsonObject("teamByNumber").getAsJsonArray("events");

            for (JsonElement el : events) {
                JsonObject entry = el.getAsJsonObject();
                String eventLabel = entry.get("eventCode").getAsString();
                if (entry.has("event") && !entry.get("event").isJsonNull()) {
                    JsonObject evObj = entry.getAsJsonObject("event");
                    if (evObj.has("name") && !evObj.get("name").isJsonNull()) {
                        eventLabel = evObj.get("name").getAsString() + " (" + eventLabel + ")";
                    }
                }
                int rank = 0;
                double npOpr = 0.0;
                double npDpr = 0.0;
                if (entry.has("stats") && !entry.get("stats").isJsonNull()) {
                    JsonObject stats = entry.getAsJsonObject("stats");
                    rank = stats.has("rank") && !stats.get("rank").isJsonNull() ? stats.get("rank").getAsInt() : 0;
                    if (stats.has("opr") && !stats.get("opr").isJsonNull()) {
                        npOpr = Math.round(stats.getAsJsonObject("opr").get("totalPointsNp").getAsDouble() * 10.0) / 10.0;
                    }
                    if (stats.has("dpr") && !stats.get("dpr").isJsonNull()) {
                        npDpr = Math.round(stats.getAsJsonObject("dpr").get("totalPointsNp").getAsDouble() * 10.0) / 10.0;
                    }
                }
                double ccwm = Math.round((npOpr - npDpr) * 10.0) / 10.0;
                history.add(new TeamStat(rank, teamNum, eventLabel, rank, npOpr, npDpr, ccwm));
            }
            return history;
        }
    }

    /**
     * INDEPENDENT OPR, DPR & CCWM SOLVER
     * Customize your rating formulas right here!
     */
        private List<TeamStat> calculateCustomRatings(JsonObject eventObj) {
        Map<Integer, String> teamNames = new LinkedHashMap<>();
        JsonArray teamsArr = eventObj.getAsJsonArray("teams");
        for (JsonElement el : teamsArr) {
            JsonObject t = el.getAsJsonObject();
            int num = t.get("teamNumber").getAsInt();
            String name = "Team " + num;
            if (t.has("team") && !t.get("team").isJsonNull() && t.getAsJsonObject("team").has("name")) {
                name = t.getAsJsonObject("team").get("name").getAsString();
            }
            teamNames.put(num, name);
        }

        List<Integer> teamList = new ArrayList<>(teamNames.keySet());
        int nTeams = teamList.size();
        Map<Integer, Integer> teamIndex = new HashMap<>();
        int[] matchCounts = new int[nTeams];
        for (int i = 0; i < nTeams; i++) {
            teamIndex.put(teamList.get(i), i);
        }

        List<double[]> rows = new ArrayList<>();
        List<int[]> oppIndicesList = new ArrayList<>();
        List<Double> rawOwnScores = new ArrayList<>();
        List<Double> rawOppScores = new ArrayList<>();

        JsonArray matchesArr = eventObj.getAsJsonArray("matches");
        for (JsonElement el : matchesArr) {
            JsonObject m = el.getAsJsonObject();
            if (!m.get("hasBeenPlayed").getAsBoolean()) continue;
            if (!"Quals".equalsIgnoreCase(m.get("tournamentLevel").getAsString())) continue;
            if (!m.has("scores") || m.get("scores").isJsonNull()) continue;

            JsonObject scores = m.getAsJsonObject("scores");
            double redNp = scores.getAsJsonObject("red").get("totalPointsNp").getAsDouble();
            double blueNp = scores.getAsJsonObject("blue").get("totalPointsNp").getAsDouble();

            double[] redRow = new double[nTeams];
            double[] blueRow = new double[nTeams];
            List<Integer> redIdx = new ArrayList<>();
            List<Integer> blueIdx = new ArrayList<>();

            JsonArray matchTeams = m.getAsJsonArray("teams");
            for (JsonElement mtEl : matchTeams) {
                JsonObject mt = mtEl.getAsJsonObject();
                if (mt.get("station").getAsString().contains("Surrogate")) continue;

                Integer idx = teamIndex.get(mt.get("teamNumber").getAsInt());
                if (idx == null) continue;

                if ("Red".equalsIgnoreCase(mt.get("alliance").getAsString())) {
                    redRow[idx] = 1.0;
                    redIdx.add(idx);
                    matchCounts[idx]++;
                } else {
                    blueRow[idx] = 1.0;
                    blueIdx.add(idx);
                    matchCounts[idx]++;
                }
            }

            // Red alliance entry (opponents = blueIdx)
            rows.add(redRow);
            oppIndicesList.add(blueIdx.stream().mapToInt(Integer::intValue).toArray());
            rawOwnScores.add(redNp);
            rawOppScores.add(blueNp);

            // Blue alliance entry (opponents = redIdx)
            rows.add(blueRow);
            oppIndicesList.add(redIdx.stream().mapToInt(Integer::intValue).toArray());
            rawOwnScores.add(blueNp);
            rawOppScores.add(redNp);
        }

        List<TeamStat> results = new ArrayList<>();
        if (rows.isEmpty() || nTeams == 0) {
            for (int num : teamList) {
                results.add(new TeamStat(0, num, teamNames.get(num), 0, 0.0, 0.0, 0.0));
            }
            return results;
        }

        // Event average alliance score
        double eventAvg = rawOwnScores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);

        // Precompute (M^T * M + lambda * I) once since participation matrix M is fixed
        RealMatrix M = new Array2DRowRealMatrix(rows.toArray(new double[0][]));
        RealMatrix Mt = M.transpose();
        RealMatrix MtM = Mt.multiply(M);
        double lambda = 0.05;
        for (int i = 0; i < nTeams; i++) {
            MtM.addToEntry(i, i, lambda);
        }
        DecompositionSolver solver = new LUDecomposition(MtM).getSolver();

        // Pass 1: Baseline OPR and DPR
        RealVector oprVec = solver.solve(Mt.operate(new ArrayRealVector(rawOwnScores.stream().mapToDouble(Double::doubleValue).toArray())));
        RealVector dprVec = solver.solve(Mt.operate(new ArrayRealVector(rawOppScores.stream().mapToDouble(Double::doubleValue).toArray())));

        // Iterative Opponent Adjustment (5 passes to converge)
        int nRows = rows.size();
        for (int iter = 0; iter < 5; iter++) {
            double[] adjOwn = new double[nRows];
            double[] adjOpp = new double[nRows];

            for (int r = 0; r < nRows; r++) {
                double oppExpectedDpr = 0.0;
                double oppExpectedOpr = 0.0;
                for (int oppIdx : oppIndicesList.get(r)) {
                    oppExpectedDpr += dprVec.getEntry(oppIdx);
                    oppExpectedOpr += oprVec.getEntry(oppIdx);
                }

                // Adjust score by how much tougher/easier the opposing alliance is than event average
                double oppCcwmFactor = 0.05 * (oppExpectedOpr - oppExpectedDpr);
                adjOwn[r] = rawOwnScores.get(r) + (eventAvg - oppExpectedDpr) + oppCcwmFactor;
                adjOpp[r] = rawOppScores.get(r) + (eventAvg - oppExpectedOpr) - oppCcwmFactor;
            }

            oprVec = solver.solve(Mt.operate(new ArrayRealVector(adjOwn)));
            dprVec = solver.solve(Mt.operate(new ArrayRealVector(adjOpp)));
        }

        for (int i = 0; i < nTeams; i++) {
            int num = teamList.get(i);
            double opr = Math.round(oprVec.getEntry(i) * 10.0) / 10.0;
            double dpr = Math.round(dprVec.getEntry(i) * 10.0) / 10.0;
            double ccwm = Math.round((opr - dpr) * 10.0) / 10.0;
            results.add(new TeamStat(0, num, teamNames.get(num), matchCounts[i], opr, dpr, ccwm));
        }

        // Sort descending by Opponent-Adjusted OPR
        results.sort((a, b) -> Double.compare(b.calculatedRatingProperty().get(), a.calculatedRatingProperty().get()));
        for (int i = 0; i < results.size(); i++) {
            results.get(i).rankProperty().set(i + 1);
        }
        return results;
    }


    public static class TeamStat {
        private final IntegerProperty rank;
        private final IntegerProperty number;
        private final StringProperty name;
        private final DoubleProperty rawMetric;
        private final DoubleProperty calculatedRating;
        private final DoubleProperty dpr;
        private final DoubleProperty ccwm;

        public TeamStat(int rank, int number, String name, double rawMetric, double calculatedRating, double dpr, double ccwm) {
            this.rank = new SimpleIntegerProperty(rank);
            this.number = new SimpleIntegerProperty(number);
            this.name = new SimpleStringProperty(name);
            this.rawMetric = new SimpleDoubleProperty(rawMetric);
            this.calculatedRating = new SimpleDoubleProperty(calculatedRating);
            this.dpr = new SimpleDoubleProperty(dpr);
            this.ccwm = new SimpleDoubleProperty(ccwm);
        }

        public IntegerProperty rankProperty() { return rank; }
        public IntegerProperty numberProperty() { return number; }
        public StringProperty nameProperty() { return name; }
        public DoubleProperty rawMetricProperty() { return rawMetric; }
        public DoubleProperty calculatedRatingProperty() { return calculatedRating; }
        public DoubleProperty dprProperty() { return dpr; }
        public DoubleProperty ccwmProperty() { return ccwm; }
    }

    public static void main(String[] args) {
        System.setProperty("java.net.preferIPv4Stack", "true");
        launch(args);
    }
        private void checkForGitHubUpdates() {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://github.com" + GITHUB_REPO + "/releases/latest"))
                .header("Accept", "application/vnd.github+json")
                .GET()
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::body)
                .thenAccept(body -> {
                    JsonObject release = JsonParser.parseString(body).getAsJsonObject();
                    if (!release.has("tag_name")) return;

                    String latestTag = release.get("tag_name").getAsString();
                    if (!latestTag.equalsIgnoreCase(CURRENT_VERSION)) {
                        JsonArray assets = release.getAsJsonArray("assets");
                        for (JsonElement el : assets) {
                            JsonObject asset = el.getAsJsonObject();
                            if (asset.get("name").getAsString().endsWith(".jar")) {
                                String downloadUrl = asset.get("browser_download_url").getAsString();
                                Platform.runLater(() -> promptAndInstallUpdate(latestTag, downloadUrl));
                                break;
                            }
                        }
                    }
                })
                .exceptionally(ex -> null); // Silently ignore if offline or no releases yet
    }

    private void promptAndInstallUpdate(String newVersion, String downloadUrl) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Update Available");
        alert.setHeaderText("Version " + newVersion + " is available on GitHub!");
        alert.setContentText("Download, install, and restart automatically?");

        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                statusLabel.setText("Downloading " + newVersion + "...");
                try {
                    Path currentJar = Paths.get(
                        App.class.getProtectionDomain().getCodeSource().getLocation().toURI()
                    );

                    HttpClient redirectClient = HttpClient.newBuilder()
                            .followRedirects(HttpClient.Redirect.NORMAL)
                            .build();

                    HttpRequest dlReq = HttpRequest.newBuilder().uri(URI.create(downloadUrl)).build();

                    redirectClient.sendAsync(dlReq, HttpResponse.BodyHandlers.ofFile(currentJar))
                            .thenRun(() -> Platform.runLater(() -> restartMacApp(currentJar)))
                            .exceptionally(ex -> {
                                Platform.runLater(() -> statusLabel.setText("Update failed: " + ex.getMessage()));
                                return null;
                            });
                } catch (Exception e) {
                    statusLabel.setText("Update failed: " + e.getMessage());
                }
            }
        });
    }

    private void restartMacApp(Path jarPath) {
        try {
            Path appBundle = jarPath;
            while (appBundle != null && !appBundle.toString().endsWith(".app")) {
                appBundle = appBundle.getParent();
            }

            if (appBundle != null) {
                new ProcessBuilder("open", "-n", appBundle.toAbsolutePath().toString()).start();
                Platform.exit();
                System.exit(0);
            } else {
                statusLabel.setText("Updated! Restart manually in VS Code.");
            }
        } catch (Exception e) {
            statusLabel.setText("Restart failed: " + e.getMessage());
        }
    }

}
