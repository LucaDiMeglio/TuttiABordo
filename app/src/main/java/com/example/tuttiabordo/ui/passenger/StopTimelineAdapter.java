package com.example.tuttiabordo.ui.passenger;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.ItemLineStopBinding;
import com.example.tuttiabordo.domain.EtaCalculator;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;

/**
 * Adapter per la sequenza ordinata delle fermate di una linea con offset di percorrenza dal capolinea.
 */
final class StopTimelineAdapter extends RecyclerView.Adapter<StopTimelineAdapter.ViewHolder> {

    private final BusLine line;
    @ColorInt
    private final int lineColor;
    private final EtaCalculator etaCalculator = new EtaCalculator();

    StopTimelineAdapter(BusLine line, @ColorInt int lineColor) {
        this.line = line;
        this.lineColor = lineColor;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemLineStopBinding binding = ItemLineStopBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        BusStop stop = line.getStops().get(position);
        int offset = etaCalculator.scheduledOffsetMinutes(line, stop);
        holder.binding.viewStopDot.setBackgroundTintList(ColorStateList.valueOf(lineColor));
        holder.binding.tvStopName.setText(stop.getName());
        holder.binding.tvStopOffset.setText(offset == 0
                ? holder.itemView.getContext().getString(R.string.line_detail_offset_start)
                : holder.itemView.getContext().getString(R.string.line_detail_offset_min, offset));
    }

    @Override
    public int getItemCount() {
        return line.getStops().size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemLineStopBinding binding;

        ViewHolder(ItemLineStopBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
