package com.example;

import java.util.*;

public class CoreRatingSolver {

    public static final double CREDIT_SHARE_BLEND = 0.45;
    public static final double BREAKDOWN_THRESHOLD = 0.65;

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

        ReliabilityStats rel = computeReliabilityProfiles(
                ownIndicesList, oppIndicesList, sOwnArr, oprVec, dprVec, matchCounts, nTeams, eventAvg);

        for (int i = 0; i < nTeams; i++) {
            int num = teamList.get(i);
            double opr = Math.round(oprVec[i] * 10.0) / 10.0;
            double dpr = Math.round(dprVec[i] * 10.0) / 10.0;
            double efoul = Math.round(Math.max(0.0, foulVec[i]) * 10.0) / 10.0;

            results.add(new RawTeamResult(0, num, teamNames.get(num),
                    teamCountries.getOrDefault(num, ""), teamRegions.getOrDefault(num, ""),
                    matchCounts[i], opr, dpr, Math.round((opr - dpr) * 10.0) / 10.0,
                    efoul, rel.sigma[i], rel.breakdownRate[i]));
        }

        results.sort((a, b) -> Double.compare(b.eaoc, a.eaoc));
        for (int i = 0; i < results.size(); i++) results.get(i).rank = i + 1;
        return results;
    }

    private static class ReliabilityStats {
        final double[] sigma;
        final double[] breakdownRate;

        ReliabilityStats(double[] sigma, double[] breakdownRate) {
            this.sigma = sigma;
            this.breakdownRate = breakdownRate;
        }
    }

    private static ReliabilityStats computeReliabilityProfiles(
            List<int[]> ownIndicesList, List<int[]> oppIndicesList,
            double[] sOwnArr, double[] oprVec, double[] dprVec,
            int[] matchCounts, int nTeams, double eventAvg) {

        int nRows = sOwnArr.length;

        @SuppressWarnings("unchecked")
        List<Integer>[] teamRowHistory = new List[nTeams];
        for (int i = 0; i < nTeams; i++) teamRowHistory[i] = new ArrayList<>();
        int[] rowPosInTeam = new int[nRows * 3];

        for (int r = 0; r < nRows; r++) {
            int[] partners = ownIndicesList.get(r);
            for (int p = 0; p < partners.length; p++) {
                int idx = partners[p];
                if (p < 3) rowPosInTeam[r * 3 + p] = teamRowHistory[idx].size();
                teamRowHistory[idx].add(r);
            }
        }

        double[] rowPerfRatio = new double[nRows];
        for (int r = 0; r < nRows; r++) {
            double projOwn = 0.0;
            for (int idx : ownIndicesList.get(r)) projOwn += oprVec[idx];
            double oppDpr = 0.0;
            for (int oppIdx : oppIndicesList.get(r)) oppDpr += dprVec[oppIdx];
            rowPerfRatio[r] = sOwnArr[r] / Math.max(10.0, projOwn + (oppDpr - eventAvg));
        }

        double[] priorBdProb = new double[nTeams];
        Arrays.fill(priorBdProb, 0.05);
        double[] weightedSqErr = new double[nTeams];
        double[] weightedBreakdowns = new double[nTeams];
        double[] weightSums = new double[nTeams];

        for (int blamePass = 0; blamePass < 3; blamePass++) {
            double[] rollingEaoc = new double[nTeams];
            int[] seenMatches = new int[nTeams];
            Arrays.fill(weightedSqErr, 0.0);
            Arrays.fill(weightedBreakdowns, 0.0);
            Arrays.fill(weightSums, 0.0);

            for (int r = 0; r < nRows; r++) {
                int[] partners = ownIndicesList.get(r);
                double oppDpr = 0.0;
                for (int oppIdx : oppIndicesList.get(r)) oppDpr += dprVec[oppIdx];
                double oppAdjustment = oppDpr - eventAvg;

                double impliedAllianceOffense = Math.max(5.0, sOwnArr[r] - oppAdjustment);
                for (int idx : partners) {
                    if (seenMatches[idx] == 0) rollingEaoc[idx] = impliedAllianceOffense / partners.length;
                }

                double projOwn = 0.0;
                for (int idx : partners) projOwn += rollingEaoc[idx];
                double expectedMatchScore = Math.max(10.0, projOwn + oppAdjustment);

                double diff = sOwnArr[r] - expectedMatchScore;
                boolean isBreakdown = sOwnArr[r] < (BREAKDOWN_THRESHOLD * expectedMatchScore);

                double[] rawBlame = new double[partners.length];
                double sumBlame = 0.0;

                for (int p = 0; p < partners.length; p++) {
                    int idx = partners[p];
                    double share = (projOwn > 1.0) ? (rollingEaoc[idx] / projOwn) : (1.0 / partners.length);

                    double streakMult = 1.0;
                    if (p < 3) {
                        int histPos = rowPosInTeam[r * 3 + p];
                        List<Integer> hist = teamRowHistory[idx];
                        if (histPos > 0) {
                            double prev = rowPerfRatio[hist.get(histPos - 1)];
                            streakMult *= (prev < BREAKDOWN_THRESHOLD) ? 2.2 : (prev < 0.82 ? 1.45 : 1.0);
                        }
                        if (histPos + 1 < hist.size()) {
                            double next = rowPerfRatio[hist.get(histPos + 1)];
                            streakMult *= (next < BREAKDOWN_THRESHOLD) ? 2.2 : (next < 0.82 ? 1.45 : 1.0);
                        }
                    }

                    rawBlame[p] = Math.max(0.05, share) * (priorBdProb[idx] + 0.02) * streakMult;
                    sumBlame += rawBlame[p];
                }

                for (int p = 0; p < partners.length; p++) {
                    int idx = partners[p];
                    int matchesAgo = Math.max(0, matchCounts[idx] - seenMatches[idx] - 1);
                    double recencyWeight = Math.pow(0.90, matchesAgo);
                    double blameWeight = sumBlame > 0 ? (rawBlame[p] / sumBlame) : (1.0 / partners.length);

                    weightedSqErr[idx] += recencyWeight * (0.35 + 0.65 * blameWeight) * (diff * diff);
                    if (isBreakdown) weightedBreakdowns[idx] += recencyWeight * blameWeight;
                    weightSums[idx] += recencyWeight;
                    seenMatches[idx]++;

                    if (!isBreakdown) {
                        double targetShare = (oprVec[idx] > 1.0) ? (oprVec[idx] / Math.max(1.0, projOwn)) : (1.0 / partners.length);
                        double observedRobotOffense = impliedAllianceOffense * Math.min(0.85, Math.max(0.15, targetShare));
                        rollingEaoc[idx] = 0.75 * rollingEaoc[idx] + 0.25 * observedRobotOffense;
                    }
                }
            }

            for (int i = 0; i < nTeams; i++) {
                if (weightSums[i] > 0) {
                    priorBdProb[i] = Math.min(0.65, Math.max(0.01, weightedBreakdowns[i] / weightSums[i]));
                }
            }
        }

        double[] sigma = new double[nTeams];
        double[] bdRate = new double[nTeams];
        for (int i = 0; i < nTeams; i++) {
            if (weightSums[i] > 0) {
                sigma[i] = Math.round(Math.sqrt(weightedSqErr[i] / weightSums[i]) * 10.0) / 10.0;
                bdRate[i] = Math.round((weightedBreakdowns[i] * 1000.0 / weightSums[i])) / 10.0;
            }
        }

        return new ReliabilityStats(sigma, bdRate);
    }
public static class MatchPrediction {
        public final double redScore;
        public final double blueScore;
        public final double redFoulsAwarded;
        public final double blueFoulsAwarded;
        public final double redWinProb;
        public final double blueWinProb;

        public MatchPrediction(double redScore, double blueScore,
                               double redFoulsAwarded, double blueFoulsAwarded,
                               double redWinProb, double blueWinProb) {
            this.redScore = redScore;
            this.blueScore = blueScore;
            this.redFoulsAwarded = redFoulsAwarded;
            this.blueFoulsAwarded = blueFoulsAwarded;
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
        double baseRedNp = Math.max(0.0, redOff + (blueDef - leagueAvgAllianceScore) + netShift);
        double baseBlueNp = Math.max(0.0, blueOff + (redDef - leagueAvgAllianceScore) - netShift);

        double redFoulBonus = Math.max(0.0, b1.efoul + b2.efoul);
        double blueFoulBonus = Math.max(0.0, r1.efoul + r2.efoul);

        long seed = ((long) r1.number * 31 + r2.number) * 31 + ((long) b1.number * 31 + b2.number);
        Random rng = new Random(seed);

        int trials = 2000;
        int redWins = 0;
        double sumRedTotal = 0.0;
        double sumBlueTotal = 0.0;

        double redSigma = Math.max(8.0, Math.hypot(r1.sigma, r2.sigma) * 0.75);
        double blueSigma = Math.max(8.0, Math.hypot(b1.sigma, b2.sigma) * 0.75);

        double pBdR1 = Math.min(0.60, r1.breakdownRate / 100.0);
        double pBdR2 = Math.min(0.60, r2.breakdownRate / 100.0);
        double pBdB1 = Math.min(0.60, b1.breakdownRate / 100.0);
        double pBdB2 = Math.min(0.60, b2.breakdownRate / 100.0);

        double breakdownLoss = 1.0 - BREAKDOWN_THRESHOLD;

        for (int t = 0; t < trials; t++) {
            double rScore = baseRedNp + rng.nextGaussian() * redSigma;
            if (rng.nextDouble() < pBdR1) rScore -= breakdownLoss * r1.eaoc;
            if (rng.nextDouble() < pBdR2) rScore -= breakdownLoss * r2.eaoc;
            rScore = Math.max(0.0, rScore) + redFoulBonus * (0.5 + rng.nextDouble());

            double bScore = baseBlueNp + rng.nextGaussian() * blueSigma;
            if (rng.nextDouble() < pBdB1) bScore -= breakdownLoss * b1.eaoc;
            if (rng.nextDouble() < pBdB2) bScore -= breakdownLoss * b2.eaoc;
            bScore = Math.max(0.0, bScore) + blueFoulBonus * (0.5 + rng.nextDouble());

            sumRedTotal += rScore;
            sumBlueTotal += bScore;
            if (rScore > bScore) redWins++;
            else if (rScore == bScore && rng.nextBoolean()) redWins++;
        }

        double redProb = (redWins * 1000.0 / trials) / 10.0;
        return new MatchPrediction(
            Math.round((sumRedTotal / trials) * 10.0) / 10.0,
            Math.round((sumBlueTotal / trials) * 10.0) / 10.0,
            Math.round(redFoulBonus * 10.0) / 10.0,
            Math.round(blueFoulBonus * 10.0) / 10.0,
            Math.round(redProb * 10.0) / 10.0,
            Math.round((100.0 - redProb) * 10.0) / 10.0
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