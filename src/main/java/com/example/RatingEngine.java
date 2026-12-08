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

        List<CoreRatingSolver.RawTeamResult> raw = CoreRatingSolver.solve(teamNames, teamCountries, teamRegions, matchesArr, lambda);
        List<TeamStat> out = new ArrayList<>(raw.size());
        for (var r : raw) {
            out.add(new TeamStat(r.rank, r.number, r.name, r.country, r.region, r.matches, r.eaoc, r.eadc, r.eanc));
        }
        return out;
    }
}
