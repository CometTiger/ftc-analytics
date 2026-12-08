package com.example;

import com.google.gson.JsonArray;
import javafx.beans.property.*;
import java.util.*;

public class RatingEngine {

    public static class TeamStat {
        private final IntegerProperty rank;
        private final IntegerProperty number;
        private final StringProperty name;
        private final StringProperty country;
        private final StringProperty region;
        private final DoubleProperty rawMetric;
        private final DoubleProperty calculatedRating;
        private final DoubleProperty dpr;
        private final DoubleProperty ccwm;

        public TeamStat(int rank, int number, String name, String country, String region,
                        double rawMetric, double calculatedRating, double dpr, double ccwm) {
            this.rank = new SimpleIntegerProperty(rank);
            this.number = new SimpleIntegerProperty(number);
            this.name = new SimpleStringProperty(name);
            this.country = new SimpleStringProperty(country);
            this.region = new SimpleStringProperty(region);
            this.rawMetric = new SimpleDoubleProperty(rawMetric);
            this.calculatedRating = new SimpleDoubleProperty(calculatedRating);
            this.dpr = new SimpleDoubleProperty(dpr);
            this.ccwm = new SimpleDoubleProperty(ccwm);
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
    }

        public static List<TeamStat> solveOpponentAdjustedRatings(
            Map<Integer, String> teamNames,
            Map<Integer, String> teamCountries,
            Map<Integer, String> teamRegions,
            JsonArray matchesArr,
            double lambda) {

        List<CoreRatingSolver.MatchInput> parsedMatches = new ArrayList<>();
        for (com.google.gson.JsonElement el : matchesArr) {
            if (el == null || el.isJsonNull()) continue;
            com.google.gson.JsonObject m = el.getAsJsonObject();
            if (!m.has("hasBeenPlayed") || m.get("hasBeenPlayed").isJsonNull() || !m.get("hasBeenPlayed").getAsBoolean()) continue;
            if (!m.has("scores") || m.get("scores").isJsonNull() || !m.has("teams") || m.get("teams").isJsonNull()) continue;

            com.google.gson.JsonObject sc = m.getAsJsonObject("scores");
            Double rNp = extractNp(sc, "red", "redTotalPointsNp");
            Double bNp = extractNp(sc, "blue", "blueTotalPointsNp");
            if (rNp == null || bNp == null) continue;

            List<Integer> rTeams = new ArrayList<>(2), bTeams = new ArrayList<>(2);
            for (com.google.gson.JsonElement tEl : m.getAsJsonArray("teams")) {
                com.google.gson.JsonObject t = tEl.getAsJsonObject();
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
                    rNp, bNp
                ));
            }
        }

        List<CoreRatingSolver.RawTeamResult> raw = CoreRatingSolver.solve(teamNames, teamCountries, teamRegions, parsedMatches, lambda);
        List<TeamStat> out = new ArrayList<>(raw.size());
        for (var r : raw) {
            out.add(new TeamStat(r.rank, r.number, r.name, r.country, r.region, r.matches, r.eaoc, r.eadc, r.eanc));
        }
        return out;
    }

    private static Double extractNp(com.google.gson.JsonObject sc, String objKey, String flatKey) {
        if (sc.has(objKey) && sc.get(objKey).isJsonObject() && sc.getAsJsonObject(objKey).has("totalPointsNp")) {
            return sc.getAsJsonObject(objKey).get("totalPointsNp").getAsDouble();
        }
        if (sc.has(flatKey) && !sc.get(flatKey).isJsonNull()) return sc.get(flatKey).getAsDouble();
        return null;
    }

}
                 