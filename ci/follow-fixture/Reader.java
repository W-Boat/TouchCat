package io.github.wboat.followfixture;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

/** Independent stock Android controls on the fixed-size CI emulator. No TouchCat code or permissions. */
public final class Reader extends Activity {
    // Isolate two event patterns common in web and toolkit-backed controls. No
    // semantic click, physical child offsets, focus or SCROLLED events are sent.
    private final class Virtual extends TextView {
        private final boolean list;
        private boolean checked;
        private int first = 3;
        Virtual(boolean list) {
            super(Reader.this);
            this.list = list;
            setGravity(Gravity.CENTER);
            setText(list ? "Virtual list" : "Check");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setBackgroundColor(0xffdddddd);
            setOnClickListener(v -> {
                checked = !checked;
                setBackgroundColor(checked ? 0xffaaaaaa : 0xffdddddd);
                if (!list) report(0);
                else {
                    report(first);
                    postDelayed(() -> { first = first == 3 ? 7 : 3; report(first); }, 210);
                }
            });
        }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setCheckable(!list);
            info.setChecked(!list && checked);
            info.setScrollable(list);
        }
        @Override public void sendAccessibilityEventUnchecked(AccessibilityEvent ignored) {}
        private void report(int index) {
            AccessibilityEvent a = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            a.setClassName(list ? "android.widget.ListView" : "android.widget.CheckBox");
            a.setSource(this);
            a.setPackageName(getPackageName());
            if (list) {
                a.setContentChangeTypes(AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE);
                a.setFromIndex(index);
                a.setToIndex(index + 5);
                a.setItemCount(30);
            } else {
                a.setContentChangeTypes(1 << 13); // CONTENT_CHANGE_TYPE_CHECKED, including on old SDKs
                a.setChecked(checked);
            }
            getParent().requestSendAccessibilityEvent(this, a);
        }
    }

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
        // The right pane is independently scrollable. Its enclosing window is much larger.
        // Keep the checkbox above it so both changes remain independently testable.
        page.addView(new Virtual(true), at(640, 800, 360, 880));
        page.addView(new Virtual(false), at(640, 940, 360, 140));
        SeekBar seek = new SeekBar(this);
        seek.setMax(100);
        page.addView(seek, at(60, 1800, 960, 110));
        setContentView(scroll);
    }
}
