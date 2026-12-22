package com.example.foldertransfer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_SOURCE = 1, PICK_TARGET = 2;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayList<FileItem> items = new ArrayList<>();
    private final ArrayList<FileItem> visible = new ArrayList<>();
    private final Map<FileItem, RowViews> rowViews = new HashMap<>();
    private Uri sourceUri, targetUri;
    private LinearLayout root, list;
    private TextView sourceLabel, targetLabel, status, count;
    private Button deleteOriginalButton;
    private boolean transferRunning;
    private boolean videosOnly;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(18, 16, 18, 18);
        scroll.addView(root); setContentView(scroll);
        TextView title = new TextView(this); title.setText("Conveyer"); title.setTextSize(23); root.addView(title);
        Button src = button("选择来源文件夹"); root.addView(src); sourceLabel = label("尚未选择来源"); root.addView(sourceLabel);
        src.setOnClickListener(v -> pick(PICK_SOURCE));
        Button dst = button("选择目标文件夹"); root.addView(dst); targetLabel = label("尚未选择目标"); root.addView(targetLabel);
        dst.setOnClickListener(v -> pick(PICK_TARGET));
        LinearLayout filters = new LinearLayout(this); root.addView(filters);
        Button all = button("全选"); filters.addView(all, weight()); all.setOnClickListener(v -> setSelected(true));
        Button none = button("取消全选"); filters.addView(none, weight()); none.setOnClickListener(v -> setSelected(false));
        Button videos = button("视频筛选"); filters.addView(videos, weight()); videos.setOnClickListener(v -> { videosOnly = !videosOnly; videos.setText(videosOnly ? "显示全部" : "视频筛选"); render(); });
        count = label("请选择来源文件夹"); root.addView(count);
        status = label(""); root.addView(status);
        Button transfer = button("复制所选文件到目标文件夹"); root.addView(transfer); transfer.setOnClickListener(v -> confirmTransfer());
        deleteOriginalButton = button("删除已复制文件的原文件"); deleteOriginalButton.setEnabled(false); root.addView(deleteOriginalButton);
        deleteOriginalButton.setOnClickListener(v -> confirmDeleteOriginals());
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); root.addView(list);
    }

    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1); }
    private Button button(String s) { Button b = new Button(this); b.setText(s); return b; }
    private TextView label(String s) { TextView t = new TextView(this); t.setText(s); t.setPadding(2, 8, 2, 8); return t; }
    private void pick(int request) { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION); startActivityForResult(i, request); }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData(); int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try { getContentResolver().takePersistableUriPermission(uri, flags); } catch (Exception ignored) { }
        if (request == PICK_SOURCE) { sourceUri = uri; sourceLabel.setText("来源：" + uri.getLastPathSegment()); scan(); }
        else { targetUri = uri; targetLabel.setText("目标：" + uri.getLastPathSegment()); }
    }

    private void scan() {
        if (sourceUri == null) return;
        worker.execute(() -> {
            ArrayList<FileItem> found = new ArrayList<>();
            try {
                String id = DocumentsContract.getTreeDocumentId(sourceUri);
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(sourceUri, id);
                try (Cursor c = getContentResolver().query(children, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
                    if (c != null) while (c.moveToNext()) {
                        String mime = c.getString(2); if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) continue;
                        Uri file = DocumentsContract.buildDocumentUriUsingTree(sourceUri, c.getString(0));
                        found.add(new FileItem(file, c.getString(1), mime, c.isNull(3) ? -1 : c.getLong(3)));
                    }
                }
            } catch (Exception e) { main.post(() -> Toast.makeText(this, "读取文件夹失败：" + msg(e), Toast.LENGTH_LONG).show()); }
            main.post(() -> { items.clear(); items.addAll(found); render(); });
        });
    }

    private void render() {
        if (list == null) return; list.removeAllViews(); visible.clear(); rowViews.clear();
        for (FileItem f : items) if (!videosOnly || f.isVideo()) visible.add(f);
        count.setText("文件：" + visible.size() + "，已选：" + selectedCount());
        for (FileItem f : visible) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(4, 8, 4, 8);
            ImageView thumb = new ImageView(this); thumb.setScaleType(ImageView.ScaleType.CENTER_CROP); thumb.setBackgroundColor(0xff202124);
            LinearLayout.LayoutParams thumbParams = new LinearLayout.LayoutParams(dp(104), dp(104)); thumbParams.setMargins(0, 0, dp(12), 0); row.addView(thumb, thumbParams);
            LinearLayout details = new LinearLayout(this); details.setOrientation(LinearLayout.VERTICAL); row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            CheckBox cb = new CheckBox(this); cb.setChecked(f.selected); cb.setText(f.name); details.addView(cb);
            TextView meta = label(Formatter.formatFileSize(this, Math.max(0, f.size)) + (f.isVideo() ? " · 视频" : "")); details.addView(meta);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); bar.setMax(100); bar.setVisibility(f.running || f.progress > 0 ? View.VISIBLE : View.GONE); bar.setProgress(f.progress); details.addView(bar, new LinearLayout.LayoutParams(-1, dp(12)));
            TextView info = label(f.message); details.addView(info);
            cb.setOnCheckedChangeListener((b, checked) -> { f.selected = checked; count.setText("文件：" + visible.size() + "，已选：" + selectedCount()); });
            list.addView(row);
            rowViews.put(f, new RowViews(thumb, meta, bar, info));
            if (!f.thumbTried) loadThumb(f, thumb, meta);
            else if (f.bitmap != null) thumb.setImageBitmap(f.bitmap);
            else thumb.setImageResource(f.isVideo() ? android.R.drawable.ic_media_play : android.R.drawable.ic_menu_save);
            if (f.isVideo() && f.duration > 0) meta.setText(Formatter.formatFileSize(this, Math.max(0, f.size)) + " · " + duration(f.duration));
        }
    }

    private void loadThumb(FileItem f, ImageView image, TextView meta) {
        f.thumbTried = true;
        worker.execute(() -> {
            Bitmap bm = null; long dur = 0;
            try {
                if (f.isVideo()) { MediaMetadataRetriever r = new MediaMetadataRetriever(); r.setDataSource(this, f.uri); String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION); if (d != null) dur = Long.parseLong(d); bm = r.getFrameAtTime(0); r.release(); }
                else if (f.mime != null && f.mime.startsWith("image/")) { try (InputStream in = getContentResolver().openInputStream(f.uri)) { BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 4; bm = BitmapFactory.decodeStream(in, null, o); } }
            } catch (Exception ignored) { }
            f.bitmap = bm; f.duration = dur;
            final Bitmap thumbnail = bm; final long videoDuration = dur;
            main.post(() -> {
                RowViews row = rowViews.get(f); if (row == null) return;
                row.thumbnail.setImageBitmap(thumbnail);
                if (thumbnail == null) row.thumbnail.setImageResource(f.isVideo() ? android.R.drawable.ic_media_play : android.R.drawable.ic_menu_save);
                if (f.isVideo() && videoDuration > 0) row.meta.setText(Formatter.formatFileSize(this, Math.max(0, f.size)) + " · " + duration(videoDuration));
            });
        });
    }
    private String duration(long ms) { long s = ms / 1000; return String.format(Locale.getDefault(), "%d:%02d", s / 60, s % 60); }
    private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + 0.5f); }
    private int selectedCount() { int n = 0; for (FileItem f : visible) if (f.selected) n++; return n; }
    private void setSelected(boolean value) { for (FileItem f : visible) f.selected = value; render(); }

    private void confirmTransfer() {
        if (sourceUri == null || targetUri == null) { Toast.makeText(this, "请先选择来源和目标文件夹", Toast.LENGTH_LONG).show(); return; }
        ArrayList<FileItem> chosen = new ArrayList<>(); for (FileItem f : visible) if (f.selected) chosen.add(f);
        if (chosen.isEmpty()) { Toast.makeText(this, "请先选择文件", Toast.LENGTH_SHORT).show(); return; }
        new AlertDialog.Builder(this).setTitle("确认复制文件").setMessage("复制 " + chosen.size() + " 个文件到目标文件夹。原文件会保留；复制完成后，可再点击“删除已复制文件的原文件”。")
                .setNegativeButton("取消", null).setPositiveButton("开始复制", (d, w) -> executeTransfer(chosen)).show();
    }

    private void executeTransfer(ArrayList<FileItem> chosen) {
        transferRunning = true; updateDeleteButton();
        for (FileItem f : chosen) { f.progress = 0; f.message = "等待中"; f.running = true; }
        render(); status.setText("正在处理 0 / " + chosen.size());
        worker.execute(() -> {
            int ok = 0, failed = 0, skipped = 0; ArrayList<String> errors = new ArrayList<>();
            for (int index = 0; index < chosen.size(); index++) {
                FileItem f = chosen.get(index); final int ix = index;
                try {
                    if (sameFolder()) throw new Exception("来源和目标是同一文件夹");
                    if (nameExists(f.name)) { skipped++; finishItem(f, "目标已存在，跳过", 0); continue; }
                    copyOne(f); ok++;
                } catch (Exception e) { failed++; String detail = f.name + "：" + msg(e); if (errors.size() < 8) errors.add(detail); finishItem(f, "失败：" + msg(e), f.progress); }
                final int completed = ix + 1; main.post(() -> status.setText("正在处理 " + completed + " / " + chosen.size()));
            }
            final int success = ok, failure = failed, skip = skipped;
            main.post(() -> {
                transferRunning = false; updateDeleteButton();
                status.setText("处理完成：成功 " + success + "，跳过 " + skip + "，失败 " + failure);
                StringBuilder text = new StringBuilder("成功：" + success + "\n跳过：" + skip + "\n失败：" + failure);
                for (String e : errors) text.append("\n\n").append(e);
                if (success > 0) text.append("\n\n原文件仍保留。你可以检查目标文件后，点击“删除已复制文件的原文件”。");
                new AlertDialog.Builder(this).setTitle(failure == 0 ? "复制完成" : "复制完成（有失败项）").setMessage(text).setPositiveButton("完成", (d, w) -> render()).show();
            });
        });
    }

    private void copyOne(FileItem f) throws Exception {
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(targetUri, DocumentsContract.getTreeDocumentId(targetUri));
        Uri dest = DocumentsContract.createDocument(getContentResolver(), parent, f.mime == null ? "application/octet-stream" : f.mime, f.name);
        if (dest == null) throw new Exception("无法在目标位置创建文件");
        long copied = 0, lastUi = 0;
        try (InputStream in = getContentResolver().openInputStream(f.uri); OutputStream out = getContentResolver().openOutputStream(dest, "w")) {
            if (in == null || out == null) throw new Exception("无法打开文件流");
            byte[] buf = new byte[64 * 1024]; int n;
            while ((n = in.read(buf)) >= 0) { if (n == 0) continue; out.write(buf, 0, n); copied += n; long now = System.currentTimeMillis(); if (now - lastUi > 120) { int percent = f.size > 0 ? (int)Math.min(99, copied * 100 / f.size) : 0; updateProgress(f, percent, Formatter.formatFileSize(this, copied) + " / " + Formatter.formatFileSize(this, Math.max(0, f.size))); lastUi = now; } }
            out.flush();
        } catch (Exception e) { try { DocumentsContract.deleteDocument(getContentResolver(), dest); } catch (Exception ignored) { } throw e; }
        if (f.size >= 0 && copied != f.size) { try { DocumentsContract.deleteDocument(getContentResolver(), dest); } catch (Exception ignored) { } throw new Exception("复制长度不符（" + copied + "/" + f.size + " 字节）"); }
        f.copySucceeded = true;
        finishItem(f, "已复制；原文件保留", 100);
    }

    private int pendingDeleteCount() { int n = 0; for (FileItem f : items) if (f.copySucceeded && !f.originalDeleted) n++; return n; }
    private void updateDeleteButton() {
        if (deleteOriginalButton == null) return;
        int pending = pendingDeleteCount(); deleteOriginalButton.setEnabled(!transferRunning && pending > 0);
        deleteOriginalButton.setText(pending > 0 ? "删除已复制文件的原文件（" + pending + "）" : "删除已复制文件的原文件");
    }
    private void confirmDeleteOriginals() {
        ArrayList<FileItem> pending = new ArrayList<>(); for (FileItem f : items) if (f.copySucceeded && !f.originalDeleted) pending.add(f);
        if (pending.isEmpty()) { updateDeleteButton(); return; }
        new AlertDialog.Builder(this).setTitle("确认删除原文件")
                .setMessage("将删除这 " + pending.size() + " 个已成功复制文件的原件。目标中的副本会保留。此操作无法撤销。")
                .setNegativeButton("取消", null).setPositiveButton("删除原文件", (d, w) -> deleteOriginals(pending)).show();
    }
    private void deleteOriginals(ArrayList<FileItem> pending) {
        transferRunning = true; updateDeleteButton(); status.setText("正在删除原文件…");
        worker.execute(() -> {
            int deleted = 0, failed = 0; ArrayList<String> errors = new ArrayList<>();
            for (FileItem f : pending) {
                try {
                    if (!DocumentsContract.deleteDocument(getContentResolver(), f.uri)) throw new Exception("存储提供器未确认删除");
                    f.originalDeleted = true; deleted++; finishItem(f, "已删除原文件；目标副本保留", 100);
                } catch (Exception e) {
                    failed++; if (errors.size() < 8) errors.add(f.name + "：" + msg(e));
                    finishItem(f, "原文件删除失败：" + msg(e), 100);
                }
            }
            final int success = deleted, failure = failed;
            main.post(() -> {
                transferRunning = false; updateDeleteButton();
                status.setText("原文件删除完成：成功 " + success + "，失败 " + failure);
                StringBuilder message = new StringBuilder("成功删除：" + success + "\n删除失败：" + failure);
                for (String e : errors) message.append("\n\n").append(e);
                new AlertDialog.Builder(this).setTitle(failure == 0 ? "删除完成" : "删除完成（有失败项）").setMessage(message).setPositiveButton("完成", null).show();
            });
        });
    }

    private boolean nameExists(String name) throws Exception {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(targetUri, DocumentsContract.getTreeDocumentId(targetUri));
        try (Cursor c = getContentResolver().query(children, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) { if (c != null) while (c.moveToNext()) if (name.equals(c.getString(0))) return true; }
        return false;
    }
    private boolean sameFolder() { return sourceUri.equals(targetUri) || DocumentsContract.getTreeDocumentId(sourceUri).equals(DocumentsContract.getTreeDocumentId(targetUri)) && sourceUri.getAuthority().equals(targetUri.getAuthority()); }
    private void updateProgress(FileItem f, int p, String text) { f.progress = p; f.message = text; main.post(() -> updateFileRow(f)); }
    private void finishItem(FileItem f, String text, int p) { f.running = false; f.progress = p; f.message = text; main.post(() -> updateFileRow(f)); }
    private void updateFileRow(FileItem f) {
        RowViews row = rowViews.get(f); if (row == null) return;
        row.progress.setProgress(f.progress); row.progress.setVisibility(f.running || f.progress > 0 ? View.VISIBLE : View.GONE); row.message.setText(f.message);
    }
    private String msg(Exception e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }

    private static class FileItem {
        final Uri uri; final String name, mime; final long size; boolean selected = true, thumbTried, running, copySucceeded, originalDeleted; int progress; String message = ""; long duration; Bitmap bitmap;
        FileItem(Uri u, String n, String m, long s) { uri = u; name = n == null ? "(未命名文件)" : n; mime = m; size = s; }
        boolean isVideo() { return (mime != null && mime.startsWith("video/")) || name.matches("(?i).+\\.(mp4|mkv|avi|mov|wmv|flv|webm|m4v|3gp|ts|mpeg|mpg|m2ts)$"); }
    }

    private static class RowViews {
        final ImageView thumbnail; final TextView meta, message; final ProgressBar progress;
        RowViews(ImageView t, TextView m, ProgressBar p, TextView s) { thumbnail = t; meta = m; progress = p; message = s; }
    }
}
