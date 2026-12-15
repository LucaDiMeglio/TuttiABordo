package com.example.tuttiabordo.ui.driver;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.ItemDriverTripBinding;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.ui.common.MapUiHelper;
import com.example.tuttiabordo.ui.common.TripStatusUiHelper;
import com.example.tuttiabordo.util.TimeUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Adapter {@link RecyclerView} per l'elenco delle corse giornaliere selezionabili dall'autista,
 * con stato operativo per la data selezionata e pulsanti rapidi di cancellazione o ripristino.
 */
final class DriverTripAdapter extends RecyclerView.Adapter<DriverTripAdapter.ViewHolder> {

    interface Listener {
        void onTripClick(ScheduledTrip trip);

        void onQuickCancelClick(ScheduledTrip trip);

        void onQuickRestoreClick(ScheduledTrip trip);
    }

    private List<ScheduledTrip> trips;
    private LocalDate selectedDate = LocalDate.now();
    private final Map<String, BusLine> linesById;
    private final Listener listener;

    DriverTripAdapter(List<ScheduledTrip> trips, Map<String, BusLine> linesById, Listener listener) {
        this.trips = new ArrayList<>(trips);
        this.linesById = linesById;
        this.listener = listener;
    }

    void submitTrips(List<ScheduledTrip> updatedTrips, LocalDate date) {
        this.trips = new ArrayList<>(updatedTrips);
        this.selectedDate = date == null ? LocalDate.now() : date;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemDriverTripBinding binding = ItemDriverTripBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ScheduledTrip trip = trips.get(position);
        BusLine line = linesById.get(trip.getLineId());
        if (line == null) {
            return;
        }
        Context ctx = holder.itemView.getContext();
        holder.binding.tvLineCode.setText(line.getCode());
        holder.binding.tvLineCode.setBackgroundTintList(
                ColorStateList.valueOf(MapUiHelper.parseLineColor(line)));
        holder.binding.tvLineName.setText(line.getName());
        holder.binding.tvTripMeta.setText(ctx.getString(
                R.string.line_stops_count, line.getStops().size()));
        holder.binding.tvDepartureTime.setText(TimeUtils.format(trip.getDepartureMinute()));

        TripStatus statusForDate = trip.getStatusOn(selectedDate);
        TripStatusUiHelper.bindStatusPill(holder.binding.tvDriverTripStatus, trip, selectedDate, false);

        if (statusForDate == TripStatus.CANCELLED) {
            holder.binding.btnQuickCancelTrip.setVisibility(View.VISIBLE);
            holder.binding.btnQuickCancelTrip.setImageResource(R.drawable.ic_restore);
            holder.binding.btnQuickCancelTrip.setImageTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.driver_start_bg)));
            holder.binding.btnQuickCancelTrip.setContentDescription(
                    ctx.getString(R.string.driver_restore_trip));
            holder.binding.btnQuickCancelTrip.setOnClickListener(
                    v -> listener.onQuickRestoreClick(trip));
        } else if (statusForDate != TripStatus.COMPLETED) {
            holder.binding.btnQuickCancelTrip.setVisibility(View.VISIBLE);
            holder.binding.btnQuickCancelTrip.setImageResource(R.drawable.ic_cancel);
            holder.binding.btnQuickCancelTrip.setImageTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.driver_cancel_bg)));
            holder.binding.btnQuickCancelTrip.setContentDescription(
                    ctx.getString(R.string.driver_cancel_trip));
            holder.binding.btnQuickCancelTrip.setOnClickListener(
                    v -> listener.onQuickCancelClick(trip));
        } else {
            holder.binding.btnQuickCancelTrip.setVisibility(View.GONE);
            holder.binding.btnQuickCancelTrip.setOnClickListener(null);
        }

        holder.itemView.setAlpha(statusForDate == TripStatus.CANCELLED ? 0.72f : 1.0f);
        holder.itemView.setOnClickListener(v -> listener.onTripClick(trip));
    }

    @Override
    public int getItemCount() {
        return trips.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemDriverTripBinding binding;

        ViewHolder(ItemDriverTripBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
