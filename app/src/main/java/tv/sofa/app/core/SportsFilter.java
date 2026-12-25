package tv.sofa.app.core;

import java.util.regex.Pattern;

/** Reconoce canales y categorías de deportes por su nombre. */
public final class SportsFilter {
    private static final Pattern P = Pattern.compile(
            "\\bdeporte|\\bsports?\\b|\\bdazn\\b|\\beurosport|\\bespn\\b|\\bmovistar (la ?liga|liga|deportes|plus|futbol|f[uú]tbol)"
          + "|\\bla ?liga\\b|\\bchampions\\b|\\bbe ?in\\b|\\bsky ?spor|\\bgol\\b|\\bformula ?1\\b|\\bf1\\b|\\bnba\\b|\\bufc\\b|\\bwwe\\b"
          + "|\\btennis\\b|\\btenis\\b|\\bgolf\\b|\\bmotogp\\b|\\bboxe|\\bbasket|\\bbaloncesto|\\bfutbol\\b|\\bf[uú]tbol\\b");

    private SportsFilter() {}

    public static boolean matches(String s) { return P.matcher(Text.norm(s)).find(); }
}
