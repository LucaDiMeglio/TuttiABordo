package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.ArrayAdapter;
import android.widget.Filter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.location.AddressAutocompleteService;
import com.example.tuttiabordo.model.AddressSuggestion;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Controller riutilizzabile per collegare un {@link MaterialAutoCompleteTextView} (dentro un
 * {@link TextInputLayout}) al servizio {@link AddressAutocompleteService}.
 * <p>
 * Garantisce:
 * <ul>
 *     <li>soglia minima di {@value #MIN_QUERY_LENGTH} caratteri e debounce di {@value #DEBOUNCE_DELAY_MS} ms;</li>
 *     <li>adapter senza filtro a prefisso, così da non scartare risultati fuzzy corretti da Google Places
 *         (es. {@code "Via isololla"} → {@code "Via Isolella, Fisciano"});</li>
 *     <li>chiamata Place Details <b>solo</b> al click su un suggerimento privo di coordinate;</li>
 *     <li>invalidazione immediata dello stato validato se l'utente modifica manualmente il testo.</li>
 * </ul>
 */
public final class AddressAutocompleteController {

    public static final int MIN_QUERY_LENGTH = 3;
    public static final long DEBOUNCE_DELAY_MS = 450L;

    /** Listener opzionale per reagire ai cambi di stato della selezione validata. */
    public interface Listener {
        default void onSuggestionValidated(AddressSuggestion suggestion) {
        }

        default void onSelectionInvalidated() {
        }

        default void onResolvingStateChanged(boolean resolving) {
        }

        default void onResolutionError(String reason) {
        }
    }

    private final TextInputLayout inputLayout;
    private final MaterialAutoCompleteTextView autoCompleteView;
    private final AddressAutocompleteService service;
    private final Listener listener;
    private final NonFilteringSuggestionAdapter adapter;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private Runnable pendingSearchRunnable;
    private int searchSeq = 0;
    private int resolveSeq = 0;
    private boolean suppressTextWatch = false;
    private boolean resolving = false;
    private boolean detached = false;
    private AddressSuggestion validatedSuggestion;

    /**
     * Crea e collega il controller ai widget passati.
     * <p>
     * Precondizione: {@code inputLayout != null}, {@code autoCompleteView != null},
     * {@code service != null}.
     *
     * @throws IllegalArgumentException se un parametro obbligatorio è null
     */
    public AddressAutocompleteController(TextInputLayout inputLayout,
                                         MaterialAutoCompleteTextView autoCompleteView,
                                         AddressAutocompleteService service,
                                         @Nullable Listener listener) {
        if (inputLayout == null || autoCompleteView == null || service == null) {
            throw new IllegalArgumentException("Widget e servizio autocomplete sono obbligatori");
        }
        this.inputLayout = inputLayout;
        this.autoCompleteView = autoCompleteView;
        this.service = service;
        this.listener = listener != null ? listener : new Listener() {
        };
        this.adapter = new NonFilteringSuggestionAdapter(autoCompleteView.getContext());

        autoCompleteView.setThreshold(MIN_QUERY_LENGTH);
        autoCompleteView.setAdapter(adapter);

        autoCompleteView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressTextWatch || detached) {
                    return;
                }
                handleUserTextChanged(s == null ? "" : s.toString());
            }
        });

        autoCompleteView.setOnItemClickListener((parent, view, position, id) -> {
            AddressSuggestion clicked = adapter.getItem(position);
            if (clicked != null) {
                handleSuggestionClicked(clicked);
            }
        });
    }

    /** @return il suggerimento validato con coordinate risolte, oppure {@code null} */
    @Nullable
    public AddressSuggestion getValidatedSuggestion() {
        return validatedSuggestion;
    }

    /** @return true se è in corso una chiamata asincrona di Place Details */
    public boolean isResolving() {
        return resolving;
    }

    /**
     * Imposta programmaticamente un indirizzo già risolto (es. luogo salvato Casa/Lavoro
     * oppure fermata predefinita) senza innescare chiamate di autocompletamento.
     * <p>
     * Precondizione: {@code suggestion != null && suggestion.isCoordinatesResolved()}.
     *
     * @throws IllegalArgumentException se la precondizione è violata
     */
    public void setProgrammaticSelection(AddressSuggestion suggestion) {
        if (suggestion == null || !suggestion.isCoordinatesResolved()) {
            throw new IllegalArgumentException("Il suggerimento programmatico deve avere coordinate risolte");
        }
        cancelPendingOperations();
        validatedSuggestion = suggestion;
        inputLayout.setError(null);
        setTextSilently(suggestion.getLabel());
        autoCompleteView.dismissDropDown();
    }

    /**
     * Mostra un testo segnaposto nel campo (es. "La mia posizione") invalidando l'eventuale
     * suggerimento precedente e senza innescare ricerche remote.
     */
    public void setProgrammaticTextWithoutSuggestion(String text) {
        cancelPendingOperations();
        validatedSuggestion = null;
        inputLayout.setError(null);
        setTextSilently(text == null ? "" : text);
        autoCompleteView.dismissDropDown();
    }

    /** Svuota campo, errore e stato validato. */
    public void clear() {
        setProgrammaticTextWithoutSuggestion("");
    }

    /** Annulla eventuali debounce o callback pendenti alla chiusura del dialog o della view. */
    public void detach() {
        detached = true;
        cancelPendingOperations();
    }

    private void handleUserTextChanged(String rawText) {
        cancelPendingSearch();
        resolveSeq++;
        if (resolving) {
            resolving = false;
            listener.onResolvingStateChanged(false);
        }

        validatedSuggestion = null;
        inputLayout.setError(null);
        listener.onSelectionInvalidated();

        String trimmed = rawText.trim();
        if (trimmed.length() < MIN_QUERY_LENGTH) {
            adapter.replaceItems(new ArrayList<>());
            autoCompleteView.dismissDropDown();
            return;
        }

        final int currentSeq = ++searchSeq;
        pendingSearchRunnable = () -> service.searchSuggestions(trimmed, suggestions -> {
            if (detached || currentSeq != searchSeq) {
                return;
            }
            adapter.replaceItems(suggestions);
            if (!suggestions.isEmpty() && autoCompleteView.isAttachedToWindow() && autoCompleteView.hasFocus()) {
                autoCompleteView.showDropDown();
            } else {
                autoCompleteView.dismissDropDown();
            }
        });
        mainHandler.postDelayed(pendingSearchRunnable, DEBOUNCE_DELAY_MS);
    }

    private void handleSuggestionClicked(AddressSuggestion clicked) {
        cancelPendingSearch();
        inputLayout.setError(null);

        if (clicked.isCoordinatesResolved()) {
            resolving = false;
            validatedSuggestion = clicked;
            setTextSilently(clicked.getLabel());
            autoCompleteView.dismissDropDown();
            listener.onResolvingStateChanged(false);
            listener.onSuggestionValidated(clicked);
            return;
        }

        // Chiamata Place Details SOLO su selezione esplicita dell'utente
        validatedSuggestion = null;
        resolving = true;
        final int currentResolveSeq = ++resolveSeq;
        setTextSilently(clicked.getLabel());
        autoCompleteView.dismissDropDown();
        listener.onResolvingStateChanged(true);

        service.resolvePlaceDetails(clicked, new AddressAutocompleteService.DetailsCallback() {
            @Override
            public void onDetailsResolved(AddressSuggestion resolved) {
                if (detached || currentResolveSeq != resolveSeq) {
                    return;
                }
                resolving = false;
                validatedSuggestion = resolved;
                inputLayout.setError(null);
                setTextSilently(resolved.getLabel());
                listener.onResolvingStateChanged(false);
                listener.onSuggestionValidated(resolved);
            }

            @Override
            public void onError(String reason) {
                if (detached || currentResolveSeq != resolveSeq) {
                    return;
                }
                resolving = false;
                validatedSuggestion = null;
                String msg = (reason == null || reason.trim().isEmpty())
                        ? autoCompleteView.getContext().getString(R.string.place_error_select_suggestion)
                        : reason;
                inputLayout.setError(msg);
                listener.onResolvingStateChanged(false);
                listener.onResolutionError(msg);
            }
        });
    }

    private void setTextSilently(String text) {
        suppressTextWatch = true;
        autoCompleteView.setText(text, false);
        autoCompleteView.setSelection(text.length());
        suppressTextWatch = false;
    }

    private void cancelPendingSearch() {
        searchSeq++;
        if (pendingSearchRunnable != null) {
            mainHandler.removeCallbacks(pendingSearchRunnable);
            pendingSearchRunnable = null;
        }
    }

    private void cancelPendingOperations() {
        cancelPendingSearch();
        resolveSeq++;
        if (resolving) {
            resolving = false;
            listener.onResolvingStateChanged(false);
        }
    }

    /**
     * {@link ArrayAdapter} con filtro pass-through: preserva integralmente l'ordine e gli elementi
     * restituiti dal servizio remoto/locale (inclusi match fuzzy con typo dell'utente).
     */
    private static final class NonFilteringSuggestionAdapter extends ArrayAdapter<AddressSuggestion> {

        private final List<AddressSuggestion> items = new ArrayList<>();
        private final Filter passThroughFilter = new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                FilterResults results = new FilterResults();
                List<AddressSuggestion> snapshot = new ArrayList<>(items);
                results.values = snapshot;
                results.count = snapshot.size();
                return results;
            }

            @Override
            protected void publishResults(CharSequence constraint, FilterResults results) {
                notifyDataSetChanged();
            }

            @Override
            public CharSequence convertResultToString(Object resultValue) {
                if (resultValue instanceof AddressSuggestion) {
                    return ((AddressSuggestion) resultValue).getLabel();
                }
                return super.convertResultToString(resultValue);
            }
        };

        NonFilteringSuggestionAdapter(Context context) {
            super(context, android.R.layout.simple_dropdown_item_1line);
        }

        void replaceItems(List<AddressSuggestion> newItems) {
            items.clear();
            if (newItems != null) {
                items.addAll(newItems);
            }
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Nullable
        @Override
        public AddressSuggestion getItem(int position) {
            if (position < 0 || position >= items.size()) {
                return null;
            }
            return items.get(position);
        }

        @NonNull
        @Override
        public Filter getFilter() {
            return passThroughFilter;
        }
    }
}
