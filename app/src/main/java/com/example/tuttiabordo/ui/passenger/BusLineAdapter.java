package com.example.tuttiabordo.ui.passenger;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.ItemBusLineBinding;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.ui.common.MapUiHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Adapter riutilizzabile per l'elenco delle linee (usato sia nella ricerca sia nei Preferiti).
 */
final class BusLineAdapter extends RecyclerView.Adapter<BusLineAdapter.ViewHolder> {

    interface Listener {
        void onLineClick(BusLine line);

        void onFavoriteToggle(BusLine line);
    }

    private List<BusLine> lines = Collections.emptyList();
    private Set<String> favoriteLineIds = Collections.emptySet();
    private Set<String> alertedLineIds = Collections.emptySet();
    private final Listener listener;

    BusLineAdapter(Listener listener) {
        this.listener = listener;
    }

    void submitData(List<BusLine> newLines, Set<String> favorites, Set<String> alerted) {
        this.lines = new ArrayList<>(newLines);
        this.favoriteLineIds = new HashSet<>(favorites);
        this.alertedLineIds = new HashSet<>(alerted);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemBusLineBinding binding = ItemBusLineBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        BusLine line = lines.get(position);
        holder.binding.tvLineCode.setText(line.getCode());
        holder.binding.tvLineCode.setBackgroundTintList(
                ColorStateList.valueOf(MapUiHelper.parseLineColor(line)));
        holder.binding.tvLineName.setText(line.getName());
        holder.binding.tvLineStopsCount.setText(holder.itemView.getContext().getString(
                R.string.line_stops_count, line.getStops().size()));

        boolean hasAlert = alertedLineIds.contains(line.getId());
        holder.binding.tvLineAlertChip.setVisibility(hasAlert ? View.VISIBLE : View.GONE);

        boolean isFavorite = favoriteLineIds.contains(line.getId());
        holder.binding.btnFavoriteLine.setImageResource(
                isFavorite ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        holder.binding.btnFavoriteLine.setContentDescription(holder.itemView.getContext().getString(
                isFavorite ? R.string.action_favorite_remove : R.string.action_favorite_add));

        holder.itemView.setOnClickListener(v -> listener.onLineClick(line));
        holder.binding.btnFavoriteLine.setOnClickListener(v -> listener.onFavoriteToggle(line));
    }

    @Override
    public int getItemCount() {
        return lines.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemBusLineBinding binding;

        ViewHolder(ItemBusLineBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
