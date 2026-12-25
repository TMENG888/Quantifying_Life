package com.insight.quantlife;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Keeps a route preview within the static map URL budget while retaining turns and endpoints. */
final class AmapRouteGeometry {
    private static final int MAX_LINES = 6;
    private static final int MAX_POINTS = 64;
    private final List<List<String>> lines = new ArrayList<>();

    void addSteps(JSONArray steps) {
        if (steps == null) return;
        List<String> points = new ArrayList<>();
        for (int i = 0; i < steps.length(); i++) {
            JSONObject step = steps.optJSONObject(i);
            if (step != null) append(points, step.optString("polyline"));
        }
        add(points);
    }

    void addLine(String polyline) {
        List<String> points = new ArrayList<>();
        append(points, polyline);
        add(points);
    }

    private void add(List<String> points) {
        if (points.size() < 2) return;
        if (lines.size() < MAX_LINES) lines.add(points);
        else lines.set(MAX_LINES - 1, points);
    }

    private static void append(List<String> points, String polyline) {
        for (String raw : polyline.split(";")) {
            try {
                String point = AmapService.coordinate(raw);
                if (points.isEmpty() || !point.equals(points.get(points.size() - 1))) points.add(point);
            } catch (IllegalArgumentException ignored) {
                // Some door-to-door segments do not contain geometry.
            }
        }
    }

    JSONArray compact() {
        JSONArray result = new JSONArray();
        int count = 0;
        for (List<String> line : lines) count += line.size();
        int interior = Math.max(1, count - lines.size() * 2);
        for (List<String> line : lines) {
            int budget = 2 + (line.size() - 2) * (MAX_POINTS - lines.size() * 2) / interior;
            result.put(String.join(";", simplify(line, budget)));
        }
        return result;
    }

    private static List<String> simplify(List<String> points, int budget) {
        if (points.size() <= budget) return points;
        double[][] xy = new double[points.size()][2];
        for (int i = 0; i < points.size(); i++) {
            String[] pair = points.get(i).split(",");
            xy[i][0] = Double.parseDouble(pair[0]);
            xy[i][1] = Double.parseDouble(pair[1]);
        }
        java.util.TreeSet<Integer> chosen = new java.util.TreeSet<>();
        chosen.add(0);
        chosen.add(points.size() - 1);
        while (chosen.size() < budget) {
            int previous = 0, farthest = -1;
            double maximum = -1;
            for (int end : chosen.tailSet(1)) {
                for (int i = previous + 1; i < end; i++) {
                    double deviation = distance(xy[i], xy[previous], xy[end]);
                    if (deviation > maximum) {
                        maximum = deviation;
                        farthest = i;
                    }
                }
                previous = end;
            }
            if (farthest < 0 || maximum == 0) break;
            chosen.add(farthest);
        }
        List<String> result = new ArrayList<>();
        for (int index : chosen) result.add(points.get(index));
        return result;
    }

    private static double distance(double[] point, double[] start, double[] end) {
        double dx = end[0] - start[0], dy = end[1] - start[1];
        double length = dx * dx + dy * dy;
        double fraction = length == 0 ? 0 : ((point[0] - start[0]) * dx + (point[1] - start[1]) * dy) / length;
        double position = Math.max(0, Math.min(1, fraction));
        double x = point[0] - start[0] - position * dx, y = point[1] - start[1] - position * dy;
        return x * x + y * y;
    }

    static void applyPreview(android.net.Uri.Builder query, JSONArray shapes, String destination) throws Exception {
        if (shapes.length() > MAX_LINES) throw new IllegalArgumentException("预览路线段数无效");
        ArrayList<String> paths = new ArrayList<>();
        String origin = "";
        int count = 0;
        for (int i = 0; i < shapes.length(); i++) {
            String line = shapes.getString(i);
            if (line.length() > 1600) throw new IllegalArgumentException("预览路线过长");
            String[] raw = line.split(";");
            count += raw.length;
            if (raw.length < 2 || count > MAX_POINTS) throw new IllegalArgumentException("预览路线点数无效");
            ArrayList<String> points = new ArrayList<>();
            for (String point : raw) points.add(AmapService.coordinate(point));
            if (origin.isEmpty()) origin = points.get(0);
            paths.add("7,0x196FD0,1,,0:" + String.join(";", points));
        }
        query.appendQueryParameter("markers", "mid,0x237B5D,S:" + origin + "|mid,0xB24031,E:" + destination);
        query.appendQueryParameter("paths", String.join("|", paths));
    }
}
