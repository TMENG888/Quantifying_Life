package com.insight.quantlife;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

final class MapNavigation {
    static final String AMAP = "com.autonavi.minimap";
    static final String BAIDU = "com.baidu.BaiduMap";

    private AlertDialog chooser;

    private static final class Point {
        final String longitude;
        final String latitude;
        final String name;

        Point(JSONObject input) throws Exception {
            String[] coordinates = AmapService.coordinate(input.getString("location")).split(",");
            longitude = coordinates[0];
            latitude = coordinates[1];
            String label = input.optString("name", "").trim();
            name = label.length() <= 200 && label.codePoints().noneMatch(Character::isISOControl) ? label : "";
        }

        String baiduLocation() {
            String coords = latitude + "," + longitude;
            return name.isEmpty() ? coords : "name:" + name.replace('|', ' ') + "|latlng:" + coords;
        }
    }

    static final class Route {
        private final String mode;
        private final Point origin;
        private final Point destination;

        Route(JSONObject input) throws Exception {
            mode = input.getString("mode");
            if (!mode.matches("driving|transit|walking|bicycling|taxi")) throw new IllegalArgumentException("导航方式无效");
            origin = input.isNull("origin") ? null : new Point(input.getJSONObject("origin"));
            destination = new Point(input.getJSONObject("destination"));
        }

        Intent amapIntent() {
            String type = "0";
            switch (mode) {
                case "transit": type = "1"; break;
                case "walking": type = "2"; break;
                case "bicycling": type = "3"; break;
            }
            Uri.Builder uri = Uri.parse("amapuri://route/plan/").buildUpon()
                    .appendQueryParameter("sourceApplication", "知时")
                    .appendQueryParameter("t", type).appendQueryParameter("dev", "0")
                    .appendQueryParameter("dlat", destination.latitude).appendQueryParameter("dlon", destination.longitude)
                    .appendQueryParameter("dname", destination.name);
            if (origin != null) uri.appendQueryParameter("slat", origin.latitude).appendQueryParameter("slon", origin.longitude)
                    .appendQueryParameter("sname", origin.name);
            return new Intent(Intent.ACTION_VIEW, uri.build()).setPackage(AMAP);
        }

        Intent baiduIntent() {
            if (origin == null) return null;
            String type = mode.equals("bicycling") ? "riding" : mode.equals("taxi") ? "driving" : mode;
            Uri uri = Uri.parse("baidumap://map/direction").buildUpon()
                    .appendQueryParameter("origin", origin.baiduLocation()).appendQueryParameter("destination", destination.baiduLocation())
                    .appendQueryParameter("mode", type).appendQueryParameter("coord_type", "gcj02")
                    .appendQueryParameter("src", "andr.insight.quantlife").build();
            return new Intent(Intent.ACTION_VIEW, uri).setPackage(BAIDU);
        }
    }

    void show(Activity activity, Route route) {
        if (chooser != null && chooser.isShowing()) return;
        List<Intent> apps = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        addInstalled(activity, apps, labels, route.amapIntent(), "高德地图");
        addInstalled(activity, apps, labels, route.baiduIntent(), "百度地图");
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle(route.mode.equals("taxi") ? "用地图查看行驶路线" : "选择导航地图");
        if (apps.isEmpty()) {
            dialog.setMessage(route.origin == null ? "这条路线可用高德地图打开，请确认已安装并启用高德地图。"
                    : "请安装或启用高德地图、百度地图中的任意一个。")
                    .setPositiveButton("关闭", null);
        } else {
            dialog.setItems(labels.toArray(new String[0]), (ignored, index) -> {
                try {
                    activity.startActivity(apps.get(index));
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    Toast.makeText(activity, "地图 App 暂时无法打开", Toast.LENGTH_SHORT).show();
                }
            }).setNegativeButton("取消", null);
        }
        chooser = dialog.show();
    }

    private static void addInstalled(Activity activity, List<Intent> apps, List<String> labels, Intent intent, String label) {
        if (intent == null || intent.resolveActivity(activity.getPackageManager()) == null) return;
        apps.add(intent);
        labels.add(label);
    }

    void dismiss() {
        if (chooser != null) chooser.dismiss();
    }
}
