package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Contenitore {@link FrameLayout} pensato per ospitare un {@code SupportMapFragment} all'interno
 * di uno {@code ScrollView} / {@code NestedScrollView}: disabilita l'intercettazione degli eventi
 * touch da parte del genitore per tutta la durata del gesto sulla mappa, rendendo fluido il pan
 * verticale oltre allo zoom.
 */
public class MapTouchContainer extends FrameLayout {

    public MapTouchContainer(@NonNull Context context) {
        super(context);
    }

    public MapTouchContainer(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public MapTouchContainer(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        ViewParent parent = getParent();
        if (parent != null) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_MOVE:
                    parent.requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    parent.requestDisallowInterceptTouchEvent(false);
                    break;
                default:
                    break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }
}
