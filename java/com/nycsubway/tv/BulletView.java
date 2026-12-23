package com.nycsubway.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** A NYC subway route "bullet": colored circle (local) or diamond (express) with the route label. */
public class BulletView extends View {

    private String label = "";
    private int color = Lines.GREY;
    private boolean diamond = false;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF rect = new RectF();
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();

    public BulletView(Context c) {
        super(c);
        fill.setStyle(Paint.Style.FILL);
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    }

    public void set(String label, int color, boolean diamond) {
        if (label.equals(this.label) && color == this.color && diamond == this.diamond) return;
        this.label = label; this.color = color; this.diamond = diamond;
        invalidate();
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float s = Math.min(w, h);
        fill.setColor(color);
        if (diamond) {
            cv.save();
            cv.rotate(45, cx, cy);
            float side = s * 0.66f;
            rect.set(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2);
            cv.drawRoundRect(rect, s * 0.06f, s * 0.06f, fill);
            cv.restore();
        } else {
            cv.drawCircle(cx, cy, s * 0.46f, fill);
        }
        text.setTextSize(s * 0.52f);
        Paint.FontMetrics fm = metrics;
        text.getFontMetrics(fm);
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        cv.drawText(label, cx, baseline, text);
    }
}
