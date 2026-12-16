package com.example;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public class ApiSettingsPane extends ScrollPane {

    public ApiSettingsPane(FirstApiClient firstApi, Runnable onCredentialsUpdated) {
        setFitToWidth(true);
        setStyle("-fx-background-color: transparent; -fx-background: transparent;");

        VBox content = new VBox(18);
        content.setPadding(new Insets(20, 24, 24, 24));
        content.setMaxWidth(680);

        Label title = new Label("Data Source & FIRST API Settings");
        title.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #F8FAFC;");

        Label desc = new Label(
            "Connect your personal FIRST Tech Challenge Events API key for complete global event coverage, " +
            "or leave blank to automatically fall back to public FTCScout data. Your credentials are stored " +
            "locally on your device (~/.ftc-api.properties) and are never shared."
        );
        desc.setWrapText(true);
        desc.setStyle("-fx-font-size: 13px; -fx-text-fill: #94A3B8;");

        Label statusBadge = new Label();
        Runnable refreshBadge = () -> {
            if (firstApi.isConfigured()) {
                statusBadge.setText("● Active Source: Official FIRST API (User: " + firstApi.getUsername() + ")");
                statusBadge.setStyle("-fx-text-fill: #34D399; -fx-font-weight: bold; -fx-font-size: 13px;");
            } else {
                statusBadge.setText("● Active Source: FTCScout Public Fallback (No API Key Configured)");
                statusBadge.setStyle("-fx-text-fill: #38BDF8; -fx-font-weight: bold; -fx-font-size: 13px;");
            }
        };
        refreshBadge.run();

        TextField userField = new TextField(firstApi.getUsername());
        userField.setPromptText("FIRST API Username");

        PasswordField keyField = new PasswordField();
        keyField.setPromptText(firstApi.isConfigured() ? "•••••••••••••••• (Saved — paste new key to replace)" : "FIRST API Authorization Key");

        Label feedbackLbl = new Label("");
        feedbackLbl.setWrapText(true);
        feedbackLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #CBD5E1;");

        Button saveAndTestBtn = new Button("Save & Test Connection");
        saveAndTestBtn.setStyle("-fx-background-color: #0284C7; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 7 16;");
        saveAndTestBtn.setOnAction(e -> {
            String u = userField.getText().trim();
            String k = keyField.getText().trim();
            if (u.isEmpty() || k.isEmpty()) {
                feedbackLbl.setText("Enter both your FIRST API Username and Authorization Key, or click 'Use FTCScout Fallback'.");
                return;
            }
            feedbackLbl.setText("Testing credentials against ftc-api.firstinspires.org...");
            try {
                firstApi.saveCredentials(u, k);
                int testSeason = App.getAvailableSeasons().get(0);
                firstApi.getResponseAsync("/" + testSeason + "/events").thenAccept(res -> Platform.runLater(() -> {
                    if (res.statusCode() == 200) {
                        feedbackLbl.setText("✓ Connected to Official FIRST API! Reloading season data...");
                        feedbackLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #34D399;");
                        refreshBadge.run();
                        onCredentialsUpdated.run();
                    } else {
                        feedbackLbl.setText("✕ FIRST API returned HTTP " + res.statusCode() + ". Check your username and key.");
                        feedbackLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #F87171;");
                    }
                })).exceptionally(ex -> {
                    Platform.runLater(() -> feedbackLbl.setText("Connection error: " + ex.getMessage()));
                    return null;
                });
            } catch (Exception ex) {
                feedbackLbl.setText("Could not save credentials: " + ex.getMessage());
            }
        });

        Button fallbackBtn = new Button("Clear Key & Use FTCScout Fallback");
        fallbackBtn.setOnAction(e -> {
            try {
                firstApi.saveCredentials("", "");
                userField.clear();
                keyField.clear();
                refreshBadge.run();
                feedbackLbl.setText("Switched to FTCScout public fallback. Reloading...");
                feedbackLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #38BDF8;");
                onCredentialsUpdated.run();
            } catch (Exception ex) {
                feedbackLbl.setText("Error clearing credentials: " + ex.getMessage());
            }
        });

        HBox btnRow = new HBox(10, saveAndTestBtn, fallbackBtn);
        btnRow.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12,
                statusBadge,
                new Label("FIRST API Username"), userField,
                new Label("FIRST API Authorization Key"), keyField,
                btnRow,
                feedbackLbl
        );
        card.setPadding(new Insets(18));
        card.setStyle("-fx-background-color: #122236; -fx-border-color: #24456E; -fx-border-radius: 10; -fx-background-radius: 10;");

        content.getChildren().addAll(title, desc, card);
        setContent(content);
    }
}
