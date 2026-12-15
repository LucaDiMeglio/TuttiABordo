package com.example.tuttiabordo.ui.passenger;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.ItemNearbyStopBinding;
import com.example.tuttiabordo.domain.CrowdingAggregator;
import com.example.tuttiabordo.domain.CrowdingForecast;
import com.example.tuttiabordo.domain.CrowdingPresentation;
import com.example.tuttiabordo.domain.NearbyStopInfo;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.ui.common.CrowdingUiHelper;
import com.example.tuttiabordo.ui.common.MapUiHelper;
import com.example.tuttiabordo.util.TimeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Adapter delle card fermata in stile Moovit nella tab "Fermate":
 * nome fermata, distanza e minuti a piedi, chip delle linee in transito, prossimo arrivo
 * live/programmato e badge affollamento (live con precedenza sullo storico, nascosto se assente).
 * <p>
 * Utilizza {@link DiffUtil} e pre-calcola la presentazione dell'affollamento per evitare
 * ricreazioni superflue di View durante gli aggiornamenti GPS live.
 */
final class NearbyStopAdapter extends RecyclerView.Adapter<NearbyStopAdapter.ViewHolder> {

    interface OnStopClickListener {
        void onStopClick(NearbyStopInfo info);
    }

    private final OnStopClickListener listener;
    private final CrowdingAggregator crowdingAggregator = new CrowdingAggregator();
    private List<StopRow> rows = Collections.emptyList();

    NearbyStopAdapter(OnStopClickListener listener) {
        this.listener = listener;
    }

    void submitItems(List<NearbyStopInfo> updated, List<ScheduledTrip> trips,
                     List<CrowdingReport> reports) {
        Map<String, ScheduledTrip> tripMap = new HashMap<>();
        if (trips != null) {
            for (ScheduledTrip trip : trips) {
                tripMap.put(trip.getId(), trip);
            }
        }
        List<CrowdingReport> safeReports = reports == null ? Collections.emptyList() : reports;

        List<StopRow> nextRows = new ArrayList<>(updated.size());
        for (NearbyStopInfo info : updated) {
            CrowdingPresentation crowding = null;
            if (info.hasNextArrival()) {
                ScheduledTrip nextTrip = info.getNextTripId() == null ? null : tripMap.get(info.getNextTripId());
                CrowdingLevel liveCrowding = nextTrip == null ? null : nextTrip.getLiveCrowdingLevel();
                int refMinute = nextTrip != null
                        ? nextTrip.getDepartureMinute()
                        : Math.max(0, info.getNextScheduledMinute());
                int hourSlot = CrowdingAggregator.hourSlotOf(refMinute);
                CrowdingForecast historical = crowdingAggregator.forecast(
                        safeReports, info.getNextLine().getId(), hourSlot);
                crowding = CrowdingPresentation.resolve(liveCrowding, historical);
            }
            nextRows.add(new StopRow(info, crowding, buildLineCodesKey(info.getServingLines())));
        }

        List<StopRow> oldRows = this.rows;
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldRows.size();
            }

            @Override
            public int getNewListSize() {
                return nextRows.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPos, int newPos) {
                return oldRows.get(oldPos).info.getStop().getId()
                        .equals(nextRows.get(newPos).info.getStop().getId());
            }

            @Override
            public boolean areContentsTheSame(int oldPos, int newPos) {
                return oldRows.get(oldPos).hasSameVisualContent(nextRows.get(newPos));
            }
        });
        this.rows = nextRows;
        diff.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemNearbyStopBinding binding = ItemNearbyStopBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        StopRow row = rows.get(position);
        NearbyStopInfo info = row.info;
        Context ctx = holder.itemView.getContext();
        ItemNearbyStopBinding b = holder.binding;

        b.tvNearbyStopName.setText(info.getStop().getName());
        if (info.getDistanceMeters() < 1000) {
            b.tvNearbyDistance.setText(ctx.getString(
                    R.string.nearby_stop_distance_walk, info.getDistanceMeters(), info.getWalkMinutes()));
        } else {
            b.tvNearbyDistance.setText(ctx.getString(
                    R.string.nearby_stop_distance_km,
                    info.getDistanceMeters() / 1000.0,
                    info.getWalkMinutes()));
        }

        // Rigenera le chip linee solo se la lista linee della fermata è cambiata
        if (!row.servingLinesKey.equals(b.llServingLineChips.getTag())) {
            b.llServingLineChips.setTag(row.servingLinesKey);
            b.llServingLineChips.removeAllViews();
            float density = ctx.getResources().getDisplayMetrics().density;
            int padH = Math.round(9 * density);
            int padV = Math.round(3 * density);
            int marginEnd = Math.round(6 * density);

            for (BusLine line : info.getServingLines()) {
                TextView chip = new TextView(ctx);
                chip.setText(line.getCode());
                chip.setTextColor(ContextCompat.getColor(ctx, R.color.white));
                chip.setTextSize(12f);
                chip.setTypeface(Typeface.DEFAULT_BOLD);
                chip.setBackgroundResource(R.drawable.bg_line_code);
                chip.setBackgroundTintList(ColorStateList.valueOf(MapUiHelper.parseLineColor(line)));
                chip.setPadding(padH, padV, padH, padV);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginEnd(marginEnd);
                chip.setLayoutParams(lp);
                b.llServingLineChips.addView(chip);
            }
        }

        // Prossimo passaggio (priorità GPS live, altrimenti schedulato) + affollamento
        if (!info.hasNextArrival()) {
            b.tvNearbyNextArrival.setText(R.string.nearby_stop_no_arrivals);
            b.tvNearbyNextArrival.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            b.tvNearbyNextArrival.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.surface_subtle)));
            CrowdingUiHelper.bindBadge(b.tvNearbyCrowdingBadge, null);
        } else {
            if (info.isLiveTracked()) {
                String timeText = TimeUtils.format(info.getNextEstimatedMinute());
                if (info.getNextDelayMinutes() > 0) {
                    String delayStr = ctx.getString(R.string.line_detail_delay_tag, info.getNextDelayMinutes());
                    b.tvNearbyNextArrival.setText(ctx.getString(
                            R.string.nearby_stop_next_live,
                            info.getNextLine().getCode(), timeText, delayStr));
                    int fg = info.getNextDelayMinutes() >= 15 ? R.color.crowding_high_fg : R.color.crowding_medium_fg;
                    int bg = info.getNextDelayMinutes() >= 15 ? R.color.crowding_high_bg : R.color.crowding_medium_bg;
                    b.tvNearbyNextArrival.setTextColor(ContextCompat.getColor(ctx, fg));
                    b.tvNearbyNextArrival.setBackgroundTintList(
                            ColorStateList.valueOf(ContextCompat.getColor(ctx, bg)));
                } else {
                    b.tvNearbyNextArrival.setText(ctx.getString(
                            R.string.nearby_stop_next_live_ontime,
                            info.getNextLine().getCode(),
                            timeText,
                            Math.max(0, info.getNextEtaMinutes())));
                    b.tvNearbyNextArrival.setTextColor(ContextCompat.getColor(ctx, R.color.crowding_low_fg));
                    b.tvNearbyNextArrival.setBackgroundTintList(
                            ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.crowding_low_bg)));
                }
            } else {
                b.tvNearbyNextArrival.setText(ctx.getString(
                        R.string.nearby_stop_next_scheduled,
                        info.getNextLine().getCode(),
                        TimeUtils.format(info.getNextScheduledMinute())));
                b.tvNearbyNextArrival.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
                b.tvNearbyNextArrival.setBackgroundTintList(
                        ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.surface_subtle)));
            }
            CrowdingUiHelper.bindBadge(b.tvNearbyCrowdingBadge, row.crowding);
        }

        holder.itemView.setOnClickListener(v -> listener.onStopClick(info));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    private static String buildLineCodesKey(List<BusLine> lines) {
        StringBuilder sb = new StringBuilder();
        for (BusLine line : lines) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(line.getId());
        }
        return sb.toString();
    }

    private static final class StopRow {
        final NearbyStopInfo info;
        final CrowdingPresentation crowding;
        final String servingLinesKey;

        StopRow(NearbyStopInfo info, CrowdingPresentation crowding, String servingLinesKey) {
            this.info = info;
            this.crowding = crowding;
            this.servingLinesKey = servingLinesKey;
        }

        boolean hasSameVisualContent(StopRow other) {
            NearbyStopInfo a = this.info;
            NearbyStopInfo b = other.info;
            String aLineId = a.getNextLine() == null ? null : a.getNextLine().getId();
            String bLineId = b.getNextLine() == null ? null : b.getNextLine().getId();
            return a.getDistanceMeters() == b.getDistanceMeters()
                    && a.getWalkMinutes() == b.getWalkMinutes()
                    && servingLinesKey.equals(other.servingLinesKey)
                    && Objects.equals(aLineId, bLineId)
                    && Objects.equals(a.getNextTripId(), b.getNextTripId())
                    && a.getNextScheduledMinute() == b.getNextScheduledMinute()
                    && a.getNextEstimatedMinute() == b.getNextEstimatedMinute()
                    && a.getNextDelayMinutes() == b.getNextDelayMinutes()
                    && a.getNextEtaMinutes() == b.getNextEtaMinutes()
                    && a.isLiveTracked() == b.isLiveTracked()
                    && Objects.equals(crowding, other.crowding);
        }
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemNearbyStopBinding binding;

        ViewHolder(ItemNearbyStopBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
