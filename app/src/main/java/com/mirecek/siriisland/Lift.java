package com.mirecek.siriisland;

import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ScrollView;
import android.widget.HorizontalScrollView;

import java.util.ArrayList;
import java.util.List;

/**
 * Raises a control above the cards around it while it is pressed: the control and every parent up
 * to the page's scroll view (or the window content) get a translationZ without a shadow and stop
 * clipping, so a grown or stretched glass lens draws over neighbouring rows and outside its card
 * instead of being cut. {@link #drop} puts every changed property back.
 */
final class Lift {
    private static final float LIFT_DP = 8f;

    private record Saved(View v, float z, boolean clipChildren, boolean clipToPadding, boolean clipToOutline,
            int ambient, int spot) {}

    private final View view;
    private final List<Saved> lifted = new ArrayList<>();

    Lift(View view) { this.view = view; }

    boolean raised() { return !lifted.isEmpty(); }

    void raise() {
        if (!lifted.isEmpty()) return;
        float z = LIFT_DP * view.getResources().getDisplayMetrics().density;
        View v = view;
        while (true) {
            boolean group = v instanceof ViewGroup;
            lifted.add(new Saved(v, v.getTranslationZ(),
                    group && ((ViewGroup) v).getClipChildren(), group && ((ViewGroup) v).getClipToPadding(),
                    v.getClipToOutline(), v.getOutlineAmbientShadowColor(), v.getOutlineSpotShadowColor()));
            v.setOutlineAmbientShadowColor(Color.TRANSPARENT);
            v.setOutlineSpotShadowColor(Color.TRANSPARENT);
            v.setTranslationZ(z);
            if (v != view) {
                v.setClipToOutline(false);
                ((ViewGroup) v).setClipChildren(false);
                ((ViewGroup) v).setClipToPadding(false);
            }
            ViewParent p = v.getParent();
            // A horizontal card strip clips its own cards; lifting past it would un-clip the section around it
            // and let scrolled cards spill out of the rounded box.
            if (!(p instanceof ViewGroup g) || p instanceof ScrollView || p instanceof HorizontalScrollView
                    || g.getId() == android.R.id.content) break;
            v = g;
        }
    }

    void drop() {
        for (Saved s : lifted) {
            s.v.setTranslationZ(s.z);
            s.v.setClipToOutline(s.clipToOutline);
            s.v.setOutlineAmbientShadowColor(s.ambient);
            s.v.setOutlineSpotShadowColor(s.spot);
            if (s.v instanceof ViewGroup g) {
                g.setClipChildren(s.clipChildren);
                g.setClipToPadding(s.clipToPadding);
            }
        }
        lifted.clear();
    }
}
