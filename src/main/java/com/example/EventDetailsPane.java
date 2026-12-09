package com.example;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;

import java.util.*;

public class EventDetailsPane extends TabPane {

    private final ObservableList<AwardRow> eventAwards = FXCollections.observableArrayList();
    private final ObservableList<MatchRow> qualMatches = FXCollections.observableArrayList();
    private final Pane connectorLayer = new Pane();
    private final VBox bracketsStack = new VBox(32);
    private final Map<Integer, VBox> cardByMatchNum = new LinkedHashMap<>();
    private Map<Integer, List<MatchRow>> currentSeriesMap = new TreeMap<>();

        public EventDetailsPane(TableView<RatingEngine.TeamStat> ratingsTable) {
        setTabClosingPolicy(TabClosingPolicy.UNAVAILABLE);

        Tab ratingsTab = new Tab("Team Ratings", ratingsTable);
        Tab qualsTab = new Tab("Qualification Matches", buildQualsTable());

        connectorLayer.setMouseTransparent(true);
        connectorLayer.setManaged(false);
        bracketsStack.setPadding(new Insets(20));

        StackPane bracketCanvas = new StackPane(connectorLayer, bracketsStack);
        bracketCanvas.setAlignment(Pos.TOP_LEFT);

        ScrollPane bracketScroll = new ScrollPane(bracketCanvas);
        bracketScroll.setStyle("-fx-background-color: transparent;");
        Tab playoffsTab = new Tab("Playoff Bracket", bracketScroll);

        playoffsTab.setOnSelectionChanged(e -> {
            if (playoffsTab.isSelected() && !currentSeriesMap.isEmpty()) {
                Platform.runLater(() -> drawDynamicConnectors(currentSeriesMap));
            }
        });

        Tab awardsTab = new Tab("Awards", buildAwardsTable());
        getTabs().addAll(ratingsTab, qualsTab, playoffsTab, awardsTab);
    }


    public void updateMatches(JsonArray matchesArr) {
        qualMatches.clear();
        bracketsStack.getChildren().clear();
        connectorLayer.getChildren().clear();
        cardByMatchNum.clear();
        currentSeriesMap.clear();

        List<MatchRow> playoffMatches = new ArrayList<>();
        int qualCounter = 1;
        int playoffCounter = 1;

        for (JsonElement el : matchesArr) {
            if (el == null || el.isJsonNull()) continue;
            JsonObject m = el.getAsJsonObject();

            String level = m.has("tournamentLevel") && !m.get("tournamentLevel").isJsonNull()
                    ? m.get("tournamentLevel").getAsString() : "Quals";
            int series = m.has("series") && !m.get("series").isJsonNull() ? m.get("series").getAsInt() : 0;
            boolean played = m.has("hasBeenPlayed") && !m.get("hasBeenPlayed").isJsonNull() && m.get("hasBeenPlayed").getAsBoolean();

            List<String> redTeams = new ArrayList<>();
            List<String> blueTeams = new ArrayList<>();
            Set<Integer> redNums = new HashSet<>();
            Set<Integer> blueNums = new HashSet<>();

            if (m.has("teams") && !m.get("teams").isJsonNull()) {
                for (JsonElement tEl : m.getAsJsonArray("teams")) {
                    JsonObject t = tEl.getAsJsonObject();
                    int teamNum = t.get("teamNumber").getAsInt();
                    String labelStr = String.valueOf(teamNum);
                    String station = t.has("station") && !t.get("station").isJsonNull() ? t.get("station").getAsString() : "";
                    if (station.contains("NotOnField")) labelStr += " (Bench)";

                    if ("Red".equalsIgnoreCase(t.get("alliance").getAsString())) {
                        redTeams.add(labelStr);
                        redNums.add(teamNum);
                    } else {
                        blueTeams.add(labelStr);
                        blueNums.add(teamNum);
                    }
                }
            }

            int redScore = extractTotalScore(m, "red", "redTotalPoints", "redTotalPointsNp");
            int blueScore = extractTotalScore(m, "blue", "blueTotalPoints", "blueTotalPointsNp");

            if ("Quals".equalsIgnoreCase(level)) {
                String qLabel = extractQualLabel(m, qualCounter++);
                qualMatches.add(new MatchRow(0, qLabel, String.join("  •  ", redTeams), String.join("  •  ", blueTeams), redNums, blueNums, redScore, blueScore, played));
            } else {
                int mNum = series > 0 ? series : playoffCounter++;
                String pLabel = "M" + mNum;
                playoffMatches.add(new MatchRow(mNum, pLabel, String.join(" • ", redTeams), String.join(" • ", blueTeams), redNums, blueNums, redScore, blueScore, played));
            }
        }

        if (playoffMatches.isEmpty()) {
            Label emptyLbl = new Label("No playoff matches posted for this event yet.");
            emptyLbl.setStyle("-fx-text-fill: #8BA3C7; -fx-font-size: 14px;");
            bracketsStack.getChildren().add(emptyLbl);
            return;
        }

        buildStackedBrackets(playoffMatches);
    }
    private void buildStackedBrackets(List<MatchRow> matches) {
        Map<Integer, List<MatchRow>> byNum = new TreeMap<>();
        for (MatchRow m : matches) {
            byNum.computeIfAbsent(m.matchNum, k -> new ArrayList<>()).add(m);
        }
        currentSeriesMap = byNum;

        int maxMatchNum = byNum.isEmpty() ? 0 : Collections.max(byNum.keySet());
        boolean isSixAlliance = maxMatchNum >= 8;

        Map<String, List<List<MatchRow>>> upperCols = new LinkedHashMap<>();
        Map<String, List<List<MatchRow>>> lowerCols = new LinkedHashMap<>();

        for (var entry : byNum.entrySet()) {
            int num = entry.getKey();
            List<MatchRow> series = entry.getValue();

            if (isSixAlliance) {
                // Standard FTC 6-Alliance Double Elimination (M1-M10)
                if (num == 1 || num == 2) upperCols.computeIfAbsent("Upper Round 1", k -> new ArrayList<>()).add(series);
                else if (num == 3 || num == 4) upperCols.computeIfAbsent("Upper Round 2", k -> new ArrayList<>()).add(series);
                else if (num == 7) upperCols.computeIfAbsent("Upper Final", k -> new ArrayList<>()).add(series);
                else if (num >= 10) upperCols.computeIfAbsent("Grand Finals", k -> new ArrayList<>()).add(series);
                else if (num == 5 || num == 6) lowerCols.computeIfAbsent("Lower Round 1", k -> new ArrayList<>()).add(series);
                else if (num == 8) lowerCols.computeIfAbsent("Lower Round 2", k -> new ArrayList<>()).add(series);
                else if (num == 9) lowerCols.computeIfAbsent("Lower Final", k -> new ArrayList<>()).add(series);
            } else {
                // Standard FTC 4-Alliance Double Elimination (M1-M6)
                if (num == 1 || num == 2) upperCols.computeIfAbsent("Upper Round 1", k -> new ArrayList<>()).add(series);
                else if (num == 4) upperCols.computeIfAbsent("Upper Final", k -> new ArrayList<>()).add(series);
                else if (num >= 6) upperCols.computeIfAbsent("Grand Finals", k -> new ArrayList<>()).add(series);
                else if (num == 3) lowerCols.computeIfAbsent("Lower Round 1", k -> new ArrayList<>()).add(series);
                else if (num == 5) lowerCols.computeIfAbsent("Lower Final", k -> new ArrayList<>()).add(series);
            }
        }

        bracketsStack.getChildren().add(buildBracketSection("UPPER BRACKET", "#38BDF8", upperCols));
        if (!lowerCols.isEmpty()) {
            bracketsStack.getChildren().add(buildBracketSection("LOWER BRACKET", "#F59E0B", lowerCols));
        }

        Platform.runLater(() -> drawDynamicConnectors(byNum));
    }

    private VBox buildBracketSection(String title, String accentColor, Map<String, List<List<MatchRow>>> cols) {
        Label sectionTitle = new Label(title);
        sectionTitle.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: " + accentColor + ";");

        HBox columnsRow = new HBox(56);
        columnsRow.setAlignment(Pos.CENTER_LEFT);

        for (var colEntry : cols.entrySet()) {
            Label roundHeader = new Label(colEntry.getKey().toUpperCase());
            roundHeader.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #7CC8FF;");

            VBox cardsCol = new VBox(22);
            cardsCol.setAlignment(Pos.CENTER);
            VBox.setVgrow(cardsCol, Priority.ALWAYS);

            for (List<MatchRow> series : colEntry.getValue()) {
                VBox card = buildSeriesCard(series);
                cardByMatchNum.put(series.get(0).matchNum, card);
                cardsCol.getChildren().add(card);
            }

            VBox colBox = new VBox(10, roundHeader, cardsCol);
            colBox.setAlignment(Pos.TOP_CENTER);
            columnsRow.getChildren().add(colBox);
        }

        VBox section = new VBox(10, sectionTitle, columnsRow);
        section.setPadding(new Insets(14));
        section.setStyle("-fx-background-color: rgba(18, 34, 54, 0.45); -fx-border-color: #1B3352; -fx-border-radius: 10; -fx-background-radius: 10;");
        return section;
    }

    private void drawDynamicConnectors(Map<Integer, List<MatchRow>> byNum) {
        connectorLayer.getChildren().clear();
        List<Integer> matchNums = new ArrayList<>(byNum.keySet());

        for (int i = 0; i < matchNums.size(); i++) {
            int srcNum = matchNums.get(i);
            VBox srcCard = cardByMatchNum.get(srcNum);
            MatchRow srcMatch = byNum.get(srcNum).get(0);
            if (srcCard == null || !srcMatch.played || srcMatch.redScore == srcMatch.blueScore) continue;

            boolean redWon = srcMatch.redScore > srcMatch.blueScore;
            Set<Integer> winners = redWon ? srcMatch.redNums : srcMatch.blueNums;
            Set<Integer> losers = redWon ? srcMatch.blueNums : srcMatch.redNums;

            // Find the next match where the WINNERS play (solid cyan line)
            connectAllianceToNextMatch(srcNum, srcCard, winners, true, matchNums, byNum);

            // Find the next match where the LOSERS drop (dashed amber line)
            connectAllianceToNextMatch(srcNum, srcCard, losers, false, matchNums, byNum);
        }
    }

            private void connectAllianceToNextMatch(int srcNum, VBox srcCard, Set<Integer> allianceTeams,
                                            boolean isWinnerPath, List<Integer> matchNums,
                                            Map<Integer, List<MatchRow>> byNum) {
        if (allianceTeams.isEmpty()) return;

        MatchRow srcMatch = byNum.get(srcNum).get(0);
        boolean redWon = srcMatch.redScore > srcMatch.blueScore;
        boolean startFromRedRow = (isWinnerPath == redWon);

        for (int dstNum : matchNums) {
            if (dstNum <= srcNum) continue;
            MatchRow dstMatch = byNum.get(dstNum).get(0);
            VBox dstCard = cardByMatchNum.get(dstNum);
            if (dstCard == null) continue;

            boolean inRed = !Collections.disjoint(allianceTeams, dstMatch.redNums);
            boolean inBlue = !Collections.disjoint(allianceTeams, dstMatch.blueNums);
            if (!inRed && !inBlue) continue;

            Bounds srcB = bracketsStack.sceneToLocal(srcCard.localToScene(srcCard.getBoundsInLocal()));
            Bounds dstB = bracketsStack.sceneToLocal(dstCard.localToScene(dstCard.getBoundsInLocal()));
            if (srcB == null || dstB == null || srcB.getWidth() == 0 || dstB.getWidth() == 0) return;

            double startX = srcB.getMaxX();
            double startY = srcB.getMinY() + srcB.getHeight() * (startFromRedRow ? 0.42 : 0.74);
            double endX = dstB.getMinX();
            double endY = dstB.getMinY() + dstB.getHeight() * (inRed ? 0.38 : 0.74);

            Path line = new Path();
            if (endX > startX + 20) {
                // Forward connection (Left -> Right): clean 3-segment step
                double turnX = endX - 28 + (srcNum % 3) * 7;
                line.getElements().addAll(
                    new MoveTo(startX, startY),
                    new LineTo(turnX, startY),
                    new LineTo(turnX, endY),
                    new LineTo(endX, endY)
                );
            } else {
                // Upper -> Lower drop (Right -> Left): route through the corridor above the destination card
                double outX = startX + 18 + (srcNum % 2) * 8;
                double inX = endX - 22 - (srcNum % 2) * 8;
                double corridorY = dstB.getMinY() - 16 - (srcNum % 2) * 6;
                line.getElements().addAll(
                    new MoveTo(startX, startY),
                    new LineTo(outX, startY),
                    new LineTo(outX, corridorY),
                    new LineTo(inX, corridorY),
                    new LineTo(inX, endY),
                    new LineTo(endX, endY)
                );
            }

            line.setStrokeWidth(2.0);
            if (isWinnerPath) {
                line.setStroke(Color.web("#38BDF8", 0.9));
            } else {
                line.setStroke(Color.web("#F59E0B", 0.75));
                line.getStrokeDashArray().addAll(6.0, 4.0);
            }
            connectorLayer.getChildren().add(line);
            break;
        }
    }


    private VBox buildSeriesCard(List<MatchRow> series) {
        MatchRow first = series.get(0);
        String headerText = series.size() > 1 ? first.label.get() + " (" + series.size() + " Games)" : first.label.get();
        Label matchTag = new Label(headerText);
        matchTag.setStyle("-fx-font-size: 10px; -fx-text-fill: #7CC8FF; -fx-font-weight: bold;");

        StringBuilder redScores = new StringBuilder();
        StringBuilder blueScores = new StringBuilder();
        int redWins = 0, blueWins = 0;

        for (int i = 0; i < series.size(); i++) {
            MatchRow m = series.get(i);
            if (i > 0) { redScores.append(" | "); blueScores.append(" | "); }
            redScores.append(m.redScoreText.get());
            blueScores.append(m.blueScoreText.get());
            if (m.played && m.redScore > m.blueScore) redWins++;
            else if (m.played && m.blueScore > m.redScore) blueWins++;
        }

        HBox redRow = buildAllianceRow(first.redTeams.get(), redScores.toString(), "#EF4444", redWins > blueWins);
        HBox blueRow = buildAllianceRow(first.blueTeams.get(), blueScores.toString(), "#3B82F6", blueWins > redWins);

        VBox card = new VBox(4, matchTag, redRow, blueRow);
        card.setPadding(new Insets(8, 10, 8, 10));
        card.setPrefWidth(235);
        card.setStyle("-fx-background-color: #122236; -fx-border-color: #24456E; -fx-border-radius: 8; -fx-background-radius: 8;");
        return card;
    }

    private HBox buildAllianceRow(String teams, String score, String stripeColor, boolean isWinner) {
        Region colorBar = new Region();
        colorBar.setPrefSize(4, 18);
        colorBar.setStyle("-fx-background-color: " + stripeColor + "; -fx-background-radius: 2;");

        Label teamsLbl = new Label(teams);
        teamsLbl.setStyle(isWinner ? "-fx-font-weight: bold; -fx-text-fill: white;" : "-fx-text-fill: #94A3B8;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label scoreLbl = new Label(score);
        scoreLbl.setStyle(isWinner ? "-fx-font-weight: bold; -fx-text-fill: #38BDF8;" : "-fx-text-fill: #64748B;");

        HBox row = new HBox(8, colorBar, teamsLbl, spacer, scoreLbl);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(3, 6, 3, 4));
        if (isWinner) row.setStyle("-fx-background-color: rgba(22, 163, 248, 0.14); -fx-background-radius: 4;");
        return row;
    }

    private TableView<MatchRow> buildQualsTable() {
        TableView<MatchRow> table = new TableView<>(qualMatches);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<MatchRow, String> matchCol = new TableColumn<>("Match");
        matchCol.setCellValueFactory(d -> d.getValue().label);
        matchCol.setMaxWidth(95);

        TableColumn<MatchRow, String> redCol = new TableColumn<>("Red Alliance");
        redCol.setCellValueFactory(d -> d.getValue().redTeams);
        redCol.setCellFactory(tc -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) setText(null);
                else { setText(item); setAlignment(Pos.CENTER_RIGHT); setPadding(new Insets(0, 12, 0, 0)); }
            }
        });

        TableColumn<MatchRow, String> redScoreCol = new TableColumn<>("Red");
        redScoreCol.setCellValueFactory(d -> d.getValue().redScoreText);
        redScoreCol.setMaxWidth(85);
        styleWinnerColumn(redScoreCol, true);

        TableColumn<MatchRow, String> blueScoreCol = new TableColumn<>("Blue");
        blueScoreCol.setCellValueFactory(d -> d.getValue().blueScoreText);
        blueScoreCol.setMaxWidth(85);
        styleWinnerColumn(blueScoreCol, false);

        TableColumn<MatchRow, String> blueCol = new TableColumn<>("Blue Alliance");
        blueCol.setCellValueFactory(d -> d.getValue().blueTeams);

        table.getColumns().addAll(matchCol, redCol, redScoreCol, blueScoreCol, blueCol);
        return table;
    }

    private void styleWinnerColumn(TableColumn<MatchRow, String> col, boolean isRedColumn) {
        col.setCellFactory(tc -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setStyle(""); return; }
                setText(item);
                setAlignment(Pos.CENTER);
                MatchRow row = getTableView().getItems().get(getIndex());
                if (!row.played) setStyle("-fx-text-fill: #64748B;");
                else if (isRedColumn && row.redScore > row.blueScore) setStyle("-fx-background-color: rgba(239, 68, 68, 0.28); -fx-text-fill: #FCA5A5; -fx-font-weight: bold;");
                else if (!isRedColumn && row.blueScore > row.redScore) setStyle("-fx-background-color: rgba(59, 130, 246, 0.28); -fx-text-fill: #93C5FD; -fx-font-weight: bold;");
                else setStyle("-fx-text-fill: #CBD5E1;");
            }
        });
    }

    private String extractQualLabel(JsonObject m, int fallbackNum) {
        if (m.has("description") && !m.get("description").isJsonNull()) {
            String desc = m.get("description").getAsString().trim();
            if (!desc.isEmpty()) return desc;
        }
        for (String key : List.of("matchNum", "matchNumber")) {
            if (m.has(key) && !m.get(key).isJsonNull()) {
                int val = m.get(key).getAsInt();
                if (val > 0) return "Q-" + val;
            }
        }
        return "Q-" + fallbackNum;
    }

    private int extractTotalScore(JsonObject m, String allianceObjKey, String totalKey, String npFallbackKey) {
        if (!m.has("scores") || m.get("scores").isJsonNull()) return 0;
        JsonObject sc = m.getAsJsonObject("scores");
        if (sc.has(allianceObjKey) && sc.get(allianceObjKey).isJsonObject()) {
            JsonObject obj = sc.getAsJsonObject(allianceObjKey);
            if (obj.has("totalPoints") && !obj.get("totalPoints").isJsonNull()) return obj.get("totalPoints").getAsInt();
            if (obj.has("totalPointsNp") && !obj.get("totalPointsNp").isJsonNull()) return obj.get("totalPointsNp").getAsInt();
        }
        if (sc.has(totalKey) && !sc.get(totalKey).isJsonNull()) return sc.get(totalKey).getAsInt();
        if (sc.has(npFallbackKey) && !sc.get(npFallbackKey).isJsonNull()) return sc.get(npFallbackKey).getAsInt();
        return 0;
    }

    public static class MatchRow {
        final int matchNum;
        final StringProperty label, redTeams, blueTeams, redScoreText, blueScoreText;
        final Set<Integer> redNums, blueNums;
        final int redScore, blueScore;
        final boolean played;

        MatchRow(int matchNum, String label, String redTeams, String blueTeams,
                 Set<Integer> redNums, Set<Integer> blueNums, int redScore, int blueScore, boolean played) {
            this.matchNum = matchNum;
            this.label = new SimpleStringProperty(label);
            this.redTeams = new SimpleStringProperty(redTeams);
            this.blueTeams = new SimpleStringProperty(blueTeams);
            this.redNums = redNums;
            this.blueNums = blueNums;
            this.redScore = redScore;
            this.blueScore = blueScore;
            this.played = played;
            this.redScoreText = new SimpleStringProperty(played ? String.valueOf(redScore) : "—");
            this.blueScoreText = new SimpleStringProperty(played ? String.valueOf(blueScore) : "—");
        }
    }
     public void updateAwards(JsonArray awardsArr, Map<Integer, String> teamNames) {
     eventAwards.clear();
     if (awardsArr == null) return;

     for (JsonElement el : awardsArr) {
         if (el == null || el.isJsonNull()) continue;
         JsonObject a = el.getAsJsonObject();

         String type = a.has("type") && !a.get("type").isJsonNull() ? formatAwardType(a.get("type").getAsString()) : "Award";
         int place = a.has("placement") && !a.get("placement").isJsonNull() ? a.get("placement").getAsInt() : 0;
         String placeText = switch (place) {
             case 1 -> "1st Place / Winner";
             case 2 -> "2nd Place";
             case 3 -> "3rd Place";
             default -> place > 0 ? place + "th Place" : "—";
         };

         int teamNum = a.has("teamNumber") && !a.get("teamNumber").isJsonNull() ? a.get("teamNumber").getAsInt() : 0;
         String teamStr = teamNum > 0 ? teamNum + " — " + teamNames.getOrDefault(teamNum, "Team " + teamNum) : "—";
         String person = a.has("personName") && !a.get("personName").isJsonNull() ? a.get("personName").getAsString() : "";

         eventAwards.add(new AwardRow(type, placeText, teamStr, person));
     }
 }

 private String formatAwardType(String raw) {
     return switch (raw) {
         case "DeansListFinalist" -> "Dean's List Finalist";
         case "DeansListSemiFinalist" -> "Dean's List Semi-Finalist";
         case "DeansListWinner" -> "Dean's List Winner";
         case "TopRanked" -> "Top Ranked";
         default -> raw + " Award";
     };
 }

 private TableView<AwardRow> buildAwardsTable() {
     TableView<AwardRow> table = new TableView<>(eventAwards);
     table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

     TableColumn<AwardRow, String> awardCol = new TableColumn<>("Award");
     awardCol.setCellValueFactory(d -> d.getValue().award);
     awardCol.setMinWidth(180);

     TableColumn<AwardRow, String> placeCol = new TableColumn<>("Placement");
     placeCol.setCellValueFactory(d -> d.getValue().placement);
     placeCol.setMaxWidth(155);

     TableColumn<AwardRow, String> teamCol = new TableColumn<>("Recipient Team");
     teamCol.setCellValueFactory(d -> d.getValue().team);

     TableColumn<AwardRow, String> personCol = new TableColumn<>("Individual");
     personCol.setCellValueFactory(d -> d.getValue().person);
     personCol.setMaxWidth(170);

     table.getColumns().addAll(awardCol, placeCol, teamCol, personCol);
     return table;
 }

 public static class AwardRow {
     final StringProperty award, placement, team, person;
     AwardRow(String award, String placement, String team, String person) {
         this.award = new SimpleStringProperty(award);
         this.placement = new SimpleStringProperty(placement);
         this.team = new SimpleStringProperty(team);
         this.person = new SimpleStringProperty(person);
     }
 }

}
