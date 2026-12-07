package com.example;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.beans.property.*;

import java.util.*;

public class RatingEngine {

    private static final double CREDIT_SHARE_BLEND = 0.45;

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

        List<Integer> teamList = new ArrayList<>(teamNames.keySet());
        int nTeams = teamList.size();
        Map<Integer, Integer> teamIndex = new HashMap<>();
        int[] matchCounts = new int[nTeams];
        for (int i = 0; i < nTeams; i++) teamIndex.put(teamList.get(i), i);

        List<int[]> ownIndicesList = new ArrayList<>();
        List<int[]> oppIndicesList = new ArrayList<>();
        List<Double> rawOwnScores = new ArrayList<>();
        List<Double> rawOppScores = new ArrayList<>();

        for (JsonElement el : matchesArr) {
            if (el == null || el.isJsonNull()) continue;
            JsonObject m = el.getAsJsonObject();
            if (!m.has("hasBeenPlayed") || m.get("hasBeenPlayed").isJsonNull() || !m.get("hasBeenPlayed").getAsBoolean()) continue;
            if (!m.has("scores") || m.get("scores").isJsonNull()) continue;

            JsonObject scores = m.getAsJsonObject("scores");
            Double redNp = extractNpScore(scores, "red", "redTotalPointsNp");
            Double blueNp = extractNpScore(scores, "blue", "blueTotalPointsNp");
            if (redNp == null || blueNp == null) continue;

            List<Integer> redIdx = new ArrayList<>(2);
            List<Integer> blueIdx = new ArrayList<>(2);

            if (!m.has("teams") || m.get("teams").isJsonNull()) continue;
            for (JsonElement mtEl : m.getAsJsonArray("teams")) {
                if (mtEl == null || mtEl.isJsonNull()) continue;
                JsonObject mt = mtEl.getAsJsonObject();
                String station = mt.has("station") && !mt.get("station").isJsonNull() ? mt.get("station").getAsString() : "";
                if (station.contains("Surrogate") || station.contains("NotOnField")) continue;

                if (!mt.has("teamNumber") || mt.get("teamNumber").isJsonNull()) continue;
                Integer idx = teamIndex.get(mt.get("teamNumber").getAsInt());
                if (idx == null) continue;

                String alliance = mt.has("alliance") && !mt.get("alliance").isJsonNull() ? mt.get("alliance").getAsString() : "";
                if ("Red".equalsIgnoreCase(alliance)) { redIdx.add(idx); matchCounts[idx]++; }
                else if ("Blue".equalsIgnoreCase(alliance)) { blueIdx.add(idx); matchCounts[idx]++; }
            }

            if (redIdx.isEmpty() || blueIdx.isEmpty()) continue;

            int[] redArr = redIdx.stream().mapToInt(Integer::intValue).toArray();
            int[] blueArr = blueIdx.stream().mapToInt(Integer::intValue).toArray();

            ownIndicesList.add(redArr); oppIndicesList.add(blueArr);
            rawOwnScores.add(redNp); rawOppScores.add(blueNp);

            ownIndicesList.add(blueArr); oppIndicesList.add(redArr);
            rawOwnScores.add(blueNp); rawOppScores.add(redNp);
        }
        List<TeamStat> results = new ArrayList<>();
        int nRows = ownIndicesList.size();
        if (nRows == 0 || nTeams == 0) {
            for (int num : teamList) {
                results.add(new TeamStat(0, num, teamNames.get(num), teamCountries.getOrDefault(num, ""), teamRegions.getOrDefault(num, ""), 0, 0.0, 0.0, 0.0));
            }
            return results;
        }

        double eventAvg = rawOwnScores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);

        double[][] equalWeights = new double[nRows][];
        for (int r = 0; r < nRows; r++) {
            equalWeights[r] = new double[ownIndicesList.get(r).length];
            Arrays.fill(equalWeights[r], 1.0);
        }

        double[] sOwnArr = rawOwnScores.stream().mapToDouble(Double::doubleValue).toArray();
        double[] sOppArr = rawOppScores.stream().mapToDouble(Double::doubleValue).toArray();

        double[] oprVec = solveSparseCG(ownIndicesList, equalWeights, sOwnArr, nTeams, lambda);
        double[] dprVec = solveSparseCG(ownIndicesList, equalWeights, sOppArr, nTeams, lambda);

        double[] adjOwn = new double[nRows];
        double[] adjOpp = new double[nRows];
        double[][] offWeights = new double[nRows][];
        double[][] defWeights = new double[nRows][];

        for (int iter = 0; iter < 5; iter++) {
            for (int r = 0; r < nRows; r++) {
                int[] partners = ownIndicesList.get(r);
                int k = partners.length;
                offWeights[r] = new double[k];
                defWeights[r] = new double[k];

                double sumOff = 0.0, sumDef = 0.0;
                double[] offSk = new double[k], defSk = new double[k];
                for (int p = 0; p < k; p++) {
                    int idx = partners[p];
                    offSk[p] = Math.max(1.0, oprVec[idx]);
                    defSk[p] = Math.max(1.0, (1.5 * eventAvg) - dprVec[idx]);
                    sumOff += offSk[p];
                    sumDef += defSk[p];
                }
                for (int p = 0; p < k; p++) {
                    offWeights[r][p] = (1.0 - CREDIT_SHARE_BLEND) + CREDIT_SHARE_BLEND * (k * offSk[p] / sumOff);
                    defWeights[r][p] = (1.0 - CREDIT_SHARE_BLEND) + CREDIT_SHARE_BLEND * (k * defSk[p] / sumDef);
                }

                double oppDpr = 0.0, oppOpr = 0.0;
                for (int oppIdx : oppIndicesList.get(r)) {
                    oppDpr += dprVec[oppIdx];
                    oppOpr += oprVec[oppIdx];
                }
                double oppCcwm = 0.05 * (oppOpr - oppDpr);
                adjOwn[r] = sOwnArr[r] + (eventAvg - oppDpr) + oppCcwm;
                adjOpp[r] = sOppArr[r] + (eventAvg - oppOpr) - oppCcwm;
            }
            oprVec = solveSparseCG(ownIndicesList, offWeights, adjOwn, nTeams, lambda);
            dprVec = solveSparseCG(ownIndicesList, defWeights, adjOpp, nTeams, lambda);
        }

        for (int i = 0; i < nTeams; i++) {
            int num = teamList.get(i);
            double opr = Math.round(oprVec[i] * 10.0) / 10.0;
            double dpr = Math.round(dprVec[i] * 10.0) / 10.0;
            results.add(new TeamStat(0, num, teamNames.get(num), teamCountries.getOrDefault(num, ""), teamRegions.getOrDefault(num, ""), matchCounts[i], opr, dpr, Math.round((opr - dpr) * 10.0) / 10.0));
        }

        results.sort((a, b) -> Double.compare(b.calculatedRatingProperty().get(), a.calculatedRatingProperty().get()));
        for (int i = 0; i < results.size(); i++) results.get(i).rankProperty().set(i + 1);
        return results;
    }

    private static Double extractNpScore(JsonObject scores, String allianceKey, String flatRestKey) {
        if (scores.has(allianceKey) && scores.get(allianceKey).isJsonObject()) {
            JsonObject obj = scores.getAsJsonObject(allianceKey);
            if (obj.has("totalPointsNp") && !obj.get("totalPointsNp").isJsonNull()) return obj.get("totalPointsNp").getAsDouble();
        }
        if (scores.has(flatRestKey) && !scores.get(flatRestKey).isJsonNull()) {
            return scores.get(flatRestKey).getAsDouble();
        }
        return null;
    }

    private static double[] solveSparseCG(List<int[]> ownIndicesList, double[][] weights, double[] scores, int nTeams, double lambda) {
        double[] b = new double[nTeams];
        int nRows = scores.length;
        for (int r = 0; r < nRows; r++) {
            int[] alliance = ownIndicesList.get(r);
            double[] w = weights[r];
            double s = scores[r];
            for (int a = 0; a < alliance.length; a++) b[alliance[a]] += w[a] * s;
        }

        double[] x = new double[nTeams];
        double[] rVec = Arrays.copyOf(b, nTeams);
        double[] pVec = Arrays.copyOf(rVec, nTeams);
        double rsOld = 0.0;
        for (int i = 0; i < nTeams; i++) rsOld += rVec[i] * rVec[i];

        for (int iter = 0; iter < 60; iter++) {
            if (rsOld < 1e-10) break;
            double[] Ap = new double[nTeams];
            for (int i = 0; i < nTeams; i++) Ap[i] = lambda * pVec[i];
            for (int r = 0; r < nRows; r++) {
                int[] alliance = ownIndicesList.get(r);
                double[] w = weights[r];
                double dot = 0.0;
                for (int a = 0; a < alliance.length; a++) dot += w[a] * pVec[alliance[a]];
                for (int a = 0; a < alliance.length; a++) Ap[alliance[a]] += w[a] * dot;
            }
            double pAp = 0.0;
            for (int i = 0; i < nTeams; i++) pAp += pVec[i] * Ap[i];
            if (pAp == 0.0) break;

            double alpha = rsOld / pAp;
            double rsNew = 0.0;
            for (int i = 0; i < nTeams; i++) {
                x[i] += alpha * pVec[i];
                rVec[i] -= alpha * Ap[i];
                rsNew += rVec[i] * rVec[i];
            }
            double beta = rsNew / rsOld;
            for (int i = 0; i < nTeams; i++) pVec[i] = rVec[i] + beta * pVec[i];
            rsOld = rsNew;
        }
        return x;
    }
}