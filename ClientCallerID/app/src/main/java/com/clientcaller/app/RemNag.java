package com.clientcaller.app;

/** The reminders' nag (a reminder that was not handled rings again) and their own sound - the decisions, without Android. */
final class RemNag {
    private RemNag() { }

    /** Minutes between two rings (0 = no nag), and how many times a reminder rings again at most. */
    static final int DEFAULT_MIN = 5, MAX = 10;
    static final int[] CHOICES = {0, 2, 5, 10, 15, 30};
    /** The channel with the phone's sound, and the start of the id of a channel with the reminders' own sound. */
    static final String PHONE = "reminders", OWN = "reminders_s";

    /** Is another ring set after {@code shown} nags (0 = only the reminder itself was shown)? */
    static boolean again(int minutes, int shown) { return minutes > 0 && shown >= 0 && shown < MAX; }

    /** The time of the next ring; 0 = none. */
    static long nextAt(long now, int minutes, int shown) { return again(minutes, shown) ? now + minutes * 60_000L : 0; }

    /** Rings again only while the reminder is open and its notification is still on the screen (swiped away = seen). */
    static boolean ring(boolean open, boolean onScreen, int minutes, int shown) { return open && onScreen && minutes > 0 && shown >= 1 && shown <= MAX; }

    /** A channel's sound cannot be changed after it was created, so each sound has its own channel. */
    static String channelId(String sound) { return sound == null || sound.isEmpty() ? PHONE : OWN + Integer.toHexString(sound.hashCode()); }

    /** A channel of the reminders that is not the one in use (it is removed, so the phone's settings show one). */
    static boolean stale(String id, String current) { return id != null && !id.equals(current) && (id.equals(PHONE) || id.startsWith(OWN)); }
}
