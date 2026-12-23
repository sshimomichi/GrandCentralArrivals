package com.nycsubway.tv;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP  = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final String FEED =
            "https://api-endpoint.mta.info/Dataservice/mtagtfsfeeds/nyct%2Fgtfs";
    private static final int ROWS = 5;
    private static final long REFRESH_MS = 20000L;

    private final TimeZone NYC = TimeZone.getTimeZone("America/New_York");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    // 631 = 4/5/6, 723 = 7, 901 = 42 St Shuttle
    private static final String[] STOPS = {"631", "723", "901"};

    private TextView clockTv, dateTv, statusTv;
    private LinearLayout board;
    private boolean loading, loadingExtras, started;
    private long extrasDueMs;
    private TextView message;
    private final Row[] rows = new Row[ROWS];
    private List<GtfsRt.Arr> arrivals; // sorted by time; null until the first good feed
    private String lastUpdated = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        fetchOnce(); // get the request in flight while the UI is being built
        getWindow().setBackgroundDrawable(null); // the root view is opaque; avoid drawing twice
        setContentView(buildUi());
    }

    // Polling and ticking run only while the board is visible.
    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        tick.run();
        fetchLoop.run();
        ui.postDelayed(extrasLoop, Math.max(0, extrasDueMs - SystemClock.elapsedRealtime()));
    }

    @Override
    protected void onStop() {
        started = false;
        ui.removeCallbacks(tick);
        ui.removeCallbacks(fetchLoop);
        ui.removeCallbacks(extrasLoop);
        super.onStop();
    }

    // ---------------- helpers ----------------
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView tv(String s, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTypeface(bold ? BOLD : REGULAR);
        return t;
    }

    private BulletView bullet(String route, int size) {
        BulletView bv = new BulletView(this);
        bv.set(Lines.label(route), Lines.color(route), Lines.express(route));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        bv.setLayoutParams(lp);
        return bv;
    }

    // ---------------- UI ----------------
    private View buildUi() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF000000);
        int pad = dp(34);
        col.setPadding(pad, dp(18), pad, dp(12));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout hleft = new LinearLayout(this);
        hleft.setOrientation(LinearLayout.VERTICAL);
        TextView station = tv("Grand Central\u201342 Street", 34, 0xFFFFFFFF, true);
        hleft.addView(station);
        LinearLayout served = new LinearLayout(this);
        served.setOrientation(LinearLayout.HORIZONTAL);
        served.setGravity(Gravity.CENTER_VERTICAL);
        int bs = dp(34);
        String[] lines = {"4", "5", "6", "7", "S"};
        for (String ln : lines) {
            BulletView bv = bullet(ln, bs);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(bs, bs);
            lp.rightMargin = dp(8);
            served.addView(bv, lp);
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(WRAP, WRAP);
        sp.topMargin = dp(6);
        hleft.addView(served, sp);
        header.addView(hleft, new LinearLayout.LayoutParams(0, WRAP, 1f));

        LinearLayout hright = new LinearLayout(this);
        hright.setOrientation(LinearLayout.VERTICAL);
        hright.setGravity(Gravity.END);
        clockTv = tv("", 42, 0xFFFFFFFF, true);
        clockTv.setGravity(Gravity.END);
        dateTv = tv("", 17, 0xFF9AA0A6, false);
        dateTv.setGravity(Gravity.END);
        // Fixed width: a wrap_content clock would re-layout the whole screen every second.
        int cw = (int) Math.ceil(clockTv.getPaint().measureText("00:00:00 AM")) + dp(2);
        hright.addView(clockTv, new LinearLayout.LayoutParams(cw, WRAP));
        hright.addView(dateTv, new LinearLayout.LayoutParams(WRAP, WRAP));
        header.addView(hright, new LinearLayout.LayoutParams(WRAP, WRAP));
        col.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));

        // divider
        View div = new View(this);
        div.setBackgroundColor(0xFF2A2A2A);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(MATCH, dp(2));
        dp2.topMargin = dp(10);
        dp2.bottomMargin = dp(6);
        col.addView(div, dp2);

        // column header
        LinearLayout chead = new LinearLayout(this);
        chead.setOrientation(LinearLayout.HORIZONTAL);
        TextView ch1 = tv("TRAIN", 14, 0xFF7A7F87, true);
        ch1.setLetterSpacing(0.12f);
        TextView ch2 = tv("ARRIVES", 14, 0xFF7A7F87, true);
        ch2.setLetterSpacing(0.12f);
        ch2.setGravity(Gravity.END);
        chead.addView(ch1, new LinearLayout.LayoutParams(0, WRAP, 1f));
        chead.addView(ch2, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(MATCH, WRAP);
        chp.bottomMargin = dp(6);
        col.addView(chead, chp);

        // Board
        board = new LinearLayout(this);
        board.setOrientation(LinearLayout.VERTICAL);
        col.addView(board, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        message = tv("Loading live arrivals\u2026", 22, 0xFFB0B4BA, false);
        message.setPadding(0, dp(20), 0, 0);
        board.addView(message);
        for (int i = 0; i < ROWS; i++) {
            rows[i] = new Row(i);
            board.addView(rows[i].view);
        }

        col.addView(buildCarousel());

        // Footer status
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setBackgroundColor(0xFF0A0A0A);
        int fp = dp(12);
        footer.setPadding(fp, dp(10), fp, dp(10));
        statusTv = tv("\u25CF CONNECTING TO MTA REAL-TIME FEED", 16, 0xFFF0C808, true);
        footer.addView(statusTv, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView brand = tv("MTA  \u2022  GTFS-realtime", 16, 0xFF8A8F96, false);
        footer.addView(brand, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams fpp = new LinearLayout.LayoutParams(MATCH, WRAP);
        fpp.topMargin = dp(8);
        col.addView(footer, fpp);

        return col;
    }

    // ---------------- weather + news carousel ----------------
    private static final long SLIDE_MS = 8000L;
    private static final long EXTRAS_MS = 10 * 60 * 1000L;
    private static final long NEWS_MAX_AGE_MS = 4 * 60 * 60 * 1000L;

    private android.widget.FrameLayout band;
    private Card card, spare;
    private int slide = 0;
    private Extras.Weather weather;
    private List<Extras.Headline> news = new ArrayList<Extras.Headline>();

    private View buildCarousel() {
        band = new android.widget.FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF141414);
        bg.setCornerRadius(dp(10));
        band.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, dp(72));
        lp.topMargin = dp(4);
        band.setLayoutParams(lp);
        card = new Card();
        spare = new Card();
        card.set("WEATHER", 0xFF0039A6, "Loading weather and headlines\u2026", Extras.PLACE);
        spare.view.setVisibility(View.INVISIBLE);
        band.addView(card.view, new android.widget.FrameLayout.LayoutParams(MATCH, MATCH));
        band.addView(spare.view, new android.widget.FrameLayout.LayoutParams(MATCH, MATCH));
        return band;
    }

    /** One carousel card. Two of these are recycled: one on screen, one sliding in. */
    private final class Card {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final TextView pill, title, sub;
        final GradientDrawable pillBg = new GradientDrawable();

        Card() {
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(14), 0, dp(14), 0);
            pill = tv("", 14, 0xFFFFFFFF, true);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(0, dp(5), 0, dp(5));
            pillBg.setCornerRadius(dp(4));
            pill.setBackground(pillBg);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(92), WRAP);
            pp.rightMargin = dp(16);
            view.addView(pill, pp);
            LinearLayout t = new LinearLayout(MainActivity.this);
            t.setOrientation(LinearLayout.VERTICAL);
            title = tv("", 19, 0xFFFFFFFF, true);
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            // shrink long headlines so they fit on one line where possible
            title.setAutoSizeTextTypeUniformWithConfiguration(13, 19, 1, TypedValue.COMPLEX_UNIT_SP);
            sub = tv("", 14, 0xFF9AA0A6, false);
            sub.setMaxLines(1);
            t.addView(title, new LinearLayout.LayoutParams(MATCH, dp(30)));
            t.addView(sub, new LinearLayout.LayoutParams(MATCH, WRAP));
            view.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }

        void set(String tag, int color, String titleText, String subText) {
            pill.setText(tag);
            pillBg.setColor(color);
            title.setText(titleText);
            sub.setText(subText);
        }
    }

    private List<Extras.Headline> freshNews() {
        List<Extras.Headline> out = new ArrayList<Extras.Headline>();
        long now = System.currentTimeMillis();
        for (Extras.Headline h : news) if (now - h.publishedMs <= NEWS_MAX_AGE_MS) out.add(h);
        return out;
    }

    private void fill(Card c, int i, List<Extras.Headline> fresh) {
        if (i == 0) {
            if (weather == null) c.set("WEATHER", 0xFF0039A6, "Weather unavailable, retrying", Extras.PLACE);
            else c.set("WEATHER", 0xFF0039A6,
                    Math.round(weather.tempF) + "\u00B0F  " + Extras.desc(weather.code),
                    Extras.PLACE + "  \u2022  High " + Math.round(weather.hiF) + "\u00B0  Low "
                            + Math.round(weather.loF) + "\u00B0  \u2022  Humidity " + weather.humidity + "%");
            return;
        }
        Extras.Headline h = fresh.get(i - 1);
        long m = Math.max(0, (System.currentTimeMillis() - h.publishedMs) / 60000L);
        String age = m < 60 ? m + " min ago" : (m / 60) + " hr " + (m % 60) + " min ago";
        c.set("NEWS", 0xFFEE352E, h.title, (h.source.isEmpty() ? "" : h.source + "  \u2022  ") + age);
    }

    private void showSlide(int i) {
        List<Extras.Headline> fresh = freshNews();
        slide = i % (fresh.size() + 1);
        final Card in = spare, old = card;
        card = in;
        spare = old;
        fill(in, slide, fresh);
        int w = band.getWidth();
        in.view.animate().cancel();
        old.view.animate().cancel();
        in.view.setTranslationX(w);
        in.view.setVisibility(View.VISIBLE);
        in.view.animate().translationX(0).setDuration(700).withEndAction(null).start();
        old.view.animate().translationX(-w).setDuration(700)
                .withEndAction(() -> old.view.setVisibility(View.INVISIBLE)).start();
    }

    private final Runnable carouselTick = new Runnable() {
        public void run() {
            showSlide(slide + 1);
            ui.postDelayed(this, SLIDE_MS);
        }
    };

    private final Runnable extrasLoop = this::fetchExtras;

    private void fetchExtras() {
        if (loadingExtras) return;
        loadingExtras = true;
        io.execute(() -> {
            final Extras.Weather w = Extras.weather();
            final List<Extras.Headline> n = Extras.headlines();
            ui.post(() -> {
                loadingExtras = false;
                boolean first = weather == null && w.ok;
                if (w.ok) weather = w;
                if (n != null) news = n;
                long wait = (w.ok && n != null) ? EXTRAS_MS : 60000L;
                extrasDueMs = SystemClock.elapsedRealtime() + wait;
                if (!started) return;
                if (first) showSlide(0);
                ui.removeCallbacks(extrasLoop);
                ui.postDelayed(extrasLoop, wait);
            });
        });
    }

    // ---------------- clock + countdowns ----------------
    private final SimpleDateFormat clockFmt = nyc("h:mm:ss a");
    private final SimpleDateFormat dateFmt = nyc("EEEE, MMM d  z");
    private final SimpleDateFormat rowFmt = nyc("h:mm a");
    private final SimpleDateFormat updatedFmt = nyc("h:mm:ss a z");

    private SimpleDateFormat nyc(String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(NYC);
        return f;
    }

    private static void setIfChanged(TextView t, String s) {
        if (!s.contentEquals(t.getText())) t.setText(s);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            long ms = System.currentTimeMillis();
            Date now = new Date(ms);
            clockTv.setText(clockFmt.format(now));
            setIfChanged(dateTv, "NEW YORK  \u2022  " + dateFmt.format(now).toUpperCase(Locale.US));
            renderBoard(ms / 1000L);
            ui.postDelayed(this, 1000 - ms % 1000); // stay aligned to the wall clock
        }
    };

    // ---------------- data ----------------
    private final Runnable fetchLoop = new Runnable() {
        public void run() {
            fetchOnce();
            ui.postDelayed(this, REFRESH_MS);
        }
    };

    private void fetchOnce() {
        if (loading) return;
        loading = true;
        io.execute(() -> {
            List<GtfsRt.Arr> parsed = null;
            try {
                parsed = GtfsRt.parse(Http.get(FEED, "GCTBoard/1.0"), STOPS);
                Collections.sort(parsed, (x, y) -> Long.compare(x.time, y.time));
            } catch (Exception e) {
                parsed = null;
                Log.w("GCT", "arrivals", e);
            }
            final List<GtfsRt.Arr> result = parsed;
            ui.post(() -> {
                loading = false;
                if (result != null) onFeed(result); else onFeedError();
            });
        });
    }

    private void onFeed(List<GtfsRt.Arr> sorted) {
        arrivals = sorted;
        renderBoard(System.currentTimeMillis() / 1000L);
        lastUpdated = updatedFmt.format(new Date());
        statusTv.setTextColor(0xFF37D067);
        statusTv.setText("\u25CF LIVE  \u2022  UPDATED " + lastUpdated);
    }

    private void onFeedError() {
        statusTv.setTextColor(0xFFFF4D4D);
        statusTv.setText("\u25CF FEED UNAVAILABLE \u2014 RETRYING\u2026"
                + (lastUpdated.isEmpty() ? "" : "  LAST UPDATE " + lastUpdated));
    }

    /** Binds the next trains to the fixed rows. Runs every second, so unchanged views are left alone. */
    private void renderBoard(long now) {
        if (arrivals == null) return;
        int from = 0;
        while (from < arrivals.size() && arrivals.get(from).time <= now - 30) from++;
        int n = Math.min(ROWS, arrivals.size() - from);
        for (int i = 0; i < ROWS; i++) rows[i].bind(i < n ? arrivals.get(from + i) : null, now);
        if (n == 0) setIfChanged(message, "No upcoming trains reported right now.");
        message.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
    }

    /** One arrivals row, created once and rebound. */
    private final class Row {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final BulletView bullet = new BulletView(MainActivity.this);
        final TextView dest, mins, unit, clock;
        GtfsRt.Arr shown;

        Row(int idx) {
            view.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(idx % 2 == 0 ? 0xFF101010 : 0xFF070707);
            bg.setCornerRadius(dp(10));
            view.setBackground(bg);
            view.setPadding(dp(14), dp(5), dp(14), dp(5));
            view.setVisibility(View.GONE);

            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(30), dp(30));
            bp.rightMargin = dp(16);
            view.addView(bullet, bp);

            dest = tv("", 23, 0xFFFFFFFF, true);
            dest.setMaxLines(1);
            dest.setEllipsize(android.text.TextUtils.TruncateAt.END);
            view.addView(dest, new LinearLayout.LayoutParams(0, WRAP, 1f));

            mins = tv("", 25, 0xFFF5C518, true);
            view.addView(mins, new LinearLayout.LayoutParams(WRAP, WRAP));
            unit = tv(" min", 16, 0xFF9AA0A6, false);
            LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(WRAP, WRAP);
            up.rightMargin = dp(12);
            view.addView(unit, up);

            clock = tv("", 18, 0xFFC7CBD1, false);
            clock.setMinWidth(dp(96));
            clock.setGravity(Gravity.END);
            view.addView(clock, new LinearLayout.LayoutParams(WRAP, WRAP));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.bottomMargin = dp(6);
            view.setLayoutParams(lp);
        }

        void bind(GtfsRt.Arr a, long now) {
            view.setVisibility(a == null ? View.GONE : View.VISIBLE);
            if (a == null) return;
            if (a != shown) {
                shown = a;
                boolean express = Lines.express(a.route);
                bullet.set(Lines.label(a.route), Lines.color(a.route), express);
                setIfChanged(dest, Lines.dest(a.route, a.dir) + (express ? "   \u25C6 EXPRESS" : ""));
                setIfChanged(clock, rowFmt.format(new Date(a.time * 1000L)));
            }
            long diff = a.time - now;
            boolean arriving = diff < 60;
            setIfChanged(mins, arriving ? "Now" : String.valueOf(diff / 60));
            unit.setVisibility(arriving ? View.GONE : View.VISIBLE);
            LinearLayout.LayoutParams mp = (LinearLayout.LayoutParams) mins.getLayoutParams();
            int margin = arriving ? dp(10) : 0;
            if (mp.rightMargin != margin) {
                mp.rightMargin = margin;
                mins.setLayoutParams(mp);
            }
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            fetchOnce();
            return true;
        }
        return super.onKeyDown(keyCode, e);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(carouselTick);
        ui.postDelayed(carouselTick, SLIDE_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(carouselTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        io.shutdown();
    }
}
