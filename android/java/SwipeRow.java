// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.animation.ValueAnimator;
import android.view.*;
import android.widget.*;

// Keep the action outside the clipped row until the user pulls it into view.
final class SwipeRow extends FrameLayout {
    static final class Group {
        private SwipeRow open;

        boolean close() {
            if (open == null) return false;
            open.setOpen(false);
            return true;
        }
    }

    private final Group group;
    private final View label;
    private final Button remove;
    private final int distance, slop;
    private float startX, startY, origin;
    private boolean dragging;
    private ValueAnimator animation;
    private float offset;

    SwipeRow(Lab host, Group group, View label, Button remove) {
        super(host);
        this.group = group;
        this.label = label;
        this.remove = remove;
        distance = host.dp(78);
        slop = ViewConfiguration.get(host).getScaledTouchSlop();
        addView(label, new LayoutParams(-1, -2));
        addView(remove, new LayoutParams(host.dp(68), host.dp(48),
                                        Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        remove.setTranslationX(distance);
        remove.setVisibility(INVISIBLE);
    }

    // Shrink the label from the right so short names remain identifiable.
    private void reveal(float x) {
        offset = x;
        LayoutParams lp = (LayoutParams) label.getLayoutParams();
        lp.rightMargin = Math.round(-x);
        label.setLayoutParams(lp);
        remove.setTranslationX(distance + x);
        remove.setVisibility(x < 0 ? VISIBLE : INVISIBLE);
    }

    private void setOpen(boolean show) {
        if (show && group.open != this) group.close();
        group.open = show ? this : null;
        if (animation != null) animation.cancel();
        animation = ValueAnimator.ofFloat(offset, show ? -distance : 0f);
        animation.setDuration(150);
        animation.addUpdateListener(v -> reveal((float) v.getAnimatedValue()));
        animation.start();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = e.getX();
                startY = e.getY();
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - startX;
                if (Math.abs(dx) > slop && Math.abs(dx) > 1.3f * Math.abs(e.getY() - startY)) {
                    if (group.open != this) group.close();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (animation != null) animation.cancel();
                    origin = offset;
                    dragging = true;
                    return true;
                }
                break;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return super.onTouchEvent(e);
        float target = Math.max(-distance, Math.min(0, origin + e.getX() - startX));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                reveal(target);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                setOpen(e.getActionMasked() == MotionEvent.ACTION_UP && target < -distance / 2f);
                break;
        }
        return true;
    }
}
