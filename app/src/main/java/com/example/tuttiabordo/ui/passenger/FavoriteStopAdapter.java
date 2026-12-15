package com.example.tuttiabordo.ui.passenger;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.databinding.ItemFavoriteStopBinding;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Adapter per le fermate salvate nei Preferiti.
 */
final class FavoriteStopAdapter extends RecyclerView.Adapter<FavoriteStopAdapter.ViewHolder> {

    interface Listener {
        void onStopClick(BusStop stop);

        void onRemoveFavorite(BusStop stop);
    }

    private List<BusStop> stops = Collections.emptyList();
    private final List<BusLine> allLines;
    private final Listener listener;

    FavoriteStopAdapter(List<BusLine> allLines, Listener listener) {
        this.allLines = allLines;
        this.listener = listener;
    }

    void submitStops(List<BusStop> newStops) {
        this.stops = new ArrayList<>(newStops);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemFavoriteStopBinding binding = ItemFavoriteStopBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        BusStop stop = stops.get(position);
        holder.binding.tvFavStopName.setText(stop.getName());
        holder.binding.tvFavStopLines.setText(servingLineCodes(holder.itemView.getContext(), stop));
        holder.itemView.setOnClickListener(v -> listener.onStopClick(stop));
        holder.binding.btnRemoveFavStop.setOnClickListener(v -> listener.onRemoveFavorite(stop));
    }

    private String servingLineCodes(android.content.Context ctx, BusStop stop) {
        Set<String> codes = new LinkedHashSet<>();
        for (BusLine line : allLines) {
            if (line.servesStop(stop.getId())) {
                codes.add(ctx.getString(com.example.tuttiabordo.R.string.line_code_label, line.getCode()));
            }
        }
        return String.join(" • ", codes);
    }

    @Override
    public int getItemCount() {
        return stops.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemFavoriteStopBinding binding;

        ViewHolder(ItemFavoriteStopBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
