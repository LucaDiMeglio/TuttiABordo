package com.example.tuttiabordo.ui.passenger;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.ItemRouteOptionBinding;
import com.example.tuttiabordo.domain.RouteOption;
import com.example.tuttiabordo.ui.common.CrowdingUiHelper;
import com.example.tuttiabordo.ui.common.MapUiHelper;
import com.example.tuttiabordo.util.TimeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Adapter delle soluzioni calcolate da {@link com.example.tuttiabordo.domain.RoutePlanner},
 * inclusa eventuale distanza pedonale finale verso Casa/Lavoro e affollamento nella fascia scelta.
 */
final class RouteOptionAdapter extends RecyclerView.Adapter<RouteOptionAdapter.ViewHolder> {

    interface OnOptionClickListener {
        void onOptionClick(RouteOption option);
    }

    private List<RouteOption> options = Collections.emptyList();
    private final OnOptionClickListener listener;

    RouteOptionAdapter(OnOptionClickListener listener) {
        this.listener = listener;
    }

    void submitOptions(List<RouteOption> newOptions) {
        this.options = new ArrayList<>(newOptions);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemRouteOptionBinding binding = ItemRouteOptionBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        RouteOption option = options.get(position);
        Context ctx = holder.itemView.getContext();

        holder.binding.tvRouteLineCode.setText(option.getLine().getCode());
        holder.binding.tvRouteLineCode.setBackgroundTintList(
                ColorStateList.valueOf(MapUiHelper.parseLineColor(option.getLine())));
        holder.binding.tvRouteLineName.setText(option.getLine().getName());
        CrowdingUiHelper.bindBadge(holder.binding.tvRouteCrowdingBadge, option.getCrowdingPresentation());

        String walkText = ctx.getString(
                R.string.route_walk_info,
                option.getWalkMeters(),
                option.getWalkMinutes(),
                option.getBoardingStop().getName());
        if (option.getAlightingWalkMeters() > 0) {
            walkText += ctx.getString(
                    R.string.route_walk_final_info,
                    option.getAlightingWalkMeters(),
                    option.getAlightingWalkMinutes());
        }
        holder.binding.tvRouteWalk.setText(walkText);

        if (option.hasTrip()) {
            holder.binding.tvRouteRide.setText(ctx.getString(
                    R.string.route_ride_info,
                    option.getAlightingStop().getName(),
                    TimeUtils.format(option.getBoardingMinute()),
                    TimeUtils.format(option.getArrivalMinute()),
                    option.getRideMinutes()));
        } else {
            holder.binding.tvRouteRide.setText(ctx.getString(R.string.route_no_more_trips));
        }

        holder.itemView.setOnClickListener(v -> listener.onOptionClick(option));
    }

    @Override
    public int getItemCount() {
        return options.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ItemRouteOptionBinding binding;

        ViewHolder(ItemRouteOptionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
