package com.example;

import com.example.RatingEngine.TeamStat;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public class MatchPredictorPane extends VBox {

    private final ObservableList<TeamStat> globalCache;

    private final TextField r1Input = new TextField("12649");
    private final TextField r2Input = new TextField("7289");
    private final TextField b1Input = new TextField("16461");
    private final TextField b2Input = new TextField("18225");

    private final Label r1NameLbl = new Label("—");
    private final Label r2NameLbl = new Label("—");
    private final Label b1NameLbl = new Label("—");
    private final Label b2NameLbl = new Label("—");

    private final Label redScoreLbl = new Label("—");
    private final Label blueScoreLbl = new Label("—");
    private final Label redProbLbl = new Label("50.0%");
    private final Label blueProbLbl = new Label("50.0%");
    private final Label redBreakdownLbl = new Label("Combined eAOC: —  |  eADC: —  |  eANC: —");
    private final Label blueBreakdownLbl = new Label("Combined eAOC: —  |  eADC: —  |  eANC: —");
    private final Region redBarSegment = new Region();
private final Region blueBarSegment = new Region();

    public MatchPredictorPane(ObservableList<TeamStat> globalCache) {
        this.globalCache = globalCache;
        setSpacing(18);
        setPadding(new Insets(16, 8, 8, 8));

        Label header = new Label("Head-to-Head Alliance Match Predictor");
        header.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: white;");
        Label sub = new Label("Enter any four team numbers (using cached season ratings) to simulate expected non-penalty scores and win odds.");
        sub.setStyle("-fx-font-size: 12px; -fx-text-fill: #8BA3C7;");

        VBox redCard = buildAllianceBox("RED ALLIANCE", "#EF4444", r1Input, r1NameLbl, r2Input, r2NameLbl, redBreakdownLbl);
        VBox blueCard = buildAllianceBox("BLUE ALLIANCE", "#3B82F6", b1Input, b1NameLbl, b2Input, b2NameLbl, blueBreakdownLbl);

        HBox alliancesRow = new HBox(18, redCard, blueCard);
        HBox.setHgrow(redCard, Priority.ALWAYS);
        HBox.setHgrow(blueCard, Priority.ALWAYS);

        Button predictBtn = new Button("Simulate Match");
        predictBtn.setPrefWidth(180);
        predictBtn.setOnAction(e -> runPrediction());

        Button swapBtn = new Button("Swap Alliances");
        swapBtn.setOnAction(e -> {
            String t1 = r1Input.getText(), t2 = r2Input.getText();
            r1Input.setText(b1Input.getText()); r2Input.setText(b2Input.getText());
            b1Input.setText(t1); b2Input.setText(t2);
            runPrediction();
        });

        HBox actionsRow = new HBox(12, predictBtn, swapBtn);
        actionsRow.setAlignment(Pos.CENTER);

        VBox resultCard = buildResultCard();
        getChildren().addAll(new VBox(4, header, sub), alliancesRow, actionsRow, resultCard);
    }
    private VBox buildAllianceBox(String title, String hexColor,
                                  TextField t1, Label l1, TextField t2, Label l2, Label breakdownLbl) {
        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: " + hexColor + ";");

        t1.setPrefWidth(95); t2.setPrefWidth(95);
        t1.setOnAction(e -> runPrediction());
        t2.setOnAction(e -> runPrediction());

        l1.setStyle("-fx-text-fill: #E2E8F0; -fx-font-weight: bold;");
        l2.setStyle("-fx-text-fill: #E2E8F0; -fx-font-weight: bold;");
        breakdownLbl.setStyle("-fx-font-size: 11px; -fx-text-fill: #7CC8FF;");

        HBox row1 = new HBox(10, new Label("Robot 1:"), t1, l1);
        row1.setAlignment(Pos.CENTER_LEFT);
        HBox row2 = new HBox(10, new Label("Robot 2:"), t2, l2);
        row2.setAlignment(Pos.CENTER_LEFT);

        VBox box = new VBox(10, titleLbl, row1, row2, breakdownLbl);
        box.setPadding(new Insets(14));
        box.setStyle("-fx-background-color: #122236; -fx-border-color: " + hexColor + "; -fx-border-width: 1.2; -fx-border-radius: 10; -fx-background-radius: 10;");
        return box;
    }

    private VBox buildResultCard() {
        redScoreLbl.setStyle("-fx-font-size: 32px; -fx-font-weight: bold; -fx-text-fill: #FCA5A5;");
        blueScoreLbl.setStyle("-fx-font-size: 32px; -fx-font-weight: bold; -fx-text-fill: #93C5FD;");
        redProbLbl.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #EF4444;");
        blueProbLbl.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #3B82F6;");

        VBox redSide = new VBox(2, new Label("PROJECTED RED (NP)"), redScoreLbl, redProbLbl);
        redSide.setAlignment(Pos.CENTER);

        VBox blueSide = new VBox(2, new Label("PROJECTED BLUE (NP)"), blueScoreLbl, blueProbLbl);
        blueSide.setAlignment(Pos.CENTER);

        Region s1 = new Region(), s2 = new Region();
        HBox.setHgrow(s1, Priority.ALWAYS);
        HBox.setHgrow(s2, Priority.ALWAYS);

        Label vsLbl = new Label("VS");
        vsLbl.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #7CC8FF;");

        HBox scoresRow = new HBox(20, redSide, s1, vsLbl, s2, blueSide);
        scoresRow.setAlignment(Pos.CENTER);

             redBarSegment.setPrefHeight(14);
     redBarSegment.setStyle("-fx-background-color: #EF4444; -fx-background-radius: 7 0 0 7;");
     blueBarSegment.setPrefHeight(14);
     blueBarSegment.setStyle("-fx-background-color: #3B82F6; -fx-background-radius: 0 7 7 0;");

     HBox splitBar = new HBox(redBarSegment, blueBarSegment);
     splitBar.setPrefHeight(14);
     splitBar.setMaxWidth(Double.MAX_VALUE);
     splitBar.setStyle("-fx-background-color: #0E1B2B; -fx-background-radius: 7;");

     // Bind widths dynamically to Red's win percentage
     redBarSegment.prefWidthProperty().bind(splitBar.widthProperty().multiply(0.5));
     blueBarSegment.prefWidthProperty().bind(splitBar.widthProperty().multiply(0.5));

     VBox card = new VBox(14, scoresRow, splitBar);
     card.setPadding(new Insets(18));
     card.setStyle("-fx-background-color: #122236; -fx-border-color: #1E3A5F; -fx-border-radius: 10; -fx-background-radius: 10;");
     return card;

    }

    public void runPrediction() {
        CoreRatingSolver.RawTeamResult r1 = findTeam(r1Input.getText(), r1NameLbl);
        CoreRatingSolver.RawTeamResult r2 = findTeam(r2Input.getText(), r2NameLbl);
        CoreRatingSolver.RawTeamResult b1 = findTeam(b1Input.getText(), b1NameLbl);
        CoreRatingSolver.RawTeamResult b2 = findTeam(b2Input.getText(), b2NameLbl);
        if (r1 == null || r2 == null || b1 == null || b2 == null) return;

        double avgRobotEaoc = globalCache.stream()
                .filter(t -> t.rawMetricProperty().get() >= 1)
                .mapToDouble(t -> t.calculatedRatingProperty().get())
                .average().orElse(60.0);

        CoreRatingSolver.MatchPrediction pred = CoreRatingSolver.predictMatch(r1, r2, b1, b2, avgRobotEaoc * 2.0);

        redScoreLbl.setText(String.valueOf(pred.redScore));
        blueScoreLbl.setText(String.valueOf(pred.blueScore));
        redProbLbl.setText(pred.redWinProb + "% Win");
        blueProbLbl.setText(pred.blueWinProb + "% Win");
             double redFraction = pred.redWinProb / 100.0;
     HBox parentBar = (HBox) redBarSegment.getParent();
     redBarSegment.prefWidthProperty().bind(parentBar.widthProperty().multiply(redFraction));
     blueBarSegment.prefWidthProperty().bind(parentBar.widthProperty().multiply(1.0 - redFraction));


                redBreakdownLbl.setText(String.format(
            "eAOC: %.1f  |  eADC: %.1f  |  Fouls Given: +%.1f to Blue  |  Breakdown Risk: %.1f%%",
            r1.eaoc + r2.eaoc, r1.eadc + r2.eadc, pred.blueFoulsAwarded,
            100.0 * (1.0 - (1.0 - r1.breakdownRate / 100.0) * (1.0 - r2.breakdownRate / 100.0))
        ));
        blueBreakdownLbl.setText(String.format(
            "eAOC: %.1f  |  eADC: %.1f  |  Fouls Given: +%.1f to Red  |  Breakdown Risk: %.1f%%",
            b1.eaoc + b2.eaoc, b1.eadc + b2.eadc, pred.redFoulsAwarded,
            100.0 * (1.0 - (1.0 - b1.breakdownRate / 100.0) * (1.0 - b2.breakdownRate / 100.0))
        ));

    }

    private CoreRatingSolver.RawTeamResult findTeam(String rawNum, Label nameLbl) {
        try {
            int num = Integer.parseInt(rawNum.trim());
            for (TeamStat t : globalCache) {
                if (t.numberProperty().get() == num) {
                    nameLbl.setText(t.nameProperty().get() + " (#" + t.rankProperty().get() + ")");
                    return new CoreRatingSolver.RawTeamResult(
    t.rankProperty().get(), num, t.nameProperty().get(),
    t.countryProperty().get(), t.regionProperty().get(),
    (int) t.rawMetricProperty().get(),
    t.calculatedRatingProperty().get(), t.dprProperty().get(), t.ccwmProperty().get(),
    t.efoulProperty().get(), t.sigmaProperty().get(), t.breakdownRateProperty().get()
);

                }
            }
            nameLbl.setText("Not in cached rankings");
        } catch (NumberFormatException e) {
            nameLbl.setText("Invalid number");
        }
        return null;
    }
}
