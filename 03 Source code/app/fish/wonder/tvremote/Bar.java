package fish.wonder.tvremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** What comes up over a channel: its name, what's on, and how far along it is. */
final class Bar extends LinearLayout {
    private final TextView name, on, left, right;
    private final Line line;
    private final float dp;

    Bar(Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0xB0000000, 0xE6000000}));
        setPadding(px(48), px(64), px(48), px(30));
        name = text(c, 30, 0xFFFFFFFF, true);
        on = text(c, 17, 0xD9FFFFFF, false);
        addView(name);
        addView(on);
        line = new Line(c);
        LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, px(6));
        p.topMargin = px(14);
        addView(line, p);
        LinearLayout ends = new LinearLayout(c);
        left = text(c, 14, 0xB3FFFFFF, false);
        right = text(c, 14, 0xB3FFFFFF, false);
        right.setGravity(Gravity.END);
        ends.addView(left, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        ends.addView(right, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        p = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.topMargin = px(8);
        addView(ends, p);
    }

    private int px(int v) { return Math.round(v * dp); }

    private static TextView text(Context c, int size, int colour, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(size);
        t.setTextColor(colour);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    void say(String title, String about) {
        name.setText(title);
        on.setText(about);
        on.setVisibility(about.isEmpty() ? GONE : VISIBLE);
    }

    /** How far along, from 0 to 1, or less than 0 for no line at all. */
    void at(double part, String from, String to) {
        line.setVisibility(part < 0 ? GONE : VISIBLE);
        ((View) left.getParent()).setVisibility(from.isEmpty() && to.isEmpty() ? GONE : VISIBLE);
        line.part = (float) Math.max(0, Math.min(1, part));
        line.invalidate();
        left.setText(from);
        right.setText(to);
    }

    static ViewGroup.LayoutParams low() { return new android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); }

    private static final class Line extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        float part;

        Line(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            r.set(0, 0, w, h);
            p.setColor(0x52FFFFFF);
            c.drawRoundRect(r, h / 2, h / 2, p);
            r.set(0, 0, Math.max(h, w * part), h);
            p.setColor(0xFFFFFFFF);
            c.drawRoundRect(r, h / 2, h / 2, p);
        }
    }
}
