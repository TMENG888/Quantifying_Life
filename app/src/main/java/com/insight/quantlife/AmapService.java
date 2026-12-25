package com.insight.quantlife;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import android.util.Base64;

/** Bounded AMap Web Service access for the assistant. The key never leaves native code. */
public final class AmapService {
    private static final String ORIGIN = "https://restapi.amap.com";
    private static final int MAX_RESPONSE = 1024 * 1024;
    private AmapService() {}

    public static JSONObject request(String key, JSONObject input) throws Exception {
        requireKey(key);
        String operation = input.optString("operation", "");
        if (!operation.matches("search_poi|geocode|regeocode|route")) throw new Exception("地图操作无效");
        String path;
        JSONObject target = null;
        Uri.Builder query = query(key);
        query.appendQueryParameter("output", "json");
        if (operation.equals("search_poi")) {
            String keywords = text(input, "query", 1, 100);
            query.appendQueryParameter("keywords", keywords);
            String city = optionalText(input, "city", 60);
            if (!city.isEmpty()) query.appendQueryParameter("city", city).appendQueryParameter("citylimit", "true");
            query.appendQueryParameter("offset", "10");
            query.appendQueryParameter("page", "1");
            path = "/v3/place/text";
        } else if (operation.equals("geocode")) {
            query.appendQueryParameter("address", text(input, "address", 1, 200));
            String city = optionalText(input, "city", 60);
            if (!city.isEmpty()) query.appendQueryParameter("city", city);
            path = "/v3/geocode/geo";
        } else if (operation.equals("regeocode")) {
            String location = coordinate(text(input, "location", 3, 80));
            query.appendQueryParameter("location", location);
            query.appendQueryParameter("extensions", "base");
            path = "/v3/geocode/regeo";
        } else {
            String mode = input.optString("mode", "driving");
            if (!mode.matches("driving|walking|bicycling|transit")) throw new Exception("路线方式无效");
            String city = optionalText(input, "city", 60);
            JSONObject start = requirePlace(key, text(input, "origin", 1, 200), city);
            target = requirePlace(key, text(input, "destination", 1, 200), city);
            query.appendQueryParameter("origin", coordinate(start.getString("location")));
            query.appendQueryParameter("destination", coordinate(target.getString("location")));
            if (mode.equals("transit")) {
                query.appendQueryParameter("city", city);
                path = "/v3/direction/transit/integrated";
            } else {
                query.appendQueryParameter("show_fields", "cost");
                path = "/v5/direction/" + mode;
            }
        }
        JSONObject result = compact(operation, json(path, query));
        if (target != null) result.put("mode", input.optString("mode", "driving")).put("place", target);
        if (operation.equals("regeocode")) result.put("location", coordinate(input.getString("location").trim()));
        return result;
    }

    private static void requireKey(String key) throws Exception {
        if (key == null || key.trim().isEmpty()) throw new Exception("请先在「轨迹数据 · 导出与管理」中保存高德 Web 服务 Key");
    }

    private static Uri.Builder query(String key) {
        return Uri.parse(ORIGIN).buildUpon().appendQueryParameter("key", key.trim());
    }

    private static JSONObject json(String path, Uri.Builder query) throws Exception {
        JSONObject result;
        try {
            result = new JSONObject(new String(fetch(path, query), StandardCharsets.UTF_8));
        } catch (org.json.JSONException error) {
            throw new Exception("高德地图响应格式无效");
        }
        if (!"1".equals(result.optString("status"))) throw new Exception(providerError(result.optString("infocode")));
        return result;
    }

    private static String providerError(String code) {
        switch (code) {
            case "10001": case "10005": case "10007": case "10009": case "10013":
                return "高德鉴权失败，请检查 Web 服务 Key 和平台限制";
            case "10003": case "10004": case "10019": case "10020": case "10021":
                return "高德地图请求受限，请稍后重试或检查账号配额";
            default:
                return "高德地图暂未返回有效结果";
        }
    }

    private static byte[] fetch(String path, Uri.Builder query) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(query.path(path).build().toString()).openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(10000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("GET");
        try {
            int code = connection.getResponseCode();
            if (code != 200) throw new Exception("高德地图请求失败（HTTP " + code + "）");
            return read(connection.getInputStream());
        } catch (java.io.IOException error) {
            throw new Exception("无法连接高德地图，请检查网络后重试");
        } finally { connection.disconnect(); }
    }

    static String preview(String key, JSONObject input) throws Exception {
        requireKey(key);
        String point = coordinate(text(input, "location", 3, 80));
        byte[] bytes = fetch("/v3/staticmap", query(key).appendQueryParameter("location", point)
                .appendQueryParameter("zoom", "15").appendQueryParameter("size", "480*260")
                .appendQueryParameter("markers", "mid,,:" + point));
        String mime;
        if (bytes.length >= 8 && bytes[0] == (byte)137 && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71)
            mime = "image/png";
        else if (bytes.length >= 3 && bytes[0] == (byte)255 && bytes[1] == (byte)216 && bytes[2] == (byte)255)
            mime = "image/jpeg";
        else throw new Exception("高德地图预览暂不可用");
        return "data:" + mime + ";base64," + Base64.encodeToString(bytes, Base64.NO_WRAP);
    }

    static JSONObject routeOptions(String key, JSONObject input, JSONObject recentPoint) throws Exception {
        requireKey(key);
        String city = optionalText(input, "city", 60);
        String destination = text(input, "destination", 1, 200);
        JSONObject target = resolvePlace(key, destination, city);
        JSONObject result = new JSONObject().put("operation", "route_options").put("destination", destination);
        if (target == null) return result.put("needsDestination", true);
        result.put("place", target);

        String origin = optionalText(input, "origin", 200);
        if (origin.isEmpty()) {
            if (recentPoint == null) return result.put("needsOrigin", true);
            origin = fromGps(key, recentPoint);
        } else {
            JSONObject start = resolvePlace(key, origin, city);
            if (start == null) return result.put("needsOrigin", true);
            origin = start.getString("location");
        }

        JSONArray routes = new JSONArray();
        for (String mode : new String[]{"walking", "bicycling", "driving"}) {
            try {
                JSONObject route = request(key, new JSONObject().put("operation", "route").put("mode", mode)
                        .put("origin", origin).put("destination", target.getString("location")));
                route.remove("place");
                routes.put(route);
            } catch (Exception error) {
                routes.put(new JSONObject().put("mode", mode).put("unavailable", true));
            }
        }
        return result.put("routes", routes);
    }

    static String fromGps(String key, JSONObject point) throws Exception {
        requireKey(key);
        String location = coordinate(point.getString("location"));
        return coordinate(json("/v3/assistant/coordinate/convert", query(key)
                .appendQueryParameter("locations", location).appendQueryParameter("coordsys", "gps"))
                .optString("locations"));
    }

    private static JSONObject resolvePlace(String key, String name, String city) throws Exception {
        if (coordinatePattern(name)) {
            return new JSONObject().put("name", name).put("location", coordinate(name));
        }
        JSONObject search = request(key, new JSONObject().put("operation", "search_poi")
                .put("query", name.length() <= 100 ? name : name.substring(0, 100)).put("city", city));
        JSONArray places = search.getJSONArray("pois");
        JSONObject exact = null;
        for (int i = 0; i < places.length(); i++) {
            JSONObject place = places.getJSONObject(i);
            if (!name.equals(place.optString("name")) || !coordinatePattern(place.optString("location"))) continue;
            if (exact != null && !exact.getString("location").equals(place.getString("location"))) return null;
            exact = place;
        }
        if (exact != null) return exact;
        if (places.length() == 1 && coordinatePattern(places.getJSONObject(0).optString("location")))
            return places.getJSONObject(0);
        if (places.length() > 1) return null;
        JSONArray geocodes = request(key, new JSONObject().put("operation", "geocode").put("address", name)
                .put("city", city)).getJSONArray("geocodes");
        if (geocodes.length() != 1) return null;
        JSONObject geocode = geocodes.getJSONObject(0);
        String location = geocode.optString("location");
        if (!coordinatePattern(location) || geocode.optString("level").matches("国家|省|市|区县|开发区|乡镇")) return null;
        return new JSONObject().put("name", name).put("address", geocode.optString("formattedAddress")).put("location", location);
    }

    private static JSONObject compact(String operation, JSONObject response) throws Exception {
        JSONObject out = new JSONObject().put("operation", operation).put("status", "1");
        if (operation.equals("search_poi")) {
            JSONArray pois = response.optJSONArray("pois"), result = new JSONArray();
            if (pois != null) for (int i = 0; i < Math.min(10, pois.length()); i++) {
                JSONObject poi = pois.getJSONObject(i);
                result.put(new JSONObject().put("name", poi.optString("name"))
                        .put("address", poi.opt("address") instanceof String ? poi.getString("address") : "")
                        .put("location", poi.optString("location"))
                        .put("type", poi.optString("type"))
                        .put("tel", poi.optString("tel")));
            }
            out.put("pois", result);
        } else if (operation.equals("geocode")) {
            JSONArray geocodes = response.optJSONArray("geocodes"), result = new JSONArray();
            if (geocodes != null) for (int i = 0; i < Math.min(5, geocodes.length()); i++) {
                JSONObject item = geocodes.getJSONObject(i);
                result.put(new JSONObject().put("formattedAddress", item.optString("formatted_address"))
                        .put("location", item.optString("location"))
                        .put("level", item.optString("level")));
            }
            out.put("geocodes", result);
        } else if (operation.equals("regeocode")) {
            JSONObject address = response.optJSONObject("regeocode");
            out.put("formattedAddress", address == null ? "" : address.optString("formatted_address"));
            JSONObject component = address == null ? null : address.optJSONObject("addressComponent");
            if (component != null) out.put("addressComponent", new JSONObject()
                    .put("province", component.optString("province"))
                    .put("city", component.optString("city"))
                    .put("district", component.optString("district"))
                    .put("township", component.optString("township")));
        } else {
            JSONObject route = response.optJSONObject("route");
            out.put("taxiCost", route == null ? "" : route.optString("taxi_cost"));
            JSONArray paths = route == null ? null : route.optJSONArray("paths");
            if (paths != null && paths.length() > 0) {
                JSONObject first = paths.getJSONObject(0);
                JSONObject cost = first.optJSONObject("cost");
                out.put("distance", first.optString("distance")).put("duration", first.optString("duration", cost == null ? "" : cost.optString("duration")));
                JSONArray steps = first.optJSONArray("steps"), directions = new JSONArray();
                if (steps != null) for (int i = 0; i < Math.min(20, steps.length()); i++) {
                    JSONObject step = steps.optJSONObject(i);
                    if (step != null && step.opt("instruction") instanceof String) directions.put(step.getString("instruction"));
                }
                out.put("directions", directions);
            } else {
                JSONArray transits = route == null ? null : route.optJSONArray("transits");
                if (transits != null && transits.length() > 0) {
                    JSONObject first = transits.getJSONObject(0);
                    out.put("distance", first.optString("distance")).put("duration", first.optString("duration"))
                            .put("segments", first.optInt("segments"));
                }
            }
        }
        return out;
    }

    private static JSONObject requirePlace(String key, String name, String city) throws Exception {
        JSONObject place = resolvePlace(key, name, city);
        if (place == null) throw new Exception("请补充路线地点的城市或具体地址：" + name);
        return place;
    }
    private static boolean coordinatePattern(String value) {
        return value.matches("-?\\d{1,3}(?:\\.\\d+)?,-?\\d{1,3}(?:\\.\\d+)?");
    }
    private static String coordinate(String value) throws Exception {
        if (!coordinatePattern(value)) throw new Exception("坐标格式应为 经度,纬度");
        String[] parts = value.split(",");
        double lon = Double.parseDouble(parts[0]), lat = Double.parseDouble(parts[1]);
        if (Math.abs(lon) > 180 || Math.abs(lat) > 90) throw new Exception("坐标超出范围");
        return String.format(java.util.Locale.ROOT, "%.6f,%.6f", lon, lat);
    }
    private static String text(JSONObject input, String name, int min, int max) throws Exception {
        String value = input.optString(name, "").trim();
        if (value.length() < min || value.length() > max || value.codePoints().anyMatch(Character::isISOControl)) throw new Exception("地图参数无效：" + name);
        return value;
    }
    private static String optionalText(JSONObject input, String name, int max) throws Exception {
        String value = input.optString(name, "").trim();
        if (value.length() > max || value.codePoints().anyMatch(Character::isISOControl)) throw new Exception("地图参数无效：" + name);
        return value;
    }
    private static byte[] read(InputStream stream) throws Exception {
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int count;
            while ((count = in.read(buffer)) != -1) { if (out.size() + count > MAX_RESPONSE) throw new Exception("高德地图响应过大"); out.write(buffer, 0, count); }
            return out.toByteArray();
        }
    }
}
