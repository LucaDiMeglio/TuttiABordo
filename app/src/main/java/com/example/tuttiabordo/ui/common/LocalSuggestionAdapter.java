package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.Filter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.tuttiabordo.util.StopSuggestionIndex;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Adapter di autocompletamento 100% locale per {@code MaterialAutoCompleteTextView}, alimentato da
 * uno snapshot immutabile {@link StopSuggestionIndex} (lock-free via {@code volatile}).
 * Mostra il testo descrittivo nella tendina (es. "Salerno (Comune)") e inserisce nel campo di
 * ricerca il testo pulito {@link StopSuggestionIndex.Entry#getQueryText()}.
 */
public final class LocalSuggestionAdapter extends ArrayAdapter<StopSuggestionIndex.Entry> {

    private volatile StopSuggestionIndex index = StopSuggestionIndex.EMPTY;
    private final List<StopSuggestionIndex.Entry> suggestions = new ArrayList<>();

    private final Filter localFilter = new Filter() {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {
            FilterResults results = new FilterResults();
            if (constraint == null) {
                results.values = Collections.emptyList();
                results.count = 0;
                return results;
            }
            List<StopSuggestionIndex.Entry> matches = index.suggest(constraint.toString());
            results.values = matches;
            results.count = matches.size();
            return results;
        }

        @Override
        protected void publishResults(CharSequence constraint, FilterResults results) {
            suggestions.clear();
            if (results != null && results.values instanceof List<?>) {
                for (Object item : (List<?>) results.values) {
                    if (item instanceof StopSuggestionIndex.Entry) {
                        suggestions.add((StopSuggestionIndex.Entry) item);
                    }
                }
            }
            if (suggestions.isEmpty()) {
                notifyDataSetInvalidated();
            } else {
                notifyDataSetChanged();
            }
        }

        @Override
        public CharSequence convertResultToString(Object resultValue) {
            if (resultValue instanceof StopSuggestionIndex.Entry) {
                return ((StopSuggestionIndex.Entry) resultValue).getQueryText();
            }
            return super.convertResultToString(resultValue);
        }
    };

    public LocalSuggestionAdapter(@NonNull Context context) {
        super(context, android.R.layout.simple_dropdown_item_1line);
    }

    /** Sostituisce atomicamente l'indice di ricerca con un nuovo snapshot immutabile. */
    public void updateIndex(@NonNull StopSuggestionIndex newIndex) {
        this.index = newIndex;
    }

    @Override
    public int getCount() {
        return suggestions.size();
    }

    @Nullable
    @Override
    public StopSuggestionIndex.Entry getItem(int position) {
        if (position < 0 || position >= suggestions.size()) {
            return null;
        }
        return suggestions.get(position);
    }

    @NonNull
    @Override
    public Filter getFilter() {
        return localFilter;
    }
}
