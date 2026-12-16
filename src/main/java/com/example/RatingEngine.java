package com.example;

import com.google.gson.*;
import javafx.beans.property.*;
import java.util.*;

public class RatingEngine {

    public static class TeamStat {
        private final IntegerProperty rank, number;
        private final StringProperty name, country, region;
        private final DoubleProperty rawMetric, calculatedRating, dpr, ccwm, efoul, sigma, breakdownRate;

        public TeamStat(int rank, int number, String name, String country, String region,
                        double rawMetric, double calculatedRating, double dpr, double ccwm,
                        double efoul, double sigma, double breakdownRate) {
            this.rank = new SimpleIntegerProperty(rank);
            this.number = new SimpleIntegerProperty(number);
            this.name = new SimpleStringProperty(name);
            this.country = new SimpleStringProperty(country);
            this.region = new SimpleStringProperty(region);
            this.rawMetric = new SimpleDoubleProperty(rawMetric);
            this.calculatedRating = new SimpleDoubleProperty(calculatedRating);
            this.dpr = new SimpleDoubleProperty(dpr);
            this.ccwm = new SimpleDoubleProperty(ccwm);
            this.efoul = new SimpleDoubleProperty(efoul);
            this.sigma = new SimpleDoubleProperty(sigma);
            this.breakdownRate = new SimpleDoubleProperty(breakdownRate);
        }

        public IntegerProperty rankProperty() { return rank; }
        public IntegerProperty numberProperty() { return number; }
        public StringProperty nameProperty() { return name; }
        public StringProperty countryProperty() { return country; }
        public StringProperty regionProperty() { return region; }
        public DoubleProperty rawMetricProperty() { return rawMetric; }
        public DoubleProperty calculatedRatingProperty() { return calculatedRating; }
        public DoubleProperty dprProperty() { return dpr; }
        public DoubleProperty ccwmProperty() { return ccwm; }
        public DoubleProperty efoulProperty() { return efoul; }
        public DoubleProperty sigmaProperty() { return sigma; }
        public DoubleProperty breakdownRateProperty() { return breakdownRate; }
    }

    public static List<TeamStat> solveOpponentAdjustedRatings(
            Map<Integer, String> teamNames,
            Map<Integer, String> teamCountries,
            Map<Integer, String> teamRegions,
            JsonArray matchesArr,
            double lambda) {

        List<CoreRatingSolver.MatchInput> parsedMatches = new ArrayList<>();
        for (JsonElement el : matchesArr) {
            if (el == null || el.isJsonNull()) continue;
            JsonObject m = el.getAsJsonObject();
            if (!m.has("hasBeenPlayed") || m.get("hasBeenPlayed").isJsonNull() || !m.get("hasBeenPlayed").getAsBoolean()) continue;
            if (!m.has("scores") || m.get("scores").isJsonNull() || !m.has("teams") || m.get("teams").isJsonNull()) continue;

            JsonObject sc = m.getAsJsonObject("scores");
            Double rNp = extractPoints(sc, "red", "totalPointsNp", "redTotalPointsNp");
            Double bNp = extractPoints(sc, "blue", "totalPointsNp", "blueTotalPointsNp");
            if (rNp == null || bNp == null) continue;

            Double rTot = extractPoints(sc, "red", "totalPoints", "redTotalPoints");
            Double bTot = extractPoints(sc, "blue", "totalPoints", "blueTotalPoints");
            // Penalty points awarded to Blue were committed by Red (and vice versa)
            double redFouls = (bTot != null) ? Math.max(0.0, bTot - bNp) : 0.0;
            double blueFouls = (rTot != null) ? Math.max(0.0, rTot - rNp) : 0.0;

            List<Integer> rTeams = new ArrayList<>(2), bTeams = new ArrayList<>(2);
            for (JsonElement tEl : m.getAsJsonArray("teams")) {
                JsonObject t = tEl.getAsJsonObject();
                String st = t.has("station") && !t.get("station").isJsonNull() ? t.get("station").getAsString() : "";
                if (st.contains("Surrogate") || st.contains("NotOnField")) continue;
                int num = t.get("teamNumber").getAsInt();
                if ("Red".equalsIgnoreCase(t.get("alliance").getAsString())) rTeams.add(num);
                else bTeams.add(num);
            }
            if (!rTeams.isEmpty() && !bTeams.isEmpty()) {
                parsedMatches.add(new CoreRatingSolver.MatchInput(
                    rTeams.stream().mapToInt(Integer::intValue).toArray(),
                    bTeams.stream().mapToInt(Integer::intValue).toArray(),
                    rNp, bNp, redFouls, blueFouls
                ));
            }
        }

        List<CoreRatingSolver.RawTeamResult> raw = CoreRatingSolver.solve(teamNames, teamCountries, teamRegions, parsedMatches, lambda);
        List<TeamStat> out = new ArrayList<>(raw.size());
        for (var r : raw) {
            out.add(new TeamStat(r.rank, r.number, r.name, r.country, r.region,
                    r.matches, r.eaoc, r.eadc, r.eanc, r.efoul, r.sigma, r.breakdownRate));
        }
        return out;
    }

    private static Double extractPoints(JsonObject sc, String objKey, String nestedKey, String flatKey) {
        if (sc.has(objKey) && sc.get(objKey).isJsonObject()) {
            JsonObject obj = sc.getAsJsonObject(objKey);
            if (obj.has(nestedKey) && !obj.get(nestedKey).isJsonNull()) return obj.get(nestedKey).getAsDouble();
        }
        if (sc.has(flatKey) && !sc.get(flatKey).isJsonNull()) return sc.get(flatKey).getAsDouble();
        return null;
    }
         public static CoreRatingSolver.MatchInput parseMatchInput(JsonObject m) {
        if (m == null) return null;

        // Official FIRST API format (scoreRedFinal / scoreBlueFinal)
        if (m.has("scoreRedFinal") && !m.get("scoreRedFinal").isJsonNull()
                && m.has("scoreBlueFinal") && !m.get("scoreBlueFinal").isJsonNull()) {
            double rTot = m.get("scoreRedFinal").getAsDouble();
            double bTot = m.get("scoreBlueFinal").getAsDouble();
            double rFoulAwarded = m.has("scoreRedFoul") && !m.get("scoreRedFoul").isJsonNull()
                    ? m.get("scoreRedFoul").getAsDouble() : 0.0;
            double bFoulAwarded = m.has("scoreBlueFoul") && !m.get("scoreBlueFoul").isJsonNull()
                    ? m.get("scoreBlueFoul").getAsDouble() : 0.0;

            double rNp = Math.max(0.0, rTot - rFoulAwarded);
            double bNp = Math.max(0.0, bTot - bFoulAwarded);

            List<Integer> rTeams = new ArrayList<>(2), bTeams = new ArrayList<>(2);
            if (m.has("teams") && !m.get("teams").isJsonNull()) {
                for (JsonElement tEl : m.getAsJsonArray("teams")) {
                    JsonObject t = tEl.getAsJsonObject();
                    if (t.has("surrogate") && !t.get("surrogate").isJsonNull() && t.get("surrogate").getAsBoolean()) continue;
                    if (t.has("noShow") && !t.get("noShow").isJsonNull() && t.get("noShow").getAsBoolean()) continue;
                    int num = t.get("teamNumber").getAsInt();
                    String station = t.has("station") && !t.get("station").isJsonNull() ? t.get("station").getAsString() : "";
                    if (station.startsWith("Red")) rTeams.add(num);
                    else if (station.startsWith("Blue")) bTeams.add(num);
                }
            }
            if (rTeams.isEmpty() || bTeams.isEmpty()) return null;
            return new CoreRatingSolver.MatchInput(
                rTeams.stream().mapToInt(Integer::intValue).toArray(),
                bTeams.stream().mapToInt(Integer::intValue).toArray(),
                rNp, bNp, bFoulAwarded, rFoulAwarded
            );
        }

        // FTCScout REST format fallback
        if (!m.has("hasBeenPlayed") || m.get("hasBeenPlayed").isJsonNull() || !m.get("hasBeenPlayed").getAsBoolean()) return null;
        if (!m.has("scores") || m.get("scores").isJsonNull() || !m.has("teams") || m.get("teams").isJsonNull()) return null;

        JsonObject sc = m.getAsJsonObject("scores");
        Double rNp = extractPoints(sc, "red", "totalPointsNp", "redTotalPointsNp");
        Double bNp = extractPoints(sc, "blue", "totalPointsNp", "blueTotalPointsNp");
        if (rNp == null || bNp == null) return null;

        Double rTot = extractPoints(sc, "red", "totalPoints", "redTotalPoints");
        Double bTot = extractPoints(sc, "blue", "totalPoints", "blueTotalPoints");
        double redFouls = (bTot != null) ? Math.max(0.0, bTot - bNp) : 0.0;
        double blueFouls = (rTot != null) ? Math.max(0.0, rTot - rNp) : 0.0;

        List<Integer> rTeams = new ArrayList<>(2), bTeams = new ArrayList<>(2);
        for (JsonElement tEl : m.getAsJsonArray("teams")) {
            JsonObject t = tEl.getAsJsonObject();
            String st = t.has("station") && !t.get("station").isJsonNull() ? t.get("station").getAsString() : "";
            if (st.contains("Surrogate") || st.contains("NotOnField")) continue;
            int num = t.get("teamNumber").getAsInt();
            if ("Red".equalsIgnoreCase(t.get("alliance").getAsString())) rTeams.add(num);
            else bTeams.add(num);
        }
        if (rTeams.isEmpty() || bTeams.isEmpty()) return null;

        return new CoreRatingSolver.MatchInput(
            rTeams.stream().mapToInt(Integer::intValue).toArray(),
            bTeams.stream().mapToInt(Integer::intValue).toArray(),
            rNp, bNp, redFouls, blueFouls
        );
    }


 public static List<TeamStat> solveFromMatchInputs(
         Map<Integer, String> teamNames,
         Map<Integer, String> teamCountries,
         Map<Integer, String> teamRegions,
         List<CoreRatingSolver.MatchInput> parsedMatches,
         double lambda) {

     List<CoreRatingSolver.RawTeamResult> raw = CoreRatingSolver.solve(teamNames, teamCountries, teamRegions, parsedMatches, lambda);
     List<TeamStat> out = new ArrayList<>(raw.size());
     for (var r : raw) {
         out.add(new TeamStat(r.rank, r.number, r.name, r.country, r.region,
                 r.matches, r.eaoc, r.eadc, r.eanc, r.efoul, r.sigma, r.breakdownRate));
     }
     return out;
 }

}
