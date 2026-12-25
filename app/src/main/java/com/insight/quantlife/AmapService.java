package com.insight.quantlife;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Bounded AMap Web Service access for the assistant. The key never leaves native code. */
public final class AmapService {
    private static final String ORIGIN = "https://restapi.amap.com";
    private static final int MAX_RESPONSE = 1024 * 1024;
    private AmapService() {}

    public static JSONObject request(String key, JSONObject input) throws Exception {
        if (key == null || key.trim().isEmpty()) throw new Exception("请先在轨迹设置中保存高德 Web 服务 Key");
        String operation = input.optString("operation", "");
        if (!operation.matches("search_poi|geocode|regeocode|route")) throw new Exception("地图操作无效");
        String path;
        Uri.Builder query = Uri.parse(ORIGIN).buildUpon();
        query.appendQueryParameter("key", key.trim());
        query.appendQueryParameter("output", "json");
        if (operation.equals("search_poi")) {
            String keywords = text(input, "query", 1, 100);
            query.appendQueryParameter("keywords", keywords);
            String city = optionalText(input, "city", 60);
            if (!city.isEmpty()) query.appendQueryParameter("city", city);
            query.appendQueryParameter("offset", "10");
            query.appendQueryParameter("page", "1");
            path = "/v3/place/text";
        } else if (operation.equals("geocode")) {
            query.appendQueryParameter("address", text(input, "address", 1, 200));
            String city = optionalText(input, "city", 60);
            if (!city.isEmpty()) query.appendQueryParameter("city", city);
            path = "/v3/geocode/geo";
        } else if (operation.equals("regeocode")) {
            String location = text(input, "location", 3, 80);
            if (!location.matches("-?\\d{1,3}(?:\\.\\d+)?,-?\\d{1,3}(?:\\.\\d+)?")) throw new Exception("坐标格式应为 经度,纬度");
            String[] parts = location.split(",");
            double longitude = Double.parseDouble(parts[0]), latitude = Double.parseDouble(parts[1]);
            if (longitude < -180 || longitude > 180 || latitude < -90 || latitude > 90) throw new Exception("坐标超出范围");
            query.appendQueryParameter("location", location);
            query.appendQueryParameter("extensions", "base");
            path = "/v3/geocode/regeo";
        } else {
            String mode = input.optString("mode", "driving");
            if (!mode.matches("driving|walking|bicycling|transit")) throw new Exception("路线方式无效");
            String city = optionalText(input, "city", 60);
            query.appendQueryParameter("origin", coordinateOrGeocode(key, input, "origin", city));
            query.appendQueryParameter("destination", coordinateOrGeocode(key, input, "destination", city));
            if (mode.equals("transit")) {
                query.appendQueryParameter("city", city);
                path = "/v3/direction/transit/integrated";
            } else if (mode.equals("bicycling")) path = "/v4/direction/bicycling";
            else path = "/v3/direction/" + mode;
        }
        query.path(path.substring(1));
        HttpURLConnection connection = (HttpURLConnection) new URL(query.build().toString()).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("GET");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("高德地图请求失败（HTTP " + code + "）");
            JSONObject response = new JSONObject(new String(read(connection.getInputStream()), StandardCharsets.UTF_8));
            if (!"1".equals(response.optString("status"))) throw new Exception("高德地图：" + response.optString("info", "请求失败"));
            JSONObject result = compact(operation, response);
            if (operation.equals("route")) result.put("mode", input.optString("mode", "driving"));
            return result;
        } finally { connection.disconnect(); }
    }

    private static JSONObject compact(String operation, JSONObject response) throws Exception {
        JSONObject out = new JSONObject().put("operation", operation).put("status", "1");
        if (operation.equals("search_poi")) {
            JSONArray pois = response.optJSONArray("pois"), result = new JSONArray();
            if (pois != null) for (int i = 0; i < Math.min(10, pois.length()); i++) {
                JSONObject poi = pois.getJSONObject(i);
                result.put(new JSONObject().put("name", poi.optString("name"))
                        .put("address", poi.optString("address"))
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
                out.put("distance", first.optString("distance")).put("duration", first.optString("duration"))
                        .put("strategy", first.optString("strategy")).put("steps", first.optInt("steps"));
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

    private static String coordinateOrGeocode(String key, JSONObject input, String name, String city) throws Exception {
        String value = text(input, name, 3, 200);
        if (value.matches("-?\\d{1,3}(?:\\.\\d+)?,-?\\d{1,3}(?:\\.\\d+)?")) {
            String[] parts = value.split(",");
            double longitude = Double.parseDouble(parts[0]), latitude = Double.parseDouble(parts[1]);
            if (longitude < -180 || longitude > 180 || latitude < -90 || latitude > 90) throw new Exception("坐标超出范围");
            return value;
        }
        JSONObject geocode = request(key, new JSONObject().put("operation", "geocode").put("address", value).put("city", city));
        JSONArray results = geocode.optJSONArray("geocodes");
        if (results == null || results.length() == 0 || results.optJSONObject(0).optString("location").isEmpty()) throw new Exception("无法解析路线中的地点：" + value);
        return results.getJSONObject(0).getString("location");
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
