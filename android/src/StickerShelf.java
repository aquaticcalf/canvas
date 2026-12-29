package dev.bloodnative.tour;

import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.*;
import org.json.*;

/** Where WhatsApp reads the sticker packs. It can only look. */
public final class StickerShelf extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        List<String> path = uri.getPathSegments(); String what = path.isEmpty() ? "" : path.get(0), id = path.size() > 1 ? path.get(1) : "";
        if (what.equals("metadata")) {
            MatrixCursor c = new MatrixCursor(new String[]{"sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon", "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email", "sticker_pack_publisher_website", "sticker_pack_privacy_policy_website", "sticker_pack_license_agreement_website", "image_data_version", "whatsapp_will_not_cache_stickers", "animated_sticker_pack"});
            for (JSONObject o : Stickers.all(getContext())) {
                if (!id.isEmpty() && !id.equals(o.optString("id")) || id.isEmpty() && o.optJSONArray("stickers").length() < Stickers.LEAST) continue;
                c.addRow(new Object[]{o.optString("id"), o.optString("name"), o.optString("publisher"), "tray.png", "", "", "", "", "", "", String.valueOf(o.optInt("version", 1)), 0, o.optBoolean("moving") ? 1 : 0});
            }
            return c;
        }
        if (what.equals("stickers") && !id.isEmpty()) {
            MatrixCursor c = new MatrixCursor(new String[]{"sticker_file_name", "sticker_emoji", "sticker_accessibility_text", "sticker_sound_file_name"});
            try { JSONArray s = Stickers.read(Stickers.pack(getContext(), id)).optJSONArray("stickers"); for (int i = 0; i < s.length(); i++) { JSONObject o = s.optJSONObject(i); c.addRow(new Object[]{o.optString("file"), o.optString("emoji"), o.optString("text"), o.has("sound") ? o.optString("sound") : null}); } }
            catch (IOException e) { android.util.Log.w("Canvas", "No pack " + id, e); }
            return c;
        }
        throw new IllegalArgumentException("Unknown: " + uri);
    }

    @Override public String getType(Uri uri) {
        String a = "vnd." + uri.getAuthority() + ".";
        List<String> path = uri.getPathSegments();
        if (path.get(0).equals("metadata")) return "vnd.android.cursor." + (path.size() > 1 ? "item/" : "dir/") + a + "metadata";
        if (path.get(0).equals("stickers")) return "vnd.android.cursor.dir/" + a + "stickers";
        String f = path.get(path.size() - 1);
        return f.endsWith(".webp") ? "image/webp" : f.endsWith(".png") ? "image/png" : "audio/ogg";
    }

    @Override public AssetFileDescriptor openAssetFile(Uri uri, String mode) throws FileNotFoundException {
        List<String> path = uri.getPathSegments();
        if (path.size() != 3 || !path.get(0).equals("stickers_asset") || !mode.equals("r") || !path.get(2).matches("[a-zA-Z0-9_-]+\\.(webp|png|opus)")) throw new FileNotFoundException(String.valueOf(uri));
        try { File f = new File(Stickers.pack(getContext(), path.get(1)), path.get(2)); return new AssetFileDescriptor(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), 0, f.length()); }
        catch (FileNotFoundException e) { throw e; } catch (IOException e) { throw new FileNotFoundException(e.getMessage()); }
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
