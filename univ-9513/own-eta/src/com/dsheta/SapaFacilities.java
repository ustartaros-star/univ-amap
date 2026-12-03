package com.dsheta;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务区在线数据（childInfos）解析：从进程内存安全提取 JSON，把设施类别映射成图标 id。
 * 图标 id 与官方 ASVG 图标对应：0=卫生间 1=餐饮 2=维修 3=超市。
 */
final class SapaFacilities {

    private static final String TAG = "DshEta";
    private static final int MAX_CACHE = 24;
    private static final Map<String, SapaInfo> CACHE = new java.util.LinkedHashMap<String, SapaInfo>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, SapaInfo> eldest) {
            return size() > MAX_CACHE;
        }
    };
    private static final Map<String, Long> LAST_TRY = new java.util.LinkedHashMap<String, Long>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > MAX_CACHE;
        }
    };
    private static volatile String busyName;

    private SapaFacilities() {
    }

    static final class SapaInfo {
        final int[] fac;
        final boolean building;
        SapaInfo(int[] fac, boolean building) {
            this.fac = fac;
            this.building = building;
        }
    }

    static SapaInfo getInfo(String name) {
        if (name == null || name.length() == 0) {
            return null;
        }
        synchronized (CACHE) {
            return CACHE.get(name);
        }
    }

    /** 异步: 提取并解析该服务区的在线设施数据。 */
    static void refresh(final Context ctx, final String name) {
        if (ctx == null || name == null || name.length() == 0) {
            return;
        }
        if (busyName != null) {
            return;
        }
        synchronized (CACHE) {
            if (CACHE.containsKey(name)) {
                return;
            }
            Long last = LAST_TRY.get(name);
            long now = System.currentTimeMillis();
            if (last != null && now - last < 1000L) {
                return;
            }
            LAST_TRY.put(name, now);
        }
        busyName = name;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    SapaInfo info = extract(ctx, name);
                    if (info != null) {
                        synchronized (CACHE) {
                            CACHE.put(name, info);
                        }
                    }
                    Log.w(TAG, "sapa facilities " + name + " -> " + describe(info));
                } catch (Throwable t) {
                    Log.w(TAG, "sapa facilities failed " + name, t);
                } finally {
                    busyName = null;
                }
            }
        }, "dsh-sapa-fac");
        t.setDaemon(true);
        t.start();
    }

    private static String describe(SapaInfo info) {
        if (info == null) {
            return "null";
        }
        return (info.building ? "building " : "") + describe(info.fac);
    }

    private static String describe(int[] fac) {
        if (fac == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < fac.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(fac[i]);
        }
        return sb.append(']').toString();
    }

    private static SapaInfo extract(Context ctx, String name) throws Exception {
        String path = ctx.getFilesDir().getAbsolutePath() + "/dsh_sapa_json.bin";
        int n = NativeBridge.extractSapaJson("childInfos", name, path, 524288);
        if (n <= 0) {
            return null;
        }
        File f = new File(path);
        if (!f.exists() || f.length() <= 0) {
            return null;
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        FileInputStream fis = new FileInputStream(f);
        byte[] buf = new byte[8192];
        int r;
        while ((r = fis.read(buf)) > 0) {
            bos.write(buf, 0, r);
        }
        fis.close();
        String js = bos.toString("UTF-8");
        int end = js.lastIndexOf('}');
        if (end <= 0) {
            return null;
        }
        js = js.substring(0, end + 1);
        return parse(js, name);
    }

    private static SapaInfo parse(String js, String wantName) throws Exception {
        JSONObject root = new JSONObject(js);
        JSONObject data = root.optJSONObject("data");
        JSONArray pois = null;
        if (data != null) {
            pois = data.optJSONArray("poiInfos");
        }
        if (pois == null) {
            pois = root.optJSONArray("poiInfos");
        }
        if (pois == null || pois.length() == 0) {
            return null;
        }
        for (int i = 0; i < pois.length(); i++) {
            JSONObject poi = pois.optJSONObject(i);
            if (poi == null) {
                continue;
            }
            JSONObject bi = poi.optJSONObject("basicInfo");
            String bn = bi == null ? "" : bi.optString("name", "");
            boolean match = bn.startsWith(wantName)
                    || (wantName.length() <= 4 && bn.equals(wantName));
            if (!match) {
                continue;
            }
            boolean building = false;
            JSONArray labels = poi.optJSONArray("labelInfos");
            if (labels == null) {
                JSONObject lo = poi.optJSONObject("labelInfos");
                if (lo != null) {
                    String content = lo.optString("content", "");
                    if (content.contains("建设中")) {
                        building = true;
                    }
                }
            } else {
                for (int k = 0; k < labels.length(); k++) {
                    JSONObject lo = labels.optJSONObject(k);
                    if (lo == null) {
                        continue;
                    }
                    String content = lo.optString("content", "");
                    if (content.contains("建设中")) {
                        building = true;
                        break;
                    }
                }
            }
            boolean wc = false;
            boolean dining = false;
            boolean repair = false;
            boolean shop = false;
            JSONArray children = poi.optJSONArray("childInfos");
            if (children != null) {
                for (int k = 0; k < children.length(); k++) {
                    JSONObject c = children.optJSONObject(k);
                    if (c == null) {
                        continue;
                    }
                    String industry = c.optString("industry", "");
                    String tagClass = c.optString("tagClass", "");
                    String cname = c.optString("name", "");
                    String typeCode = c.optString("typeCode", "");
                    if (tagClass.contains("公厕") || cname.contains("公共厕所") || typeCode.startsWith("2003")) {
                        wc = true;
                    }
                    if ("dining".equals(industry) || tagClass.contains("美食")) {
                        dining = true;
                    }
                    if (tagClass.contains("维修") || cname.contains("维修")
                            || tagClass.contains("汽修") || tagClass.contains("汽车服务")) {
                        repair = true;
                    }
                    if (tagClass.contains("超市") || tagClass.contains("便利店")
                            || tagClass.contains("购物") || tagClass.contains("特产")
                            || cname.contains("超市") || cname.contains("便利店")) {
                        shop = true;
                    }
                }
            }
            List<Integer> list = new ArrayList<>();
            boolean anyFac = wc || dining || repair || shop;
            if (anyFac) {
                list.add(4);
            }
            if (wc) {
                list.add(0);
            }
            if (dining) {
                list.add(1);
            }
            if (repair) {
                list.add(2);
            }
            if (shop) {
                list.add(3);
            }
            int[] fac = null;
            if (!list.isEmpty()) {
                fac = new int[list.size()];
                for (int k = 0; k < fac.length; k++) {
                    fac[k] = list.get(k);
                }
            }
            return new SapaInfo(fac, building);
        }
        return null;
    }
}
