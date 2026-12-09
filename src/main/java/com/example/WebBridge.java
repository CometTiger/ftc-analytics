package com.example;

import org.teavm.jso.JSBody;
import org.teavm.jso.JSExport;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSProperty;
import org.teavm.jso.core.JSArrayReader;
import org.teavm.jso.json.JSON;

import java.util.*;

public class WebBridge {

    interface JsPayload extends JSObject {
        @JSProperty JSArrayReader<JsTeam> getTeams();
        @JSProperty JSArrayReader<JsMatch> getMatches();
    }

    interface JsTeam extends JSObject {
        @JSProperty int getNumber();
        @JSProperty String getName();
        @JSProperty String getCountry();
        @JSProperty String getRegion();
    }

    interface JsMatch extends JSObject {
        @JSProperty int[] getRed();
        @JSProperty int[] getBlue();
        @JSProperty double getRedNp();
        @JSProperty double getBlueNp();
    }

    @JSBody(params = { "s" }, script = "return JSON.stringify(s);")
    private static native String escapeJsonString(String s);

    public static void main(String[] args) {}

    @JSExport
    public static String solvePayloadJson(String payloadJson, double lambda) {
        JsPayload payload = JSON.parse(payloadJson).cast();

        Map<Integer, String> names = new LinkedHashMap<>();
        Map<Integer, String> countries = new HashMap<>();
        Map<Integer, String> regions = new HashMap<>();

        JSArrayReader<JsTeam> teams = payload.getTeams();
        for (int i = 0; i < teams.getLength(); i++) {
            JsTeam t = teams.get(i);
            int num = t.getNumber();
            names.put(num, t.getName() != null ? t.getName() : "Team " + num);
            if (t.getCountry() != null) countries.put(num, t.getCountry());
            if (t.getRegion() != null) regions.put(num, t.getRegion());
        }

        List<CoreRatingSolver.MatchInput> matches = new ArrayList<>();
        JSArrayReader<JsMatch> jsMatches = payload.getMatches();
        for (int i = 0; i < jsMatches.getLength(); i++) {
            JsMatch m = jsMatches.get(i);
            matches.add(new CoreRatingSolver.MatchInput(m.getRed(), m.getBlue(), m.getRedNp(), m.getBlueNp(), 0.0, 0.0));

        }

        List<CoreRatingSolver.RawTeamResult> results = CoreRatingSolver.solve(names, countries, regions, matches, lambda);

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < results.size(); i++) {
            CoreRatingSolver.RawTeamResult r = results.get(i);
            if (i > 0) sb.append(",");
            sb.append("{\"rank\":").append(r.rank)
              .append(",\"number\":").append(r.number)
              .append(",\"name\":").append(escapeJsonString(r.name))
              .append(",\"country\":").append(escapeJsonString(r.country))
              .append(",\"region\":").append(escapeJsonString(r.region))
              .append(",\"matches\":").append(r.matches)
              .append(",\"eaoc\":").append(r.eaoc)
              .append(",\"eadc\":").append(r.eadc)
              .append(",\"eanc\":").append(r.eanc)
              .append("}");
        }
        sb.append("]");
        return sb.toString();
    }
        @JSExport
    public static String predictMatchJson(
            double r1Eaoc, double r1Eadc, double r1Eanc,
            double r2Eaoc, double r2Eadc, double r2Eanc,
            double b1Eaoc, double b1Eadc, double b1Eanc,
            double b2Eaoc, double b2Eadc, double b2Eanc,
            double leagueAvgAlliance) {

        CoreRatingSolver.RawTeamResult r1 = new CoreRatingSolver.RawTeamResult(0, 0, "", "", "", 1, r1Eaoc, r1Eadc, r1Eanc, leagueAvgAlliance, leagueAvgAlliance, leagueAvgAlliance);
        CoreRatingSolver.RawTeamResult r2 = new CoreRatingSolver.RawTeamResult(0, 0, "", "", "", 1, r2Eaoc, r2Eadc, r2Eanc, leagueAvgAlliance, leagueAvgAlliance, leagueAvgAlliance);
        CoreRatingSolver.RawTeamResult b1 = new CoreRatingSolver.RawTeamResult(0, 0, "", "", "", 1, b1Eaoc, b1Eadc, b1Eanc, leagueAvgAlliance, leagueAvgAlliance, leagueAvgAlliance);
        CoreRatingSolver.RawTeamResult b2 = new CoreRatingSolver.RawTeamResult(0, 0, "", "", "", 1, b2Eaoc, b2Eadc, b2Eanc, leagueAvgAlliance, leagueAvgAlliance, leagueAvgAlliance);

        CoreRatingSolver.MatchPrediction p = CoreRatingSolver.predictMatch(r1, r2, b1, b2, leagueAvgAlliance);
        return "{\"redScore\":" + p.redScore + ",\"blueScore\":" + p.blueScore
             + ",\"redWinProb\":" + p.redWinProb + ",\"blueWinProb\":" + p.blueWinProb + "}";
    }

}
