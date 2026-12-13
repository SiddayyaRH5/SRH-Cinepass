package com.srh.cinepass.service;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.RetainedShowSnapshot;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** User-facing text derived from real booking data (never invented). */
public final class NotificationContent {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private NotificationContent() {
    }

    public static String movieTitle(Booking booking) {
        if (booking == null) return "your movie";
        if (booking.getShow() != null && booking.getShow().getMovie() != null
                && booking.getShow().getMovie().getTitle() != null) {
            return booking.getShow().getMovie().getTitle();
        }
        RetainedShowSnapshot snapshot = booking.getShowSnapshot();
        return snapshot != null && snapshot.getMovieTitle() != null
                ? snapshot.getMovieTitle()
                : "your movie";
    }

    public static String theatreName(Booking booking) {
        if (booking == null) return null;
        if (booking.getShow() != null && booking.getShow().getTheatre() != null) {
            return booking.getShow().getTheatre().getName();
        }
        RetainedShowSnapshot snapshot = booking.getShowSnapshot();
        return snapshot == null ? null : snapshot.getTheatreName();
    }

    public static LocalDateTime showDateTime(Booking booking) {
        if (booking == null) return null;
        if (booking.getShow() != null && booking.getShow().getShowDateTime() != null) {
            return booking.getShow().getShowDateTime();
        }
        RetainedShowSnapshot snapshot = booking.getShowSnapshot();
        return snapshot == null ? null : snapshot.getShowDateTime();
    }

    public static String showDateText(Booking booking) {
        LocalDateTime dateTime = showDateTime(booking);
        return dateTime == null ? null : DATE.format(dateTime);
    }

    public static String showTimeText(Booking booking) {
        LocalDateTime dateTime = showDateTime(booking);
        return dateTime == null ? null : TIME.format(dateTime);
    }

    /** "PVR Nexus · 14 Dec 2026 · 7:30 PM" with unavailable parts omitted. */
    public static String showDetails(Booking booking) {
        String theatre = theatreName(booking);
        String date = showDateText(booking);
        String time = showTimeText(booking);
        StringBuilder details = new StringBuilder();
        for (String part : new String[] { theatre, date, time }) {
            if (part != null && !part.isBlank()) {
                if (details.length() > 0) details.append(" · ");
                details.append(part);
            }
        }
        return details.toString();
    }
}
