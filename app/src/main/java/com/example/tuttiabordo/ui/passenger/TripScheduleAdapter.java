package com.example.tuttiabordo.ui.passenger;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.ItemScheduledTripBinding;
import com.example.tuttiabordo.domain.CrowdingAggregator;
import com.example.tuttiabordo.domain.CrowdingForecast;
import com.example.tuttiabordo.domain.CrowdingPresentation;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.ui.common.CrowdingUiHelper;
import com.example.tuttiabordo.ui.common.TripStatusUiHelper;
import com.example.tuttiabordo.util.TimeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Adapter delle corse schedulate di una linea in {@link LineDetailActivity}:
 * mostra orario di partenza, stato live/ritardo/cancellazione, badge affollamento
 * (live con precedenza sullo storico, oppure nascosto se assente) e campanella "Aggiornami".
 */
final class TripScheduleAdapter extends RecyclerView.Adapter<TripScheduleAdapter.ViewHolder> {

    interface Listener {
        void onTripClick(ScheduledTrip trip);

        void onFollowToggle(ScheduledTrip trip);
    }

    private final String lineId;
    private final Listener listener;
    private final CrowdingAggregator aggregator = new CrowdingAggregator();

    private List<TripRow> rows = Collections.emptyList();

    TripScheduleAdapter(String lineId, Listener listener) {
        this.lineId = lineId;
        this.listener = listener;
    }

    void submitData(List<ScheduledTrip> newTrips, Set<String> newFollowedIds,
                    List<CrowdingReport> newReports) {
        List<TripRow> nextRows = new ArrayList<>(newTrips.size());
        for (ScheduledTrip trip : newTrips) {
            CrowdingPresentation crowding = null;
            if (!trip.isCancelled()) {
                int hourSlot = CrowdingAggregator.hourSlotOf(trip.getDepartureMinute());
                CrowdingForecast historical = aggregator.forecast(newReports, lineId, hourSlot);
                crowding = CrowdingPresentation.resolve(trip.getLiveCrowdingLevel(), historical);
            }
            nextRows.add(new TripRow(trip, newFollowedIds.contains(trip.getId()), crowding));
        }

        List<TripRow> oldRows = this.rows;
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
                return oldRows.get(oldPos).trip.getId().equals(nextRows.get(newPos).trip.getId());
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
        ItemScheduledTripBinding binding = ItemScheduledTripBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        TripRow row = rows.get(position);
        ScheduledTrip trip = row.trip;
        Context ctx = holder.itemView.getContext();
        ItemScheduledTripBinding b = holder.binding;

        b.tvTripTime.setText(TimeUtils.format(trip.getDepartureMinute()));
        TripStatusUiHelper.bindStatusPill(b.tvTripStatusBadge, trip, false);
        CrowdingUiHelper.bindBadge(b.tvCrowdingBadge, row.crowding);

        boolean followable = trip.getStatus() != TripStatus.CANCELLED
                && trip.getStatus() != TripStatus.COMPLETED;
        b.btnFollowTrip.setVisibility(followable ? View.VISIBLE : View.GONE);
        if (followable) {
            boolean following = row.following;
            b.btnFollowTrip.setImageResource(following ? R.drawable.ic_bell : R.drawable.ic_bell_off);
            b.btnFollowTrip.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(
                    ctx, following ? R.color.unisa_secondary : R.color.text_muted)));
            b.btnFollowTrip.setContentDescription(ctx.getString(
                    following ? R.string.trip_notify_on : R.string.trip_notify_off));
            b.btnFollowTrip.setOnClickListener(v -> listener.onFollowToggle(trip));
        }

        holder.itemView.setAlpha(trip.isCancelled() ? 0.65f : 1.0f);
        holder.itemView.setOnClickListener(v -> listener.onTripClick(trip));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    private static final class TripRow {
        final ScheduledTrip trip;
        final boolean following;
        final CrowdingPresentation crowding;

        TripRow(ScheduledTrip trip, boolean following, CrowdingPresentation crowding) {
            this.trip = trip;
            this.following = following;
            this.crowding = crowding;
        }

        boolean hasSameVisualContent(TripRow other) {
            ScheduledTrip a = this.trip;
            ScheduledTrip b = other.trip;
            return a.getDepartureMinute() == b.getDepartureMinute()
                    && a.getStatus() == b.getStatus()
                    && a.getDelayMinutes() == b.getDelayMinutes()
                    && following == other.following
                    && Objects.equals(crowding, other.crowding);
        }
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemScheduledTripBinding binding;

        ViewHolder(ItemScheduledTripBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
