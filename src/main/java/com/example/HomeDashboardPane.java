package com.example;

import com.example.RatingEngine.TeamStat;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class HomeDashboardPane extends ScrollPane {

    private final Label topGlobalVal = new Label("Loading...");
    private final Label topGlobalSub = new Label("Calculating global eAOC leaders");
    private final Label topEventVal = new Label("—");
    private final Label topEventSub = new Label("Load an event to view leader");
    private final Label riskEventVal = new Label("—");
    private final Label riskEventSub = new Label("Breakdown / volatility watch");
    private final FlowPane recentChipsPane = new FlowPane(8, 8);

    public HomeDashboardPane(
            ObservableList<TeamStat> globalData,
            ObservableList<TeamStat> eventData,
            BiConsumer<Integer, String> onOpenEvent,
            BiConsumer<Integer, Integer> onOpenTeam,
            Consumer<String> onNavigate) {

        setFitToWidth(true);
        setStyle("-fx-background-color: transparent; -fx-background: transparent;");

        VBox content = new VBox(20);
        content.setPadding(new Insets(18, 22, 24, 22));

        // 1. Hero Search Banner
        Label heroTitle = new Label("FTC Analytics & Live Scouting Command Center");
        heroTitle.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #F8FAFC;");
        Label heroSub = new Label("Jump straight to an event code, look up a team profile, or launch simulations.");
        heroSub.setStyle("-fx-font-size: 13px; -fx-text-fill: #94A3B8;");

        ComboBox<Integer> seasonBox = new ComboBox<>();
        seasonBox.getItems().addAll(App.getAvailableSeasons());
        seasonBox.setValue(App.getAvailableSeasons().get(0));

        ComboBox<String> quickType = new ComboBox<>();
        quickType.getItems().addAll("Event Code", "Team #");
        quickType.setValue("Event Code");

        TextField quickInput = new TextField();
        quickInput.setPromptText("e.g., USMNMGQ1 or 7289");
        quickInput.setPrefWidth(220);

        Runnable triggerQuickLaunch = () -> {
            String raw = quickInput.getText() == null ? "" : quickInput.getText().trim().toUpperCase(Locale.ROOT);
            if (raw.isEmpty()) return;
            int s = seasonBox.getValue();
            if ("Event Code".equals(quickType.getValue())) {
                addRecentChip(raw, s, true, onOpenEvent, onOpenTeam);
                onOpenEvent.accept(s, raw);
            } else {
                try {
                    int num = Integer.parseInt(raw);
                    addRecentChip("Team " + num, s, false, onOpenEvent, onOpenTeam);
                    onOpenTeam.accept(s, num);
                } catch (NumberFormatException ignored) {}
            }
        };

        quickInput.setOnAction(e -> triggerQuickLaunch.run());
        Button goBtn = new Button("Open");
        goBtn.setStyle("-fx-background-color: #0284C7; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 6 18;");
        goBtn.setOnAction(e -> triggerQuickLaunch.run());

        HBox searchRow = new HBox(10, seasonBox, quickType, quickInput, goBtn);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        Label recentLbl = new Label("Quick Jump:");
        recentLbl.setStyle("-fx-text-fill: #7CC8FF; -fx-font-size: 12px; -fx-font-weight: bold;");
        addRecentChip("USMNMGQ1", App.getAvailableSeasons().get(0), true, onOpenEvent, onOpenTeam);
        addRecentChip("Team 7289", App.getAvailableSeasons().get(0), false, onOpenEvent, onOpenTeam);
        HBox recentBar = new HBox(10, recentLbl, recentChipsPane);
        recentBar.setAlignment(Pos.CENTER_LEFT);

        VBox heroCard = new VBox(12, heroTitle, heroSub, searchRow, recentBar);
        heroCard.setPadding(new Insets(18));
        heroCard.setStyle("-fx-background-color: #122236; -fx-border-color: #24456E; -fx-border-radius: 10; -fx-background-radius: 10;");

        // 2. Live Telemetry KPI Strip
        HBox kpiRow = new HBox(14,
                buildKpiCard("WORLD #1 (eAOC)", "#38BDF8", topGlobalVal, topGlobalSub),
                buildKpiCard("ACTIVE EVENT LEADER", "#34D399", topEventVal, topEventSub),
                buildKpiCard("RELIABILITY / BREAKDOWN WATCH", "#F59E0B", riskEventVal, riskEventSub)
        );

        // 3. Workspace Launch Tiles
        Label navHeader = new Label("Workspaces");
        navHeader.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #E2E8F0;");

        GridPane tilesGrid = new GridPane();
        tilesGrid.setHgap(14);
        tilesGrid.setVgap(14);
        ColumnConstraints col = new ColumnConstraints();
        col.setPercentWidth(33.33);
        tilesGrid.getColumnConstraints().addAll(col, col, col);

        tilesGrid.add(buildActionTile("Global & Regional Rankings",
                "Compare opponent-adjusted eAOC, eADC, and eANC across all regions.",
                "#38BDF8", () -> onNavigate.accept("GLOBAL")), 0, 0);

        tilesGrid.add(buildActionTile("Live Event & Brackets",
                "View qualification schedules, double-elimination brackets, awards, and Monte Carlo odds.",
                "#34D399", () -> onNavigate.accept("EVENT")), 1, 0);

        tilesGrid.add(buildActionTile("Team Profile & History",
                "Inspect individual team season progression, event ranks, and historical awards.",
                "#A78BFA", () -> onNavigate.accept("TEAM")), 2, 0);

        tilesGrid.add(buildActionTile("Head-to-Head Match Predictor",
                "Calculate win probability and expected alliance scores for any 2v2 matchup.",
                "#F472B6", () -> onNavigate.accept("PREDICTOR")), 0, 1);

        tilesGrid.add(buildActionTile("Custom Tournament Simulator",
                "Build custom team rosters and simulate full brackets plus judged awards.",
                "#FBBF24", () -> onNavigate.accept("CUSTOM_SIM")), 1, 1);

        tilesGrid.add(buildActionTile("In-Depth Pit & Match Scouting",
                "Track match-by-match trajectories, breakdown spikes, and pit tags (Coming Next).",
                "#FB7185", () -> onNavigate.accept("EVENT")), 2, 1);

        content.getChildren().addAll(heroCard, kpiRow, navHeader, tilesGrid);
        setContent(content);

        globalData.addListener((ListChangeListener<TeamStat>) c -> refreshMetrics(globalData, eventData));
        eventData.addListener((ListChangeListener<TeamStat>) c -> refreshMetrics(globalData, eventData));
        refreshMetrics(globalData, eventData);
    }
    private void addRecentChip(
            String label, int season, boolean isEvent,
            BiConsumer<Integer, String> onOpenEvent,
            BiConsumer<Integer, Integer> onOpenTeam) {
        for (var node : recentChipsPane.getChildren()) {
            if (node instanceof Button b && b.getText().equals(label)) return;
        }
        Button chip = new Button(label);
        chip.setStyle("-fx-background-color: #1E3A5F; -fx-text-fill: #E0F2FE; -fx-font-size: 11px; -fx-background-radius: 14; -fx-padding: 4 12;");
        chip.setOnAction(e -> {
            if (isEvent) {
                onOpenEvent.accept(season, label);
            } else {
                int num = Integer.parseInt(label.replaceAll("[^0-9]", ""));
                onOpenTeam.accept(season, num);
            }
        });
        recentChipsPane.getChildren().add(chip);
    }

    private VBox buildKpiCard(String header, String accent, Label valLbl, Label subLbl) {
        Label h = new Label(header);
        h.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: " + accent + ";");
        valLbl.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: #F8FAFC;");
        subLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #94A3B8;");

        VBox card = new VBox(6, h, valLbl, subLbl);
        card.setPadding(new Insets(14));
        card.setStyle("-fx-background-color: #122236; -fx-border-color: #1E3A5F; -fx-border-radius: 8; -fx-background-radius: 8;");
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private VBox buildActionTile(String title, String desc, String accent, Runnable onClick) {
        Label t = new Label(title);
        t.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: " + accent + ";");
        Label d = new Label(desc);
        d.setWrapText(true);
        d.setStyle("-fx-font-size: 12px; -fx-text-fill: #CBD5E1;");

        VBox tile = new VBox(8, t, d);
        tile.setPadding(new Insets(16));
        tile.setMinHeight(110);
        tile.setStyle("-fx-background-color: #122236; -fx-border-color: #1E3A5F; -fx-border-radius: 8; -fx-background-radius: 8; -fx-cursor: hand;");
        tile.setOnMouseClicked(e -> onClick.run());
        return tile;
    }

    private void refreshMetrics(List<TeamStat> globalData, List<TeamStat> eventData) {
        if (globalData != null && !globalData.isEmpty()) {
            TeamStat best = globalData.stream()
                    .filter(t -> t.rawMetricProperty().get() >= 3)
                    .max(Comparator.comparingDouble(t -> t.calculatedRatingProperty().get()))
                    .orElse(globalData.get(0));
            topGlobalVal.setText(best.numberProperty().get() + " — " + best.nameProperty().get());
            topGlobalSub.setText(String.format(Locale.US, "eAOC: %.1f  •  Region: %s",
                    best.calculatedRatingProperty().get(), best.regionProperty().get()));
        }

        if (eventData != null && !eventData.isEmpty()) {
            TeamStat evTop = eventData.stream()
                    .max(Comparator.comparingDouble(t -> t.calculatedRatingProperty().get()))
                    .orElse(eventData.get(0));
            topEventVal.setText(evTop.numberProperty().get() + " — " + evTop.nameProperty().get());
            topEventSub.setText(String.format(Locale.US, "Event eAOC: %.1f  •  eANC: %.1f",
                    evTop.calculatedRatingProperty().get(), evTop.ccwmProperty().get()));

            TeamStat riskTeam = eventData.stream()
                    .max(Comparator.comparingDouble(t -> t.breakdownRateProperty().get()))
                    .orElse(eventData.get(0));
            riskEventVal.setText(riskTeam.numberProperty().get() + " — " + riskTeam.nameProperty().get());
            riskEventSub.setText(String.format(Locale.US, "Breakdown Rate: %.0f%%  •  σ: %.1f",
                    riskTeam.breakdownRateProperty().get(), riskTeam.sigmaProperty().get()));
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
