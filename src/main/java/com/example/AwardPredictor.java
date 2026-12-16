package com.example;

import java.util.*;

public class AwardPredictor {

    public static class PriorAward {
        public final int teamNumber;
        public final String type;
        public final int placement;
        public final boolean isCurrentSeason;

        public PriorAward(int teamNumber, String type, int placement, boolean isCurrentSeason) {
            this.teamNumber = teamNumber;
            this.type = type != null ? type : "";
            this.placement = placement;
            this.isCurrentSeason = isCurrentSeason;
        }
    }

    public static class AwardContender {
        public final String awardName;
        public final int top1Team;
        public final String top1Name;
        public final String top1Prob;
        public final String runnerUpSummary;

        public AwardContender(String awardName, int top1Team, String top1Name, String top1Prob, String runnerUpSummary) {
            this.awardName = awardName;
            this.top1Team = top1Team;
            this.top1Name = top1Name;
            this.top1Prob = top1Prob;
            this.runnerUpSummary = runnerUpSummary;
        }
    }

    private static class TeamAwardHistory {
        final Map<String, Double> weightedCatScore = new HashMap<>();
        double totalInspireScore = 0.0;
        double totalOtherScore = 0.0;

        void record(PriorAward a) {
            String lower = a.type.toLowerCase(Locale.ROOT);
            if (lower.contains("alliance") || lower.contains("winner") || lower.contains("finalist") || lower.contains("topranked")) {
                return;
            }
            double recencyWeight = a.isCurrentSeason ? 1.0 : 0.55;
            double placeWeight = switch (a.placement) {
                case 1 -> 1.0;
                case 2 -> 0.75;
                case 3 -> 0.55;
                default -> 0.45;
            };
            double w = recencyWeight * placeWeight;

            if (lower.contains("inspire")) {
                totalInspireScore += w;
                weightedCatScore.merge("Inspire", w, Double::sum);
            } else if (lower.contains("think")) {
                totalOtherScore += w;
                weightedCatScore.merge("Think", w, Double::sum);
            } else if (lower.contains("connect")) {
                totalOtherScore += w;
                weightedCatScore.merge("Connect", w, Double::sum);
            } else if (lower.contains("reach")) {
                totalOtherScore += w;
                weightedCatScore.merge("Reach", w, Double::sum);
            } else if (lower.contains("sustain")) {
                totalOtherScore += w;
                weightedCatScore.merge("Sustain", w, Double::sum);
            } else if (lower.contains("motivate")) {
                totalOtherScore += w;
                weightedCatScore.merge("Reach", w * 0.85, Double::sum);
                weightedCatScore.merge("Sustain", w * 0.85, Double::sum);
            } else if (lower.contains("innovate")) {
                totalOtherScore += w;
                weightedCatScore.merge("Innovate", w, Double::sum);
            } else if (lower.contains("design")) {
                totalOtherScore += w;
                weightedCatScore.merge("Design", w, Double::sum);
            } else if (lower.contains("control")) {
                totalOtherScore += w;
                weightedCatScore.merge("Control", w, Double::sum);
            }
        }
    }

    private static final String[] AWARD_SLOTS = {
        "Inspire Award (1st Place)",
        "Inspire Award (2nd Place)",
        "Inspire Award (3rd Place)",
        "Think Award",
        "Connect Award",
        "Innovate Award",
        "Design Award",
        "Reach Award",
        "Sustain Award",
        "Control Award"
    };

    private static String baseCategory(String slotName) {
        if (slotName.startsWith("Inspire")) return "Inspire";
        return slotName.replace(" Award", "");
    }

    public static List<AwardContender> predictEventAwards(
            List<CoreRatingSolver.RawTeamResult> rawRatings,
            List<PriorAward> priors) {

        if (rawRatings == null || rawRatings.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, TeamAwardHistory> historyMap = new HashMap<>();
        if (priors != null) {
            for (PriorAward p : priors) {
                historyMap.computeIfAbsent(p.teamNumber, k -> new TeamAwardHistory()).record(p);
            }
        }

        int n = rawRatings.size();
        double meanEaoc = rawRatings.stream().mapToDouble(r -> r.eaoc).average().orElse(0.0);
        double stdEaoc = Math.max(1.0, Math.sqrt(rawRatings.stream()
                .mapToDouble(r -> Math.pow(r.eaoc - meanEaoc, 2)).average().orElse(1.0)));

        double meanEanc = rawRatings.stream().mapToDouble(r -> r.eanc).average().orElse(0.0);
        double stdEanc = Math.max(1.0, Math.sqrt(rawRatings.stream()
                .mapToDouble(r -> Math.pow(r.eanc - meanEanc, 2)).average().orElse(1.0)));

        double meanSigma = rawRatings.stream().mapToDouble(r -> r.sigma).average().orElse(0.0);
        double stdSigma = Math.max(1.0, Math.sqrt(rawRatings.stream()
                .mapToDouble(r -> Math.pow(r.sigma - meanSigma, 2)).average().orElse(1.0)));

        String[] categories = {"Inspire", "Think", "Connect", "Innovate", "Design", "Reach", "Sustain", "Control"};
        Map<String, double[]> baseScores = new HashMap<>();
        for (String cat : categories) {
            double[] arr = new double[n];
            for (int i = 0; i < n; i++) {
                CoreRatingSolver.RawTeamResult r = rawRatings.get(i);
                TeamAwardHistory h = historyMap.getOrDefault(r.number, new TeamAwardHistory());
                arr[i] = computeBaseScore(cat, r, h, meanEaoc, stdEaoc, meanEanc, stdEanc, meanSigma, stdSigma);
            }
            baseScores.put(cat, arr);
        }

        int numSims = 5000;
        Random rng = new Random(42L);
        int numSlots = Math.min(AWARD_SLOTS.length, n);
        int[][] winCounts = new int[numSlots][n];

        for (int sim = 0; sim < numSims; sim++) {
            boolean[] alreadyWon = new boolean[n];

            for (int s = 0; s < numSlots; s++) {
                String cat = baseCategory(AWARD_SLOTS[s]);
                double[] scores = baseScores.get(cat);

                int bestIdx = -1;
                double bestSampled = Double.NEGATIVE_INFINITY;

                for (int i = 0; i < n; i++) {
                    if (alreadyWon[i]) continue;
                    double u = Math.max(1e-9, Math.min(1.0 - 1e-9, rng.nextDouble()));
                    double gumbelNoise = -Math.log(-Math.log(u)) * 0.85;
                    double sampled = scores[i] + gumbelNoise;
                    if (sampled > bestSampled) {
                        bestSampled = sampled;
                        bestIdx = i;
                    }
                }

                if (bestIdx >= 0) {
                    alreadyWon[bestIdx] = true;
                    winCounts[s][bestIdx]++;
                }
            }
        }

        List<AwardContender> results = new ArrayList<>();
        Set<Integer> assignedTeams = new HashSet<>();

        for (int s = 0; s < numSlots; s++) {
            String slotName = AWARD_SLOTS[s];
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < n; i++) order.add(i);
            final int slotIdx = s;
            order.sort((a, b) -> Integer.compare(winCounts[slotIdx][b], winCounts[slotIdx][a]));

            int winnerIdx = order.get(0);
            for (int idx : order) {
                if (!assignedTeams.contains(idx)) {
                    winnerIdx = idx;
                    break;
                }
            }
            assignedTeams.add(winnerIdx);

            List<String> runners = new ArrayList<>();
            for (int idx : order) {
                if (idx == winnerIdx || assignedTeams.contains(idx)) continue;
                CoreRatingSolver.RawTeamResult rTeam = rawRatings.get(idx);
                double rPct = (winCounts[s][idx] * 100.0) / numSims;
                runners.add(String.format(Locale.US, "%d %s (%.1f%%)", rTeam.number, rTeam.name, rPct));
                if (runners.size() == 2) break;
            }

            CoreRatingSolver.RawTeamResult winTeam = rawRatings.get(winnerIdx);
            double winPct = (winCounts[s][winnerIdx] * 100.0) / numSims;
            String probStr = String.format(Locale.US, "%.1f", winPct);
            String runnerSummary = runners.isEmpty() ? "—" : String.join("   •   ", runners);

            results.add(new AwardContender(
                    slotName,
                    winTeam.number,
                    winTeam.name,
                    probStr,
                    runnerSummary
            ));
        }

        return results;
    }

    private static double computeBaseScore(
            String category,
            CoreRatingSolver.RawTeamResult r,
            TeamAwardHistory h,
            double meanEaoc, double stdEaoc,
            double meanEanc, double stdEanc,
            double meanSigma, double stdSigma) {

        double zEaoc = (r.eaoc - meanEaoc) / stdEaoc;
        double zEanc = (r.eanc - meanEanc) / stdEanc;
        double zConsistency = -((r.sigma - meanSigma) / stdSigma) - (r.breakdownRate * 2.0);

        double priorCat = h.weightedCatScore.getOrDefault(category, 0.0);
        double priorInspire = h.totalInspireScore;
        double priorOther = h.totalOtherScore;

        return switch (category) {
            case "Inspire" ->
                1.05 * zEaoc + 0.45 * zEanc + 0.25 * zConsistency + 2.45 * priorInspire + 1.05 * priorOther;
            case "Think" ->
                0.65 * zEaoc + 0.35 * zEanc + 2.55 * priorCat + 0.90 * priorInspire + 0.45 * priorOther;
            case "Connect" ->
                0.35 * zEaoc + 2.80 * priorCat + 0.85 * priorInspire + 0.40 * priorOther;
            case "Innovate" ->
                0.85 * zEaoc + 0.45 * zEanc + 2.55 * priorCat + 0.70 * priorInspire;
            case "Design" ->
                0.75 * zEaoc + 0.40 * zEanc + 2.55 * priorCat + 0.60 * priorInspire;
            case "Reach" ->
                0.30 * zEaoc + 2.80 * priorCat + 0.85 * priorInspire + 0.40 * priorOther;
            case "Sustain" ->
                0.35 * zEaoc + 2.80 * priorCat + 0.85 * priorInspire + 0.45 * priorOther;
            case "Control" ->
                0.95 * zEaoc + 0.65 * zConsistency + 2.70 * priorCat + 0.50 * priorInspire;
            default -> zEaoc;
        };
    }
}

