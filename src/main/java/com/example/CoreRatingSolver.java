package com.example;

import java.util.*;

public class CoreRatingSolver {

    public static final double CREDIT_SHARE_BLEND = 0.45;

    public static class MatchInput {
        public final int[] redTeams;
        public final int[] blueTeams;
        public final double redScoreNp;
        public final double blueScoreNp;
        public final double redFoulsCommitted;
        public final double blueFoulsCommitted;

        public MatchInput(int[] redTeams, int[] blueTeams, double redScoreNp, double blueScoreNp,
                          double redFoulsCommitted, double blueFoulsCommitted) {
            this.redTeams = redTeams;
            this.blueTeams = blueTeams;
            this.redScoreNp = redScoreNp;
            this.blueScoreNp = blueScoreNp;
            this.redFoulsCommitted = redFoulsCommitted;
            this.blueFoulsCommitted = blueFoulsCommitted;
        }
    }

    public static class RawTeamResult {
        public int rank;
        public final int number;
        public final String name;
        public final String country;
        public final String region;
        public final int matches;
        public final double eaoc;
        public final double eadc;
        public final double eanc;
        public final double efoul;
        public final double sigma;
        public final double breakdownRate;

        public RawTeamResult(int rank, int number, String name, String country, String region,
                             int matches, double eaoc, double eadc, double eanc,
                             double efoul, double sigma, double breakdownRate) {
            this.rank = rank;
            this.number = number;
            this.name = name;
            this.country = country;
            this.region = region;
            this.matches = matches;
            this.eaoc = eaoc;
            this.eadc = eadc;
            this.eanc = eanc;
            this.efoul = efoul;
            this.sigma = sigma;
            this.breakdownRate = breakdownRate;
        }
    }

    public static List<RawTeamResult> solve(
            Map<Integer, String> teamNames,
            Map<Integer, String> teamCountries,
            Map<Integer, String> teamRegions,
            List<MatchInput> matches,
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
        List<Double> rawOwnFouls = new ArrayList<>();

        for (MatchInput m : matches) {
            List<Integer> redIdx = new ArrayList<>(2);
            List<Integer> blueIdx = new ArrayList<>(2);

            for (int num : m.redTeams) {
                Integer idx = teamIndex.get(num);
                if (idx != null) { redIdx.add(idx); matchCounts[idx]++; }
            }
            for (int num : m.blueTeams) {
                Integer idx = teamIndex.get(num);
                if (idx != null) { blueIdx.add(idx); matchCounts[idx]++; }
            }
            if (redIdx.isEmpty() || blueIdx.isEmpty()) continue;

            int[] redArr = new int[redIdx.size()];
            for (int i = 0; i < redIdx.size(); i++) redArr[i] = redIdx.get(i);
            int[] blueArr = new int[blueIdx.size()];
            for (int i = 0; i < blueIdx.size(); i++) blueArr[i] = blueIdx.get(i);

            ownIndicesList.add(redArr); oppIndicesList.add(blueArr);
            rawOwnScores.add(m.redScoreNp); rawOppScores.add(m.blueScoreNp);
            rawOwnFouls.add(m.redFoulsCommitted);

            ownIndicesList.add(blueArr); oppIndicesList.add(redArr);
            rawOwnScores.add(m.blueScoreNp); rawOppScores.add(m.redScoreNp);
            rawOwnFouls.add(m.blueFoulsCommitted);
        }
        List<RawTeamResult> results = new ArrayList<>();
        int nRows = ownIndicesList.size();
        if (nRows == 0 || nTeams == 0) {
            for (int num : teamList) {
                results.add(new RawTeamResult(0, num, teamNames.get(num), teamCountries.getOrDefault(num, ""), teamRegions.getOrDefault(num, ""), 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0));
            }
            return results;
        }

        double sumOwn = 0.0;
        for (double v : rawOwnScores) sumOwn += v;
        double eventAvg = sumOwn / nRows;

        double[][] equalWeights = new double[nRows][];
        double[] sOwnArr = new double[nRows];
        double[] sOppArr = new double[nRows];
        double[] foulArr = new double[nRows];
        for (int r = 0; r < nRows; r++) {
            equalWeights[r] = new double[ownIndicesList.get(r).length];
            Arrays.fill(equalWeights[r], 1.0);
            sOwnArr[r] = rawOwnScores.get(r);
            sOppArr[r] = rawOppScores.get(r);
            foulArr[r] = rawOwnFouls.get(r);
        }

        double[] oprVec = solveSparseCG(ownIndicesList, equalWeights, sOwnArr, nTeams, lambda);
        double[] dprVec = solveSparseCG(ownIndicesList, equalWeights, sOppArr, nTeams, lambda);
        double[] foulVec = solveSparseCG(ownIndicesList, equalWeights, foulArr, nTeams, lambda);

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

        // Compute per-team score volatility (sigma) and extreme failure (<50% projected) rate
        double[] sqErrorSum = new double[nTeams];
        int[] breakdownCounts = new int[nTeams];

        for (int r = 0; r < nRows; r++) {
            double projOwn = 0.0;
            for (int idx : ownIndicesList.get(r)) projOwn += oprVec[idx];
            double oppDpr = 0.0;
            for (int oppIdx : oppIndicesList.get(r)) oppDpr += dprVec[oppIdx];
            double expectedMatchScore = Math.max(10.0, projOwn + (oppDpr - eventAvg));

            double diff = sOwnArr[r] - expectedMatchScore;
            boolean isBreakdown = sOwnArr[r] < (0.5 * expectedMatchScore);

            for (int idx : ownIndicesList.get(r)) {
                sqErrorSum[idx] += diff * diff;
                if (isBreakdown) breakdownCounts[idx]++;
            }
        }

        for (int i = 0; i < nTeams; i++) {
            int num = teamList.get(i);
            int mCount = matchCounts[i];
            double opr = Math.round(oprVec[i] * 10.0) / 10.0;
            double dpr = Math.round(dprVec[i] * 10.0) / 10.0;
            double efoul = Math.round(Math.max(0.0, foulVec[i]) * 10.0) / 10.0;
            double sigma = mCount > 0 ? Math.round(Math.sqrt(sqErrorSum[i] / mCount) * 10.0) / 10.0 : 0.0;
            double bdRate = mCount > 0 ? Math.round((breakdownCounts[i] * 1000.0 / mCount)) / 10.0 : 0.0;

            results.add(new RawTeamResult(0, num, teamNames.get(num),
                    teamCountries.getOrDefault(num, ""), teamRegions.getOrDefault(num, ""),
                    mCount, opr, dpr, Math.round((opr - dpr) * 10.0) / 10.0, efoul, sigma, bdRate));
        }

        results.sort((a, b) -> Double.compare(b.eaoc, a.eaoc));
        for (int i = 0; i < results.size(); i++) results.get(i).rank = i + 1;
        return results;
    }

    public static class MatchPrediction {
        public final double redScore;
        public final double blueScore;
        public final double redWinProb;
        public final double blueWinProb;

        public MatchPrediction(double redScore, double blueScore, double redWinProb, double blueWinProb) {
            this.redScore = redScore;
            this.blueScore = blueScore;
            this.redWinProb = redWinProb;
            this.blueWinProb = blueWinProb;
        }
    }

    public static MatchPrediction predictMatch(
            RawTeamResult r1, RawTeamResult r2,
            RawTeamResult b1, RawTeamResult b2,
            double leagueAvgAllianceScore) {

        double redOff = r1.eaoc + r2.eaoc;
        double redDef = r1.eadc + r2.eadc;
        double redNet = r1.eanc + r2.eanc;

        double blueOff = b1.eaoc + b2.eaoc;
        double blueDef = b1.eadc + b2.eadc;
        double blueNet = b1.eanc + b2.eanc;

        double netShift = 0.05 * (redNet - blueNet);
        double projRed = Math.max(0.0, redOff + (blueDef - leagueAvgAllianceScore) + netShift);
        double projBlue = Math.max(0.0, blueOff + (redDef - leagueAvgAllianceScore) - netShift);

        double margin = projRed - projBlue;
        double redProb = 1.0 / (1.0 + Math.exp(-margin / 22.0));

        return new MatchPrediction(
            Math.round(projRed * 10.0) / 10.0,
            Math.round(projBlue * 10.0) / 10.0,
            Math.round(redProb * 1000.0) / 10.0,
            Math.round((1.0 - redProb) * 1000.0) / 10.0
        );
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
