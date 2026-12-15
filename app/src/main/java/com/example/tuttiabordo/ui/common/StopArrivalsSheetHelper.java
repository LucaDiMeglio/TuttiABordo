package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FavoritesRepository;
import com.example.tuttiabordo.databinding.BottomSheetMapDetailBinding;
import com.example.tuttiabordo.domain.StopArrival;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.util.TimeUtils;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/**
 * Helper UI condiviso tra {@code PassengerMapFragment} e {@code NearbyStopsFragment}
 * per mostrare il {@link BottomSheetDialog} di dettaglio fermata con i prossimi passaggi
 * live/programmati, il toggle preferito e le azioni contestuali.
 */
public final class StopArrivalsSheetHelper {

    public interface Actions {
        void onArrivalClick(String tripId, String lineId);

        default void onLineClick(String lineId) {
        }

        default void onPrimaryActionClick() {
        }
    }

    private StopArrivalsSheetHelper() {
    }

    /**
     * Apre il BottomSheet di dettaglio fermata.
     *
     * @param context          contesto UI
     * @param stop             fermata selezionata
     * @param subtitle         sottotitolo (es. distanza a piedi oppure "Linee in transito")
     * @param arrivals         lista ordinata dei prossimi passaggi calcolata da {@code NearbyStopsFinder}
     * @param servingLines     eventuali linee servite da elencare come link rapidi (può essere vuota)
     * @param favoritesRepo    repository preferiti per il pulsante stella
     * @param primaryActionRes testo opzionale del pulsante primario (0 per nasconderlo)
     * @param actions          callback sui tap delle righe e del pulsante primario
     */
    public static void show(@NonNull Context context,
                            @NonNull BusStop stop,
                            @NonNull String subtitle,
                            @NonNull List<StopArrival> arrivals,
                            @NonNull List<BusLine> servingLines,
                            @NonNull FavoritesRepository favoritesRepo,
                            @StringRes int primaryActionRes,
                            @NonNull Actions actions) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        BottomSheetMapDetailBinding sheet = BottomSheetMapDetailBinding.inflate(
                LayoutInflater.from(context));
        dialog.setContentView(sheet.getRoot());

        sheet.tvSheetTitle.setText(stop.getName());
        sheet.tvSheetSubtitle.setText(subtitle);
        sheet.btnSheetFavorite.setVisibility(View.VISIBLE);
        updateFavoriteIcon(context, sheet, favoritesRepo, stop.getId());
        sheet.btnSheetFavorite.setOnClickListener(v -> {
            favoritesRepo.toggleFavoriteStop(stop.getId());
            updateFavoriteIcon(context, sheet, favoritesRepo, stop.getId());
        });

        sheet.tvSheetSectionHeader.setText(R.string.map_stop_sheet_eta_title);

        if (arrivals.isEmpty()) {
            addRow(context, sheet.llSheetRows, context.getString(R.string.map_stop_no_live_eta),
                    false, null);
        } else {
            for (StopArrival arrival : arrivals) {
                String label = formatArrivalRow(context, arrival);
                addRow(context, sheet.llSheetRows, label, arrival.isLiveTracked(), () -> {
                    dialog.dismiss();
                    actions.onArrivalClick(arrival.getTripId(), arrival.getLine().getId());
                });
            }
        }

        for (BusLine line : servingLines) {
            String rowText = context.getString(
                    R.string.stop_serving_line_row, line.getCode(), line.getName());
            addRow(context, sheet.llSheetRows, rowText, false, () -> {
                dialog.dismiss();
                actions.onLineClick(line.getId());
            });
        }

        if (primaryActionRes != 0) {
            sheet.btnSheetPrimaryAction.setVisibility(View.VISIBLE);
            sheet.btnSheetPrimaryAction.setText(primaryActionRes);
            sheet.btnSheetPrimaryAction.setOnClickListener(v -> {
                dialog.dismiss();
                actions.onPrimaryActionClick();
            });
        }

        dialog.show();
    }

    private static String formatArrivalRow(Context ctx, StopArrival arrival) {
        BusLine line = arrival.getLine();
        if (arrival.isLiveTracked()) {
            String etaText = arrival.getEtaMinutes() == 0
                    ? ctx.getString(R.string.eta_arriving_now)
                    : ctx.getString(R.string.eta_minutes, arrival.getEtaMinutes());
            String statusText = arrival.getDelayMinutes() > 0
                    ? ctx.getString(R.string.line_detail_delay_tag, arrival.getDelayMinutes())
                    : ctx.getString(R.string.trip_detail_ontime_pill);
            return ctx.getString(R.string.stop_arrival_live_row,
                    line.getCode(), line.getName(), etaText, statusText);
        }
        return ctx.getString(R.string.stop_arrival_scheduled_row,
                TimeUtils.format(arrival.getPassMinute()), line.getCode(), line.getName());
    }

    /**
     * Aggiunge una riga cliccabile/informativa stilizzata con padding in {@code dp}.
     */
    public static void addRow(Context ctx, ViewGroup container, String text,
                              boolean highlightLive, @Nullable Runnable onClick) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(14f);
        int padV = Math.round(6 * ctx.getResources().getDisplayMetrics().density);
        tv.setPadding(0, padV, 0, padV);
        int colorRes = onClick == null
                ? R.color.text_secondary
                : (highlightLive ? R.color.unisa_secondary : R.color.unisa_primary);
        tv.setTextColor(ContextCompat.getColor(ctx, colorRes));
        if (onClick != null) {
            tv.setOnClickListener(v -> onClick.run());
        }
        container.addView(tv);
    }

    private static void updateFavoriteIcon(Context ctx, BottomSheetMapDetailBinding sheet,
                                           FavoritesRepository favoritesRepo, String stopId) {
        boolean fav = favoritesRepo.isFavoriteStop(stopId);
        sheet.btnSheetFavorite.setImageResource(
                fav ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        sheet.btnSheetFavorite.setContentDescription(ctx.getString(
                fav ? R.string.action_favorite_remove : R.string.action_favorite_add));
    }
}
