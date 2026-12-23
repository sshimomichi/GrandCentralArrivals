package com.nycsubway.tv;

/** NYC line colors, labels and destinations for the Grand Central stops. */
public final class Lines {

    public static final int GREEN  = 0xFF00933C; // 4 5 6 (IRT Lexington Av)
    public static final int PURPLE = 0xFF990099; // 7 (Flushing)
    public static final int GREY   = 0xFF6E6E6E; // S (42 St Shuttle)

    public static String base(String route) {
        if (route == null) return "";
        if (route.endsWith("X")) return route.substring(0, route.length() - 1);
        return route;
    }

    public static boolean express(String route) {
        return route != null && route.endsWith("X");
    }

    public static int color(String route) {
        String r = base(route);
        if (r.equals("4") || r.equals("5") || r.equals("6")) return GREEN;
        if (r.equals("7")) return PURPLE;
        return GREY;
    }

    public static String label(String route) {
        String r = base(route);
        if (r.equals("GS") || r.equals("S")) return "S";
        return r;
    }

    public static String dest(String route, char dir) {
        String r = base(route);
        if (r.equals("GS") || r.equals("S")) return "Times Sq\u201342 St";
        if (r.equals("7")) return dir == 'N' ? "Flushing\u2013Main St" : "34 St\u2013Hudson Yards";
        // 4 / 5 / 6
        return dir == 'N' ? "Uptown & The Bronx" : "Downtown & Brooklyn";
    }
}
