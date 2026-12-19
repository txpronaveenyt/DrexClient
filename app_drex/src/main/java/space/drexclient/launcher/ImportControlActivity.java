package space.drexclient.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Point;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import space.drexclient.launcher.input.CustomControls;
import android.widget.Toast;
import org.apache.commons.io.IOUtils;
import org.json.JSONObject;
import java.io.*;
import space.drexclient.launcher.input.LayoutBitmaps;
import space.drexclient.launcher.input.LayoutConverter;

public class ImportControlActivity extends Activity {
    private static final int PICK = 42;
    private File staged;
    private int generation;
    private EditText name;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!Tools.checkStorageInteractive(this)) return;
        Tools.initStorageConstants(getApplicationContext());
        setContentView(R.layout.activity_import_control);
        name = findViewById(R.id.editText_import_control_file_name);
        findViewById(R.id.mineButton_import_control).setEnabled(false);
        findViewById(R.id.pickLayout).setOnClickListener(v -> pick());
        if (uriOf(getIntent()) != null) begin(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        begin(intent);
    }

    private static Uri uriOf(Intent intent) {
        Uri uri = intent.getData();
        if (uri == null && Intent.ACTION_SEND.equals(intent.getAction())) {
            Object stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream instanceof Uri) uri = (Uri)stream;
        }
        if (uri == null && intent.getClipData() != null && intent.getClipData().getItemCount() > 0)
            uri = intent.getClipData().getItemAt(0).getUri();
        return uri;
    }

    private void clearStage() {
        generation++;
        if (staged != null) staged.delete();
        staged = null;
    }

    private void pick() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
    }

    private void status(String message, boolean busy) {
        ((TextView)findViewById(R.id.layoutStatus)).setText(message);
        findViewById(R.id.importProgress).setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private void begin(Intent intent) {
        clearStage();
        findViewById(R.id.mineButton_import_control).setEnabled(false);
        Uri uri = uriOf(intent);
        if (uri == null) {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
            return;
        }
        if (!"content".equals(uri.getScheme())) {
            Toast.makeText(this, R.string.import_control_invalid_file, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        String filename = Tools.getFileName(this, uri);
        name.setText(filename == null ? "" : filename.replaceFirst("(?i)\\.(json|zip|layout)$", "")
                .replace("/", "").replace("\\", "").trim());
        status("Checking compatibility…", true);
        LayoutPreview preview = findViewById(R.id.layoutPreview);
        preview.clear();
        int request = generation;
        Point size = new Point();
        getWindowManager().getDefaultDisplay().getSize(size);
        DrexApplication.sExecutorService.execute(() -> {
            File tmp = null;
            try {
                File dir = new File(Tools.CTRLMAP_PATH);
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot open control folder");
                tmp = File.createTempFile("import-", ".tmp", dir);
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new IOException("Cannot read layout");
                    IOUtils.copy(in, out);
                }
                LayoutBitmaps.ControlsContainer layout = LayoutBitmaps.load(tmp);
                JSONObject json = new JSONObject(layout.mControlsJson);
                if (!json.has("mControlDataList") && !json.has("mJoystickDataList") && !json.has("mDrawerDataList"))
                    throw new IOException("Missing control lists");
                CustomControls model = LayoutConverter.internalLoad(size, layout.mControlsJson);
                if (model == null)
                    throw new IOException("Unsupported layout");
                String format;
                try (InputStream stream = new FileInputStream(tmp)) { format = stream.read() == 'P' ? "Layout archive" : "JSON"; }
                String detail = format + " · version " + json.optInt("version",1) + " · compatible";
                android.graphics.Bitmap image = LayoutPreview.render(model,size);
                File ready = tmp;
                runOnUiThread(() -> {
                    if (request != generation || isFinishing()) { ready.delete(); return; }
                    staged = ready;
                    preview.setImageBitmap(image);
                    status(detail,false);
                    findViewById(R.id.mineButton_import_control).setEnabled(true);
                });
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                runOnUiThread(() -> { if (request == generation && !isFinishing()) status("Import failed · " + e.getMessage(), false); });
            }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK) return;
        if (result != RESULT_OK || data == null || data.getData() == null) { return; }
        setIntent(data);
        begin(data);
    }

    public void startImport(View view) {
        if (staged == null) return;
        String value = name.getText().toString().trim();
        if (value.isEmpty() || value.contains("/") || value.contains("\\")) {
            Toast.makeText(this, R.string.import_control_invalid_name, Toast.LENGTH_SHORT).show(); return;
        }
        File dest = new File(Tools.CTRLMAP_PATH, value + ".json");
        if (dest.exists()) { Toast.makeText(this, R.string.import_control_invalid_name, Toast.LENGTH_SHORT).show(); return; }
        if (!staged.renameTo(dest)) { Tools.showError(this, new IOException("Could not save control layout")); return; }
        staged = null;
        Toast.makeText(this, R.string.import_control_done, Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override protected void onDestroy() { clearStage(); super.onDestroy(); }
}
