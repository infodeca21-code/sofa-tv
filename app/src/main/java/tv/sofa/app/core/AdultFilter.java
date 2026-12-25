package tv.sofa.app.core;

import java.util.regex.Pattern;

/** Reconoce categorías para adultos por su nombre. */
public final class AdultFilter {
    private static final Pattern GROUP = Pattern.compile(
            "xxx|porn|erotic|\\+ ?18|18 ?\\+|\\badult(s|o|os|a|as)?\\b(?! swim)");
    private static final Pattern NAME = Pattern.compile("porn|\\+18|\\b18\\+");

    private AdultFilter() {}

    public static boolean group(String g) { return GROUP.matcher(Text.norm(g)).find(); }

    public static boolean name(String n) { return NAME.matcher(Text.norm(n)).find(); }
}
