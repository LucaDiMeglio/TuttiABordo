package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.UserPlacesRepository;
import com.example.tuttiabordo.databinding.DialogSavedPlaceBinding;
import com.example.tuttiabordo.location.AddressAutocompleteService;
import com.example.tuttiabordo.model.AddressSuggestion;
import com.example.tuttiabordo.model.SavedPlace;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Dialog riutilizzabile per configurare i luoghi rapidi dell'utente (Casa / Lavoro)
 * tramite autocompletamento indirizzi reali ({@link AddressAutocompleteService}).
 * <p>
 * Il salvataggio è consentito esclusivamente dopo la selezione di un suggerimento reale
 * con coordinate geografiche validate; in caso contrario viene mostrato un errore chiaro
 * sul campo di input e il salvataggio viene bloccato.
 */
public final class SavedPlaceDialogHelper {

    public interface OnSavedListener {
        void onPlaceSaved(SavedPlace place);
    }

    private SavedPlaceDialogHelper() {
    }

    /**
     * Mostra il dialog di configurazione per {@code type} (Casa o Lavoro).
     * <p>
     * Precondizione: {@code context != null}, {@code type != null}.
     */
    public static void show(Context context, SavedPlace.Type type, OnSavedListener listener) {
        if (context == null || type == null) {
            throw new IllegalArgumentException("Context e tipo luogo sono obbligatori");
        }
        UserPlacesRepository placesRepo = RepositoryProvider.userPlaces(context);
        AddressAutocompleteService autocompleteService = RepositoryProvider.addressAutocomplete(context);
        String typeLabel = context.getString(type == SavedPlace.Type.HOME
                ? R.string.route_place_home
                : R.string.route_place_work);

        DialogSavedPlaceBinding dialogBinding = DialogSavedPlaceBinding.inflate(
                LayoutInflater.from(context));

        final AlertDialog[] dialogHolder = new AlertDialog[1];

        AddressAutocompleteController controller = new AddressAutocompleteController(
                dialogBinding.tilPlaceAddress,
                dialogBinding.actvPlaceAddress,
                autocompleteService,
                new AddressAutocompleteController.Listener() {
                    @Override
                    public void onResolvingStateChanged(boolean resolving) {
                        dialogBinding.tvPlaceResolvingStatus.setVisibility(
                                resolving ? View.VISIBLE : View.GONE);
                        AlertDialog dlg = dialogHolder[0];
                        if (dlg != null) {
                            Button positive = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
                            if (positive != null) {
                                positive.setEnabled(!resolving);
                            }
                        }
                    }
                });

        SavedPlace existing = placesRepo.getPlace(type);
        if (existing != null) {
            controller.setProgrammaticSelection(AddressSuggestion.resolvedAddress(
                    null, existing.getAddress(), "", existing.getPosition()));
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.place_dialog_title, typeLabel))
                .setView(dialogBinding.getRoot())
                .setPositiveButton(R.string.action_save, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialogHolder[0] = dialog;

        dialog.setOnShowListener(d -> {
            Button saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            saveButton.setOnClickListener(v -> {
                if (controller.isResolving()) {
                    return;
                }
                AddressSuggestion validated = controller.getValidatedSuggestion();
                if (validated == null || !validated.isCoordinatesResolved()) {
                    dialogBinding.tilPlaceAddress.setError(
                            context.getString(R.string.place_error_select_suggestion));
                    dialogBinding.actvPlaceAddress.requestFocus();
                    return;
                }
                SavedPlace saved = new SavedPlace(
                        type, typeLabel, validated.getLabel(), validated.getPosition());
                placesRepo.savePlace(saved);
                Toast.makeText(context,
                        context.getString(R.string.place_saved_toast, saved.getLabel(), saved.getAddress()),
                        Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                if (listener != null) {
                    listener.onPlaceSaved(saved);
                }
            });
        });

        dialog.setOnDismissListener(d -> controller.detach());
        dialog.show();
    }
}
