package com.example.tuttiabordo.ui.passenger;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.ItemTripStopTimelineBinding;
import com.example.tuttiabordo.domain.StopProgressStatus;
import com.example.tuttiabordo.domain.StopScheduleEntry;
import com.example.tuttiabordo.util.TimeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Adapter della timeline verticale fermata-per-fermata in {@link TripDetailActivity}:
 * mostra a sinistra orario programmato + stima GPS/ritardo e a destra fermata e stato di avanzamento.
 */
final class TripStopTimelineAdapter extends RecyclerView.Adapter<TripStopTimelineAdapter.ViewHolder> {

    @ColorInt
    private final int lineColor;
    private List<StopScheduleEntry> entries = Collections.emptyList();

    TripStopTimelineAdapter(@ColorInt int lineColor) {
        this.lineColor = lineColor;
    }

    void submitEntries(List<StopScheduleEntry> updated) {
        List<StopScheduleEntry> oldEntries = this.entries;
        List<StopScheduleEntry> nextEntries = new ArrayList<>(updated);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldEntries.size();
            }

            @Override
            public int getNewListSize() {
                return nextEntries.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPos, int newPos) {
                return oldEntries.get(oldPos).getStop().getId()
                        .equals(nextEntries.get(newPos).getStop().getId());
            }

            @Override
            public boolean areContentsTheSame(int oldPos, int newPos) {
                StopScheduleEntry a = oldEntries.get(oldPos);
                StopScheduleEntry b = nextEntries.get(newPos);
                return a.getScheduledMinute() == b.getScheduledMinute()
                        && a.getEstimatedMinute() == b.getEstimatedMinute()
                        && a.getDelayMinutes() == b.getDelayMinutes()
                        && a.hasLiveEstimate() == b.hasLiveEstimate()
                        && a.getProgressStatus() == b.getProgressStatus();
            }
        });
        this.entries = nextEntries;
        diff.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemTripStopTimelineBinding binding = ItemTripStopTimelineBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        StopScheduleEntry entry = entries.get(position);
        Context ctx = holder.itemView.getContext();
        ItemTripStopTimelineBinding b = holder.binding;

        b.tvScheduledTime.setText(TimeUtils.format(entry.getScheduledMinute()));
        b.tvTimelineStopName.setText(entry.getStop().getName());

        if (entry.hasLiveEstimate()) {
            int delay = entry.getDelayMinutes();
            int fgRes;
            int bgRes;
            String pillText;
            if (delay == 0) {
                fgRes = R.color.crowding_low_fg;
                bgRes = R.color.crowding_low_bg;
                pillText = ctx.getString(R.string.trip_detail_ontime_pill);
            } else if (delay < 15) {
                fgRes = R.color.crowding_medium_fg;
                bgRes = R.color.crowding_medium_bg;
                pillText = ctx.getString(R.string.line_detail_delay_tag, delay);
            } else {
                fgRes = R.color.crowding_high_fg;
                bgRes = R.color.crowding_high_bg;
                pillText = ctx.getString(R.string.line_detail_delay_tag, delay);
            }

            b.tvEstimatedTime.setVisibility(View.VISIBLE);
            b.tvEstimatedTime.setText(TimeUtils.format(entry.getEstimatedMinute()));
            b.tvEstimatedTime.setTextColor(ContextCompat.getColor(ctx, fgRes));

            b.tvDelayPill.setVisibility(View.VISIBLE);
            b.tvDelayPill.setText(pillText);
            b.tvDelayPill.setTextColor(ContextCompat.getColor(ctx, fgRes));
            b.tvDelayPill.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, bgRes)));
        } else {
            b.tvEstimatedTime.setVisibility(View.GONE);
            b.tvDelayPill.setVisibility(View.GONE);
        }

        float density = ctx.getResources().getDisplayMetrics().density;
        StopProgressStatus progress = entry.getProgressStatus();
        if (progress == StopProgressStatus.PASSED) {
            b.cardTimelineStop.setAlpha(0.55f);
            b.cardTimelineStop.setStrokeColor(ContextCompat.getColor(ctx, R.color.divider));
            b.cardTimelineStop.setStrokeWidth(Math.round(density));
            b.viewTimelineDot.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.text_muted)));
            b.tvStopProgressTag.setVisibility(View.VISIBLE);
            b.tvStopProgressTag.setText(R.string.trip_detail_passed_chip);
            b.tvStopProgressTag.setTextColor(ContextCompat.getColor(ctx, R.color.badge_neutral_fg));
            b.tvStopProgressTag.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.badge_neutral_bg)));
        } else if (progress == StopProgressStatus.NEXT) {
            b.cardTimelineStop.setAlpha(1.0f);
            b.cardTimelineStop.setStrokeColor(ContextCompat.getColor(ctx, R.color.unisa_primary));
            b.cardTimelineStop.setStrokeWidth(Math.round(2 * density));
            b.viewTimelineDot.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.unisa_primary)));
            b.tvStopProgressTag.setVisibility(View.VISIBLE);
            b.tvStopProgressTag.setText(R.string.trip_detail_next_stop_chip);
            b.tvStopProgressTag.setTextColor(ContextCompat.getColor(ctx, R.color.unisa_on_primary_container));
            b.tvStopProgressTag.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.unisa_primary_container)));
        } else {
            b.cardTimelineStop.setAlpha(1.0f);
            b.cardTimelineStop.setStrokeColor(ContextCompat.getColor(ctx, R.color.divider));
            b.cardTimelineStop.setStrokeWidth(Math.round(density));
            b.viewTimelineDot.setBackgroundTintList(ColorStateList.valueOf(lineColor));
            b.tvStopProgressTag.setVisibility(View.GONE);
        }
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemTripStopTimelineBinding binding;

        ViewHolder(ItemTripStopTimelineBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
