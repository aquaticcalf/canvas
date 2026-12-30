package dev.bloodnative.tour;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Reads English words out loud. First it finds out how they sound, then a small model says them. */
final class Speech {
    static final int RATE = 24000;
    private static final String SIGNS = "$;:,.!?¡¿—…\"«»\"\" ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyzɑɐɒæɓʙβɔɕçɗɖðʤəɘɚɛɜɝɞɟʄɡɠɢʛɦɧħɥʜɨɪʝɭɬɫɮʟɱɯɰŋɳɲɴøɵɸθœɶʘɹɺɾɻʀʁɽʂʃʈʧʉʊʋⱱʌɣɤʍχʎʏʑʐʒʔʡʕʢǀǁǂǃˈˌːˑʼʴʰʱʲʷˠˤ˞↓↑→↗↘'̩'ᵻ";
    private static final String[] VOWELS = {"ɑː", "æ", "ʌ", "ɔː", "aʊ", "aɪ", "ɛ", "ɜː", "eɪ", "ɪ", "iː", "oʊ", "ɔɪ", "ʊ", "uː"}, REST = {"b", "tʃ", "d", "ð", "f", "ɡ", "h", "dʒ", "k", "l", "m", "n", "ŋ", "p", "ɹ", "s", "ʃ", "t", "θ", "v", "w", "j", "z", "ʒ"};
    private static final Map<String, String> SMALL = new HashMap<>();
    static { String[] all = {"the", "ðə", "a", "ɐ", "an", "ɐn", "to", "tə", "of", "ʌv", "and", "ænd", "in", "ɪn", "is", "ɪz", "it", "ɪt", "for", "fɔːɹ", "on", "ɔn", "at", "æt", "as", "æz", "was", "wʌz", "with", "wɪð", "your", "jʊɹ", "you", "juː", "are", "ɑːɹ", "that", "ðæt", "from", "fɹʌm", "or", "ɔːɹ", "be", "biː", "we", "wiː", "he", "hiː", "she", "ʃiː", "i", "aɪ", "my", "maɪ", "this", "ðɪs", "can", "kæn", "have", "hæv", "has", "hæz"}; for (int i = 0; i < all.length; i += 2) SMALL.put(all[i], all[i + 1]); }
    private static byte[] book; private static float[] voices;

    private static String find(String w) throws IOException {
        if (book == null) book = Art.bytes("models/words.txt"); byte[] key = (w + " ").getBytes(StandardCharsets.US_ASCII); int a = 0, b = book.length;
        while (a < b) { int m = (a + b) / 2; while (m > a && book[m - 1] != '\n') m--; int c = 0; for (int i = 0; i < key.length && c == 0; i++) c = book[m + i] - key[i]; if (c == 0) { int e = m + key.length, z = e; while (book[z] != '\n') z++; return new String(book, e, z - e, StandardCharsets.US_ASCII); } if (c < 0) { while (book[m] != '\n') m++; a = m + 1; } else b = m; } return null;
    }
    private static String sound(String code) {
        StringBuilder out = new StringBuilder(); for (int i = 0; i < code.length(); i++) { char c = code.charAt(i); if (c >= 'a') { out.append(REST[c - 'b']); continue; } char s = i + 1 < code.length() ? code.charAt(i + 1) : ' '; if (s == '1') out.append('ˈ'); else if (s == '2') out.append('ˌ'); else s = ' '; if (s != ' ') i++; out.append(s == ' ' && c == 'C' ? "ə" : s == ' ' && c == 'H' ? "ɚ" : s == ' ' && c == 'K' ? "i" : VOWELS[c - 'A']); } return out.toString();
    }

    // Letters in words that no book knows, longest first.
    private static final String[] RULES = {"tion", "ʃən", "sion", "ʒən", "ight", "aɪt", "ough", "oʊ", "augh", "ɔː", "eigh", "eɪ", "tch", "tʃ", "igh", "aɪ", "dge", "dʒ", "sch", "sk", "air", "ɛɹ", "ear", "ɪɹ", "eer", "ɪɹ", "oor", "ʊɹ", "our", "aʊɚ", "ing", "ɪŋ", "ch", "tʃ", "sh", "ʃ", "th", "θ", "ph", "f", "wh", "w", "ck", "k", "ng", "ŋ", "qu", "kw", "kn", "n", "wr", "ɹ", "gh", "ɡ", "ee", "iː", "ea", "iː", "oo", "uː", "ai", "eɪ", "ay", "eɪ", "oa", "oʊ", "oi", "ɔɪ", "oy", "ɔɪ", "ou", "aʊ", "ow", "oʊ", "au", "ɔː", "aw", "ɔː", "ew", "uː", "ie", "iː", "ei", "eɪ", "ey", "i", "ue", "uː", "ar", "ɑːɹ", "er", "ɚ", "ir", "ɜː", "or", "ɔːɹ", "ur", "ɜː", "ll", "l", "ss", "s", "tt", "t", "pp", "p", "bb", "b", "dd", "d", "ff", "f", "gg", "ɡ", "mm", "m", "nn", "n", "rr", "ɹ", "zz", "z", "cc", "k",
        "a", "æ", "b", "b", "c", "k", "d", "d", "e", "ɛ", "f", "f", "g", "ɡ", "h", "h", "i", "ɪ", "j", "dʒ", "k", "k", "l", "l", "m", "m", "n", "n", "o", "ɑː", "p", "p", "q", "k", "r", "ɹ", "s", "s", "t", "t", "u", "ʌ", "v", "v", "w", "w", "x", "ks", "y", "i", "z", "z"};
    private static final String[] LETTERS = {"eɪ", "biː", "siː", "diː", "iː", "ɛf", "dʒiː", "eɪtʃ", "aɪ", "dʒeɪ", "keɪ", "ɛl", "ɛm", "ɛn", "oʊ", "piː", "kjuː", "ɑːɹ", "ɛs", "tiː", "juː", "viː", "dʌbəljuː", "ɛks", "waɪ", "ziː"};

    static String word(String w) throws IOException {
        String low = w.toLowerCase(Locale.ROOT), small = SMALL.get(low); if (small != null) return small; String c = find(low); if (c != null) return sound(c); if (low.startsWith("'") || low.endsWith("'")) { String t = low.replaceAll("^'+|'+$", ""); if (!t.isEmpty()) return word(t); return ""; }
        // Two or three capitals are read as letters.
        if (w.length() <= 4 && w.equals(w.toUpperCase(Locale.ROOT)) || !low.matches(".*[aeiouy].*")) { StringBuilder s = new StringBuilder(); for (char l : low.toCharArray()) if (l >= 'a' && l <= 'z') s.append(s.length() == 0 ? "" : " ").append('ˈ').append(LETTERS[l - 'a']); return s.toString(); }
        for (String[] e : new String[][]{{"'s", "z"}, {"s", "z"}, {"ing", "ɪŋ"}, {"ed", "d"}, {"er", "ɚ"}, {"ers", "ɚz"}, {"ly", "li"}, {"y", "i"}, {"ness", "nəs"}, {"less", "ləs"}, {"ish", "ɪʃ"}}) if (low.endsWith(e[0]) && low.length() > e[0].length() + 2) { String stem = low.substring(0, low.length() - e[0].length()), k = find(stem); if (k == null) k = find(stem + "e"); if (k == null && stem.length() > 3 && stem.charAt(stem.length() - 1) == stem.charAt(stem.length() - 2)) k = find(stem.substring(0, stem.length() - 1)); if (k != null) return sound(k) + e[1]; }
        for (int cut = low.length() - 3; cut >= 3; cut--) { String a = find(low.substring(0, cut)), b = find(low.substring(cut)); if (a != null && b != null) return sound(a) + sound(b).replace('ˈ', 'ˌ'); }
        StringBuilder s = new StringBuilder("ˈ"); int n = low.length(); boolean quiet = n > 3 && low.endsWith("e") && !"aeiou".contains(low.substring(n - 2, n - 1));
        for (int i = 0; i < n; ) { if (quiet && i == n - 1) break; char l = low.charAt(i); if (l == 'c' && i + 1 < n && "eiy".indexOf(low.charAt(i + 1)) >= 0) { s.append('s'); i++; continue; } if (quiet && i == n - 3 && "aiou".indexOf(l) >= 0) { s.append(l == 'a' ? "eɪ" : l == 'i' ? "aɪ" : l == 'o' ? "oʊ" : "uː"); i++; continue; } boolean hit = false; for (int r = 0; r < RULES.length; r += 2) if (low.startsWith(RULES[r], i)) { s.append(i == n - 1 && l == 'o' ? "oʊ" : i == n - 1 && l == 'a' ? "ə" : RULES[r + 1]); i += RULES[r].length(); hit = true; break; } if (!hit) i++; }
        return s.toString();
    }

    private static final String[] ONES = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" "), TENS = "x x twenty thirty forty fifty sixty seventy eighty ninety".split(" ");
    static String number(long n) {
        if (n < 20) return ONES[(int) n]; if (n < 100) return TENS[(int) n / 10] + (n % 10 == 0 ? "" : " " + ONES[(int) n % 10]); if (n < 1000) return ONES[(int) n / 100] + " hundred" + (n % 100 == 0 ? "" : " " + number(n % 100));
        if (n < 1000000) return number(n / 1000) + " thousand" + (n % 1000 == 0 ? "" : " " + number(n % 1000)); if (n < 1000000000L) return number(n / 1000000) + " million" + (n % 1000000 == 0 ? "" : " " + number(n % 1000000)); return number(n / 1000000000L) + " billion" + (n % 1000000000L == 0 ? "" : " " + number(n % 1000000000L));
    }
    /** Writes out what isn't words: numbers, prices, times and signs. */
    static String plain(String s) {
        s = s.replace('’', '\'').replace('‘', '\'').replace("&", " and ").replace("%", " percent ").replace("@", " at ").replace("+", " plus ").replace("=", " equals ").replace("#", " number ").replaceAll("(?i)\\bdr\\.", "doctor").replaceAll("(?i)\\bmr\\.", "mister").replaceAll("(?i)\\bmrs\\.", "missus").replaceAll("(\\d),(\\d{3})", "$1$2");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([$£€])?(\\d+)(?:([.:])(\\d+))?(st|nd|rd|th)?").matcher(s); StringBuffer out = new StringBuffer();
        while (m.find()) {
            String a = m.group(2), rest = m.group(4), t; boolean clock = ":".equals(m.group(3)); long n = a.length() > 12 ? -1 : Long.parseLong(a);
            if (n < 0 || a.length() > 1 && a.startsWith("0") || a.length() > 6 && m.group(1) == null) { StringBuilder one = new StringBuilder(); for (char c : a.toCharArray()) one.append(ONES[c - '0']).append(' '); t = one.toString().trim(); }
            else if (rest == null && m.group(1) == null && m.group(5) == null && n >= 1100 && n < 2100 && n % 1000 >= 10) t = number(n / 100) + (n % 100 == 0 ? " hundred" : n % 100 < 10 ? " oh " + number(n % 100) : " " + number(n % 100)); else t = number(n);
            if (m.group(1) != null) { String unit = m.group(1).equals("$") ? "dollar" : m.group(1).equals("£") ? "pound" : "euro"; t += " " + unit + (n == 1 ? "" : "s"); if (rest != null && rest.length() == 2 && !rest.equals("00")) t += " " + number(Long.parseLong(rest)); }
            else if (rest != null && clock) t += rest.equals("00") ? " o'clock" : rest.startsWith("0") ? " oh " + number(Long.parseLong(rest.substring(rest.length() > 9 ? rest.length() - 9 : 0))) : " " + number(Long.parseLong(rest.length() > 9 ? rest.substring(0, 9) : rest)); else if (rest != null) { t += " point"; for (char c : rest.toCharArray()) t += " " + ONES[c - '0']; }
            if (m.group(5) != null) t = t.replaceAll("one$", "first").replaceAll("two$", "second").replaceAll("three$", "third").replaceAll("five$", "fifth").replaceAll("eight$", "eighth").replaceAll("nine$", "ninth").replaceAll("twelve$", "twelfth").replaceAll("ty$", "tieth").replaceAll("(four|six|seven|ten|teen|eleven|hundred|thousand|million)$", "$1th");
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(" " + t + " "));
        }
        return m.appendTail(out).toString();
    }
    static String signs(String text) throws IOException {
        StringBuilder out = new StringBuilder(); java.util.regex.Matcher m = java.util.regex.Pattern.compile("[A-Za-z']+|[.,!?;:]").matcher(plain(text)); boolean any = false;
        while (m.find()) { String t = m.group(); if (Character.isLetter(t.charAt(0)) || t.length() > 1) { String p = word(t); if (p.isEmpty()) continue; if (out.length() > 0) out.append(' '); out.append(p); any = true; } else if (any) out.append(' ').append(t); } return any ? out.toString() : "";
    }

    /** Says the text. Long texts go sentence by sentence with a breath in between. */
    static float[] say(String text, int voice, float speed) throws OrtException, IOException {
        if (voices == null) { byte[] b = Art.bytes("models/voices.bin"); voices = new float[b.length / 4]; ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(voices); } List<float[]> all = new ArrayList<>(); int n = 0; StringBuilder now = new StringBuilder(); List<String> parts = new ArrayList<>();
        for (String s : text.split("(?<=[.!?])\\s+|\\n+")) { if (s.trim().isEmpty()) continue; if (now.length() + s.length() > 220) { if (now.length() > 0) parts.add(now.toString()); now.setLength(0); while (s.length() > 260) { int c = s.lastIndexOf(' ', 240); if (c < 40) c = 240; parts.add(s.substring(0, c)); s = s.substring(c); } } now.append(now.length() == 0 ? "" : " ").append(s); if (!s.matches(".*[.!?,;:]\\s*")) now.append('.'); } if (now.length() > 0) parts.add(now.toString());
        for (int p = 0; p < parts.size(); p++) { if (Film.stop) throw new IOException("stopped"); String s = signs(parts.get(p)); if (s.isEmpty()) continue; float[] one = trim(run(s, voice, speed)); if (!all.isEmpty()) { float[] gap = new float[RATE * 28 / 100]; all.add(gap); n += gap.length; } all.add(one); n += one.length; Store.progress((p + 1.0) / parts.size()); }
        if (all.isEmpty()) throw new IOException("silent"); float[] out = new float[n]; int at = 0; for (float[] a : all) { System.arraycopy(a, 0, out, at, a.length); at += a.length; } return out;
    }
    private static float[] run(String s, int voice, float speed) throws OrtException, IOException {
        long[] ids = new long[s.length() + 2]; int n = 1; for (int i = 0; i < s.length(); i++) { int k = SIGNS.lastIndexOf(s.charAt(i)); if (k > 0) ids[n++] = k; } n++; ids = Arrays.copyOf(ids, n); OrtEnvironment env = OrtEnvironment.getEnvironment(); float[] v = Arrays.copyOfRange(voices, voice * 256, voice * 256 + 256);
        try (OnnxTensor a = OnnxTensor.createTensor(env, new long[][]{ids}); OnnxTensor b = OnnxTensor.createTensor(env, new float[][]{v}); OnnxTensor c = OnnxTensor.createTensor(env, new float[]{speed})) { Map<String, OnnxTensor> in = new HashMap<>(); in.put("input_ids", a); in.put("style", b); in.put("speed", c); try (OrtSession.Result r = Brain.model("voice").run(in)) { FloatBuffer f = ((OnnxTensor) r.get(0)).getFloatBuffer(); float[] out = new float[f.remaining()]; f.get(out); return out; } }
    }
    private static float[] trim(float[] a) { int from = 0, to = a.length; while (from < to && Math.abs(a[from]) < .012f) from++; while (to > from && Math.abs(a[to - 1]) < .012f) to--; from = Math.max(0, from - RATE / 40); to = Math.min(a.length, to + RATE / 12); return Arrays.copyOfRange(a, from, to); }
}
