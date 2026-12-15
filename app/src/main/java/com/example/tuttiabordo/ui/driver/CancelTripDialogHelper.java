package com.example.tuttiabordo.ui.driver;

import android.content.Context;
import android.view.LayoutInflater;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.databinding.DialogCancelTripBinding;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.util.TimeUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Dialog condiviso tra {@link DriverTripSelectionActivity} e {@link DriverConsoleActivity}
 * per confermare la cancellazione (per una data specifica) o il ripristino di una corsa.
 */
final class CancelTripDialogHelper {

    private static final DateTimeFormatter SHORT_DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ITALY);

    interface OnConfirmCancel {
        void onConfirm(String reason);
    }

    private CancelTripDialogHelper() {
    }

    static void show(Context context, BusLine line, ScheduledTrip trip, OnConfirmCancel onConfirm) {
        show(context, line, trip, LocalDate.now(), onConfirm);
    }

    static void show(Context context, BusLine line, ScheduledTrip trip, LocalDate date,
                     OnConfirmCancel onConfirm) {
        DialogCancelTripBinding binding = DialogCancelTripBinding.inflate(LayoutInflater.from(context));
        LocalDate target = date == null ? LocalDate.now() : date;
        String label = formatTripLabel(line, trip, target);

        new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.driver_cancel_dialog_title, label))
                .setView(binding.getRoot())
                .setPositiveButton(R.string.driver_cancel_trip, (dialog, which) -> {
                    String custom = binding.etCancelCustomReason.getText() == null
                            ? "" : binding.etCancelCustomReason.getText().toString().trim();
                    String baseReason = resolveSelectedReason(context, binding.rgCancelReason.getCheckedRadioButtonId());
                    String finalReason = custom.isEmpty() ? baseReason : baseReason + " — " + custom;
                    onConfirm.onConfirm(finalReason);
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    static void showRestoreConfirmation(Context context, BusLine line, ScheduledTrip trip,
                                        LocalDate date, Runnable onConfirm) {
        LocalDate target = date == null ? LocalDate.now() : date;
        String label = formatTripLabel(line, trip, target);
        new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.driver_restore_dialog_title, label))
                .setMessage(context.getString(
                        R.string.driver_restore_dialog_message, target.format(SHORT_DATE_FMT)))
                .setPositiveButton(R.string.driver_restore_trip, (dialog, which) -> onConfirm.run())
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private static String formatTripLabel(BusLine line, ScheduledTrip trip, LocalDate date) {
        String time = TimeUtils.format(trip.getDepartureMinute());
        if (date.equals(LocalDate.now())) {
            return line.getCode() + " (" + time + ")";
        }
        return line.getCode() + " (" + time + " • " + date.format(SHORT_DATE_FMT) + ")";
    }

    private static String resolveSelectedReason(Context context, int checkedId) {
        if (checkedId == R.id.rbReasonRoad) {
            return context.getString(R.string.driver_cancel_reason_road);
        }
        if (checkedId == R.id.rbReasonForce) {
            return context.getString(R.string.driver_cancel_reason_force);
        }
        return context.getString(R.string.driver_cancel_reason_mech);
    }
}
