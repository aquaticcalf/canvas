package dev.bloodnative.tour;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** Ideas are plain Markdown files, so any notes app can read and change them. The scenes are a list under their own heading: "- 3s Walk in the door". */
final class Ideas {
    private static final String SCENES = "## Scenes";
    private static File at(Context c) { return new File(Library.home(c), "ideas"); }
    private static File one(Context c, String id) throws IOException { File in = at(c), f = new File(in, id + ".md"); if (id.isEmpty() || !f.getCanonicalFile().getParentFile().equals(in.getCanonicalFile())) throw new IOException("Not an idea: " + id); return f; }

    static JSONObject read(String text) throws JSONException {
        String name = ""; StringBuilder notes = new StringBuilder(); JSONArray scenes = new JSONArray(); boolean list = false;
        for (String line : text.replace("\r", "").split("\n", -1)) {
            String s = line.trim();
            if (name.isEmpty() && !list && notes.toString().trim().isEmpty() && s.startsWith("# ")) { name = s.substring(2).trim(); continue; }
            if (s.equalsIgnoreCase(SCENES)) { list = true; continue; }
            if (list && s.startsWith("#")) list = false;
            if (!list) { notes.append(line).append('\n'); continue; }
            if (s.isEmpty()) continue;
            String t = s.replaceFirst("^([-*+]|\\d+[.)])\\s+(\\[[ xX]\\]\\s+)?", ""); double long_ = 3; java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s?s\\b[ :|-]*").matcher(t);
            if (m.find()) { long_ = Math.max(.5, Math.min(120, Double.parseDouble(m.group(1)))); t = t.substring(m.end()); }
            scenes.put(new JSONObject().put("text", t).put("seconds", long_));
        }
        return new JSONObject().put("name", name).put("notes", notes.toString().trim()).put("scenes", scenes);
    }
    static String write(JSONObject o) throws JSONException {
        StringBuilder b = new StringBuilder(); if (!o.optString("name").trim().isEmpty()) b.append("# ").append(o.getString("name").trim()).append("\n\n"); String notes = o.optString("notes").trim(); if (!notes.isEmpty()) b.append(notes).append("\n\n");
        JSONArray s = o.optJSONArray("scenes"); if (s != null && s.length() > 0) { b.append(SCENES).append('\n'); for (int i = 0; i < s.length(); i++) { double t = s.getJSONObject(i).optDouble("seconds", 3); b.append("- ").append(t == Math.rint(t) ? String.valueOf((long) t) : String.valueOf(t)).append("s ").append(s.getJSONObject(i).optString("text").replace('\n', ' ').trim()).append('\n'); } }
        return b.toString();
    }

    static JSONArray list(Context c) throws JSONException {
        File[] all = at(c).listFiles((d, n) -> n.endsWith(".md")); JSONArray out = new JSONArray(); if (all == null) return out;
        Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : all) try { String id = f.getName().substring(0, f.getName().length() - 3); JSONObject o = read(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); if (o.getString("name").isEmpty()) o.put("name", id.replace('-', ' ')); out.put(o.put("id", id)); } catch (IOException e) { android.util.Log.w("Canvas", "Can't read " + f, e); }
        return out;
    }
    /** Gives back the name of the file. A new idea gets one from its title. */
    static String save(Context c, JSONObject o) throws IOException, JSONException {
        String id = o.optString("id"); File in = at(c); if (!in.exists() && !in.mkdirs()) throw new IOException("Could not make " + in);
        if (id.isEmpty()) { String base = Store.slugOf(o.optString("name").trim().isEmpty() ? "idea" : o.getString("name")); id = base; for (int i = 2; new File(in, id + ".md").exists(); i++) id = base + "-" + i; }
        File to = one(c, id), next = new File(in, "." + id + ".new"); Files.write(next.toPath(), write(o).getBytes(StandardCharsets.UTF_8)); if (!next.renameTo(to)) throw new IOException("Could not write " + to); return id;
    }
    static void drop(Context c, String id) throws IOException { if (!one(c, id).delete()) throw new IOException("Could not delete " + id); }

    /** A tall design with a page for every scene. What happens there is the note of the page, and it can be read while filming. */
    static JSONObject design(JSONObject idea) throws JSONException {
        JSONArray scenes = idea.optJSONArray("scenes"), pages = new JSONArray(); int n = scenes == null ? 0 : scenes.length();
        for (int i = 0; i < Math.max(1, n); i++) {
            JSONObject s = n == 0 ? new JSONObject().put("text", idea.optString("notes")).put("seconds", 5) : scenes.getJSONObject(i);
            pages.put(new JSONObject().put("id", i + 1).put("color", 0xffe6edf2L).put("note", s.optString("text")).put("seconds", s.optDouble("seconds", 3)).put("layers", new JSONArray().put(new JSONObject().put("id", 1).put("kind", "image").put("src", "").put("x", 540).put("y", 960).put("w", 1080).put("h", 1920))));
        }
        return new JSONObject().put("name", idea.optString("name").trim().isEmpty() ? "My video" : idea.getString("name")).put("width", 1080).put("height", 1920).put("pages", pages);
    }
}
