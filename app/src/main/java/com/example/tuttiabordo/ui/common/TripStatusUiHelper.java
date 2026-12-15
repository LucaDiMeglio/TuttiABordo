package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.TripStatus;

import java.time.LocalDate;

/**
 * Utility UI per stilizzare in modo coerente il pill di stato operativo di una {@link ScheduledTrip}
 * (In corsa · In orario, In corsa · +X min, Cancellata, Conclusa, Programmata).
 */
public final class TripStatusUiHelper {

    private TripStatusUiHelper() {
    }

    /**
     * Aggiorna testo, colori e visibilità del badge di stato della corsa per la giornata odierna.
     */
    public static void bindStatusPill(TextView badge, ScheduledTrip trip, boolean showScheduled) {
        bindStatusPill(badge, trip, LocalDate.now(), showScheduled);
    }

    /**
     * Aggiorna testo, colori e visibilità del badge di stato della corsa per una data specifica.
     *
     * @param badge         TextView pill da configurare
     * @param trip          corsa da rappresentare
     * @param date          data di calendario per cui valutare lo stato
     * @param showScheduled se {@code false}, nasconde il badge per le corse semplicemente {@code SCHEDULED}
     */
    public static void bindStatusPill(TextView badge, ScheduledTrip trip, LocalDate date,
                                      boolean showScheduled) {
        if (badge == null || trip == null) {
            return;
        }
        Context ctx = badge.getContext();
        LocalDate target = date == null ? LocalDate.now() : date;
        TripStatus status = trip.getStatusOn(target);

        if (status == TripStatus.SCHEDULED && !showScheduled) {
            badge.setVisibility(View.GONE);
            return;
        }

        badge.setVisibility(View.VISIBLE);
        int fgRes;
        int bgRes;
        String text;

        switch (status) {
            case ACTIVE:
                if (trip.getDelayMinutes() > 0) {
                    text = ctx.getString(R.string.trip_status_live_delay, trip.getDelayMinutes());
                    fgRes = trip.getDelayMinutes() >= 15 ? R.color.crowding_high_fg : R.color.crowding_medium_fg;
                    bgRes = trip.getDelayMinutes() >= 15 ? R.color.crowding_high_bg : R.color.crowding_medium_bg;
                } else {
                    text = ctx.getString(R.string.trip_status_live_ontime);
                    fgRes = R.color.crowding_low_fg;
                    bgRes = R.color.crowding_low_bg;
                }
                break;
            case DELAYED:
                int delay = Math.max(1, trip.getDelayMinutes());
                text = ctx.getString(R.string.trip_status_live_delay, delay);
                fgRes = delay >= 15 ? R.color.crowding_high_fg : R.color.crowding_medium_fg;
                bgRes = delay >= 15 ? R.color.crowding_high_bg : R.color.crowding_medium_bg;
                break;
            case CANCELLED:
                text = ctx.getString(R.string.trip_status_cancelled);
                fgRes = R.color.cancelled_fg;
                bgRes = R.color.cancelled_bg;
                break;
            case COMPLETED:
                text = ctx.getString(R.string.trip_status_completed);
                fgRes = R.color.badge_neutral_fg;
                bgRes = R.color.badge_neutral_bg;
                break;
            case SCHEDULED:
            default:
                text = ctx.getString(R.string.trip_status_scheduled);
                fgRes = R.color.unisa_on_primary_container;
                bgRes = R.color.unisa_primary_container;
                break;
        }

        badge.setText(text);
        badge.setTextColor(ContextCompat.getColor(ctx, fgRes));
        badge.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, bgRes)));
    }
}
