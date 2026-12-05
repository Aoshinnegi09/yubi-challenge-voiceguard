package voiceguard;

import java.util.regex.Pattern;

/** Removes phone, Aadhaar, PAN and account numbers. Over-masks on purpose: losing an amount is cheaper than leaking an ID. */
public final class Masker {
    public static final String ID = "[PAN]", NUM = "[NUMBER]", EMAIL = "[EMAIL]";
    private static final String SEP = "[\\s\\-.()/_,*]{0,3}";
    private static final Pattern MAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");
    /** Written together (any case), grouped with separators (upper case only), or spelled out character by character. */
    private static final Pattern PAN = Pattern.compile("(?<![A-Za-z])(?:(?i:[a-z]{5}\\p{Nd}{4}[a-z])"
            + "|[A-Z]{5}" + SEP + "(?:\\p{Nd}" + SEP + "){4}[A-Z]"
            + "|(?i:(?:[a-z][\\s\\-.]{1,3}){5}(?:\\p{Nd}[\\s\\-.]{1,3}){4}[a-z]))(?![A-Za-z])");
    /** Seven or more digits (any script), allowing separators between them. */
    private static final Pattern DIGITS = Pattern.compile("\\p{Nd}(?:" + SEP + "\\p{Nd}){6,}");
    private static final String WORD = "(?:zero|oh|one|two|three|four|five|six|seven|eight|nine|double|triple|shunya|ek|do|teen|char|chaar|paanch|panch|chhe|che|saat|sat|aath|ath|nau)";
    private static final Pattern SPOKEN = Pattern.compile("(?i)\\b" + WORD + "(?:[\\s,\\-.]+" + WORD + "){6,}\\b");

    private Masker() {}

    public static String mask(String text) {
        String t = Text.stripInvisible(text);
        t = MAIL.matcher(t).replaceAll(EMAIL);
        t = PAN.matcher(t).replaceAll(ID);
        t = DIGITS.matcher(t).replaceAll(NUM);
        return SPOKEN.matcher(t).replaceAll(NUM);
    }

    public static boolean containsSensitive(String text) { return !mask(text).equals(Text.stripInvisible(text)); }
}
