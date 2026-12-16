package com.example;

import com.example.CoreRatingSolver.RawTeamResult;
import java.util.*;

public class EventSimulator {

    public static class ScheduledMatch {
        public final boolean isQual;
        public final boolean played;
        public final int[] redTeams;
        public final int[] blueTeams;
        public final double redScore;
        public final double blueScore;
        public final double redScoreNp;
        public final double blueScoreNp;

        public ScheduledMatch(boolean isQual, boolean played, int[] redTeams, int[] blueTeams,
                              double redScore, double blueScore, double redScoreNp, double blueScoreNp) {
            this.isQual = isQual;
            this.played = played;
            this.redTeams = redTeams;
            this.blueTeams = blueTeams;
            this.redScore = redScore;
            this.blueScore = blueScore;
            this.redScoreNp = redScoreNp;
            this.blueScoreNp = blueScoreNp;
        }
    }

    public static class OutcomeSummary {
        public final int rank;
        public final String championAlliance;
        public final String finalistAlliance;
        public final double probability;

        public OutcomeSummary(int rank, String championAlliance, String finalistAlliance, double probability) {
            this.rank = rank;
            this.championAlliance = championAlliance;
            this.finalistAlliance = finalistAlliance;
            this.probability = probability;
        }
    }

    public static class TeamOddsRow {
        public final int number;
        public final String name;
        public final double avgSeed;
        public final double finalsPct;
        public final double winPct;

        public TeamOddsRow(int number, String name, double avgSeed, double finalsPct, double winPct) {
            this.number = number;
            this.name = name;
            this.avgSeed = avgSeed;
            this.finalsPct = finalsPct;
            this.winPct = winPct;
        }
    }

    public static class SimulationReport {
        public final List<OutcomeSummary> top3Outcomes;
        public final List<TeamOddsRow> teamOdds;
        public final int trials;

        public SimulationReport(List<OutcomeSummary> top3Outcomes, List<TeamOddsRow> teamOdds, int trials) {
            this.top3Outcomes = top3Outcomes;
            this.teamOdds = teamOdds;
            this.trials = trials;
        }
    }

    public static SimulationReport simulateEvent(
            List<RawTeamResult> ratings,
            List<ScheduledMatch> matches,
            double leagueAvgAlliance,
            int trials) {

        Map<Integer, RawTeamResult> ratingMap = new LinkedHashMap<>();
        for (RawTeamResult r : ratings) ratingMap.put(r.number, r);
        List<Integer> allTeams = new ArrayList<>(ratingMap.keySet());
        if (allTeams.size() < 4) {
            return new SimulationReport(Collections.emptyList(), Collections.emptyList(), trials);
        }

        // Precompute base RP & TBP1 from already-played Quals matches
        Map<Integer, Integer> baseRp = new HashMap<>();
        Map<Integer, Double> baseTbp = new HashMap<>();
        List<ScheduledMatch> unplayedQuals = new ArrayList<>();

        for (int num : allTeams) {
            baseRp.put(num, 0);
            baseTbp.put(num, 0.0);
        }

        for (ScheduledMatch m : matches) {
            if (!m.isQual) continue;
            if (m.played) {
                awardQualPoints(m.redTeams, m.blueTeams, m.redScore, m.blueScore, m.redScoreNp, m.blueScoreNp, baseRp, baseTbp);
            } else {
                unplayedQuals.add(m);
            }
        }

        Map<String, Integer> outcomeCounts = new HashMap<>();
        Map<Integer, Integer> seedSums = new HashMap<>();
        Map<Integer, Integer> finalsCounts = new HashMap<>();
        Map<Integer, Integer> winCounts = new HashMap<>();
        for (int num : allTeams) {
            seedSums.put(num, 0);
            finalsCounts.put(num, 0);
            winCounts.put(num, 0);
        }

        Random rng = new Random(42L + allTeams.size() * 997L);

        for (int t = 0; t < trials; t++) {
            Map<Integer, Integer> rp = new HashMap<>(baseRp);
            Map<Integer, Double> tbp = new HashMap<>(baseTbp);

            for (ScheduledMatch qm : unplayedQuals) {
                double[] sim = sampleMatchScores(qm.redTeams, qm.blueTeams, ratingMap, leagueAvgAlliance, rng);
                awardQualPoints(qm.redTeams, qm.blueTeams, sim[0], sim[1], sim[2], sim[3], rp, tbp);
            }

            // Rank teams by RP descending, then TBP1 descending, then eAOC
            List<Integer> seeded = new ArrayList<>(allTeams);
            seeded.sort((a, b) -> {
                int cmpRp = Integer.compare(rp.getOrDefault(b, 0), rp.getOrDefault(a, 0));
                if (cmpRp != 0) return cmpRp;
                int cmpTbp = Double.compare(tbp.getOrDefault(b, 0.0), tbp.getOrDefault(a, 0.0));
                if (cmpTbp != 0) return cmpTbp;
                return Double.compare(ratingMap.get(b).eaoc, ratingMap.get(a).eaoc);
            });

            for (int i = 0; i < seeded.size(); i++) {
                int num = seeded.get(i);
                seedSums.put(num, seedSums.get(num) + (i + 1));
            }

            // Form Top 4 Alliances (each captain picks highest available eANC)
            int[][] alliances = formTop4Alliances(seeded, ratingMap);

            // Simulate 4-Alliance Double Elimination Bracket
            int[] finalResult = simulateDoubleElim4(alliances, ratingMap, leagueAvgAlliance, rng);
            int champIdx = finalResult[0];
            int runnerUpIdx = finalResult[1];

            int[] champTeams = alliances[champIdx];
            int[] runnerUpTeams = alliances[runnerUpIdx];

            for (int num : champTeams) {
                winCounts.put(num, winCounts.get(num) + 1);
                finalsCounts.put(num, finalsCounts.get(num) + 1);
            }
            for (int num : runnerUpTeams) {
                finalsCounts.put(num, finalsCounts.get(num) + 1);
            }

            String key = formatAlliance(champTeams) + " def. " + formatAlliance(runnerUpTeams);
            outcomeCounts.put(key, outcomeCounts.getOrDefault(key, 0) + 1);
        }
        // Sort Top 3 Most Likely Event Outcomes
        List<Map.Entry<String, Integer>> sortedOutcomes = new ArrayList<>(outcomeCounts.entrySet());
        sortedOutcomes.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        List<OutcomeSummary> top3 = new ArrayList<>();
        for (int i = 0; i < Math.min(3, sortedOutcomes.size()); i++) {
            var e = sortedOutcomes.get(i);
            String[] parts = e.getKey().split(" def\\. ");
            double pct = Math.round((e.getValue() * 1000.0 / trials)) / 10.0;
            top3.add(new OutcomeSummary(i + 1, parts[0], parts.length > 1 ? parts[1] : "—", pct));
        }

        // Build per-team odds table sorted by Championship % descending
        List<TeamOddsRow> teamRows = new ArrayList<>();
        for (int num : allTeams) {
            double avgSeed = Math.round((seedSums.get(num) * 10.0 / trials)) / 10.0;
            double fPct = Math.round((finalsCounts.get(num) * 1000.0 / trials)) / 10.0;
            double wPct = Math.round((winCounts.get(num) * 1000.0 / trials)) / 10.0;
            teamRows.add(new TeamOddsRow(num, ratingMap.get(num).name, avgSeed, fPct, wPct));
        }
        teamRows.sort((a, b) -> {
            int cmpW = Double.compare(b.winPct, a.winPct);
            if (cmpW != 0) return cmpW;
            int cmpF = Double.compare(b.finalsPct, a.finalsPct);
            if (cmpF != 0) return cmpF;
            return Double.compare(a.avgSeed, b.avgSeed);
        });

        return new SimulationReport(top3, teamRows, trials);
    }

    private static void awardQualPoints(int[] red, int[] blue, double rTot, double bTot, double rNp, double bNp,
                                        Map<Integer, Integer> rp, Map<Integer, Double> tbp) {
        int rPoints = rTot > bTot ? 2 : (rTot == bTot ? 1 : 0);
        int bPoints = bTot > rTot ? 2 : (rTot == bTot ? 1 : 0);
        double tbp1 = Math.min(rNp, bNp);

        for (int num : red) {
            rp.put(num, rp.getOrDefault(num, 0) + rPoints);
            tbp.put(num, tbp.getOrDefault(num, 0.0) + tbp1);
        }
        for (int num : blue) {
            rp.put(num, rp.getOrDefault(num, 0) + bPoints);
            tbp.put(num, tbp.getOrDefault(num, 0.0) + tbp1);
        }
    }

    private static int[][] formTop4Alliances(List<Integer> seeded, Map<Integer, RawTeamResult> ratingMap) {
        Set<Integer> picked = new HashSet<>();
        int[][] alliances = new int[4][2];

        for (int a = 0; a < 4; a++) {
            int captain = -1;
            for (int num : seeded) {
                if (!picked.contains(num)) { captain = num; break; }
            }
            picked.add(captain);

            int partner = -1;
            double bestEanc = -1e9;
            for (int num : seeded) {
                if (picked.contains(num)) continue;
                double val = ratingMap.get(num).eanc;
                if (val > bestEanc) { bestEanc = val; partner = num; }
            }
            if (partner != -1) picked.add(partner);
            alliances[a] = partner != -1 ? new int[]{captain, partner} : new int[]{captain};
        }
        return alliances;
    }

    // Returns [championAllianceIdx, runnerUpAllianceIdx]
    private static int[] simulateDoubleElim4(int[][] al, Map<Integer, RawTeamResult> ratingMap,
                                             double leagueAvg, Random rng) {
        // Upper Round 1: M1 (Seed 1 vs Seed 4), M2 (Seed 2 vs Seed 3)
        int m1Win = playHeadToHead(al[0], al[3], 0, 3, ratingMap, leagueAvg, rng);
        int m1Loss = (m1Win == 0) ? 3 : 0;

        int m2Win = playHeadToHead(al[1], al[2], 1, 2, ratingMap, leagueAvg, rng);
        int m2Loss = (m2Win == 1) ? 2 : 1;

        // Upper Final (M4): m1Win vs m2Win
        int upperChamp = playHeadToHead(al[m1Win], al[m2Win], m1Win, m2Win, ratingMap, leagueAvg, rng);
        int upperDrop = (upperChamp == m1Win) ? m2Win : m1Win;

        // Lower Round 1 (M3): m1Loss vs m2Loss
        int lowerSemiWin = playHeadToHead(al[m1Loss], al[m2Loss], m1Loss, m2Loss, ratingMap, leagueAvg, rng);

        // Lower Final (M5): upperDrop vs lowerSemiWin
        int lowerChamp = playHeadToHead(al[upperDrop], al[lowerSemiWin], upperDrop, lowerSemiWin, ratingMap, leagueAvg, rng);

        // Grand Final (M6, with bracket reset if lowerChamp beats undefeated upperChamp)
        int gf1 = playHeadToHead(al[upperChamp], al[lowerChamp], upperChamp, lowerChamp, ratingMap, leagueAvg, rng);
        if (gf1 == upperChamp) {
            return new int[]{upperChamp, lowerChamp};
        }
        int gf2 = playHeadToHead(al[upperChamp], al[lowerChamp], upperChamp, lowerChamp, ratingMap, leagueAvg, rng);
        return (gf2 == upperChamp) ? new int[]{upperChamp, lowerChamp} : new int[]{lowerChamp, upperChamp};
    }

    private static int playHeadToHead(int[] red, int[] blue, int redIdx, int blueIdx,
                                      Map<Integer, RawTeamResult> ratingMap, double leagueAvg, Random rng) {
        double[] s = sampleMatchScores(red, blue, ratingMap, leagueAvg, rng);
        if (s[0] > s[1]) return redIdx;
        if (s[1] > s[0]) return blueIdx;
        return rng.nextBoolean() ? redIdx : blueIdx;
    }

    // Returns [redTotal, blueTotal, redNp, blueNp]
    private static double[] sampleMatchScores(int[] red, int[] blue, Map<Integer, RawTeamResult> ratingMap,
                                              double leagueAvg, Random rng) {
        double rOff = 0, rDef = 0, rNet = 0, rFoul = 0, rSqSig = 0;
        double bOff = 0, bDef = 0, bNet = 0, bFoul = 0, bSqSig = 0;
        double bdLoss = 1.0 - CoreRatingSolver.BREAKDOWN_THRESHOLD;

        double rBdDrop = 0, bBdDrop = 0;
        for (int num : red) {
            RawTeamResult r = ratingMap.get(num);
            if (r == null) continue;
            double pBd = Math.min(0.60, r.breakdownRate / 100.0);
            double healthy = r.eaoc / Math.max(0.5, 1.0 - bdLoss * pBd);
            rOff += healthy; rDef += r.eadc; rNet += r.eanc; rFoul += r.efoul;
            rSqSig += r.sigma * r.sigma;
            if (rng.nextDouble() < pBd) rBdDrop += bdLoss * healthy;
        }
        for (int num : blue) {
            RawTeamResult b = ratingMap.get(num);
            if (b == null) continue;
            double pBd = Math.min(0.60, b.breakdownRate / 100.0);
            double healthy = b.eaoc / Math.max(0.5, 1.0 - bdLoss * pBd);
            bOff += healthy; bDef += b.eadc; bNet += b.eanc; bFoul += b.efoul;
            bSqSig += b.sigma * b.sigma;
            if (rng.nextDouble() < pBd) bBdDrop += bdLoss * healthy;
        }

        double shift = 0.05 * (rNet - bNet);
        double rSigma = Math.max(8.0, Math.sqrt(rSqSig) * 0.75);
        double bSigma = Math.max(8.0, Math.sqrt(bSqSig) * 0.75);

        double rNp = Math.max(0.0, rOff + (bDef - leagueAvg) + shift + rng.nextGaussian() * rSigma - rBdDrop);
        double bNp = Math.max(0.0, bOff + (rDef - leagueAvg) - shift + rng.nextGaussian() * bSigma - bBdDrop);

        double rTot = rNp + Math.max(0.0, bFoul) * (0.5 + rng.nextDouble());
        double bTot = bNp + Math.max(0.0, rFoul) * (0.5 + rng.nextDouble());
        return new double[]{rTot, bTot, rNp, bNp};
    }

    private static String formatAlliance(int[] nums) {
        if (nums.length >= 2) return nums[0] + " & " + nums[1];
        return nums.length == 1 ? String.valueOf(nums[0]) : "—";
    }
        public static List<ScheduledMatch> generateRandomQualSchedule(List<Integer> teamNumbers, int matchesPerTeam) {
        List<ScheduledMatch> schedule = new ArrayList<>();
        int n = teamNumbers.size();
        if (n < 4) return schedule;

        Random rng = new Random(12345L + n);
        List<Integer> pool = new ArrayList<>();
        for (int r = 0; r < matchesPerTeam; r++) {
            List<Integer> round = new ArrayList<>(teamNumbers);
            Collections.shuffle(round, rng);
            pool.addAll(round);
        }

        for (int i = 0; i + 3 < pool.size(); i += 4) {
            int[] red = new int[]{pool.get(i), pool.get(i + 1)};
            int[] blue = new int[]{pool.get(i + 2), pool.get(i + 3)};
            schedule.add(new ScheduledMatch(true, false, red, blue, 0, 0, 0, 0));
        }
        return schedule;
    }

}
