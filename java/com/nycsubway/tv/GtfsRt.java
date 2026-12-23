package com.nycsubway.tv;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal GTFS-Realtime (protobuf) reader. Walks the buffer with one cursor and allocates only
 * for stop updates that match. Malformed or truncated input throws instead of giving partial data.
 */
final class GtfsRt {

    static final class Arr {
        String route;      // "4","5","6","7","7X","GS"
        final char dir;    // 'N', 'S' or '?'
        final long time;   // epoch seconds
        Arr(char dir, long time) { this.dir = dir; this.time = time; }
    }

    private final byte[] b;
    private final byte[][] stops;
    private final List<Arr> out = new ArrayList<>(160);
    private int pos;

    private GtfsRt(byte[] data, String[] stopIds) {
        b = data;
        stops = new byte[stopIds.length][];
        for (int i = 0; i < stopIds.length; i++) stops[i] = stopIds[i].getBytes(StandardCharsets.US_ASCII);
    }

    static List<Arr> parse(byte[] data, String... stopIds) throws IOException {
        if (data.length == 0) throw new IOException("empty feed");
        GtfsRt p = new GtfsRt(data, stopIds);
        try {
            p.feed();
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("truncated feed", e);
        }
        return p.out;
    }

    private long varint() throws IOException {
        long r = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            byte x = b[pos++];
            r |= (long) (x & 0x7f) << shift;
            if (x >= 0) return r;
        }
        throw new IOException("bad varint");
    }

    /** Reads a length prefix and returns the end offset of that field. */
    private int end(int limit) throws IOException {
        long len = varint();
        if (len < 0 || len > limit - pos) throw new IOException("bad length");
        return pos + (int) len;
    }

    private void skip(int tag, int limit) throws IOException {
        switch (tag & 7) {
            case 0: varint(); break;
            case 1: pos += 8; break;
            case 2: pos = end(limit); break;
            case 5: pos += 4; break;
            default: throw new IOException("bad wire type");
        }
    }

    // Tags below are (field << 3 | 2), i.e. length-delimited, unless noted.

    private void feed() throws IOException {
        while (pos < b.length) {
            int t = (int) varint();
            if (t == 18) entity(end(b.length)); // FeedMessage.entity = 2
            else skip(t, b.length);
        }
    }

    private void entity(int limit) throws IOException {
        while (pos < limit) {
            int t = (int) varint();
            if (t == 26) tripUpdate(end(limit)); // FeedEntity.trip_update = 3
            else skip(t, limit);
        }
    }

    private void tripUpdate(int limit) throws IOException {
        int first = out.size();
        String route = null;
        while (pos < limit) {
            int t = (int) varint();
            if (t == 10) route = routeId(end(limit));  // TripUpdate.trip = 1
            else if (t == 18) stopTime(end(limit));    // TripUpdate.stop_time_update = 2
            else skip(t, limit);
        }
        for (int i = out.size() - 1; i >= first; i--) {
            if (route == null) out.remove(i);
            else out.get(i).route = route;
        }
    }

    private String routeId(int limit) throws IOException {
        String route = null;
        while (pos < limit) {
            int t = (int) varint();
            if (t == 42) { // TripDescriptor.route_id = 5
                int e = end(limit);
                route = new String(b, pos, e - pos, StandardCharsets.UTF_8);
                pos = e;
            } else skip(t, limit);
        }
        return route;
    }

    private void stopTime(int limit) throws IOException {
        long arrival = 0, departure = 0;
        char dir = 0; // 0 = not one of our stops
        while (pos < limit) {
            int t = (int) varint();
            if (t == 34) { // StopTimeUpdate.stop_id = 4
                int e = end(limit);
                dir = match(pos, e);
                pos = e;
            } else if (t == 18) arrival = eventTime(end(limit));   // arrival = 2
            else if (t == 26) departure = eventTime(end(limit));   // departure = 3
            else skip(t, limit);
        }
        long time = arrival > 0 ? arrival : departure;
        if (dir != 0 && time > 0) out.add(new Arr(dir, time));
    }

    private long eventTime(int limit) throws IOException {
        long time = 0;
        while (pos < limit) {
            int t = (int) varint();
            if (t == 16) time = varint(); // StopTimeEvent.time = 2, varint
            else skip(t, limit);
        }
        return time;
    }

    /** Direction suffix if bytes [from, to) are one of our stops, else 0. */
    private char match(int from, int to) {
        if (from == to) return 0;
        char last = (char) b[to - 1];
        boolean suffixed = last == 'N' || last == 'S';
        int len = to - from - (suffixed ? 1 : 0);
        next:
        for (byte[] s : stops) {
            if (s.length != len) continue;
            for (int i = 0; i < len; i++) if (b[from + i] != s[i]) continue next;
            return suffixed ? last : '?';
        }
        return 0;
    }
}
