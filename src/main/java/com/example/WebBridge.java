package com.example;

import com.google.gson.*;
import org.teavm.jso.JSExport;

import java.util.*;

public class WebBridge {

    public static void main(String[] args) {
        // TeaVM initializes exported JS methods on load
    }

    @JSExport
    public static String solveRatingsJson(String teamsJson, String matchesJson, double lambda) {
        Gson gson = new Gson();
        JsonObject teamsObj = JsonParser.parseString(teamsJson).getAsJsonObject();
        JsonArray matchesArr = JsonParser.parseString(matchesJson).getAsJsonArray();

        Map<Integer, String> names = new LinkedHashMap<>();
        Map<Integer, String> countries = new HashMap<>();
        Map<Integer, String> regions = new HashMap<>();

        for (var entry : teamsObj.entrySet()) {
            int num = Integer.parseInt(entry.getKey());
            JsonObject info = entry.getValue().getAsJsonObject();
            names.put(num, info.has("name") ? info.get("name").getAsString() : "Team " + num);
            if (info.has("country")) countries.put(num, info.get("country").getAsString());
            if (info.has("region")) regions.put(num, info.get("region").getAsString());
        }

        List<CoreRatingSolver.RawTeamResult> results = CoreRatingSolver.solve(names, countries, regions, matchesArr, lambda);
        return gson.toJson(results);
    }
}
