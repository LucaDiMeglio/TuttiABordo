package com.example.tuttiabordo.ui.common;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.GeoPoint;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Adattatore tra i modelli puri di dominio ({@link GeoPoint}, {@link BusLine}) e le primitive
 * cartografiche di Google Maps SDK ({@link LatLng}, {@link LatLngBounds}, {@link BitmapDescriptor}).
 * <p>
 * Include una cache leggera dei {@link BitmapDescriptor} per evitare allocazioni ripetute di
 * {@link Bitmap} ad ogni apertura della mappa o aggiornamento dei marker.
 */
public final class MapUiHelper {

    /** Punto di fallback centrale tra Salerno e il Campus UNISA di Fisciano. */
    public static final LatLng SALERNO_FISCIANO_CENTER = new LatLng(40.7280, 14.7750);
    public static final float DEFAULT_OVERVIEW_ZOOM = 11.5f;

    private static final Map<String, BitmapDescriptor> ICON_CACHE = new HashMap<>();

    private MapUiHelper() {
    }

    /**
     * Converte un {@link GeoPoint} di dominio nel corrispondente {@link LatLng} di Google Maps.
     *
     * @param point coordinata geografica di dominio
     * @return coordinata {@link LatLng} equivalente
     */
    public static LatLng toLatLng(GeoPoint point) {
        return new LatLng(point.getLatitude(), point.getLongitude());
    }

    /**
     * Converte una lista ordinata di waypoint {@link GeoPoint} in lista di {@link LatLng}.
     *
     * @param points waypoint del tracciato
     * @return nuova lista mutabile di {@link LatLng}
     */
    public static List<LatLng> toLatLngPath(List<GeoPoint> points) {
        List<LatLng> result = new ArrayList<>(points.size());
        for (GeoPoint p : points) {
            result.add(toLatLng(p));
        }
        return result;
    }

    /**
     * Calcola il bounding box minimo che racchiude tutti i punti indicati.
     *
     * @param points lista non vuota di punti geografici
     * @return {@link LatLngBounds} contenente tutti i punti
     */
    public static LatLngBounds boundsOf(List<GeoPoint> points) {
        LatLngBounds.Builder builder = new LatLngBounds.Builder();
        for (GeoPoint p : points) {
            builder.include(toLatLng(p));
        }
        return builder.build();
    }

    /**
     * Interpreta il colore esadecimale della linea con fallback al blu istituzionale.
     *
     * @param line linea di trasporto
     * @return colore ARGB pronto per Android/Maps
     */
    @ColorInt
    public static int parseLineColor(BusLine line) {
        try {
            return Color.parseColor(line.getColorHex());
        } catch (IllegalArgumentException e) {
            return Color.parseColor("#0F4C81");
        }
    }

    /**
     * Crea (o recupera dalla cache) un marker circolare ad alto contrasto con il codice della linea (es. "17").
     *
     * @param context  contesto Android
     * @param lineCode codice commerciale della linea
     * @param color    colore di riempimento del marker
     * @return {@link BitmapDescriptor} pronto per {@code MarkerOptions.icon(...)}
     */
    public static BitmapDescriptor createBusMarkerIcon(Context context, String lineCode, @ColorInt int color) {
        float density = context.getResources().getDisplayMetrics().density;
        String key = "bus:" + lineCode + ":" + color + ":" + Math.round(density * 100);
        synchronized (ICON_CACHE) {
            BitmapDescriptor cached = ICON_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }

        int sizePx = Math.round(38 * density);
        Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        float cx = sizePx / 2f;
        float cy = sizePx / 2f;
        float radius = sizePx / 2f - 2 * density;

        Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, radius + 2 * density, borderPaint);

        Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setColor(color);
        canvas.drawCircle(cx, cy, radius, fillPaint);

        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(13 * density);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textY = cy - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(lineCode, cx, textY, textPaint);

        BitmapDescriptor descriptor = BitmapDescriptorFactory.fromBitmap(bitmap);
        synchronized (ICON_CACHE) {
            ICON_CACHE.put(key, descriptor);
        }
        return descriptor;
    }

    /**
     * Crea (o recupera dalla cache) un marker pulito per una fermata UNISA a partire dal vettoriale {@code ic_stop_pin}.
     *
     * @param context   contesto Android
     * @param tintColor colore di tinta del pin fermata
     * @return {@link BitmapDescriptor} pronto per {@code MarkerOptions.icon(...)}
     */
    public static BitmapDescriptor createStopMarkerIcon(Context context, @ColorInt int tintColor) {
        float density = context.getResources().getDisplayMetrics().density;
        String key = "stop:" + tintColor + ":" + Math.round(density * 100);
        synchronized (ICON_CACHE) {
            BitmapDescriptor cached = ICON_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }

        Drawable drawable = ContextCompat.getDrawable(context, R.drawable.ic_stop_pin);
        if (drawable == null) {
            return BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE);
        }
        Drawable wrapped = DrawableCompat.wrap(drawable.mutate());
        DrawableCompat.setTint(wrapped, tintColor);

        int sizePx = Math.round(28 * density);
        Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        wrapped.setBounds(0, 0, sizePx, sizePx);
        wrapped.draw(canvas);

        BitmapDescriptor descriptor = BitmapDescriptorFactory.fromBitmap(bitmap);
        synchronized (ICON_CACHE) {
            ICON_CACHE.put(key, descriptor);
        }
        return descriptor;
    }
}
