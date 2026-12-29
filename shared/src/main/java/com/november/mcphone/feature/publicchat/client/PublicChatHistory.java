package com.november.mcphone.feature.publicchat.client;

import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Client-side ring buffer of recent public chat messages shown inside the Public Chat app.
 */
public final class PublicChatHistory {

    public record Entry(String text, long receivedAtMs) {}

    private static final int MAX_ENTRIES = 80;
    private static final Deque<Entry> ENTRIES = new ArrayDeque<>();

    private PublicChatHistory() {}

    public static synchronized void record(Component message) {
        if (message == null) return;
        String raw = message.getString();
        if (raw == null) return;
        String clean = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (clean.isEmpty()) return;
        if (clean.length() > 300) {
            clean = clean.substring(0, 300) + "...";
        }
        ENTRIES.addLast(new Entry(clean, System.currentTimeMillis()));
        while (ENTRIES.size() > MAX_ENTRIES) {
            ENTRIES.removeFirst();
        }
    }

    public static synchronized List<Entry> snapshot() {
        return new ArrayList<>(ENTRIES);
    }

    public static synchronized void clear() {
        ENTRIES.clear();
    }
}
