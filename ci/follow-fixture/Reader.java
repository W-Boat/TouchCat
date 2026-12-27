package io.github.wboat.followfixture;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;

/** Independent stock Android controls on the fixed-size CI emulator. No TouchCat code or permissions. */
public final class Reader extends Activity {
    private final FrameLayout.LayoutParams at(int x, int y, int w, int h) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
        p.leftMargin = x;
        p.topMargin = y;
        return p;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        FrameLayout page = new FrameLayout(this);
        scroll.addView(page);
        for (int i = 0; i < 3; i++) {
            Button b = new Button(this);
            b.setText("Button " + (i + 1));
            b.setOnClickListener(v -> b.setText("Tapped"));
            page.addView(b, at(i == 0 ? 640 : 70, 180 + 1370 * i, 360, 140));
        }
        TextView words = new TextView(this) {
            @Override public void sendAccessibilityEventUnchecked(AccessibilityEvent event) {
                // Exercise selection alone, even on ROMs where a long click also fires.
                if (event.getEventType() != AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
                    super.sendAccessibilityEventUnchecked(event);
                }
            }
        };
        words.setTextSize(25);
        words.setText("Winter morning sunshine\nA sleepy cat on the rug");
        words.setGravity(Gravity.CENTER);
        words.setTextIsSelectable(true);
        page.addView(words, at(20, 480, 1040, 260));
        for (int i = 0; i < 14; i++) {
            TextView row = new TextView(this);
            row.setTextSize(19);
            row.setText("Line " + (i + 1));
            row.setGravity(Gravity.CENTER_VERTICAL);
            page.addView(row, at(110, 850 + 235 * i, 800, 115));
        }
        setContentView(scroll);
    }
}
