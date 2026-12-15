package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.domain.CrowdingPresentation;
import com.example.tuttiabordo.model.CrowdingLevel;

/**
 * Utility UI per stilizzare in modo uniforme i badge di affollamento
 * (live o storico) a partire da {@link CrowdingPresentation}.
 * <p>
 * Quando non esistono dati disponibili ({@code !presentation.isVisible()}),
 * il badge viene nascosto completamente ({@link View#GONE}).
 */
public final class CrowdingUiHelper {

    private CrowdingUiHelper() {
    }

    /**
     * Applica testo, visibilità e colori semantici di {@code presentation} a una {@link TextView}.
     * <p>
     * Precondizione: {@code badge != null}.
     * Postcondizione: se {@code presentation == null || !presentation.isVisible()} la view è
     * {@link View#GONE}; altrimenti è {@link View#VISIBLE} con etichetta esatta e colore semantico.
     */
    public static void bindBadge(TextView badge, CrowdingPresentation presentation) {
        if (badge == null) {
            throw new IllegalArgumentException("TextView badge obbligatoria");
        }
        if (presentation == null || !presentation.isVisible()) {
            badge.setVisibility(View.GONE);
            badge.setText("");
            return;
        }

        Context ctx = badge.getContext();
        CrowdingLevel level = presentation.getLevel();
        int fgColorRes;
        int bgColorRes;
        switch (level) {
            case LOW:
                fgColorRes = R.color.crowding_low_fg;
                bgColorRes = R.color.crowding_low_bg;
                break;
            case MEDIUM:
                fgColorRes = R.color.crowding_medium_fg;
                bgColorRes = R.color.crowding_medium_bg;
                break;
            case HIGH:
            default:
                fgColorRes = R.color.crowding_high_fg;
                bgColorRes = R.color.crowding_high_bg;
                break;
        }

        badge.setVisibility(View.VISIBLE);
        badge.setText(presentation.getLabel());
        badge.setTextColor(ContextCompat.getColor(ctx, fgColorRes));
        badge.setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(ctx, bgColorRes)));
    }
}
