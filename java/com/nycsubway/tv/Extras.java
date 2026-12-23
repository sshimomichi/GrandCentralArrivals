package com.nycsubway.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Weather for the carousel (Grand Central, ZIP 10017) and recent news headlines. No external libs. */
public final class Extras {

    // Grand Central Terminal, Manhattan, New York, NY
    public static final double LAT = 40.7527, LON = -73.9772;
    public static final String PLACE = "New York, NY 10017";

    public static final class Weather {
        public double tempF, hiF, loF;
        public int code, humidity;
        public boolean ok;
    }

    public static final class Headline {
        public String title = "", source = "";
        public long publishedMs;
    }

    private static String get(String url) throws Exception {
        return new String(Http.get(url,
                "Mozilla/5.0 (Android TV) AppleWebKit/537.36 Chrome/120 Safari/537.36"), "UTF-8");
    }

    public static Weather weather() {
        Weather w = new Weather();
        try {
            String url = "https://api.open-meteo.com/v1/forecast?latitude=" + LAT
                    + "&longitude=" + LON
                    + "&current=temperature_2m,weather_code,relative_humidity_2m"
                    + "&daily=temperature_2m_max,temperature_2m_min"
                    + "&temperature_unit=fahrenheit&timezone=America%2FNew_York&forecast_days=1";
            JSONObject o = new JSONObject(get(url));
            JSONObject c = o.getJSONObject("current");
            w.tempF = c.optDouble("temperature_2m", Double.NaN);
            w.code = c.optInt("weather_code", -1);
            w.humidity = c.optInt("relative_humidity_2m", 0);
            JSONObject d = o.getJSONObject("daily");
            JSONArray hi = d.getJSONArray("temperature_2m_max");
            JSONArray lo = d.getJSONArray("temperature_2m_min");
            w.hiF = hi.optDouble(0, Double.NaN);
            w.loF = lo.optDouble(0, Double.NaN);
            w.ok = !Double.isNaN(w.tempF);
        } catch (Exception e) { android.util.Log.w("GCT", "weather", e); }
        return w;
    }

    public static String desc(int c) {
        switch (c) {
            case 0: return "Clear";
            case 1: return "Mostly Clear";
            case 2: return "Partly Cloudy";
            case 3: return "Cloudy";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: return "Freezing Drizzle";
            case 61: case 63: case 65: return "Rain";
            case 66: case 67: return "Freezing Rain";
            case 71: case 73: case 75: return "Snow";
            case 77: return "Snow Grains";
            case 80: case 81: case 82: return "Showers";
            case 85: case 86: return "Snow Showers";
            case 95: return "Thunderstorm";
            case 96: case 99: return "Thunderstorm, Hail";
            default: return "--";
        }
    }

    /** Up to 3 top headlines from the last 4 hours, or null if the feed failed. */
    public static List<Headline> headlines() {
        List<Headline> out = new ArrayList<Headline>();
        try {
            String xml = get("https://news.google.com/rss?hl=en-US&gl=US&ceid=US:en");
            Matcher items = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL).matcher(xml);
            SimpleDateFormat fmt = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            long now = System.currentTimeMillis();
            while (items.find() && out.size() < 3) {
                String item = items.group(1);
                String title = tag(item, "title");
                String pub = tag(item, "pubDate");
                if (title == null || pub == null) continue;
                long t;
                try { t = fmt.parse(pub).getTime(); } catch (Exception e) { continue; }
                long ageMin = (now - t) / 60000L;
                if (ageMin < 0) ageMin = 0;
                if (ageMin > 240) continue; // older than 4 hours
                Headline h = new Headline();
                String ti = unescape(title).trim();
                int idx = ti.lastIndexOf(" - ");
                if (idx > 0 && idx > ti.length() - 40) {
                    h.source = ti.substring(idx + 3).trim();
                    ti = ti.substring(0, idx).trim();
                }
                h.title = ti;
                h.publishedMs = t;
                out.add(h);
            }
            if (!xml.contains("<item>")) return null;
        } catch (Exception e) { android.util.Log.w("GCT", "news", e); return null; }
        return out;
    }

    private static String tag(String s, String name) {
        Matcher m = Pattern.compile("<" + name + ">(.*?)</" + name + ">", Pattern.DOTALL).matcher(s);
        if (!m.find()) return null;
        String v = m.group(1);
        if (v.startsWith("<![CDATA[") && v.endsWith("]]>")) v = v.substring(9, v.length() - 3);
        return v;
    }

    private static String unescape(String s) {
        s = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
             .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
             .replace("&nbsp;", " ");
        Matcher m = Pattern.compile("&#(\\d+);").matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            try { m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(Integer.parseInt(m.group(1)))))); }
            catch (Exception e) { m.appendReplacement(sb, ""); }
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
