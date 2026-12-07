package com.hypermation.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.TreeMap;

/**
 * "Hyper copies Original Launcher".
 * 1) Reads the original launcher's real home layout (pages, dock, folders) when it allows it.
 * 2) If that launcher locks its data, builds the closest copy: the usual dock + every app in pages.
 */
final class OriginalCopier {
    static final class Result {
        String json;
        boolean exact;
    }

    private static final class Row {
        long id, container;
        int screen, x, y, type;
        String title;
        ComponentName cn;
    }

    /** Other home apps on the phone, system launchers first. */
    static List<ResolveInfo> candidates(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent h = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ArrayList<ResolveInfo> out = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(h, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || !seen.add(pkg)) continue;
            out.add(r);
        }
        Collections.sort(out, (a, b) -> Boolean.compare(isSystem(b), isSystem(a)));
        return out;
    }

    private static boolean isSystem(ResolveInfo r) {
        return (r.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
    }

    static Result copy(Context c, String pkg) {
        Result r = new Result();
        try {
            r.json = fromProvider(c, pkg);
        } catch (Throwable ignored) {
        }
        r.exact = r.json != null;
        if (!r.exact) r.json = fallback(c);
        return r;
    }

    // ------------------------------------------------------------ real layout

    private static String fromProvider(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        ArrayList<String> auths = new ArrayList<>();
        try {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_PROVIDERS);
            if (pi.providers != null) {
                for (ProviderInfo p : pi.providers) {
                    if (p.authority == null) continue;
                    for (String a : p.authority.split(";")) {
                        if (a.endsWith(".settings") || a.contains("launcher")) auths.add(a);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (!auths.contains(pkg + ".settings")) auths.add(pkg + ".settings");
        for (String a : auths) {
            try (Cursor cur = c.getContentResolver().query(
                    Uri.parse("content://" + a + "/favorites"), null, null, null, null)) {
                if (cur == null) continue;
                String json = parse(pm, cur);
                if (json != null) return json;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static boolean ok(PackageManager pm, ComponentName cn) {
        if (cn == null) return false;
        try {
            pm.getActivityInfo(cn, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String parse(PackageManager pm, Cursor cur) throws Exception {
        int iId = cur.getColumnIndex("_id");
        int iT = cur.getColumnIndex("title");
        int iI = cur.getColumnIndex("intent");
        int iC = cur.getColumnIndex("container");
        int iS = cur.getColumnIndex("screen");
        int iX = cur.getColumnIndex("cellX");
        int iY = cur.getColumnIndex("cellY");
        int iTy = cur.getColumnIndex("itemType");
        if (iId < 0 || iC < 0 || iTy < 0) return null;

        ArrayList<Row> rows = new ArrayList<>();
        while (cur.moveToNext()) {
            Row r = new Row();
            r.id = cur.getLong(iId);
            r.container = cur.getLong(iC);
            r.type = cur.getInt(iTy);
            r.screen = iS >= 0 ? cur.getInt(iS) : 0;
            r.x = iX >= 0 ? cur.getInt(iX) : 0;
            r.y = iY >= 0 ? cur.getInt(iY) : 0;
            r.title = iT >= 0 ? cur.getString(iT) : null;
            String in = iI >= 0 ? cur.getString(iI) : null;
            if (in != null) {
                try {
                    r.cn = Intent.parseUri(in, 0).getComponent();
                } catch (Exception ignored) {
                }
            }
            rows.add(r);
        }
        if (rows.isEmpty()) return null;
        Collections.sort(rows, (p, q) -> Integer.compare(
                p.screen * 10000 + p.y * 100 + p.x, q.screen * 10000 + q.y * 100 + q.x));

        HashMap<Long, JSONObject> folders = new HashMap<>();
        for (Row r : rows) {
            if (r.type != 2) continue;
            JSONObject f = new JSONObject();
            f.put("t", "folder");
            f.put("n", r.title == null ? "Folder" : r.title);
            f.put("a", new JSONArray());
            folders.put(r.id, f);
        }

        JSONArray dock = new JSONArray();
        TreeMap<Integer, JSONArray> pageMap = new TreeMap<>();
        int maxX = 3;
        int maxY = 4;
        for (Row r : rows) {
            if (r.container > 0) { // inside a folder
                JSONObject f = folders.get(r.container);
                if (f != null && ok(pm, r.cn)) f.getJSONArray("a").put(r.cn.flattenToString());
                continue;
            }
            JSONObject item;
            if (r.type == 2) {
                item = folders.get(r.id);
            } else if (r.type == 0 && ok(pm, r.cn)) {
                item = new JSONObject();
                item.put("t", "app");
                item.put("c", r.cn.flattenToString());
            } else {
                continue;
            }
            if (r.container == -101) {
                dock.put(item);
            } else if (r.container == -100) {
                item.put("x", r.x);
                item.put("y", r.y);
                maxX = Math.max(maxX, r.x);
                maxY = Math.max(maxY, r.y);
                JSONArray page = pageMap.get(r.screen);
                if (page == null) {
                    page = new JSONArray();
                    pageMap.put(r.screen, page);
                }
                page.put(item);
            }
        }
        int total = dock.length();
        for (JSONArray a : pageMap.values()) total += a.length();
        if (total == 0) return null;

        JSONObject o = new JSONObject();
        o.put("cols", maxX + 1);
        o.put("rows", maxY + 1);
        o.put("dock", dock);
        JSONArray pagesOut = new JSONArray();
        for (JSONArray a : pageMap.values()) pagesOut.put(a);
        o.put("pages", pagesOut);
        return o.toString();
    }

    // --------------------------------------------------------------- fallback

    private static String fallback(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            Intent[] probes = {
                    new Intent(Intent.ACTION_DIAL),
                    new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                    new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                    new Intent(MediaStore.ACTION_IMAGE_CAPTURE)};
            JSONArray dock = new JSONArray();
            HashSet<String> used = new HashSet<>();
            for (Intent p : probes) {
                ResolveInfo ri = pm.resolveActivity(p, PackageManager.MATCH_DEFAULT_ONLY);
                if (ri == null || ri.activityInfo == null) continue;
                Intent li = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                if (li == null || li.getComponent() == null) continue;
                String cn = li.getComponent().flattenToString();
                if (used.add(cn)) dock.put(new JSONObject().put("t", "app").put("c", cn));
            }

            ArrayList<String[]> rest = new ArrayList<>();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                if (c.getPackageName().equals(ri.activityInfo.packageName)) continue;
                String cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name)
                        .flattenToString();
                if (!used.contains(cn)) rest.add(new String[]{String.valueOf(ri.loadLabel(pm)), cn});
            }
            Collections.sort(rest, (a, b) -> a[0].compareToIgnoreCase(b[0]));

            JSONArray pagesOut = new JSONArray();
            JSONArray page = null;
            for (int i = 0; i < rest.size(); i++) {
                if (i % 20 == 0) {
                    page = new JSONArray();
                    pagesOut.put(page);
                }
                int k = i % 20;
                page.put(new JSONObject().put("t", "app").put("c", rest.get(i)[1])
                        .put("x", k % 4).put("y", k / 4));
            }
            JSONObject o = new JSONObject();
            o.put("cols", 4);
            o.put("rows", 5);
            o.put("dock", dock);
            o.put("pages", pagesOut);
            return o.toString();
        } catch (Exception e) {
            return "{\"cols\":4,\"rows\":5,\"dock\":[],\"pages\":[]}";
        }
    }
}
