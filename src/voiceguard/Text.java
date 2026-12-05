package voiceguard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

public final class Text {
    private Text() {}

    /** Compatibility-normalises (full-width forms etc.) and drops zero-width/format characters. */
    public static String stripInvisible(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKC).replaceAll("\\p{Cf}", "");
    }

    /** Speech-to-text fillers. They carry no meaning and were used to split prohibited phrases. */
    private static final Pattern FILLER = Pattern.compile("\\b(u+m+|u+h+|e+r+m?|h+m+|a+h+)\\b");

    /** Canonical form used only for rule matching: lower case, punctuation and filler words removed, single spaces. */
    public static String normalise(String s) {
        String n = stripInvisible(s).toLowerCase(Locale.ROOT).replaceAll("['’]", "").replaceAll("[^\\p{L}\\p{M}\\p{N}\\[\\]]+", " ");
        return FILLER.matcher(n).replaceAll(" ").replaceAll(" +", " ").trim();
    }

    /**
     * Contractions written out in full: "we'll" becomes "we will", "don't" becomes "do not". {@link #normalise} drops
     * apostrophes, which turns "we'll" into "well" and "I'll" into "ill" and let threats written with a contraction
     * slip past phrase patterns. Used only by rules whose policy sets expand_contractions: true (2027.5 onward), so
     * older policy versions keep their exact behaviour. "'s" is left alone: it is a possessive as often as "is".
     */
    public static String normaliseExpanded(String s) {
        String t = stripInvisible(s).replaceAll("[\u2018\u2019\u02BC`]", "'");
        t = CONTRACTION_IRREGULAR.matcher(t).replaceAll(m -> IRREGULAR.get(m.group().toLowerCase(Locale.ROOT)));
        t = CONTRACTION_SUFFIX.matcher(t).replaceAll(m -> " " + SUFFIX.get(m.group(1).toLowerCase(Locale.ROOT)));
        return normalise(t);
    }

    private static final java.util.Map<String, String> IRREGULAR = java.util.Map.of("won't", "will not", "can't", "can not",
            "shan't", "shall not", "ain't", "is not", "y'all", "you all");
    private static final Pattern CONTRACTION_IRREGULAR = Pattern.compile("(?i)\\b(won't|can't|shan't|ain't|y'all)(?![\\p{L}])");
    private static final java.util.Map<String, String> SUFFIX = java.util.Map.of("n't", "not", "'ll", "will", "'re", "are",
            "'ve", "have", "'m", "am", "'d", "would");
    private static final Pattern CONTRACTION_SUFFIX = Pattern.compile("(?i)(?<=\\p{L})(n't|'ll|'re|'ve|'m|'d)(?![\\p{L}])");

    private static final Pattern DISCOURSE = Pattern.compile("\\b(you know|i mean|sort of|kind of|like|basically|actually|honestly)\\b");
    private static final Pattern REPEATED = Pattern.compile("\\b(\\p{L}+)( \\1\\b)+");

    /**
     * Removes speech-to-text noise from already normalised text: discourse fillers ("you know", "like") and immediately
     * repeated words ("home home"). Used only to look for an introduction and a lender name (policy tolerate_noise: true),
     * where a filler dropped into "Kaveri you know Capital" must not read as "the lender was not named".
     */
    public static String denoise(String normalised) {
        String t = DISCOURSE.matcher(normalised).replaceAll(" ").replaceAll(" +", " ").trim();
        return REPEATED.matcher(t).replaceAll("$1");
    }

    public static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
