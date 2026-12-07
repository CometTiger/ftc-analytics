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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class App extends Application {

    private final ObservableList<TeamStat> masterData = FXCollections.observableArrayList();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final Label statusLabel = new Label("Ready");
    private Timeline livePoller;

    @Override
    public void start(Stage stage) {
        // Apply AtlantaFX Dark Theme
        Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());

        // 1. Top Header & Live Toggle
        Label titleLabel = new Label("Stats Dashboard");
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

        // 2. Search & Filter Controls
        TextField searchField = new TextField();
        searchField.setPromptText("Search team number or name...");
        searchField.setPrefWidth(280);

        FilteredList<TeamStat> filteredData = new FilteredList<>(masterData, p -> true);
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            String query = newVal == null ? "" : newVal.toLowerCase().trim();
            filteredData.setPredicate(team ->
                query.isEmpty() ||
                String.valueOf(team.numberProperty().get()).contains(query) ||
                team.nameProperty().get().toLowerCase().contains(query)
            );
        });

        HBox filterBar = new HBox(10, searchField);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        // 3. Leaderboard TableView
        TableView<TeamStat> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<TeamStat, Number> rankCol = new TableColumn<>("Rank");
        rankCol.setCellValueFactory(data -> data.getValue().rankProperty());
        rankCol.setMaxWidth(80);

        TableColumn<TeamStat, Number> numberCol = new TableColumn<>("Team #");
        numberCol.setCellValueFactory(data -> data.getValue().numberProperty());
        numberCol.setMaxWidth(110);

        TableColumn<TeamStat, String> nameCol = new TableColumn<>("Team Name");
        nameCol.setCellValueFactory(data -> data.getValue().nameProperty());

        TableColumn<TeamStat, Number> rawCol = new TableColumn<>("Raw Metric");
        rawCol.setCellValueFactory(data -> data.getValue().rawMetricProperty());

        TableColumn<TeamStat, Number> calcCol = new TableColumn<>("Calculated Rating");
        calcCol.setCellValueFactory(data -> data.getValue().calculatedRatingProperty());
        calcCol.setSortType(TableColumn.SortType.DESCENDING);

        table.getColumns().addAll(rankCol, numberCol, nameCol, rawCol, calcCol);

        SortedList<TeamStat> sortedData = new SortedList<>(filteredData);
        sortedData.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sortedData);
        table.getSortOrder().add(calcCol);

        // 4. Main Layout Container
        VBox root = new VBox(14, headerBar, filterBar, table);
        root.setPadding(new Insets(18));
        VBox.setVgrow(table, Priority.ALWAYS);

        // 5. Setup Live Background Polling (every 15 seconds)
        livePoller = new Timeline(new KeyFrame(Duration.seconds(15), e -> fetchAndCalculateData()));
        livePoller.setCycleCount(Timeline.INDEFINITE);
        livePoller.play();

        // Trigger initial fetch
        fetchAndCalculateData();

        Scene scene = new Scene(root, 920, 620);
        stage.setTitle("Analytics Dashboard");
        stage.setScene(scene);
        stage.show();
    }

    private void fetchAndCalculateData() {
        Platform.runLater(() -> statusLabel.setText("Fetching live data..."));

        // Replace this URL with your actual API endpoint
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://typicode.com"))
                .GET()
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::body)
                .thenApply(this::parseAndCompute)
                .thenAccept(results -> Platform.runLater(() -> {
                    masterData.setAll(results);
                    String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                    statusLabel.setText("Updated " + time);
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> statusLabel.setText("Error: " + ex.getMessage()));
                    return null;
                });
    }

    private List<TeamStat> parseAndCompute(String jsonBody) {
        List<TeamStat> computed = new ArrayList<>();
        JsonArray array = JsonParser.parseString(jsonBody).getAsJsonArray();

        int index = 1;
        for (JsonElement el : array) {
            JsonObject obj = el.getAsJsonObject();
            int teamNum = 10000 + obj.get("id").getAsInt() * 142;
            String name = obj.get("name").getAsString();

            // Simulated raw metric + live jitter so you can see auto-refresh working
            double rawScore = 50.0 + (obj.get("id").getAsDouble() * 12.5) + (Math.random() * 10.0);
            // Example calculation (e.g., weighted rating)
            double calculatedRating = Math.round((rawScore * 1.35) * 100.0) / 100.0;

            computed.add(new TeamStat(index++, teamNum, name, Math.round(rawScore * 10.0) / 10.0, calculatedRating));
        }

        // Sort descending by calculated rating and assign ranks
        computed.sort((a, b) -> Double.compare(b.calculatedRatingProperty().get(), a.calculatedRatingProperty().get()));
        for (int i = 0; i < computed.size(); i++) {
            computed.get(i).rankProperty().set(i + 1);
        }
        return computed;
    }

    public static class TeamStat {
        private final IntegerProperty rank;
        private final IntegerProperty number;
        private final StringProperty name;
        private final DoubleProperty rawMetric;
        private final DoubleProperty calculatedRating;

        public TeamStat(int rank, int number, String name, double rawMetric, double calculatedRating) {
            this.rank = new SimpleIntegerProperty(rank);
            this.number = new SimpleIntegerProperty(number);
            this.name = new SimpleStringProperty(name);
            this.rawMetric = new SimpleDoubleProperty(rawMetric);
            this.calculatedRating = new SimpleDoubleProperty(calculatedRating);
        }

        public IntegerProperty rankProperty() { return rank; }
        public IntegerProperty numberProperty() { return number; }
        public StringProperty nameProperty() { return name; }
        public DoubleProperty rawMetricProperty() { return rawMetric; }
        public DoubleProperty calculatedRatingProperty() { return calculatedRating; }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
